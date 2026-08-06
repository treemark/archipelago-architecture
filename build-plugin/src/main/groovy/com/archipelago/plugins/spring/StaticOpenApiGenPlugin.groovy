package com.archipelago.plugins.spring

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * PoC plugin that registers a {@code generateOpenApiDocsStatic} task
 * on the consumer. The task produces the OpenAPI spec without forking
 * the Spring Boot application — no DB, no servlet container, no
 * external services.
 *
 * <p><b>Scope (intentional PoC boundary):</b> this plugin is
 * separate from {@code archipelago.spring-service} and from
 * {@code SpringServicePlugin.groovy}. Consumers apply it
 * <b>in addition to</b> the existing {@code archipelago.spring-service}
 * plugin during the PoC. The old fork-based
 * {@code generateOpenApiDocs} task continues to run; the new
 * {@code generateOpenApiDocsStatic} produces a parallel
 * {@code build/openapi/openapi.{json,yaml}}. If the PoC is green,
 * the user will decide whether to (a) remove the old behaviour from
 * {@code SpringServicePlugin} and merge this plugin in, or (b) keep
 * this as an opt-in alternative.
 *
 * <p>Usage:
 *
 * <pre>{@code
 * plugins {
 *     id 'archipelago.spring-service'
 *     id 'archipelago.spring-service-openapi-poc'   // PoC
 * }
 * }</pre>
 *
 * <p>Optional configuration (uses the example's
 * {@code com.archipelago.pagination.example} base package by default):
 *
 * <pre>{@code
 * staticOpenApi {
 *     basePackages = ['com.archipelago.pagination.example']
 * }
 * }</pre>
 */
class StaticOpenApiGenPlugin implements Plugin<Project> {

    /** DSL block for the PoC's configuration. */
    static class StaticOpenApiExtension {
        /** Packages Springdoc should scan. Defaults applied by the plugin. */
        List<String> basePackages = []
    }

    void apply(Project project) {
        // Register the DSL extension. Consumers override `basePackages`
        // via the `staticOpenApi { ... }` block.
        def ext = project.extensions.create('staticOpenApi', StaticOpenApiExtension)

        // Register the task. The class is on the build-plugin classloader;
        // the consumer never needs to import it directly.
        project.tasks.register('generateOpenApiDocsStatic', StaticOpenApiGenTask) {
            group       = 'documentation'
            description = 'PoC: generates OpenAPI spec without forking the Spring Boot app.'

            // Output directory. Note: `outputDir` is a `DirectoryProperty`;
            // we use `.set()` not `=` to mutate it (the property itself
            // is already constructed by the task constructor).
            outputDir.set(project.layout.buildDirectory.dir('openapi'))

            // Default base packages: the consumer's group + '.example' if
            // the user doesn't set them. This matches the island layout
            // where the @SpringBootApplication lives at <group>.example.
            // The plugin wrapper does NOT introspect the consumer's
            // @SpringBootApplication annotation (that would require
            // bytecode reading); consumers can override in the
            // `staticOpenApi { ... }` block.
            def defaultPkg = "${project.group}.example"
            basePackages.set(ext.basePackages ?: [defaultPkg])

            // Wire the consumer's runtimeClasspath. We resolve it at task
            // execution time (lazy), so any project dependency that lands
            // a new jar between configuration and execution is picked up.
            runtimeClasspath.setFrom(
                project.configurations.named('runtimeClasspath'))
        }

        // NOTE: We deliberately do NOT re-wire `bootJar.dependsOn`
        // here. The PoC leaves the old fork-based `generateOpenApiDocs`
        // as the bootJar edge (added by `SpringServicePlugin`); the
        // new static task is invoked manually via
        // `./gradlew generateOpenApiDocsStatic` or wired up to whatever
        // downstream task the consumer wants.
        //
        // The PoC's verification is:
        //   1. `./gradlew :examples:pagination:spring-service:generateOpenApiDocsStatic`
        //      succeeds WITHOUT a database running.
        //   2. The produced `build/openapi/openapi.{json,yaml}` is
        //      well-formed and contains the expected DTOs / controllers.
        //
        // Once verified, the next session (separate from this PoC)
        // will decide whether to swap the bootJar edge over to this
        // task or to keep both behaviours.
    }
}
