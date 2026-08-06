package com.archipelago.plugins.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import org.springdoc.core.service.OpenAPIService;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;


import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Child-JVM entry point for the static OpenAPI spec generation
 * PoC.
 *
 * <p>Runs in a forked JVM with the consumer's full
 * {@code runtimeClasspath} on the system classloader. The
 * build-plugin's {@code StaticOpenApiGenTask} is responsible for
 * launching this main class; consumers do not invoke it directly.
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
 *       register the configuration class with
 *       {@link StubbingWebApplicationContext}.</li>
 *   <li>{@code --base-packages <pkg1,pkg2,...>} — <i>optional,
 *       deprecated</i>. Comma-separated packages for Springdoc
 *       to scan. Not needed when {@code --main-class} is
 *       supplied (Springdoc uses the main class's package by
 *       default).</li>
 *   <li>{@code --output-dir <path>} — <b>required</b>. Directory
 *       to write {@code openapi.json} and {@code openapi.yaml}
 *       into.</li>
 *   <li>{@code --real-bean-prefixes <pkg1,pkg2,...>} —
 *       <i>optional</i>. Additional package prefixes (beyond
 *       {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES})
 *       that must be real. The consumer's own group is
 *       conventionally added here.</li>
 * </ul>
 */
public final class StaticOpenApiGenMain {

    private StaticOpenApiGenMain() {
        // entry point
    }

    public static void main(String[] args) throws IOException {
        Args parsed = Args.parse(args);

        // Belt-and-suspenders: disable every autoconfig + per-bean
        // startup hook that would otherwise try to talk to an
        // external service during `ctx.refresh()`. The stubbing
        // factory is the primary defense — these properties are
        // the backup for autoconfigs that probe before any
        // getBean() lookup hits us.
        applyStartupSideEffectSuppressions();

        // Build the stubbing web context with the augmented
        // real-bean whitelist. The defaults already cover Spring
        // web + springdoc + Jackson; the consumer's group (when
        // supplied via --real-bean-prefixes) is added so the
        // consumer's own @RestController / @Service classes
        // resolve to real beans, not stubs.
        StubbingWebApplicationContext ctx =
            new StubbingWebApplicationContext(parsed.realBeanPrefixes);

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
                + "on the staticOpenApi runtimeClasspath.", e);
        }
        if (!isConfigurationClass(mainClass)) {
            // Walk the class's declared annotations and their
            // meta-annotations to find a @Configuration. The
            // simple `Configuration.class.isAssignableFrom(mainClass)`
            // check only works for direct annotation, NOT for
            // meta-annotation (e.g. @SpringBootApplication, which
            // is itself @Configuration). See the diagnostic
            // branch in the original simple check — it was
            // catching this exact case (declared annotation was
            // @SpringBootApplication, but isAssignableFrom was
            // false).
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
        // consumer pulls in as a runtimeOnly dep (see
        // examples/pagination/spring-service/build.gradle).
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

            System.out.println("StaticOpenApiGen: wrote "
                + outDir.resolve("openapi.json") + " and "
                + outDir.resolve("openapi.yaml"));
        } finally {
            ctx.close();
        }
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


    /** Tiny argument parser — keeps this class self-contained. */
    static final class Args {
        final String mainClass;
        final List<String> basePackages;
        final Path outputDir;
        final List<String> realBeanPrefixes;

        private Args(String mainClass, List<String> basePackages,
                     Path outputDir, List<String> realBeanPrefixes) {
            this.mainClass = mainClass;
            this.basePackages = basePackages;
            this.outputDir = outputDir;
            this.realBeanPrefixes = realBeanPrefixes;
        }

        static Args parse(String[] argv) {
            String main = null;
            List<String> packages = null;
            Path out = null;
            List<String> realBeanPrefixes = null;
            for (int i = 0; i < argv.length; i++) {
                switch (argv[i]) {
                    case "--main-class" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--main-class requires an argument");
                        main = argv[i];
                    }
                    case "--base-packages" -> {
                        if (++i >= argv.length) throw new IllegalArgumentException(
                            "--base-packages requires an argument");
                        packages = List.of(argv[i].split(","));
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
            return new Args(main, packages, out,
                realBeanPrefixes == null ? List.of() : realBeanPrefixes);
        }
    }
}
