package com.archipelago.plugins.spring

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.MavenGithubPackagesPublishPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for Spring library modules.
 * Standardizes shared Spring logic, base configurations, and utilities.
 *
 * Library publishing is wired in via
 * {@link MavenGithubPackagesPublishPlugin} (GitHub Packages' Maven registry).
 * Other publish targets (Maven Central, JitPack) would replace or supplement
 * this with their own plugin from `publish/<registry>/`.
 */
class SpringLibPlugin implements Plugin<Project> {

    void apply(Project project) {
        project.plugins.apply('java-library')

        // Version from PublishUtils
        project.version = PublishUtils.determineVersion(project)

        // Library publishing to GitHub Packages' Maven registry.
        project.plugins.apply(MavenGithubPackagesPublishPlugin.PLUGIN_ID)

        // Standard directory structure
        project.sourceSets {
            main {
                java {
                    srcDir 'src/main/java'
                }
                resources {
                    srcDir 'src/main/resources'
                }
            }
        }

        configureDependencies(project)
    }

    // -------------------------------------------------------------------------
    // Dependencies
    // -------------------------------------------------------------------------

    /**
     * Standard Spring library dependencies, applied to every archipelago.spring-lib
     * consumer. Mirrors {@link SpringServicePlugin#configureDependencies}: Lombok
     * version is read from the {@code lombok.version} Gradle property (with a
     * sensible default) and wired into all four configurations so it works for
     * both production and test code.
     *
     * Also adds the shared `api`-scope dependencies that the original
     * {@code core/spring/build.gradle} tried to push down to submodules via
     * {@code allprojects { dependencies { dependencies { ... } } } }. That
     * wrapper targeted the root project rather than the java-library-applyed
     * children, so the deps never landed. Putting them here ensures they apply
     * to every consumer that opts in via {@code id 'archipelago.spring-lib'}.
     */
    private void configureDependencies(Project project) {
        def lombokVersion = project.findProperty('lombok.version') ?: '1.18.34'
        def springBootVersion = project.findProperty('spring.boot.version') ?: '3.4.6'

        project.dependencies {
            // Lombok — annotation processor + compileOnly for main and test
            compileOnly              "org.projectlombok:lombok:${lombokVersion}"
            annotationProcessor      "org.projectlombok:lombok:${lombokVersion}"
            testCompileOnly          "org.projectlombok:lombok:${lombokVersion}"
            testAnnotationProcessor  "org.projectlombok:lombok:${lombokVersion}"

            // Shared across every spring-lib consumer (was previously in
            // core/spring/build.gradle under a broken allprojects wrapper).
            api 'org.apache.commons:commons-lang3:3.12.0'
            api 'org.yaml:snakeyaml:1.33'
            api 'com.fasterxml.jackson.dataformat:jackson-dataformat-xml:2.11.1'
            api 'com.symplegit:symplegit:1.0'
            api "org.springframework.boot:spring-boot-starter:${springBootVersion}"
            api "org.springframework.boot:spring-boot-autoconfigure:${springBootVersion}"
            api "org.springframework.boot:spring-boot:${springBootVersion}"


            testImplementation group: 'junit', name: 'junit', version: '4.12'
        }
    }
}
