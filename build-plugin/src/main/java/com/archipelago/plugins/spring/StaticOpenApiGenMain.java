package com.archipelago.plugins.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.service.OpenAPIService;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Child-JVM entry point for the static OpenAPI spec generation PoC.
 *
 * <p>Runs in a forked JVM with the consumer's full {@code runtimeClasspath}
 * on the system classloader. The build-plugin's
 * {@code StaticOpenApiGenTask} is responsible for launching this main
 * class; consumers do not invoke it directly.
 *
 * <p><b>Why no app fork is needed:</b> we boot an
 * {@link AnnotationConfigWebApplicationContext} (a web context, so
 * Springdoc's {@code @ConditionalOnWebApplication} beans register)
 * with only the minimum Springdoc config classes — no
 * {@code @SpringBootApplication}, no servlet container, no JPA
 * autoconfig, no Flyway, no Redis, no Kafka. The context is
 * <i>not</i> a live web server; it's a minimal Spring environment
 * Springdoc's {@link OpenAPIService} can use to walk the classpath
 * and produce an OpenAPI document.
 *
 * <p>Command-line arguments (all required):
 * <ul>
 *   <li>{@code --base-packages <pkg1,pkg2,...>} — comma-separated packages
 *       for Springdoc to scan.</li>
 *   <li>{@code --output-dir <path>} — directory to write
 *       {@code openapi.json} and {@code openapi.yaml} into.</li>
 * </ul>
 */
public final class StaticOpenApiGenMain {

    private StaticOpenApiGenMain() {
        // entry point
    }

    public static void main(String[] args) throws IOException {
        Args parsed = Args.parse(args);

        // AnnotationConfigWebApplicationContext — a Spring web context,
        // required so Springdoc's @ConditionalOnWebApplication beans
        // (OpenAPIService, etc.) activate. We register ONLY the core
        // Springdoc configuration; no @SpringBootApplication, no
        // auto-config, no servlet container.
        AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext();
        ctx.register(SpringDocConfiguration.class, SpringDocConfigProperties.class);
        ctx.refresh();

        try {
            OpenAPIService service = ctx.getBean(OpenAPIService.class);
            // build() walks the handler mappings and returns a fully
            // populated OpenAPI model. The method is the public API
            // entry point for programmatic spec generation; it does NOT
            // require a live servlet container.
            OpenAPI openApi = service.build(Locale.getDefault());

            if (openApi == null) {
                throw new IllegalStateException(
                    "OpenAPIService.build() returned null — no @RestController "
                    + "or @Operation-annotated methods were found in the configured "
                    + "base packages: " + String.join(",", parsed.basePackages));
            }

            Path outDir = parsed.outputDir;
            Files.createDirectories(outDir);

            // JSON output
            ObjectMapper jsonMapper = new ObjectMapper();
            jsonMapper.enable(SerializationFeature.INDENT_OUTPUT);
            jsonMapper.writeValue(outDir.resolve("openapi.json").toFile(), openApi);

            // YAML output (use swagger-core's Yaml helper — handles the
            // OpenAPI model's nested enums/maps more cleanly than Jackson's
            // YAMLFactory does).
            String yaml = Yaml.pretty().writeValueAsString(openApi);
            Files.writeString(outDir.resolve("openapi.yaml"), yaml);

            System.out.println("StaticOpenApiGen: wrote "
                + outDir.resolve("openapi.json") + " and "
                + outDir.resolve("openapi.yaml"));
        } finally {
            ctx.close();
        }
    }

    /** Tiny argument parser — keeps this class self-contained (no commons-cli). */
    static final class Args {
        final List<String> basePackages;
        final Path outputDir;

        private Args(List<String> basePackages, Path outputDir) {
            this.basePackages = basePackages;
            this.outputDir = outputDir;
        }

        static Args parse(String[] argv) {
            List<String> packages = null;
            Path out = null;
            for (int i = 0; i < argv.length; i++) {
                switch (argv[i]) {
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
                    default -> throw new IllegalArgumentException(
                        "Unknown argument: " + argv[i]);
                }
            }
            if (packages == null || packages.isEmpty()) {
                throw new IllegalArgumentException(
                    "--base-packages is required (comma-separated)");
            }
            if (out == null) {
                throw new IllegalArgumentException("--output-dir is required");
            }
            return new Args(packages, out);
        }
    }
}
