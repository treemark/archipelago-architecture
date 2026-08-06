package com.archipelago.plugins.spring

import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.tasks.compile.JavaCompile

/**
 * Convention plugin for Archipelago Spring service modules (deployable BFF / API gateway tier).
 *
 * Applies and configures the standard stack for an island's Spring Boot service:
 *   - Spring Boot application plugin (executable JAR / container)
 *   - Spring Web MVC + Actuator
 *   - Springdoc OpenAPI spec generation (emits openapi.json and openapi.yaml as Gradle
 *     build artifacts so downstream react-ui modules can declare them as
 *     generateApiClient inputs)
 *   - Lombok
 *   - Standard source sets and test configuration
 *
 * Usage in a spring-service build.gradle:
 *   plugins {
 *       id 'archipelago.spring-service'
 *   }
 *
 * Produces:
 *   - Executable Spring Boot JAR via bootJar
 *   - build/openapi/openapi.json and build/openapi/openapi.yaml (Springdoc, generated
 *     from compiled application classes before bootJar so the spec is always current)
 *   - Docker image name extension property (dockerImageName) via PublishUtils
 *
 * NOTE on publishing: spring-service modules are deployable containers, NOT
 * libraries. They do NOT apply any archipelago.publish-* plugin and have no
 * `publish` task. The `bootJar` is not published to a Maven artifact registry.
 * Container image publishing to ECR/GHCR is a separate, later task tracked
 * in the open-questions file.
 */
class SpringServicePlugin implements Plugin<Project> {

    void apply(Project project) {
        applyPlugins(project)
        configureVersion(project)
        configureJava(project)
        configureSourceSets(project)
        configureDependencies(project)
        // PoC: configureOpenApiGeneration(project) -- disabled; see dev-log/openapi-static-gen-poc.md
        configureDockerImageName(project)
    }

    // -------------------------------------------------------------------------
    // Plugin application
    // -------------------------------------------------------------------------

    private void applyPlugins(Project project) {
        project.plugins.apply('java')
        project.plugins.apply('org.springframework.boot')
        project.plugins.apply('java-library')

//        project.plugins.apply('io.spring.dependency-management')
    }

    // -------------------------------------------------------------------------
    // Version and Java toolchain
    // -------------------------------------------------------------------------

    private void configureVersion(Project project) {
        project.version = PublishUtils.determineVersion(project)
    }

    private void configureJava(Project project) {
        project.java {
            sourceCompatibility = JavaVersion.VERSION_21
            targetCompatibility = JavaVersion.VERSION_21
        }

        project.tasks.withType(JavaCompile) {
            options.encoding = 'UTF-8'
            options.compilerArgs << '-parameters'  // preserves parameter names for Spring MVC
        }
    }

    // -------------------------------------------------------------------------
    // Source sets
    // -------------------------------------------------------------------------

    private void configureSourceSets(Project project) {
        // Intentionally NOT redeclaring the default source dirs.
        //
        // The `java` and `org.springframework.boot` plugins (applied in
        // applyPlugins above) already register `src/main/java`,
        // `src/main/resources`, `src/test/java`, and `src/test/resources`
        // as the standard source-set directories. Re-declaring them here
        // caused `processResources` to fail with
        // "Entry application.yml is a duplicate but no duplicate handling
        //  strategy has been set." — fifth latent plugin bug, surfaced by
        // atoll-spring-service being the first real consumer.
    }

    // -------------------------------------------------------------------------
    // Dependencies
    // -------------------------------------------------------------------------

    private void configureDependencies(Project project) {
        SpringLibPlugin.configureDependencies(project);
//        def lombokVersion = project.findProperty('lombok.version') ?: '1.18.34'
//
//        project.dependencies {
//            // Spring Boot starters
//            implementation 'org.springframework.boot:spring-boot-starter-web'
//            implementation 'org.springframework.boot:spring-boot-starter-actuator'
//            implementation 'org.springframework.boot:spring-boot-starter-validation'
//
//            // Springdoc OpenAPI — generates openapi.yaml consumed by react-ui generateApiClient
//            implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.8'
//
//            // Lombok
//            compileOnly        "org.projectlombok:lombok:${lombokVersion}"
//            annotationProcessor "org.projectlombok:lombok:${lombokVersion}"
//            testCompileOnly    "org.projectlombok:lombok:${lombokVersion}"
//            testAnnotationProcessor "org.projectlombok:lombok:${lombokVersion}"
//
//            // Test
//            testImplementation 'org.springframework.boot:spring-boot-starter-test'
//        }
    }

