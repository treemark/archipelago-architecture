package com.archipelago.plugins.spring

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Opt-in plugin for {@code archipelago.spring-service} consumers
 * that have web endpoints. Adds the web + springdoc stack to the
 * consumer's {@code implementation} classpath and registers a
 * {@code generateOpenApi} task that produces the OpenAPI
 * spec by forking a bundled Spring Boot fat jar in a child JVM
 * (no consumer app fork, no DB, no external services).
 *
 * <p><b>Why opt-in:</b> a {@code spring-service} module can be
 * headless — scheduled workers, message consumers, batch jobs, gRPC
 * servers, etc. — and should not be forced to depend on
 * {@code spring-boot-starter-web}. Apply this plugin on top of
 * {@code archipelago.spring-service} only when the service exposes
 * web endpoints and you want an OpenAPI spec for them.
 *
 * <p>Usage:
 *
 * <pre>{@code
 * plugins {
 *     id 'archipelago.spring-service'
 *     id 'archipelago.spring-service-openapi'
 * }
 * }</pre>
 *
 * <p>Optional configuration:
 *
 * <pre>{@code
 * staticOpenApi {
 *     controllerPackages = ['com.foo.web']   // narrow scan below the project group
 * }
 * }</pre>
 *
 * <p>What this plugin does to the consumer:
 * <ol>
 *   <li>Adds {@code spring-boot-starter-web} and
 *       {@code springdoc-openapi-starter-webmvc-ui} as
 *       {@code implementation} dependencies (versions follow the
 *       same {@code spring-boot.version} / {@code springdoc.version}
 *       Gradle properties the rest of the framework reads).</li>
 *   <li>Registers the {@code generateOpenApi} task. The task runs
 *       a bundled Spring Boot fat jar (the openAPI-service example
 *       — a minimal Spring web + Springdoc + Jackson context with
 *       a single {@code HelloController}, no JPA / Flyway / Hikari)
 *       in a forked child JVM and produces
 *       {@code build/openapi/openapi.json} and
 *       {@code build/openapi/openapi.yaml}. When
 *       {@link #controllerPackages} is set, the consumer project's
 *       {@code @RestController} classes (auto-discovered by the
 *       task via an ASM-based, package-restricted classpath scan)
 *       are added to the child JVM's classpath and registered as
 *       real beans; the generated spec then contains both the
 *       bundled base's own endpoints and the consumer's endpoints.</li>
 *   <li>Wires {@code bootJar.dependsOn 'generateOpenApi'} so the
 *       spec is always up-to-date when the executable jar is
 *       built. Set
 *       {@code tasks.named('generateOpenApi') { enabled = false }}
 *       from the consumer to opt out of the bootJar edge without
 *       disabling the spec task entirely.</li>
 * </ol>
 */
class SpringOpenApiPlugin implements Plugin<Project> {

    /** DSL block for the spec generator's configuration. */
    static class StaticOpenApiExtension {
        /**
         * Package prefixes to scan for {@code @RestController}-annotated
         * classes in the consumer's classpath. The scan runs
         * at task-execution time inside
         * {@code SpringOpenApiBaseTask.generate(...)}: it walks
         * the consumer's {@code sourceSets.main.runtimeClasspath},
         * parses each class file's constant pool with ASM, and keeps
         * only classes whose package starts with one of these
         * prefixes AND whose simple name ends in {@code Controller}
         * or {@code Resource}. The matching FQCNs are passed to the
         * child JVM as
         * {@code --controllers <f1>,<f2>,...} so they can be
         * registered as real beans.
         *
         * <p>Default: empty (the plugin wrapper auto-adds the
         * consumer's project group to this list when it can be
         * derived, i.e. when {@code project.group} is set, so most
         * consumers never need to set this explicitly). Set
         * explicitly when the consumer's controllers live in
         * packages outside the project's main group, or to scope
         * the scan narrower than the full group (e.g.
         * {@code ['com.foo.web']} to exclude any
         * {@code @RestController} classes under
         * {@code com.foo.admin}).
         *
         * <p>Why package-restricted (and not just "scan
         * everything"): the consumer's full
         * {@code runtimeClasspath} is hundreds of jars for a
         * Spring Boot web project; scanning all of them is
         * slow and false-positive heavy. The Springdoc
         * autoconfig registers {@code OpenApiResource},
         * {@code SwaggerWelcome}, {@code BasicErrorController}
         * as {@code @RestController}-annotated beans — none of
         * which the consumer wants in the spec. The package
         * prefix bounds the scan to the consumer's own
         * classes and excludes the Springdoc-internal
         * controllers by construction (they live in
         * {@code org.springdoc.*}, not the consumer's
         * package).
         */
        List<String> controllerPackages = []
    }

    void apply(Project project) {
        // Add the web + springdoc stack to the consumer's compile
        // classpath. springdoc-openapi-starter-webmvc-ui brings
        // springdoc-openapi-starter-common transitively, so the
        // child JVM (which only needs -starter-common at runtime)
        // gets it automatically. The Spring Boot version follows
        // the same `spring-boot.version` Gradle property the rest
        // of the framework uses; springdoc is pinned to 2.8.8 to
        // match the build-plugin's reference (see
        // build-plugin/build.gradle).
        def sbVersion     = project.findProperty('spring-boot.version') ?: '3.4.5'
        def springdocVer  = project.findProperty('springdoc.version')   ?: '2.8.8'
        project.dependencies {
            implementation "org.springframework.boot:spring-boot-starter-web:${sbVersion}"
            implementation "org.springdoc:springdoc-openapi-starter-webmvc-ui:${springdocVer}"
        }

        // Register the DSL extension. Consumers extend
        // `controllerPackages` via the `staticOpenApi { ... }` block.
        def ext = project.extensions.create('staticOpenApi', StaticOpenApiExtension)

        // Register the `generateOpenApi` task (the renamed
        // `generateOpenApiDocsStaticFromBase`). The task runs a
        // bundled Spring Boot fat jar in a forked child JVM and
        // produces `build/openapi/openapi.{json,yaml}`. See
        // `dev-log/openapi-hello-base-approach.md` Sessions 11-14
        // for the design and
        // `dev-log/openapi-static-gen-session-17-pickup.md`
        // Sessions 17-18 for the production packaging. Output dir
        // defaults to `openapi/` (not `openapi-base/`) — this is
        // the canonical OpenAPI artifact path, mirroring the
        // `springdoc-openapi-gradle-plugin` convention.
        def genTask = project.tasks.register('generateOpenApi', SpringOpenApiBaseTask) {
            group       = 'documentation'
            outputDir.set(project.layout.buildDirectory.dir('openapi'))

            // controllerPackages. The plugin wrapper
            // auto-adds the consumer's project group (when
            // it can be derived — i.e. when project.group is
            // set) so most consumers never need to set
            // this explicitly. Same auto-default pattern the
            // `realBeanPrefixes` setter used in the
            // pre-Session-19 implementation. Only set if
            // non-empty — the task input is @Optional, so
            // an empty list skips the scan entirely.
            if (!ext.controllerPackages.isEmpty()) {
                List<String> effectivePackages =
                    new ArrayList<>(ext.controllerPackages)
                String projectGroup = project.group?.toString()
                if (projectGroup != null && !projectGroup.isEmpty()
                    && !effectivePackages.any { it.startsWith(projectGroup) }) {
                    effectivePackages.add(projectGroup)
                }
                controllerPackages.set(effectivePackages)
            }

            // The consumer's main source-set runtimeClasspath
            // (build/classes/java/main + its main-scope
            // dependencies). The task's scan reads .class files
            // out of this; the dependency jars are filtered out
            // by the controllerPackages prefix check, so the
            // scan only sees the consumer's own classes. The
            // child JVM does NOT see the dependency jars
            // directly (per Session 17 — only the consumer's
            // controller + DTO + supertype .class files are
            // extracted into a temp dir).
            consumerClasspath.setFrom(
                project.sourceSets.named('main').get().runtimeClasspath)
        }

        // The task's scan + child JVM fork
        // `Class.forName()`s the consumer's @RestController
        // classes, which requires the consumer's own classes
        // to be compiled. Add a dependsOn edge to compileJava so
        // a fresh `gradle clean && gradle generateOpenApi`
        // still works without an explicit prior
        // `./gradlew compileJava`. processResources is also
        // pulled in so the consumer's application.yml is on
        // the classpath (the bean factory's real-bean lookup
        // for autoconfig-registered beans uses it during
        // refresh).
        genTask.configure {
            dependsOn 'compileJava', 'processResources'
        }

        // Expose the spec as a resolvable artifact so a sibling
        // `react-ui` module can declare it as a
        // `generateApiClient` input:
        //   def openapiSpec = project(':my-island-spring-service')
        //       .tasks.named('generateOpenApi').get().outputs.files
        project.artifacts {
            archives genTask
        }

        // Produce the spec before the executable jar is built so
        // the contract artifact is always in sync with the service
        // implementation. Consumers that want to skip the spec step
        // can do so with:
        //   tasks.named('generateOpenApi') { enabled = false }
        project.tasks.named('bootJar').configure {
            dependsOn genTask
        }
    }
}
