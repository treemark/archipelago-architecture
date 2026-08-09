package com.archipelago.plugins.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import org.springdoc.core.service.OpenAPIService;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;


import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Child-JVM entry point for the static OpenAPI spec generator
 * registered by {@code archipelago.spring-service-openapi}.
 *
 * <p>Runs in a forked JVM with the consumer's full
 * {@code runtimeClasspath} on the system classloader. The
 * {@code SpringOpenApiTask} is responsible for launching this main
 * class; consumers do not invoke it directly.
 *
 * <p><b>Strategy:</b> bring up the consumer's full
 * {@code @SpringBootApplication} context via
 * {@link StubbingWebApplicationContext}, which installs a
 * {@link StubbingListableBeanFactory} in
 * {@code createBeanFactory()}. The stubbing factory returns
 * no-op JDK proxies for any interface-typed bean that Spring
 * autoconfig didn't register (DataSource, Redis, Kafka, S3,
 * etc.). Springdoc's {@link OpenAPIService#build(Locale)} then
 * walks the resulting context exactly the way it does in
 * production — same autoconfig, same handler mappings — but
 * without any external service being touched.
 *
 * <p>Command-line arguments:
 * <ul>
 *   <li>{@code --main-class <fqcn>} — <b>required</b>. The
 *       consumer's {@code @SpringBootApplication} FQCN. Used to
 *       register the configuration class with the chosen
 *       {@code ApplicationContext}.</li>
 *   <li>{@code --output-dir <path>} — <b>required</b>. Directory
 *       to write {@code openapi.json} and {@code openapi.yaml}
 *       into.</li>
 *   <li>{@code --real-bean-prefixes <pkg1,pkg2,...>} —
 *       <i>optional</i>. Additional package prefixes (beyond
 *       {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES})
 *       that must be real. The consumer's own group is
 *       conventionally added here. Ignored when
 *       {@code --bean-factory=real} (the real factory has no
 *       whitelist to extend).</li>
 *   <li>{@code --bean-factory <mode>} — <i>optional</i>. Selects
 *       the {@code ApplicationContext} used to boot the consumer.
 *       {@code stubbing} (default) installs a
 *       {@link StubbingListableBeanFactory} so unresolvable
 *       external-service beans are no-op proxies (no DB / Redis /
 *       Kafka / etc. needed). {@code real} uses a plain
 *       {@link org.springframework.web.context.support.AnnotationConfigWebApplicationContext}
 *       — same code path as a normal Spring Boot boot, no stubbing
 *       layer. The {@code real} mode is the control arm of the
 *       diagnostic experiment documented in
 *       {@code dev-log/openapi-static-gen-poc-pickup.md} Session 5;
 *       it is not intended for production use (it will try to
 *       connect to whatever the consumer's autoconfig wants to
 *       connect to).</li>
 * </ul>
 */
public final class SpringOpenApiMain {

    private SpringOpenApiMain() {
        // entry point
    }

