package com.archipelago.plugins.spring

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Opt-in plugin for {@code archipelago.spring-service} consumers
 * that have web endpoints. Adds the web + springdoc stack to the
 * consumer's {@code implementation} classpath and registers a
 * {@code generateOpenApiDocsStatic} task that produces the OpenAPI
 * spec without forking the consumer's Spring Boot application.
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
 *     realBeanPrefixes  = ['com.archipelago.pagination.example']   // auto-included by default for the project group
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
 *   <li>Registers the {@code generateOpenApiDocsStatic} task. The
 *       task's outputs ({@code build/openapi/openapi.json} and
 *       {@code build/openapi/openapi.yaml}) are exposed via the
 *       {@code archives} configuration so a sibling
 *       {@code react-ui} module can declare them as a
 *       {@code generateApiClient} input.</li>
 *   <li>Wires {@code bootJar.dependsOn 'generateOpenApiDocsStatic'}
 *       so the spec is always up-to-date when the executable jar is
 *       built. Set
 *       {@code tasks.named('generateOpenApiDocsStatic') { enabled = false }}
 *       from the consumer to opt out of the bootJar edge without
 *       disabling the spec task entirely.</li>
 * </ol>
 */
class SpringOpenApiPlugin implements Plugin<Project> {

    /** DSL block for the spec generator's configuration. */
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
         * Additional package prefixes to add to the stubbing
         * factory's real-bean whitelist. Anything on the whitelist
         * is required to be a real bean (autoconfig-registered)
         * and is never stubbed. Conventionally the consumer's own
         * group is added here so the consumer's
         * {@code @RestController} / {@code @Service} classes
         * resolve to real beans, not stubs.
         */
        List<String> realBeanPrefixes = []

        /**
         * Selects the {@code ApplicationContext} subclass the
         * child JVM uses to boot the consumer.
         * {@code 'stubbing'} (default) installs a
         * {@code StubbingListableBeanFactory} so unresolvable
         * external-service beans are no-op proxies. {@code 'real'}
         * uses a plain {@code AnnotationConfigWebApplicationContext}
         * — the control arm of the diagnostic experiment in
         * {@code dev-log/openapi-static-gen-poc-pickup.md} Session
         * 5. Most consumers should leave this at the default.
         */
        String beanFactory = 'stubbing'

        /**
         * When {@code true} (default), registers the
         * {@code generateOpenApiDocsStaticFromBase} task, which
         * runs a <b>bundled</b> Spring Boot fat jar (the
         * openAPI-service example — a minimal Spring web +
         * Springdoc + Jackson context with a single
         * {@code HelloController}, no JPA / Flyway / Hikari) in a
         * forked child JVM and produces
         * {@code build/openapi-base/openapi.{json,yaml}}. The
         * bundled base has no external-service dependencies, so
         * the task does not require any infrastructure to run.
         *
         * <p>This is the production packaging of the
         * hello-base design from
         * {@code dev-log/openapi-hello-base-approach.md} Sessions
         * 11-14. It runs alongside {@code generateOpenApiDocsStatic}
         * (which uses the consumer's own
         * {@code @SpringBootApplication}). Set this to
         * {@code false} to opt out.
         *
         * <p>When {@link #controllerPackages} is set, the
         * consumer's {@code @RestController} classes
         * (auto-discovered by the parent Gradle task via an
         * ASM-based, package-restricted classpath scan) are
         * added to the child JVM's classpath and registered
         * as real beans before
         * {@code RequestMappingHandlerMapping.afterPropertiesSet()}
         * runs. The generated spec then contains BOTH the
         * bundled base's own endpoints and the consumer's
         * endpoints.
         */
        boolean generateFromBase = true

