package com.archipelago.plugins.spring

import com.archipelago.plugins.container.ContainerScaffoldingSupport
import com.archipelago.plugins.dockerimage.DockerImageExtension
import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.compile.JavaCompile

/**
 * Convention plugin for Archipelago Spring service modules (deployable BFF / API gateway tier).
 *
 * Applies and configures the standard stack for an island's Spring Boot service:
 *   - Spring Boot application plugin (executable JAR / container)
 *   - Standard source sets and test configuration
 *
 * Usage in a spring-service build.gradle:
 *   plugins {
 *       id 'archipelago.spring-service'
 *   }
 *
 * Produces:
 *   - Executable Spring Boot JAR via bootJar
 *   - Docker image name extension property (dockerImageName) via PublishUtils
 *
 * <p><b>Web / OpenAPI are NOT included by default.</b> A spring-service module
 * can be headless (scheduled workers, message consumers, batch jobs, gRPC
 * servers, etc.) and is not forced to depend on spring-boot-starter-web.
 * Services that expose web endpoints and want an OpenAPI spec should also
 * apply {@code archipelago.spring-service-openapi} (which adds the web +
 * springdoc stack and registers a {@code generateOpenApi} task that produces
 * the spec by running a bundled Spring Boot fat jar in a forked child JVM).
 *
 * <p>NOTE on publishing: spring-service modules are deployable containers, NOT
 * libraries. They do NOT apply any archipelago.publish-* plugin and have no
 * `publish` task. The `bootJar` is not published to a Maven artifact registry.
 * Container image publishing is opt-in: apply
 * {@code archipelago.publish-container-ecr} (which applies
 * {@code archipelago.docker-image}); the plugin then scaffolds a stock
 * Dockerfile and stages the bootJar into {@code build/docker/app.jar}.
 */
class SpringServicePlugin implements Plugin<Project> {

    void apply(Project project) {
        applyPlugins(project)
        configureVersion(project)
        configureJava(project)
        configureSourceSets(project)
        configureDependencies(project)
        configureDockerImageName(project)
        configureContainerPackaging(project)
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
    // Docker image name
    // -------------------------------------------------------------------------

    private void configureDockerImageName(Project project) {
        project.ext.dockerImageName      = PublishUtils.determineDockerImageName(project)
        project.ext.localDockerImageName = PublishUtils.determineLocalDockerImageName(project)
    }

    // -------------------------------------------------------------------------
    // Container packaging (opt-in via archipelago.docker-image)
    // -------------------------------------------------------------------------

    private void configureContainerPackaging(Project project) {
        // Only wired when the consumer opts into image publishing. Applying
        // docker-image unconditionally would wire assemble → dockerBuildImage
        // on every spring-service, forcing a docker daemon on plain builds.
        project.pluginManager.withPlugin('archipelago.docker-image') {
            ContainerScaffoldingSupport.provisionDockerfile(project, 'spring-service')
            ContainerScaffoldingSupport.registerScaffoldTask(project, 'spring-service')

            def stageDir = ContainerScaffoldingSupport.contextDir(project)
            project.tasks.register('stageContainerContext', Sync) {
                group = 'docker'
                description = 'Stages the bootJar as build/docker/app.jar for the Dockerfile COPY.'
                from(project.tasks.named('bootJar'))
                rename { 'app.jar' }
                into(stageDir)
            }
            def dockerImage = project.extensions.getByType(DockerImageExtension)
            dockerImage.buildContext = stageDir
            dockerImage.dependsOn = ['stageContainerContext', 'scaffoldContainerDockerfile']
        }
    }
}