    public static void main(String[] args) throws IOException {
        Args parsed = Args.parse(args);

        // Belt-and-suspenders: disable every autoconfig + per-bean
        // startup hook that would otherwise try to talk to an
        // external service during `ctx.refresh()`. The stubbing
        // factory is the primary defense — these properties are
        // the backup for autoconfigs that probe before any
        // getBean() lookup hits us. Applied in BOTH bean-factory
        // modes: the REAL control arm of the diagnostic experiment
        // runs the same code path and benefits from the same
        // suppressions, so the only variable between the two
        // arms is the bean factory itself.
        applyStartupSideEffectSuppressions();

        // Build the context. STUBBING mode installs the
        // StubbingListableBeanFactory (no external services
        // needed); REAL mode uses a plain
        // AnnotationConfigWebApplicationContext (the real
        // bean factory — control arm of the diagnostic
        // experiment in Session 5).
        //
        // Typed as AnnotationConfigWebApplicationContext (the
        // least-specific supertype both arms share) so the
        // downstream register(...) / setServletContext(...) /
        // refresh() / close() calls resolve to the right
        // methods. ConfigurableWebApplicationContext doesn't
        // expose register(...), which lives on
        // AbstractApplicationContext / the
        // AnnotationConfig*-specific subclass.
        AnnotationConfigWebApplicationContext ctx = createContext(
            parsed.beanFactory, parsed.realBeanPrefixes);

        // Register the consumer's @SpringBootApplication. It is
        // itself a @Configuration (via @SpringBootApplication's
        // meta-annotations), so AnnotationConfigWebApplicationContext
        // will pick it up and the @ComponentScan will find the
        // consumer's @RestController / @Repository / etc.
        Class<?> mainClass;
        try {
            mainClass = Class.forName(parsed.mainClass);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(
                "--main-class '" + parsed.mainClass
                + "' was not found on the runtime classpath. "
                + "Check that the consumer's spring-service module is "
                + "on the archipelago.spring-service-openapi runtimeClasspath.", e);
        }
        if (!isConfigurationClass(mainClass)) {
            // Walk the class's declared annotations and their
            // meta-annotations to find a @Configuration. The
            // simple `Configuration.class.isAssignableFrom(mainClass)`
            // check only works for direct annotation, NOT for
            // meta-annotation (e.g. @SpringBootApplication, which
            // is itself @Configuration).
            StringBuilder diag = new StringBuilder();
            diag.append("--main-class '").append(parsed.mainClass)
                .append("' is not a @Configuration class. ")
                .append("It must be a @SpringBootApplication (or any other ")
                .append("@Configuration-annotated class).\n")
                .append("  loaded class: ").append(mainClass.getName())
                .append("\n  declared annotations: ");
            java.lang.annotation.Annotation[] anns = mainClass.getDeclaredAnnotations();
            if (anns.length == 0) {
                diag.append("<none>");
            } else {
                for (int i = 0; i < anns.length; i++) {
                    if (i > 0) diag.append(", ");
                    diag.append(anns[i].annotationType().getName());
                }
            }
            throw new IllegalStateException(diag.toString());
        }


        @SuppressWarnings({"unchecked", "rawtypes"})
        Class raw = mainClass;
        ctx.register(raw);

        // Bind a no-op ServletContext so WebMvcAutoConfiguration's
        // resourceHandlerMapping factory method (which asserts
        // getServletContext() != null) doesn't fail. We never
        // start a servlet container — the MockServletContext is
        // just enough to satisfy the MVC autoconfig's contract.
        // MockServletContext comes from spring-test, which the
        // consumer pulls in as a runtimeOnly dep.
        ctx.setServletContext(new MockServletContext());

        try {
            ctx.refresh();


            OpenAPIService service = ctx.getBean(OpenAPIService.class);
            // build() walks the handler mappings and returns a
            // fully populated OpenAPI model. Springdoc 2.x
            // requires the full Spring MVC autoconfig layer to
            // be live (which StubbingWebApplicationContext
            // provides via the consumer's @SpringBootApplication),
            // but it does not require a servlet container.
            OpenAPI openApi = service.build(Locale.getDefault());

            if (openApi == null) {
                throw new IllegalStateException(
                    "OpenAPIService.build() returned null — no "
                    + "@RestController or @Operation-annotated methods "
                    + "were found. main-class=" + parsed.mainClass);
            }

            Path outDir = parsed.outputDir;
            Files.createDirectories(outDir);

            // JSON output
            ObjectMapper jsonMapper = new ObjectMapper();
            jsonMapper.enable(SerializationFeature.INDENT_OUTPUT);
            jsonMapper.writeValue(
                outDir.resolve("openapi.json").toFile(), openApi);

            // YAML output (use swagger-core's Yaml helper —
            // handles the OpenAPI model's nested enums/maps
            // more cleanly than Jackson's YAMLFactory does).
            String yaml = Yaml.pretty().writeValueAsString(openApi);
            Files.writeString(outDir.resolve("openapi.yaml"), yaml);

            System.out.println("SpringOpenApi: wrote "
                + outDir.resolve("openapi.json") + " and "
                + outDir.resolve("openapi.yaml"));
        } finally {
            ctx.close();
        }
    }

