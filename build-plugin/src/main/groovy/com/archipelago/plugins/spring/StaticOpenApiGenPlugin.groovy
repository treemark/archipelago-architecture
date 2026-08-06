package com.archipelago.plugins.spring

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * PoC plugin that registers a {@code generateOpenApiDocsStatic} task
 * on the consumer. The task produces the OpenAPI spec without forking
 * the Spring Boot application — no DB, no servlet container, no
 * external services. See
 * {@code dev-log/openapi-static-gen-poc-pickup.md} for the design.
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
 * <p>Required configuration:
 *
 * <pre>{@code
 * staticOpenApi {
 *     mainClass = 'com.archipelago.pagination.example.ExampleApplication'
 * }
 * }</pre>
 *
 * <p>Optional configuration:
 *
 * <pre>{@code
 * staticOpenApi {
 *     mainClass         = 'com.archipelago.pagination.example.ExampleApplication'
 *     basePackages      = ['com.archipelago.pagination.example']   // deprecated
 *     realBeanPrefixes  = ['com.archipelago.pagination.example']   // auto-included by default for the project group
 * }
 * }</pre>
 */
class StaticOpenApiGenPlugin implements Plugin<Project> {

    /** DSL block for the PoC's configuration. */
    static class StaticOpenApiExtension {
        /**
         * The consumer's {@code @SpringBootApplication} FQCN. Required.
         * The child JVM registers this class with
         * {@code StubbingWebApplicationContext} so that the
         * autoconfig layer (Spring MVC, Springdoc, etc.) wires
         * itself, and the component scan picks up the
         * consumer's {@code @RestController} / {@code @Repository}
         * beans.
         */
        String mainClass = ''

        /**
         * Deprecated. Comma-separated packages for Springdoc to
         * scan. With {@code mainClass} set, Springdoc derives the
         * scan root from the main class's package automatically.
         * Kept for back-compat with the previous PoC's DSL.
         */
        List<String> basePackages = []

        /**
         * Additional package prefixes to add to the stubbing
         * factory's real-bean whitelist. Anything on the whitelist
         * is required to be a real bean (autoconfig-registered)
         * and is never stubbed. Conventionally the consumer's own
         * group is added here so the consumer's
         * {@code @RestController} / {@code @Service} classes
         * resolve to real beans, not stubs.
         */
        List<String> realBeanPrefixes = []
    }

    void apply(Project project) {
        // Register the DSL extension. Consumers override
        // `mainClass` via the `staticOpenApi { ... }` block.
        def ext = project.extensions.create('staticOpenApi', StaticOpenApiExtension)

        // Register the task. The class is on the build-plugin classloader;
        // the consumer never needs to import it directly.
        def genTask = project.tasks.register('generateOpenApiDocsStatic', StaticOpenApiGenTask) {
            group       = 'documentation'
            description = 'PoC: generates OpenAPI spec without forking the Spring Boot app.'

            // Output directory. Note: `outputDir` is a `DirectoryProperty`;
            // we use `.set()` not `=` to mutate it (the property itself
            // is already constructed by the task constructor).
            outputDir.set(project.layout.buildDirectory.dir('openapi'))


            // Wire the consumer's @SpringBootApplication FQCN. The
            // plugin wrapper does NOT introspect the consumer's
            // bytecode to discover the main class (that would
            // require classpath scanning); consumers set it in
            // the `staticOpenApi { mainClass = '...' }` block.
            mainClass.set(ext.mainClass)

            // Deprecated: kept for back-compat.
            basePackages.set(ext.basePackages)

            // The real-bean whitelist. The default
            // StubbingListableBeanFactory.DEFAULT_REAL_BEAN_PREFIXES
            // already covers Spring web / springdoc / Jackson. The
            // consumer conventionally adds its own group here so
            // its controllers/services are real beans, not stubs.
            // The plugin wrapper auto-adds the consumer's group
            // when it can derive it (i.e. when project.group is
            // set); consumers can extend the list further via the
            // DSL.
            List<String> effectivePrefixes = new ArrayList<>(ext.realBeanPrefixes)
            String projectGroup = project.group?.toString()
            if (projectGroup != null && !projectGroup.isEmpty()
                && !effectivePrefixes.any { it.startsWith(projectGroup) }) {
                effectivePrefixes.add(projectGroup)
            }
            realBeanPrefixes.set(effectivePrefixes)

            // Wire the consumer's runtimeClasspath. We resolve it at task
            // execution time (lazy), so any project dependency that lands
            // a new jar between configuration and execution is picked up.
            runtimeClasspath.setFrom(
                project.configurations.named('runtimeClasspath'))
        }

        // The task Class.forName()s the consumer's
        // @SpringBootApplication, which requires the consumer's own
        // classes to be compiled. Add a dependsOn edge to compileJava
        // so a fresh `gradle clean && gradle generateOpenApiDocsStatic`
        // still works without an explicit prior `./gradlew compileJava`.
        // processResources is also pulled in so the consumer's
        // application.yml is on the classpath (Hibernate, JPA, and
        // the autoconfig layer all read it during refresh).
        genTask.configure {
            dependsOn 'compileJava', 'processResources'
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