        /**
         * Package prefixes to scan for {@code @RestController}-annotated
         * classes in the consumer's classpath. The scan runs
         * at task-execution time inside
         * {@code SpringOpenApiBaseTask.generate(...)}: it walks
         * the consumer's {@code sourceSets.main.runtimeClasspath}
         * and {@code configurations.runtimeClasspath}, parses
         * each class file's constant pool with ASM, and keeps
         * only classes whose package starts with one of these
         * prefixes and are directly annotated with
         * {@code @RestController}. The matching FQCNs are
         * passed to the child JVM as
         * {@code --controllers <f1>,<f2>,...} so they can be
         * registered as real beans.
         *
         * <p>Default: empty. The plugin wrapper auto-adds the
         * consumer's project group to this list when it can be
         * derived (i.e. when {@code project.group} is set), so
         * most consumers never need to set this explicitly.
         * Set explicitly when the consumer's controllers live
         * in packages outside the project's main group, or to
         * scope the scan narrower than the full group
         * (e.g. {@code ['com.foo.web']} to exclude any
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
        // match the build-plugin's `compileOnly` reference (see
        // build-plugin/build.gradle).
        def sbVersion     = project.findProperty('spring-boot.version') ?: '3.4.5'
        def springdocVer  = project.findProperty('springdoc.version')   ?: '2.8.8'
        project.dependencies {
            implementation "org.springframework.boot:spring-boot-starter-web:${sbVersion}"
            implementation "org.springdoc:springdoc-openapi-starter-webmvc-ui:${springdocVer}"
        }

        // Register the DSL extension. Consumers override
        // `mainClass` via the `staticOpenApi { ... }` block.
        def ext = project.extensions.create('staticOpenApi', StaticOpenApiExtension)

        // Register the task. The class is on the build-plugin classloader;
        // the consumer never needs to import it directly.
        def genTask = project.tasks.register('generateOpenApiDocsStatic', SpringOpenApiTask) {
            group       = 'documentation'
            description = 'Generates the OpenAPI spec by scanning the runtime classpath. ' +
                'Does NOT boot the Spring Boot application, so it does not require a database ' +
                'or any other external service to be running.'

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

            // Bean-factory mode. 'stubbing' (default) installs
            // the stubbing layer; 'real' uses a plain
            // AnnotationConfigWebApplicationContext — the
            // control arm of the diagnostic experiment. Most
            // consumers should leave this at the default.
            beanFactory.set(ext.beanFactory)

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

        // Expose the spec as a resolvable artifact so react-ui
        // build.gradle can reference it without hardcoding a path:
        //   def openapiSpec = project(':my-island-spring-service')
        //       .tasks.named('generateOpenApiDocsStatic').get().outputs.files
        project.artifacts {
            archives genTask
        }

        // Produce the spec before the executable jar is built so
        // the contract artifact is always in sync with the service
        // implementation. Consumers that want to skip the spec step
        // can do so with:
        //   tasks.named('generateOpenApiDocsStatic') { enabled = false }
        project.tasks.named('bootJar').configure {
            dependsOn genTask
        }

        // Register the bundled-base companion task
        // (generateOpenApiDocsStaticFromBase). Runs a bundled
        // Spring Boot fat jar (the openAPI-service example — a
        // minimal Spring web + Springdoc + Jackson context with a
        // single @RestController, no JPA / Flyway / Hikari) in a
        // forked child JVM and produces
        // build/openapi-base/openapi.{json,yaml}. See
        // dev-log/openapi-hello-base-approach.md Sessions 11-14
        // for the design and dev-log/openapi-static-gen-poc-pickup.md
        // Session 15 for the production packaging. Gated on
        // `staticOpenApi.generateFromBase` (default: true) so
        // consumers can opt out:
        //   staticOpenApi { generateFromBase = false }
        //
        // This task is intentionally NOT wired into
        // `archives` or `bootJar.dependsOn` — it's a diagnostic
        // / smoke-test surface, not the production contract
        // output. The production contract is still the consumer's
        // own `generateOpenApiDocsStatic` output above.
        if (ext.generateFromBase) {
            def baseTask = project.tasks.register('generateOpenApiDocsStaticFromBase', SpringOpenApiBaseTask) {
                outputDir.set(project.layout.buildDirectory.dir('openapi-base'))

                // controllerPackages. The plugin wrapper
                // auto-adds the consumer's project group (when
                // it can be derived — i.e. when project.group is
                // set) so most consumers never need to set
                // this explicitly. Same auto-default pattern
                // the `realBeanPrefixes` setter above uses
                // (lines 189-194). Consumers that want to
                // scope the scan narrower than the full group
                // (e.g. only `com.foo.web`, not
                // `com.foo.admin`) set
                // `staticOpenApi { controllerPackages = [...] }`
                // explicitly. Only set if non-empty — the
                // task input is @Optional, so an empty list
                // skips the scan entirely.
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

                // The consumer's own compiled classes
                // (build/classes/java/main). Mirrors
                // SpringOpenApiTask's source-set composition
                // (the consumer's runtimeClasspath
                // configuration does NOT include the project's
                // own output). Required for the consumer's
                // @RestController + DTO classes to resolve in
                // the child JVM.
                consumerClasspath.setFrom(
                    project.sourceSets.named('main').get().runtimeClasspath)

                // The consumer's dependency jars. Combined
                // with consumerClasspath at task-execution
                // time to produce the child JVM's full
                // classpath (alongside the bundled fat jar
                // temp file). The consumer's dependencies are
                // needed so the consumer's controller
                // annotations (@GetMapping, @RequestMapping,
                // Springdoc's @Tag / @Operation) are on the
                // classpath when the scan + bean-wiring
                // runs.
                consumerRuntimeClasspath.setFrom(
                    project.configurations.named('runtimeClasspath'))
            }

            // The task's scan + child JVM fork
            // Class.forName()s the consumer's
            // @RestController classes, which requires the
            // consumer's own classes to be compiled. Add a
            // dependsOn edge to compileJava so a fresh
            // `gradle clean && gradle
            // generateOpenApiDocsStaticFromBase` still works
            // without an explicit prior `./gradlew
            // compileJava`. processResources is also pulled in
            // so the consumer's application.yml is on the
            // classpath (the bean factory's real-bean lookup
            // for autoconfig-registered beans uses it during
            // refresh).
            baseTask.configure {
                dependsOn 'compileJava', 'processResources'
            }
        }
    }
}