    /**
     * Builds the {@link ConfigurableWebApplicationContext} for
     * the chosen bean-factory mode. The two arms return
     * structurally identical contexts (both
     * {@link AnnotationConfigWebApplicationContext} subtypes that
     * support {@code register()} and {@code refresh()}) but
     * differ in which {@code DefaultListableBeanFactory}
     * subclass is installed.
     *
     * <p>STUBBING returns a {@link StubbingWebApplicationContext}
     * whose {@code createBeanFactory()} returns a
     * {@link StubbingListableBeanFactory} (no-op proxies for
     * unresolvable interface types).
     *
     * <p>REAL returns a plain
     * {@link AnnotationConfigWebApplicationContext} whose
     * {@code createBeanFactory()} returns a vanilla
     * {@code DefaultListableBeanFactory} (the same one Spring
     * uses in a normal {@code SpringApplication.run} boot).
     */
    private static AnnotationConfigWebApplicationContext createContext(
            BeanFactoryMode mode, List<String> realBeanPrefixes) {
        if (mode == BeanFactoryMode.REAL) {
            return new AnnotationConfigWebApplicationContext();
        }
        return new StubbingWebApplicationContext(realBeanPrefixes);
    }

    /**
     * Sets the system properties that disable Spring Boot
     * autoconfig + per-bean startup hooks. See
     * {@code dev-log/openapi-static-gen-poc-pickup.md} Q2 /
     * "Belt-and-suspenders" for the rationale and the (growing)
     * list of entries.
     */
    private static void applyStartupSideEffectSuppressions() {
        // Per-bean startup knobs.
        setIfNotSet("spring.flyway.enabled", "false");
        setIfNotSet("spring.jpa.hibernate.ddl-auto", "none");
        setIfNotSet("spring.jpa.generate-ddl", "false");
        setIfNotSet("spring.datasource.initialize", "false");
        setIfNotSet("spring.kafka.consumer.auto-startup", "false");
        setIfNotSet("spring.kafka.producer.auto-startup", "false");
        setIfNotSet("spring.kafka.listener.auto-startup", "false");
        setIfNotSet("spring.redis.repositories.enabled", "false");
        setIfNotSet("spring.cache.type", "none");
        setIfNotSet("spring.task.scheduling.pool.size", "0");
        // Exclude the unconditional autoconfigs that don't
        // have a per-bean `auto-startup`-style toggle. (Even
        // with these excluded, the stubbing factory still
        // matters: some autoconfigs (JpaRepositoriesAutoConfiguration)
        // are conditional on @ConditionalOnClass(DataSource.class)
        // and gate on the bean being present, which our stubbed
        // DataSource satisfies.)
        setIfNotSet("spring.autoconfigure.exclude",
            "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
            + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
            + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration,"
            + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
            + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
            // JpaAuditingAutoConfiguration creates a jpaAuditingHandler
            // bean that requires a non-empty JPA metamodel; since our
            // stubbed DataSource made Hibernate skip its entity scan,
            // the metamodel is empty and jpaAuditingHandler fails to
            // initialize. Excluding the auditing autoconfig is the
            // cleanest fix — we never need auditing during OpenAPI
            // spec generation.
            + "org.springframework.boot.autoconfigure.data.jpa.JpaAuditingAutoConfiguration,"
            // JpaRepositoriesAutoConfiguration creates Spring Data
            // JPA repository instances whose @EnableJpaRepositories
            // bootstrap mode requires the metamodel. Lazy bootstrap
            // mode + this exclude = no JPA repos instantiated during
            // refresh (which is what we want; the OpenAPI spec
            // doesn't need them).
            + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,"
            // The framework's own JpaConfiguration in :core:spring:jpa
            // is an @AutoConfiguration that enables JPA auditing,
            // transaction management, and repository scanning. Its
            // @EnableJpaAuditing aspect creates the jpaAuditingHandler
            // bean (the one that's failing with "JPA metamodel must
            // not be empty" above). Excluding it cleanly disables
            // auditing + repos for the duration of the static spec
            // generation run. Safe because the OpenAPI spec doesn't
            // need either — the spec only cares about the @Entity
            // types' schema, not their runtime behavior.
            + "com.archipelago.core.jpa.config.JpaConfiguration");

        // Disable Spring Data JPA repository bootstrap entirely. The
        // OpenAPI spec doesn't depend on the repository instances; it
        // only needs the @Repository interfaces to be SCANNED for
        // schema component discovery.
        setIfNotSet("spring.data.jpa.repositories.enabled", "false");
    }


    private static void setIfNotSet(String key, String value) {
        if (System.getProperty(key) == null) {
            System.setProperty(key, value);
        }
    }

