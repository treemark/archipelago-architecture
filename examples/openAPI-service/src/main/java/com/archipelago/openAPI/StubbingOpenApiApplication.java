package com.archipelago.openAPI;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.service.OpenAPIService;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.File;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.service.OpenAPIService;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.File;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Boots the example's Spring context with the local
 * {@link StubbingServletWebApplicationContext} (which installs the
 * no-arg {@link StubbingListableBeanFactory}) and, after refresh,
 * serialises the resulting Springdoc OpenAPI spec to
 * {@code openapi.json} and {@code openapi.yaml} in a caller-supplied
 * output directory.
 *
 * <p>This is the IDE-boot arm of the static OpenAPI spec
 * generation experiment. The build-plugin's
 * {@code archipelago.spring-service-openapi} task does the same
 * work in a forked child JVM via
 * {@code com.archipelago.plugins.spring.SpringOpenApiMain}; this
 * {@code main(...)} is a single-JVM equivalent that's
 * convenient for local debugging (no Gradle task wrapper, no
 * child JVM, no classpath surgery — just run this class from the
 * IDE and inspect the output files).
 *
 * <p><b>Command-line arguments:</b>
 * <ul>
 *   <li>{@code --output-dir <path>} — <i>optional</i>. Directory
 *       to write {@code openapi.json} and {@code openapi.yaml}
 *       into. Created if missing. Relative paths are resolved
 *       against the JVM's working directory. If omitted,
 *       defaults to the JVM's working directory
 *       ({@code new File(".").toPath()}).</li>
 *   <li>Any additional arguments are passed through to
 *       {@link SpringApplicationBuilder#run(String...)} verbatim
 *       (Spring Boot's own CLI handling — e.g. {@code --server.port=0}).</li>
 * </ul>
 *
 * <p>After {@code run(args)} returns, the resulting
 * {@link ConfigurableApplicationContext} is used to look up the
 * Springdoc {@link OpenAPIService} bean, the {@code OpenAPI}
 * model is built via {@code service.build(Locale.getDefault())},
 * and the JSON + YAML serialisations are written to
 * {@code <outputDir>/openapi.json} and
 * {@code <outputDir>/openapi.yaml}. The context is then
 * {@link ConfigurableApplicationContext#close() closed} so the
 * JVM can exit cleanly.
 *
 * <p><b>Consumer-class add (Session 16):</b> when the parent
 * Gradle task passes {@code --controllers <f1>,<f2>,...}
 * (the {@code archipelago.spring-service-openapi} plugin's
 * {@code generateOpenApiDocsStaticFromBase} task, after its
 * ASM-based classpath scan), each FQCN is loaded via
 * {@code Class.forName(...)} and registered as a bean in the
 * child context BEFORE
 * {@code SpringApplicationBuilder.run(...)} returns. Springdoc's
 * {@code RequestMappingHandlerMapping.afterPropertiesSet()} then
 * picks up the consumer's {@code @RequestMapping} annotations
 * alongside the bundled base's own. The output spec then
 * contains the consumer's endpoints in addition to the bundled
 * base's. See
 * {@code dev-log/openapi-hello-base-approach.md} Session 16
 * for the full design.
 *
 * <p><b>Implementation note (Session 14):</b> the
 * {@code OpenAPIService.build(Locale)} entry point is a no-op
 * for path population by design — it sets up the
 * {@code OpenAPI} skeleton (info, components, paths container)
 * but the actual handler-walking happens in Springdoc's web
 * layer ({@code OpenApiWebMvcResource.openapiJson(...)}),
 * which is the same code path the production
 * {@code GET /v3/api-docs} endpoint uses. To produce a
 * populated spec in the static-spec context (no servlet
 * container), this {@code main(...)} calls
 * {@code openapiJson(null, "", Locale.getDefault())} directly
 * on the {@code OpenApiWebMvcResource} bean — the same method
 * the {@code @GetMapping("/v3/api-docs")} handler invokes. The
 * returned JSON {@code byte[]} is deserialised back to an
 * {@code OpenAPI} model and re-serialised to JSON (pretty) and
 * YAML for the output files.

 *
 * <p><b>No servlet container:</b> per
 * {@code dev-log/openapi-hello-base-approach.md} Session 12, the
 * local {@link StubbingServletWebApplicationContext} extends
 * {@code GenericWebApplicationContext}, not Spring Boot's
 * {@code ServletWebServerApplicationContext}, so no web server
 * ever starts. {@code GET /api/hello} will not respond on 8080
 * — the spec is the only output. The 8080 server question is a
 * separate follow-up session.
 */
@SpringBootApplication//(scanBasePackages = {"com.archipelago.core", "com.archipelago.openAPI"})
public class StubbingOpenApiApplication {

    private static final Logger log = LoggerFactory.getLogger(StubbingOpenApiApplication.class);

    /**
     * Consumer {@code @RestController} FQCNs to register as
     * beans in the child context, parsed from the
     * {@code --controllers <f1>,<f2>,...} CLI arg. Defaults
     * to an empty list (bundled-base-only behavior). Populated
     * at the top of {@code main(...)}; read by
     * {@link #createStubbingContext} (the
     * {@code contextFactory(...)} hook) so the
     * controllers are registered as beans BEFORE
     * {@code SpringApplicationBuilder.run(...)} returns and
     * Springdoc's
     * {@code RequestMappingHandlerMapping.afterPropertiesSet()}
     * picks up their {@code @RequestMapping} annotations.
     *
     * <p>Instance state (not static) to keep the
     * {@code contextFactory(...)} lambda as a method reference
     * ({@code this::createStubbingContext}) without
     * threading-state hazards. Set on the single instance
     * constructed inside {@code main(...)}.
     */
    private List<String> pendingControllers = Collections.emptyList();

    public static void main(String[] args) {
        // Session 23 regression guard: the bundled fat
        // jar's application.properties MUST exclude
        // JpaRepositoriesAutoConfiguration. Without the
        // exclusion, Spring Boot's autoconfig layer
        // processes JpaRepositoriesAutoConfiguration
        // (the class is in spring-boot-autoconfigure-3.4.5.jar,
        // which ships with Spring Boot), and its
        // @Import returns JpaRepositoriesRegistrar, which
        // extends RepositoryConfigurationSourceSupport
        // → AnnotationRepositoryConfigurationSource (both
        // in Spring Data Commons). Spring Data Commons is
        // not on the bundled fat jar's classpath, so the
        // registrar's supertype fails to link
        // (NoClassDefFoundError) inside
        // ConfigurationClassParser.processImports before
        // any @Conditional can short-circuit. The
        // Session 23 synthetic-stub generator change
        // (dropping the controller's constructor) covers
        // the constructor-injection leaf
        // (ShellFormController(ShellFormService)); it
        // does NOT cover this JPA autoconfig leaf, which
        // is independent of the synthetic. The
        // application.properties exclusion remains the
        // correct fix for this leaf.
        assertJpaAutoConfigExcluded();

        // Parse --output-dir + --controllers +
        // --controller-classes-dir before handing the remaining
        // args to SpringApplicationBuilder.run(...). Spring
        // Boot's own argument parser (SpringApplication.run) is
        // invoked by run(...) under the hood; we don't want it
        // to see our flags and complain about an unknown
        // argument, so we filter them out before delegating.
        Path outputDir = parseOutputDir(args);
        List<String> controllers = parseControllers(args);
        String controllerClassesDir = parseControllerClassesDir(args);
        if (controllerClassesDir != null) {
            log.info("StubbingOpenApiApplication: consumer classpath dir = {}", controllerClassesDir);
        }
        String[] springArgs = stripKnownArgs(args);

        // Session 18: add the consumer's classes dir to the
        // LaunchedClassLoader's URL list BEFORE the Spring
        // context refreshes. Reason: the parent task puts
        // the dir on the JVM's -cp, so the AppClassLoader
        // sees it. The LaunchedClassLoader is parent-first,
        // so Class.forName(fqcn) (or any
        // DefaultListableBeanFactory.resolveBeanClass(...) call)
        // would otherwise load the class via the
        // AppClassLoader — which does NOT have Spring's
        // @RestController / @RequestMapping on its
        // classpath, so AnnotationMetadata.introspect(...)
        // returns empty metadata. To force the consumer's
        // class to be loaded by the LaunchedClassLoader
        // (the same loader as @RestController), we call
        // LaunchedClassLoader.addURL(tempDir) via
        // reflection (the method is protected). After
        // this, the LaunchedClassLoader's URL list
        // includes the temp dir, and the parent-first
        // delegation is no longer needed (the class is
        // found on the LaunchedClassLoader's own URL
        // list).
        if (controllerClassesDir != null) {
            try {
                ClassLoader cl = StubbingOpenApiApplication.class.getClassLoader();
                // LaunchedClassLoader (Spring Boot 3.4) extends
                // JarUrlClassLoader → URLClassLoader. The
                // protected addURL(URL) method lives on
                // URLClassLoader. We look it up on the supertype
                // (URLClassLoader) because LaunchedClassLoader
                // doesn't override it, and
                // getDeclaredMethod on the runtime class
                // misses inherited protected methods.
                java.lang.reflect.Method addUrl = null;
                for (Class<?> c = cl.getClass(); c != null; c = c.getSuperclass()) {
                    try {
                        addUrl = c.getDeclaredMethod("addURL", java.net.URL.class);
                        break;
                    } catch (NoSuchMethodException ignored) {
                        // walk up
                    }
                }
                if (addUrl == null) {
                    log.warn("StubbingOpenApiApplication: no addURL(URL) method on {} (superclasses: {})",
                        cl.getClass().getName(), cl.getClass().getSuperclass().getName());
                } else {
                    addUrl.setAccessible(true);
                    addUrl.invoke(cl, new java.io.File(controllerClassesDir).toURI().toURL());
                    log.info("StubbingOpenApiApplication: added consumer classes dir to {} URL list: {}",
                        cl.getClass().getName(), controllerClassesDir);
                }
            } catch (Exception e) {
                log.warn("StubbingOpenApiApplication: failed to add consumer classes dir to LaunchedClassLoader: {}",
                    e.toString());
            }
        }

        // Install the stubbing context. The real-bean whitelist
        // includes the consumer's own package so HelloController
        // (and any future @Service classes) are real beans, not
        // stub proxies. The consumer's own group is
        // "com.archielago.openAPI.".
        //
        // We use SpringApplicationBuilder.contextFactory(...) to
        // install the StubbingServletWebApplicationContext. The
        // factory is now an INSTANCE method (this::
        // createStubbingContext) so it can read the controllers
        // list we just parsed. The returned type is widened to
        // ConfigurableApplicationContext (the
        // SpringApplicationBuilder generic signature is
        // Supplier<? extends ConfigurableApplicationContext>);
        // without the explicit return-type widening, Java's type
        // inference can't resolve the method reference because
        // GenericWebApplicationContext's superclass chain doesn't
        // unify with the expected wildcard capture.
        StubbingOpenApiApplication app = new StubbingOpenApiApplication();
        app.pendingControllers = controllers;
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(StubbingOpenApiApplication.class)
            .contextFactory(app::createStubbingContext)
            .run(springArgs);

        // Session 14 diagnostic. Prints four data points to the
        // log: (1) the size + keys of RequestMappingHandlerMapping's
        // handler map, (2) the size + keys of the @RestController
        // bean scan, (3) the state of the OpenAPIService's private
        // cachedOpenAPI map (via reflection — used to distinguish
        // "cache pre-populated with empty spec" from "cache empty
        // before build() and populated by build()"), and (4) the
        // final state of the OpenAPI model's paths map after
        // service.build(). Together these pinpoint which layer of
        // the Spring → Spring MVC → Springdoc chain is dropping the
        // HelloController. See dev-log/openapi-hello-base-approach.md
        // Session 14 for the analysis. The print itself is verbose
        // but free — no exception swallowing, no behavior change
        // beyond an INFO log per run.
        printDiagnostics(ctx);

        try {
            // Session 14 fix. Springdoc 2.x's OpenAPIService.build(Locale)
            // is a NO-OP-with-info: it sets up the OpenAPI skeleton
            // (info, components, paths containers) but does NOT walk
            // the handler mappings to populate paths. The path
            // population happens in the web layer
            // (OpenApiWebMvcResource.getOpenApi(...) → getPaths(...) →
            // calculatePath(...)). The diagnostic run this session
            // confirmed: RequestMappingHandlerMapping sees 7 handlers
            // including {GET [/api/hello]}; OpenAPIService.cachedOpenAPI
            // is empty before build(); build() returns an OpenAPI whose
            // paths map is empty. The fix is to call the web layer's
            // openapiJson(...) entry point directly (the same code path
            // the production /v3/api-docs endpoint uses), then
            // deserialize the JSON byte[] back to an OpenAPI model for
            // the YAML round-trip.
            //
            OpenApiWebMvcResource openApiResource =
                ctx.getBean(OpenApiWebMvcResource.class);
            // We pass a non-null MockHttpServletRequest because
            // OpenApiWebMvcResource.getServerUrl(req, ...) calls
            // request.getRequestURL() unconditionally — passing
            // null would NPE. The mock request has a fully
            // qualified URL ("http://localhost/v3/api-docs")
            // that produces a sensible server URL in the spec
            // ("/v3/api-docs" is the Springdoc path; the rest
            // becomes the "servers" entry in the OpenAPI model).
            // spring-test (already on the implementation
            // classpath for the MockServletContext binding) is
            // the source of MockHttpServletRequest.
            org.springframework.mock.web.MockHttpServletRequest mockRequest =
                new org.springframework.mock.web.MockHttpServletRequest(

                    "GET", "/v3/api-docs");
            mockRequest.setScheme("http");
            mockRequest.setServerName("localhost");
            mockRequest.setServerPort(8080);
            byte[] specBytes = openApiResource.openapiJson(
                mockRequest, "", Locale.getDefault());


            // Session 31: drop the readValue(specBytes,
            // OpenAPI.class) round-trip. The POJO round-trip
            // was added in Session 14 to enable a YAML
            // side-output (the spec is fetched as JSON via
            // openapiJson(...), and the YAML form needed an
            // OpenAPI model to render through swagger-core's
            // Yaml helper). It also exposed a path-count
            // diagnostic log (paths.size() after build).
            //
            // The round-trip fails on the Session 30
            // (now-fixed) record schemas: Springdoc emits
            //      "additionalProperties": { "$ref": "..." }
            // inside the FormDefinitionShellForm.fields Map
            // value. Jackson sees the inner object as a
            // generic Object (the Schema.additionalProperties
            // field is typed Object), deserialises it as a
            // LinkedHashMap, and the swagger-models
            // Schema.setAdditionalProperties(...) setter
            // throws "additionalProperties must be either a
            // Boolean or a Schema instance" on the LinkedHashMap
            // (a Map, not a Schema, not a Boolean). The
            // emitted spec is well-formed OpenAPI 3.1; the
            // issue is purely the POJO round-trip.
            //
            // Bypass the round-trip: parse the spec bytes to
            // a JsonNode tree (untyped, so the
            // additionalProperties field has no
            // Schema-instance constraint), and write the
            // tree to both openapi.json and openapi.yaml.
            // The path-count diagnostic reads off the tree.
            ObjectMapper readMapper = new ObjectMapper();
            com.fasterxml.jackson.databind.JsonNode specTree =
                readMapper.readTree(specBytes);

            // Create the output dir if missing. The directory
            // creation is idempotent (no-op if it already exists).
            Files.createDirectories(outputDir);

            // JSON output. Write the JsonNode (not the
            // OpenAPI POJO) so the spec is emitted verbatim
            // from the web layer's serialised form. The
            // Session 14 NON_NULL + INDENT_OUTPUT setup
            // is preserved (it affects the pretty-printer
            // and the inclusion policy for any explicit
            // null values that snuck in).
            ObjectMapper jsonMapper = new ObjectMapper();
            jsonMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
            jsonMapper.enable(SerializationFeature.INDENT_OUTPUT);
            Path jsonPath = outputDir.resolve("openapi.json");
            jsonMapper.writeValue(jsonPath.toFile(), specTree);

            // YAML output. swagger-core's Yaml.pretty() is a
            // Jackson ObjectWriter backed by a YAML mapper
            // (ObjectMapperFactory.createYaml()), so it can
            // serialise any Jackson-serialisable input —
            // including a JsonNode tree. The same
            // "Yaml.pretty() handles the OpenAPI model's
            // nested enums / maps more cleanly than
            // Jackson's YAMLFactory does" rationale from
            // Session 14 still holds; the input just
            // changed from OpenAPI POJO to JsonNode.
            String yaml = Yaml.pretty().writeValueAsString(specTree);
            Path yamlPath = outputDir.resolve("openapi.yaml");
            Files.writeString(yamlPath, yaml);

            // Path-count diagnostic. The Session 14 log
            // surfaced paths.size() + the path list so
            // failures in the Spring → Spring MVC →
            // Springdoc handler-mapping walk were visible
            // in the build log. We compute the same
            // numbers off the JsonNode tree (the
            // /paths/ JsonNode is an ObjectNode whose
            // size() is the path count).
            com.fasterxml.jackson.databind.JsonNode pathsNode =
                specTree.get("paths");
            int pathCount = pathsNode == null ? 0 : pathsNode.size();
            log.info("[diag] post-build OpenAPI.paths.size() = {}", pathCount);
            if (pathsNode != null) {
                pathsNode.fieldNames().forEachRemaining(
                    name -> log.info("[diag]   path: {}", name));
            }

            log.info("StubbingOpenApi: wrote {} and {}", jsonPath, yamlPath);
        } catch (RuntimeException | java.io.IOException e) {

            // Surface the failure to the console before the
            // context close in the finally block; rethrow so the
            // JVM exits with a non-zero code and the IDE's run
            // config marks the run as failed.
            log.error("StubbingOpenApi: failed to write OpenAPI spec", e);
            throw new RuntimeException(e);
        } finally {
            // Close the context so the JVM can exit cleanly. The
            // stubbing context is a GenericWebApplicationContext,
            // not a WebServerApplicationContext — there is no
            // servlet container to stop, but closing the context
            // releases the bean factory and any cached singletons.
            ctx.close();
        }
    }

    /**
     * Parses {@code --output-dir <path>} from the argument vector.
     * Returns the working directory if the argument is absent.
     * Relative paths are resolved against the working directory.
     */
    private static Path parseOutputDir(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if ("--output-dir".equals(args[i]) && i + 1 < args.length) {
                String raw = args[i + 1];
                Path resolved = Paths.get(raw);
                if (!resolved.isAbsolute()) {
                    resolved = new File(".").toPath().resolve(raw).normalize();
                }
                return resolved;
            }
        }
        // Default: the JVM's working directory, expressed as an
        // absolute path. new File(".").toPath() returns a relative
        // path on some platforms, so normalise against the
        // user.dir property to make the resolved openapi.json /
        // openapi.yaml paths predictable in the log line.
        return Paths.get(System.getProperty("user.dir"));
    }

    /**
     * Parses {@code --controllers <f1>,<f2>,...} from the
     * argument vector. Returns the FQCNs (or an empty list if
     * the flag is absent / has no value). Each FQCN is
     * whitespace-trimmed; empty entries are dropped.
     */
    private static List<String> parseControllers(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if ("--controllers".equals(args[i]) && i + 1 < args.length) {
                String raw = args[i + 1];
                if (raw == null || raw.isEmpty()) {
                    return Collections.emptyList();
                }
                List<String> out = new ArrayList<>();
                for (String fqcn : raw.split(",")) {
                    String trimmed = fqcn.trim();
                    if (!trimmed.isEmpty()) {
                        out.add(trimmed);
                    }
                }
                return out;
            }
        }
        return Collections.emptyList();
    }

    /**
     * Parses {@code --controller-classes-dir <path>} from the
     * argument vector. Returns the absolute path or null if the
     * flag is absent. The directory is the temp dir the parent
     * Gradle task wrote the consumer's controller + DTO + supertype
     * {@code .class} files into; the JVM's app classloader finds
     * them via {@code -cp <dir>} because the parent task put the
     * dir on the classpath. We log the value at startup for
     * diagnostic visibility but do not load or inspect the files
     * here — {@code Class.forName(fqcn)} (in
     * {@link #createStubbingContext}) handles the classload via
     * the normal classloader chain.
     */
    private static String parseControllerClassesDir(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if ("--controller-classes-dir".equals(args[i]) && i + 1 < args.length) {
                String raw = args[i + 1];
                if (raw == null || raw.isEmpty()) {
                    return null;
                }
                Path resolved = Paths.get(raw);
                if (!resolved.isAbsolute()) {
                    resolved = new File(".").toPath().resolve(raw).normalize();
                }
                return resolved.toString();
            }
        }
        return null;
    }

    /**
     * Returns the argument vector with all three of
     * {@code --output-dir <path>}, {@code --controllers <f1>,...},
     * and {@code --controller-classes-dir <path>} removed, so the
     * remaining args can be passed through to
     * {@code SpringApplicationBuilder.run(...)} without Spring
     * Boot's CLI parser complaining about an unknown argument.
     * Each flag + its value are removed as a pair.
     */
    private static String[] stripKnownArgs(String[] args) {
        List<String> out = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++) {
            if ("--output-dir".equals(args[i])
                    || "--controllers".equals(args[i])
                    || "--controller-classes-dir".equals(args[i])) {
                // Skip the flag and its value (if any).
                i++;
                continue;
            }
            out.add(args[i]);
        }
        return out.toArray(new String[0]);
    }

    /**
     * Session 14 diagnostic. Logs four data points that, taken
     * together, pinpoint which layer of the Spring → Spring MVC
     * → Springdoc chain is dropping the {@code HelloController}
     * (or, more generally, any {@code @RestController} in the
     * scan path). Each layer is checked independently so the
     * next session can target the fix at the right place.
     *
     * <ol>
     *   <li>{@code RequestMappingHandlerMapping.getHandlerMethods()}
     *       — the Spring MVC handler map. If empty, the
     *       controller is not registered as an MVC handler. This
     *       is the strongest signal that the controller is
     *       missing at the Spring MVC layer (e.g. the
     *       {@code @ComponentScan} didn't pick it up, or
     *       {@code @EnableWebMvc} isn't active).</li>
     *   <li>{@code ctx.getBeansWithAnnotation(RestController.class)}
     *       — Spring's bean-registry scan. If empty but (1) is
     *       populated, the controller is a handler but lost its
     *       bean-type identity (unusual). If both are empty,
     *       the controller is missing at the bean-factory
     *       layer.</li>
     *   <li>The {@code OpenAPIService.cachedOpenAPI} private
     *       field, via reflection. The cache is a
     *       {@code Map<Locale, OpenAPI>}. If non-null and
     *       non-empty BEFORE {@code build()} is called, the
     *       spec is pre-populated at {@code @PostConstruct} /
     *       {@code afterPropertiesSet()} time — and the empty
     *       spec symptom is the eager-cache hypothesis. If null
     *       before {@code build()}, the cache is lazy and the
     *       empty-spec symptom is in the conversion path
     *       (Springdoc's request-service → {@code Operation}
     *       conversion).</li>
     *   <li>The final {@code OpenAPI.paths} size + keys, printed
     *       by the {@code main(...)} caller AFTER
     *       {@code build()} returns. (The caller logs this; this
     *       method only logs the pre- and post-build cache
     *       state.)</li>
     * </ol>
     *
     * <p>Failures are logged at WARN and swallowed so a
     * missing-bean or reflection failure in the diagnostic
     * doesn't kill the main flow.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void printDiagnostics(ConfigurableApplicationContext ctx) {
        // (1) RequestMappingHandlerMapping handler map.
        try {
            RequestMappingHandlerMapping rmhm = ctx.getBean(RequestMappingHandlerMapping.class);
            Map<RequestMappingInfo, HandlerMethod> handlers = rmhm.getHandlerMethods();
            log.info("[diag] RequestMappingHandlerMapping: {} handlers", handlers.size());
            for (RequestMappingInfo info : handlers.keySet()) {
                log.info("[diag]   handler: {}", info);
            }
        } catch (Exception e) {
            log.warn("[diag] failed to inspect RequestMappingHandlerMapping: {}", e.toString());
        }

        // (2) @RestController bean scan.
        try {
            Map<String, Object> restControllers = ctx.getBeansWithAnnotation(RestController.class);
            log.info("[diag] getBeansWithAnnotation(RestController.class): {} beans", restControllers.size());
            for (String name : restControllers.keySet()) {
                log.info("[diag]   bean: {} -> {}", name, restControllers.get(name).getClass().getName());
            }
        } catch (Exception e) {
            log.warn("[diag] failed to scan @RestController beans: {}", e.toString());
        }

        // (3) OpenAPIService.cachedOpenAPI private field — read BEFORE
        // service.build(...) is called by the main flow. If the cache
        // is already populated (and populated with an empty spec),
        // the empty-spec symptom is the eager-cache hypothesis.
        try {
            OpenAPIService service = ctx.getBean(OpenAPIService.class);
            // The cache field's name varies across Springdoc 2.x patch
            // versions. Try a small set of candidates before giving up.
            String[] candidateFieldNames = {"cachedOpenAPI", "openAPI", "cache"};
            Field cacheField = null;
            for (String candidate : candidateFieldNames) {
                try {
                    cacheField = OpenAPIService.class.getDeclaredField(candidate);
                    break;
                } catch (NoSuchFieldException ignored) {
                    // try the next candidate
                }
            }
            if (cacheField == null) {
                log.info("[diag] could not find a cache field on OpenAPIService (tried: {})",
                    String.join(", ", candidateFieldNames));
            } else {
                cacheField.setAccessible(true);
                Object cacheValue = cacheField.get(service);
                if (cacheValue == null) {
                    log.info("[diag] OpenAPIService.{} is null BEFORE build() (lazy cache)",
                        cacheField.getName());
                } else if (cacheValue instanceof Map) {
                    Map raw = (Map) cacheValue;
                    log.info("[diag] OpenAPIService.{} is a Map of size {} BEFORE build() (eager cache)",
                        cacheField.getName(), raw.size());
                    for (Object key : raw.keySet()) {
                        Object value = raw.get(key);
                        if (value instanceof OpenAPI) {
                            OpenAPI cached = (OpenAPI) value;
                            log.info("[diag]   cached entry: locale={} paths.size={} tags={}",
                                key,
                                cached.getPaths() == null ? "null" : cached.getPaths().size(),
                                cached.getTags() == null ? "null" : cached.getTags().size());
                        } else {
                            log.info("[diag]   cached entry: locale={} value={}",
                                key, value == null ? "null" : value.getClass().getName());
                        }
                    }
                } else {
                    log.info("[diag] OpenAPIService.{} is of type {} (not a Map)",
                        cacheField.getName(), cacheValue.getClass().getName());
                }
            }
        } catch (Exception e) {
            log.warn("[diag] failed to inspect OpenAPIService cache: {}", e.toString());
        }
    }

    /**
     * Factory for the stubbing-context subclass. Returns
     * {@link ConfigurableApplicationContext} (the
     * {@code SpringApplicationBuilder} upper bound) so generics
     * unify cleanly. The actual runtime type is
     * {@link StubbingServletWebApplicationContext} which installs
     * the {@code StubbingListableBeanFactory} via its
     * super-constructor call. Takes a
     * {@code WebApplicationType} argument (the
     * {@code contextFactory} hook's signature) and ignores it —
     * we always want the servlet context.
     *
     * <p>Instance method (not static) so it can read
     * {@link #pendingControllers} — the FQCNs of the consumer's
     * {@code @RestController} classes that the parent Gradle
     * task discovered via the package-restricted ASM scan.
     * Each is loaded via {@code Class.forName(...)} and
     * registered as a bean in the context BEFORE the
     * {@code SpringApplicationBuilder.run(...)} call returns;
     * {@code RequestMappingHandlerMapping.afterPropertiesSet()}
     * then picks up the consumer's {@code @RequestMapping}
     * annotations alongside the bundled base's own.
     *
     * <p><b>Registration path (Session 18):</b> uses a
     * {@link org.springframework.beans.factory.support.RootBeanDefinition}
     * with {@code beanClassName} set to the FQCN String
     * (NOT a pre-resolved {@code Class<?>}). Spring
     * resolves the {@code Class<?>} lazily at
     * pre-instantiation time via the bean factory's
     * classloader, so the controller's class is loaded by
     * the {@code LaunchedClassLoader} (the same classloader
     * that loaded {@code @RestController} and
     * {@code @RequestMapping}). This matters: the
     * alternative — {@code Class.forName(fqcn)} from inside
     * the bundled base — would load the class via the
     * caller's classloader, which is
     * {@code AppClassLoader} (parent-first delegation from
     * the {@code LaunchedClassLoader}). The
     * {@code AppClassLoader} does NOT have Spring's
     * annotations on its classpath, so Spring's
     * {@code AnnotationMetadata.introspect(...)} returns
     * empty metadata and the bean is invisible to
     * {@code getBeansWithAnnotation(RestController.class)}
     * and to {@code RequestMappingHandlerMapping}. The
     * Session 17 manual registration had the same symptom;
     * the Session 18 root-cause investigation identified
     * the classloader mismatch via a stronger
     * {@code [diag]} log line that showed
     * {@code class-level annotation types = []}.
     *
     * <p>Bean name: the FQCN of the controller class. The
     * bundled base has no {@code @RestController}-annotated
     * classes (the openAPI-service's own {@code HelloController}
     * was deleted in Session 17 as the headline fix for the
     * same-simple-name bean-name collision), so the FQCN
     * name is unambiguous. The previous defensive
     * {@code "consumer." + fqcn} prefix is no longer needed.
     */
    private ConfigurableApplicationContext createStubbingContext(
            org.springframework.boot.WebApplicationType webApplicationType) {
        StubbingServletWebApplicationContext ctx = new StubbingServletWebApplicationContext();
        if (!pendingControllers.isEmpty()) {
            org.springframework.beans.factory.support.BeanDefinitionRegistry registry =
                (org.springframework.beans.factory.support.BeanDefinitionRegistry) ctx.getBeanFactory();
            for (String fqcn : pendingControllers) {
                try {
                    // Session 18 fix. We register the controller
                    // as a RootBeanDefinition with beanClassName
                    // set to the FQCN String (not a resolved
                    // Class<?>). Spring resolves the Class<?>
                    // lazily via the bean factory's classloader
                    // (LaunchedClassLoader) at instantiation
                    // time. Resolving the class here via
                    // Class.forName(fqcn) would load it via
                    // the caller's classloader (which is the
                    // JVM's AppClassLoader via parent-first
                    // delegation from the bundled fat jar's
                    // BOOT-INF/classes context) — and that
                    // AppClassLoader does NOT have Spring's
                    // @RestController / @RequestMapping on its
                    // classpath, so AnnotationMetadata.introspect(...)
                    // returns empty metadata and the bean is
                    // invisible to getBeansWithAnnotation +
                    // RequestMappingHandlerMapping.
                    //
                    // The diagnostic run this session confirmed
                    // this hypothesis: Class.forName(fqcn)
                    // returned a class with classloader
                    // AppClassLoader; the bean factory's
                    // classloader is LaunchedClassLoader. The
                    // resulting AnnotatedGenericBeanDefinition's
                    // class-level annotation type set was
                    // empty. Using beanClassName + lazy resolve
                    // sidesteps the issue.
                    org.springframework.beans.factory.support.RootBeanDefinition def =
                        new org.springframework.beans.factory.support.RootBeanDefinition();
                    def.setBeanClassName(fqcn);
                    def.setRole(org.springframework.beans.factory.config.BeanDefinition.ROLE_APPLICATION);
                    registry.registerBeanDefinition(fqcn, def);
                    log.info("StubbingOpenApiApplication: registered consumer @RestController bean '{}' (lazy class resolve)",
                        fqcn);
                } catch (Exception e) {
                    log.warn("StubbingOpenApiApplication: failed to register consumer @RestController bean '{}': {}",
                        fqcn, e.toString());
                }
            }
        }
        return ctx;
    }

    /**
     * Regression guard for the JPA autoconfig leaf. The
     * bundled fat jar deliberately does NOT depend on
     * Spring Data Commons / JPA, but
     * {@code JpaRepositoriesAutoConfiguration} is in
     * {@code spring-boot-autoconfigure-3.4.5.jar} (which
     * ships with Spring Boot), so the class itself is
     * always on the classpath. What prevents the
     * {@code NoClassDefFoundError: ...RepositoryConfigurationSource}
     * failure is the
     * {@code spring.autoconfigure.exclude} property in the
     * bundled jar's
     * {@code BOOT-INF/classes/application.properties} —
     * Spring's {@code AutoConfigurationImportSelector}
     * reads the exclude list BEFORE attempting to load
     * any auto-config class, so the FQCN never gets to
     * {@code processImports}.
     *
     * <p>This guard verifies the resource is present and
     * that its exclude list names
     * {@code JpaRepositoriesAutoConfiguration}. If the
     * resource is missing or the FQCN is not in the
     * exclude list, the bundled fat jar was built from a
     * tree that no longer has the exclusion. The child
     * JVM would fail at startup with the same
     * {@code NoClassDefFoundError} that Session 22 first
     * diagnosed.
     *
     * <p>Why not just {@code Class.forName(...)} the JPA
     * FQCN and fail if it's loadable? Because the class
     * is ALWAYS loadable from the bundled fat jar — it
     * ships with spring-boot-autoconfigure. The
     * exclusion is what makes it harmless, and the
     * exclusion lives in a config file that needs
     * verifying. (An earlier draft of this guard made
     * the classloadability mistake; the test failed even
     * with a correct exclusion in place.)
     */
    private static void assertJpaAutoConfigExcluded() {
        String resourcePath = "application.properties";
        String jpaFqcn = "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration";
        try (java.io.InputStream in =
                StubbingOpenApiApplication.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                log.error("StubbingOpenApiApplication: bundled-base invariant violated — " +
                    "{} is not on the classpath. The application.properties resource is missing from the " +
                    "bundled fat jar; rebuild it via the 3-step procedure in " +
                    "examples/openAPI-service/README.md. Aborting.");
                System.exit(2);
            }
            java.util.Properties props = new java.util.Properties();
            props.load(in);
            String exclude = props.getProperty("spring.autoconfigure.exclude", "");
            // The exclude list is comma-separated; values
            // may be FQCNs or wildcard strings. Check
            // exact-FQCN membership only — wildcards
            // would be a different policy and we want a
            // precise signal.
            boolean excluded = false;
            for (String entry : exclude.split(",")) {
                if (entry.trim().equals(jpaFqcn)) {
                    excluded = true;
                    break;
                }
            }
            if (!excluded) {
                log.error("StubbingOpenApiApplication: bundled-base invariant violated — " +
                    "{} is not in spring.autoconfigure.exclude. The application.properties exclusion is " +
                    "incomplete; rebuild the bundled fat jar. Aborting.");
                System.exit(2);
            }
        } catch (java.io.IOException ioe) {
            log.error("StubbingOpenApiApplication: failed to read " + resourcePath + " from the classpath", ioe);
            System.exit(2);
        }
    }
}
