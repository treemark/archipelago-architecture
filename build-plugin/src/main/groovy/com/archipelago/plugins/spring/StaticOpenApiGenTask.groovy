package com.archipelago.plugins.spring

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Gradle task that produces the OpenAPI spec without forking the
 * consumer's Spring Boot application. The PoC alternative to the
 * official {@code org.springdoc.openapi-gradle-plugin}'s
 * {@code generateOpenApiDocs} task.
 *
 * <p>How it works: forks a child JVM whose classpath is the
 * consumer's {@code runtimeClasspath} plus the build-plugin jar
 * (so {@link StaticOpenApiGenMain} is on the classpath). The child
 * JVM boots a minimal Spring context with only Springdoc's
 * {@code SpringDocConfiguration} registered, then calls
 * {@code OpenAPIService.build()} to produce the spec. No servlet
 * container, no JPA, no Flyway, no Redis, no Kafka.
 *
 * <p>Inputs:
 * <ul>
 *   <li>{@link #getRuntimeClasspath} — the consumer's classpath to
 *       scan. Pulled from {@code configurations.runtimeClasspath}
 *       by the plugin wrapper. Declared as a Gradle
 *       {@code @InputFiles} so changes to any jar on the classpath
 *       invalidate the task's incremental output.</li>
 *   <li>{@link #getBasePackages} — comma-separated packages for
 *       Springdoc to scan. Defaults to the consumer's
 *       {@code main} source-set packages if not set.</li>
 * </ul>
 *
 * <p>Outputs:
 * <ul>
 *   <li>{@code build/openapi/openapi.json}</li>
 *   <li>{@code build/openapi/openapi.yaml}</li>
 * </ul>
 *
 * <p>Property shape note (Gradle 8 strict validation): we expose
 * the {@link DirectoryProperty} and {@link ConfigurableFileCollection}
 * via getter-only methods and initialize them in the constructor,
 * rather than via field-initializers. Field-initializers create
 * implicit setters that Gradle 8 refuses on the
 * {@code DirectoryProperty} / {@code ConfigurableFileCollection}
 * mutable types ("Property of type X is writable" — see
 * https://docs.gradle.org/8.14/userguide/validation_problems.html#mutable_type_with_setter).
 */
class StaticOpenApiGenTask extends DefaultTask {

    @InputFiles
    final ConfigurableFileCollection runtimeClasspath

    @Input
    final ListProperty<String> basePackages

    @OutputDirectory
    final DirectoryProperty outputDir

    StaticOpenApiGenTask() {
        group = 'documentation'
        description = 'Generates the OpenAPI spec by scanning the runtime classpath. ' +
            'Does NOT boot the Spring Boot application, so it does not require a database ' +
            'or any other external service to be running.'

        // Initialize the property holders inside the constructor.
        // The {@code @InputFiles} / {@code @OutputDirectory} / {@code @Input}
        // annotations on the fields above make Gradle pick up the
        // property holders by name; mutating them in-place (e.g.
        // runtimeClasspath.setFrom(...)) is the supported pattern.
        this.runtimeClasspath = project.files()
        this.basePackages     = project.objects.listProperty(String.class)
        this.outputDir        = project.objects.directoryProperty()
    }

    @TaskAction
    void generate() {
        if (runtimeClasspath.isEmpty()) {
            throw new IllegalStateException(
                "StaticOpenApiGenTask requires a non-empty runtimeClasspath. " +
                "The plugin wrapper should have set this to the project's " +
                "runtimeClasspath configuration; if you see this error, the " +
                "plugin wiring is broken.")
        }

        // The child JVM needs:
        //   1. The consumer's runtimeClasspath — so Springdoc can find
        //      the @RestController / @Schema classes to scan.
        //   2. The build-plugin's own jar — so StaticOpenApiGenMain
        //      is on the classpath.
        FileCollection childClasspath = runtimeClasspath
            .plus(getBuildPluginClasspath())

        project.javaexec {
            // The fork inherits Gradle's JVM args by default; we leave
            // them alone so any -Xmx etc. the developer set still apply.
            classpath = childClasspath
            mainClass = 'com.archipelago.plugins.spring.StaticOpenApiGenMain'
            standardOutput = System.out
            errorOutput = System.err

            // Springdoc scans ALL controllers on the classpath by default;
            // we narrow that with --base-packages to avoid scanning the
            // build-plugin's own classes (which contain @Configuration
            // classes that aren't part of the consumer's spec).
            List<String> packages = basePackages.getOrElse([])
            if (packages.isEmpty()) {
                packages = [project.group.toString() + '.example']
            }
            args '--base-packages', packages.join(',')
            args '--output-dir', outputDir.get().asFile.absolutePath
        }
    }

    /**
     * Returns a single-file collection pointing at the build-plugin's
     * own jar. This is the jar that contains
     * {@link StaticOpenApiGenMain}, so it must be on the child JVM's
     * classpath.
     */
    private FileCollection getBuildPluginClasspath() {
        // The build-plugin is loaded by Gradle's plugin classloader. The
        // jar URL is in the protection domain of any of its loaded
        // classes. We use a class we know is in the build-plugin (this
        // task's own class), extract its location, and add the file://
        // URL as a classpath entry.
        URL location = StaticOpenApiGenTask.class.protectionDomain.codeSource.location
        if (location == null || !'file'.equals(location.protocol)) {
            throw new IllegalStateException(
                "Cannot determine build-plugin jar location for the StaticOpenApiGen " +
                "child JVM classpath. ProtectionDomain was: " + location)
        }
        return project.files(new File(location.toURI()))
    }
}