    /**
     * Returns true if the given class is annotated with
     * {@link Configuration} either directly or via
     * meta-annotation (e.g. {@code @SpringBootApplication} is
     * itself meta-annotated {@code @Configuration}). A simple
     * {@code Configuration.class.isAssignableFrom(klass)} check
     * only sees the direct annotation, not meta-annotations;
     * this walker handles both.
     */
    private static boolean isConfigurationClass(Class<?> klass) {
        return findMetaAnnotation(klass, Configuration.class) != null;
    }

    /**
     * Walks the class's declared annotations and their
     * meta-annotations, depth-first, looking for an annotation
     * of the given type. Returns the matching annotation or
     * {@code null}. Guards against annotation cycles
     * (annotation A meta-annotated with B meta-annotated with A)
     * via a {@code visited} set.
     */
    private static <A extends java.lang.annotation.Annotation> A findMetaAnnotation(
            Class<?> klass, Class<A> annotationType) {
        java.util.Set<Class<? extends java.lang.annotation.Annotation>> visited =
            new java.util.HashSet<>();
        return walkMetaAnnotations(klass, annotationType, visited);
    }

    @SuppressWarnings("unchecked")
    private static <A extends java.lang.annotation.Annotation> A walkMetaAnnotations(
            Class<?> klass, Class<A> annotationType,
            java.util.Set<Class<? extends java.lang.annotation.Annotation>> visited) {
        for (java.lang.annotation.Annotation ann : klass.getDeclaredAnnotations()) {
            Class<? extends java.lang.annotation.Annotation> annType =
                ann.annotationType();
            if (!visited.add(annType)) {
                continue;
            }
            if (annotationType.isAssignableFrom(annType)) {
                return (A) ann;
            }
            // Recurse into meta-annotations.
            A nested = walkMetaAnnotations(annType, annotationType, visited);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }


    /** Selects which {@code ApplicationContext} subclass boots the consumer. */
    enum BeanFactoryMode {
        /** Default. Installs {@link StubbingListableBeanFactory}. */
        STUBBING,
        /**
         * Control arm of the diagnostic experiment. Uses a plain
         * {@link AnnotationConfigWebApplicationContext} (no
         * stubbing layer). Will try to connect to whatever the
         * consumer's autoconfig wants to connect to.
         */
        REAL;

        static BeanFactoryMode parse(String s) {
            if (s == null || s.isEmpty() || "stubbing".equalsIgnoreCase(s)) {
                return STUBBING;
            }
            if ("real".equalsIgnoreCase(s)) {
                return REAL;
            }
            throw new IllegalArgumentException(
                "--bean-factory must be 'stubbing' or 'real' (got: " + s + ")");
        }
    }

    /** Tiny argument parser — keeps this class self-contained. */
    static final class Args {
        final String mainClass;
        final Path outputDir;
        final List<String> realBeanPrefixes;
        final BeanFactoryMode beanFactory;

        private Args(String mainClass, Path outputDir,
                     List<String> realBeanPrefixes,
                     BeanFactoryMode beanFactory) {
            this.mainClass = mainClass;
            this.outputDir = outputDir;
            this.realBeanPrefixes = realBeanPrefixes;
            this.beanFactory = beanFactory;
        }

        static Args parse(String[] argv) {
            String main = null;
            Path out = null;
            List<String> realBeanPrefixes = null;
            BeanFactoryMode beanFactory = BeanFactoryMode.STUBBING;
            for (int i = 0; i < argv.length; i++) {
                switch (argv[i]) {
                    case "--main-class" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--main-class requires an argument");
                        main = argv[i];
                    }
                    case "--output-dir" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--output-dir requires an argument");
                        out = new File(argv[i]).toPath();
                    }
                    case "--real-bean-prefixes" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--real-bean-prefixes requires an argument");
                        realBeanPrefixes = Arrays.asList(argv[i].split(","));
                    }
                    case "--bean-factory" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--bean-factory requires an argument");
                        beanFactory = BeanFactoryMode.parse(argv[i]);
                    }
                    default -> throw new IllegalArgumentException(
                        "Unknown argument: " + argv[i]);
                }
            }
            if (main == null || main.isEmpty()) {
                throw new IllegalArgumentException(
                    "--main-class is required (the consumer's "
                    + "@SpringBootApplication FQCN)");
            }
            if (out == null) {
                throw new IllegalArgumentException("--output-dir is required");
            }
            return new Args(main, out,
                realBeanPrefixes == null ? List.of() : realBeanPrefixes,
                beanFactory);
        }
    }
}
