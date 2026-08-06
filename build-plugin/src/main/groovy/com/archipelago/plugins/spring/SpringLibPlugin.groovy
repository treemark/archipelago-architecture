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

        // Source-set layout.
        //
        // The `java-library` plugin (applied above) already registers
        // `src/main/java` and `src/main/resources` as the standard
        // source-set directories. Earlier versions of this plugin
        // re-declared them in a `sourceSets { main { ... } }` block,
        // which is a no-op for the `src/main/java` directory but
        // causes `processResources` to fail with "Entry ... is a
        // duplicate but no duplicate handling strategy has been set"
        // the moment a consumer ships a non-empty `src/main/resources/`
        // (e.g. a `META-INF/spring/...AutoConfiguration.imports` file).
        //
        // Mirrors the analogous note in `SpringServicePlugin.apply` —
        // the same latent bug surfaced in `archipelago.spring-service`
        // first; this lib hit it on the very first non-empty
        // `src/main/resources/` consumer (the new `core/spring/jpa`).
        // Do not add the re-declaration back without also setting a
        // `duplicatesStrategy` on `processResources`.

        configureDependencies(project)
    }

    // -------------------------------------------------------------------------
    // Dependencies
    // -------------------------------------------------------------------------

    /**
     * Standard Spring library dependencies, applied to every archipelago.spring-lib
     * consumer. Mirrors {@link SpringServicePlugin#configureDependencies}.
     *
     * <p>Version resolution: each consumer reads {@code lombok.version} and
     * {@code spring-boot.version} from its own {@code gradle.properties}; if
     * neither is set, the hardcoded defaults below apply. The plugin does
     * <em>not</em> write either property back onto the consumer — an earlier
     * draft used {@code project.setProperty(...)} which fails with
     * "Could not set unknown property …" because that method is reserved for
     * Gradle's own keys ({@code project}, {@code name}, {@code version},
     * {@code group}, …). {@code gradle.properties} is the framework-wide
     * source of truth for these values; see
     * {@code build-plugin/README.md} "Property reference".
     *
     * <p>Also adds the shared {@code api}-scope dependencies that the
     * original {@code core/spring/build.gradle} tried to push down to
     * submodules via {@code allprojects { dependencies { dependencies { ... } } }}.
     * That wrapper targeted the root project rather than the
     * java-library-applied children, so the deps never landed. Putting them
     * here ensures they apply to every consumer that opts in via
     * {@code id 'archipelago.spring-lib'}.
     */
    static public void configureDependencies(Project project) {
        def lombokVersion = project.findProperty('lombok.version') ?: '1.18.34'
        def springBootVersion = project.findProperty('spring-boot.version') ?: '3.4.6'
        project.ext.set("lombok.version",lombokVersion);
        project.ext.set("spring-boot.version",springBootVersion)

        project.dependencies {
            // Lombok — annotation processor + compileOnly for main and test
            compileOnly              "org.projectlombok:lombok:${lombokVersion}"
            annotationProcessor      "org.projectlombok:lombok:${lombokVersion}"
            testCompileOnly          "org.projectlombok:lombok:${lombokVersion}"
            testAnnotationProcessor  "org.projectlombok:lombok:${lombokVersion}"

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