    // -------------------------------------------------------------------------
    // OpenAPI spec generation
    // -------------------------------------------------------------------------

    /**
     * Applies the Springdoc OpenAPI Gradle plugin and configures its
     * `generateOpenApiDocs` task to emit BOTH `build/openapi/openapi.json` and
     * `build/openapi/openapi.yaml` from the running Spring Boot application.
     *
     * The output files are the contract artifact consumed by the island's
     * react-ui module's `generateApiClient` task:
     *
     *   tasks.named('generateApiClient') {
     *       inputs.file(project(':island-spring-service').tasks.named('generateOpenApiDocs').flat.outputs.files)
     *   }
     *
     * The springdoc plugin works by forking the Spring Boot app
     * (`forkedSpringBootRun`) and HTTP-fetching `apiDocsUrl`. So the task needs
     * the app on the classpath and a free server port. The plugin handles
     * port assignment internally (it captures the JVM args from `bootRun` and
     * waits for the URL to respond, see Constants.DEFAULT_WAIT_TIME_IN_SECONDS).
     * Wiring `bootJar { dependsOn 'generateOpenApiDocs' }` ensures the spec
     * is up-to-date before any executable jar is produced.
     */
    private void configureOpenApiGeneration(Project project) {
        // Apply the third-party Springdoc OpenAPI Gradle plugin. Resolved from
        // build-plugin's `org.springdoc:springdoc-openapi-gradle-plugin:1.9.0`
        // api dependency, so the plugin artifact is on the consumer's plugin
        // classpath. Same `api` (not `implementation`) pattern as the
        // spring-boot / dependency-management plugin applies in
        // `applyPlugins` above.
        project.plugins.apply('org.springdoc.openapi-gradle-plugin')

        def openapiOutputDir = project.layout.buildDirectory.dir('openapi')

        // The Springdoc plugin works by forking the Spring Boot application
        // and HTTP-fetching `apiDocsUrl`. The fork listens on whatever
        // `server.port` Spring Boot resolves to, so we have to pass the
        // port to the fork (via `customBootRun.systemProperties` — see
        // the comment on the `customBootRun` block below for why we use
        // system properties and not `jvmArgs`) and use the same port in
        // the URL.
        //
        // The default `8080` is a frequent collision source (Tomcat,
        // Vite, nginx, etc.). We default to 18080 (one off the Spring
        // Boot default) so a developer machine with `nginx` on 8080 does
        // not block the build. Consumers override via the
        // `springdoc.openapi.serverPort` Gradle property.
        def serverPort = project.findProperty('springdoc.openapi.serverPort') ?: '18080'
        def jsonUrl    = "http://localhost:${serverPort}/v3/api-docs"
        def yamlUrl    = "http://localhost:${serverPort}/v3/api-docs.yaml"

        // Tell the forked Spring Boot app to listen on the same port the
        // springdoc plugin will HTTP-poll. Without this, the fork would
        // honour `server.port` in `application.yml` (default 8080 in the
        // atoll shell) and the spec task would time out waiting for a
        // service that never started on our chosen port.
        //
        // We set the port as a *system property* (`-Dserver.port=...`) not
        // as a `jvmArgs` entry. The springdoc plugin's `JavaExecFork`
        // concatenates `customBootRun.jvmArgs` into the main-args position
        // (visible in the spawn command as `--server.port=18080` placed
        // before the `-Dfile.encoding=...` JVM flags), which the JVM
        // rejects with `Unrecognized option` before delegating to the
        // main. `systemProperties` becomes `-D` flags, which is exactly
        // what Spring Boot's relaxed binding reads for `server.port`.
        project.extensions.findByName('openApi')?.with { ext ->
            ext.customBootRun { action ->
                action.systemProperties.put('server.port', serverPort)
            }
        }

        project.tasks.named('generateOpenApiDocs').configure {
            group       = 'documentation'
            description = 'Generate OpenAPI specification (JSON and YAML) from Springdoc annotations.'

            // The Springdoc plugin's `OpenApiGeneratorTask` exposes these as
            // Kotlin `val` getters returning `Property`/`MapProperty`/
            // `DirectoryProperty` objects. Bare Groovy assignment (`apiDocsUrl = '...'`)
            // would fail because Kotlin `val` only emits a getter; use
            // `.set(...)` to push the value into the property.
            //
            // `apiDocsUrl` is the fallback used when `groupedApiMappings` is
            // empty. We set it for clarity even though `groupedApiMappings`
            // below takes precedence.
            apiDocsUrl.set(jsonUrl)

            // Emit both formats from one task. The plugin's
            // `groupedApiMappings` is a `MapProperty<String, String>` of
            // url -> outputFileName. Two important details from the plugin
            // source (`OpenApiGeneratorTask.generateApiDocs`):
            //   1. Map keys must be unique (it's a Map, not a Multimap).
            //   2. Format is selected by the URL's `.yaml` extension, NOT
            //      by the outputFileName. We use a `.yaml` URL for YAML
            //      output and a non-`.yaml` URL for JSON. Springdoc's
            //      `api-docs` endpoint serves JSON by default; the
            //      `api-docs.yaml` endpoint serves YAML.
            groupedApiMappings.set([
                (jsonUrl): 'openapi.json',
                (yamlUrl): 'openapi.yaml',
            ])

            // DirectoryProperty — must be a `Directory`, not a `File`.
            // `layout.buildDirectory.dir('openapi')` returns a
            // `Provider<Directory>`; `.set(directoryProvider)` accepts it.
            outputDir.set(openapiOutputDir)

            // The springdoc plugin already declares its own
            // `@get:OutputDirectory outputDir` and pulls inputs from
            // `bootRun.inputs.files` internally (see OpenApiGradlePlugin.kt
            // — it copies the bootRun task's inputs into the spec task's
            // inputs). Adding our own `inputs.files(...)` here would
            // conflict with that and re-introduce the
            // `classesDirs` `ConfigurableFileCollection` shape that broke
            // the previous stub. Leave the plugin's input wiring alone.
        }

        // Run the spec task before the executable jar is built so the
        // contract artifact is always in sync with the service
        // implementation. The springdoc plugin internally depends on
        // `bootRunMainClassName` (to resolve the @SpringBootApplication
        // main class) and on `forkedSpringBootRun` (to boot the app), so
        // Gradle's incremental graph will not re-run the spec when nothing
        // changed.
        project.tasks.named('bootJar') {
            dependsOn 'generateOpenApiDocs'
        }

        // Gradle 8 strict-validation fix: the springdoc plugin's
        // `forkedSpringBootRun` task pulls upstream module jars onto the
        // classpath via `bootRun.inputs.files`, but it does not declare
        // explicit `dependsOn` edges to the upstream `jar` tasks. The
        // atoll-spring-service consumer depends on `atoll-spring-lib` and
        // `core:spring-lib`, so the spec task would otherwise be in
        // violation of Gradle 8's "implicit-dependency" rule. Force the
        // wiring here so the build does not fail validation.
        //
        // The most accurate source of truth for which upstream project
        // jars a spring-service actually depends on is the
        // `runtimeClasspath` configuration. We introspect it for
        // `ProjectDependency` entries and add the corresponding `jar`
        // task of each as a `dependsOn` of `forkedSpringBootRun`.
        // Non-Java subprojects (e.g. atoll-react-lib, atoll-react-ui)
        // have no `jar` task, so we filter to those that do using
        // `findByName` (strict `named` would throw at configuration time).
        def upstreamJarTasks = []
        project.configurations.named('runtimeClasspath').configure { conf ->
            conf.incoming.dependencies.withType(ProjectDependency).all { ProjectDependency pd ->
                def upstream = project.rootProject.findProject(pd.path)
                if (upstream != null) {
                    def jar = upstream.tasks.findByName('jar')
                    if (jar != null) {
                        upstreamJarTasks << jar
                    }
                }
            }
        }
        project.tasks.named('forkedSpringBootRun').configure {
            dependsOn upstreamJarTasks
        }

        // Expose the spec as a resolvable artifact so react-ui build.gradle
        // can reference it without hardcoding a path:
        //   def openapiSpec = project(':my-island-spring-service')
        //       .tasks.named('generateOpenApiDocs').get().outputs.files
        project.artifacts {
            archives project.tasks.named('generateOpenApiDocs')
        }
    }

    // -------------------------------------------------------------------------
    // Docker image name
    // -------------------------------------------------------------------------

    private void configureDockerImageName(Project project) {
        project.ext.dockerImageName      = PublishUtils.determineDockerImageName(project)
        project.ext.localDockerImageName = PublishUtils.determineLocalDockerImageName(project)
    }
}
