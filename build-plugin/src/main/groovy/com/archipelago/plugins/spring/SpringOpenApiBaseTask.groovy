package com.archipelago.plugins.spring

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Gradle task that produces the OpenAPI spec by running a
 * <b>bundled</b> Spring Boot fat jar in a forked child JVM.
 * Registered by {@code archipelago.spring-service-openapi} as
 * the {@code generateOpenApiDocsStaticFromBase} task; consumers
 * do not apply this class directly.
 *
 * <p>How it works: the build-plugin bundles a pre-built copy of
 * {@code examples/openAPI-service}'s fat jar (which contains a
 * minimal Spring Boot context: Spring web + Springdoc + Jackson
 * + a single {@code HelloController}, no JPA / Flyway / Hikari /
 * external services) at
 * {@code build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar}.
 * At task-execution time, this task:
 * <ol>
 *   <li>Extracts the bundled jar resource to a temp file on disk
 *       (the JVM {@code -cp} flag requires a real file, not a
 *       classloader resource URL).</li>
 *   <li>Forks a child JVM with the temp file as its sole
 *       classpath entry and Spring Boot's
 *       {@code org.springframework.boot.loader.JarLauncher} as
 *       the main class. {@code JarLauncher} builds a child
 *       classloader over the fat jar's nested
 *       {@code BOOT-INF/lib/*.jar} entries automatically — no
 *       manual extraction needed.</li>
 *   <li>Passes {@code --output-dir <build/openapi-base/>} as the
 *       only positional arg. {@code JarLauncher} forwards the
 *       remaining args to the fat jar's {@code Start-Class}
 *       ({@code com.archielago.openAPI.StubbingOpenApiApplication}),
 *       which writes {@code openapi.json} + {@code openapi.yaml}
 *       to the output dir and exits.</li>
 *   <li>Cleans up the temp file in a {@code finally} block.</li>
 * </ol>
 *
 * <p>Why a bundled base: the dev-log Sessions 1-10 approach
 * tried to bring up the consumer's full {@code @SpringBootApplication}
 * context with a stubbing bean factory to avoid the autoconfig
 * layer's external-service lookups. That approach hit several
 * issues (cache pre-populate, Springdoc 2.x {@code OpenAPIService.build()}
 * being a no-op for path population, autoconfig class
 * self-discovery via {@code getBean(String)}). Session 11
 * proposed a simpler design: use a known-good base context
 * (the {@code openAPI-service} example) that has no
 * external-service dependencies, and add the target project's
 * controllers to the classpath separately. Sessions 12-14
 * validated the design end-to-end via
 * {@code StubbingOpenApiApplication.main(...)}. This task is
 * the production packaging of that design.
 *
 * <p>Important — what this task does NOT do: the consumer's
 * own classes are <i>not</i> on the child JVM's classpath. The
 * generated spec contains only the bundled base's own endpoints
 * (e.g. the openAPI-service's {@code HelloController} at
 * {@code /api/hello}). The follow-on session — adding
 * {@code @RestController} classes from source projects to the
 * child JVM to prove the stubbing factory wires a context with
 * missing dependencies — is a separate workstream.
 *
 * <p>Property shape note (Gradle 8 strict validation): the
 * {@link DirectoryProperty} is exposed via a getter-only
 * method and initialized in the constructor (not via a
 * field-initializer) to avoid the "Property of type X is
 * writable" validation error.
 */
class SpringOpenApiBaseTask extends DefaultTask {

    /**
     * Name of the bundled jar resource on the build-plugin
     * classpath. Must match the file in
     * {@code build-plugin/src/main/resources/}. The
     * {@code 0.0.1-main-SNAPSHOT} version follows the
     * {@code publishVersionOverride} derivation documented in
     * the build-plugin README; future versions of the bundled
     * example should bump this constant in lockstep.
     */
    static final String BUNDLED_JAR_RESOURCE = 'openAPI-service-0.0.1-main-SNAPSHOT.jar'

    /**
     * The fat jar's Spring Boot {@code Main-Class}. The
     * {@code JarLauncher} builds a child classloader over the
     * nested {@code BOOT-INF/lib/*.jar} entries and then
     * invokes the fat jar's {@code Start-Class} (resolved from
     * {@code META-INF/MANIFEST.MF}) with the remaining CLI
     * args. For the openAPI-service fat jar,
     * {@code Start-Class} is
     * {@code com.archielago.openAPI.StubbingOpenApiApplication}.
     *
     * <p>Note: Spring Boot 3.4 moved {@code JarLauncher} from
     * {@code org.springframework.boot.loader.JarLauncher} to
     * {@code org.springframework.boot.loader.launch.JarLauncher}
     * (the new {@code loader.launch} subpackage). The 3.3
     * FQCN no longer exists in 3.4 jars. This constant uses
     * the 3.4 FQCN; consumers with a 3.3 fat jar will need
     * to override.
     */
    static final String JAR_LAUNCHER_CLASS = 'org.springframework.boot.loader.launch.JarLauncher'

    @OutputDirectory
    final DirectoryProperty outputDir

    SpringOpenApiBaseTask() {
        group = 'documentation'
        description = 'Generates the OpenAPI spec by running the bundled openAPI-service ' +
            'fat jar in a forked child JVM. The bundled base context has no JPA / Flyway / ' +
            'Hikari / external-service dependencies, so no infrastructure is required. ' +
            'Output: build/openapi-base/openapi.{json,yaml}.'

        this.outputDir = project.objects.directoryProperty()
    }

    @TaskAction
    void generate() {
        File tempJarFile = null
        try {
            // (1) Extract the bundled jar resource to a temp file.
            // The JVM's -cp flag needs a real file path; a
            // classloader resource URL (e.g. jar:file:...) doesn't
            // work as a -cp entry in every JVM.
            URL resource = SpringOpenApiBaseTask.class.classLoader
                .getResource(BUNDLED_JAR_RESOURCE)
            if (resource == null) {
                throw new IllegalStateException(
                    "Bundled jar resource '" + BUNDLED_JAR_RESOURCE
                    + "' not found on the build-plugin classpath. "
                    + "Check that the file exists at "
                    + "build-plugin/src/main/resources/" + BUNDLED_JAR_RESOURCE
                    + " and that build-plugin's processResources task has run.")
            }
            // Use createTempFile so the OS picks a unique name; we
            // delete the file ourselves in the finally block.
            // Working in File (not Path) to avoid the Groovy
            // type-inference issue with java.nio.file.Path.
            tempJarFile = File.createTempFile('openapi-service-base-', '.jar')
            // Groovy idiom: resource.openStream() returns an
            // InputStream; we copy it to the temp file then close
            // the stream in a try/finally. Equivalent to Java's
            // try-with-resources but avoids Groovy's parser
            // issues with the Java syntax inside a Groovy class.
            resource.withInputStream { InputStream is ->
                Files.copy(is, tempJarFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            logger.lifecycle(
                "SpringOpenApiBaseTask: extracted bundled jar ({} bytes) to {}",
                tempJarFile.length(), tempJarFile.absolutePath)

            // (2) Fork a child JVM with the temp file as its sole
            // classpath entry, Spring Boot's JarLauncher as the
            // main class, and --output-dir <outputDir> as the
            // single positional arg. JarLauncher reads the fat
            // jar's Start-Class from META-INF/MANIFEST.MF and
            // invokes it with the remaining args, so
            // StubbingOpenApiApplication.parseOutputDir(args)
            // receives our --output-dir verbatim.
            String outputDirPath = outputDir.get().asFile.absolutePath
            project.javaexec {
                // Same hoisting pattern as SpringOpenApiTask: the
                // bare `mainClass` reference would resolve to the
                // JavaExecSpec's mainClass, not the constant. We
                // use `delegate.mainClass = ...` for clarity.
                classpath = project.files(tempJarFile)
                delegate.mainClass = JAR_LAUNCHER_CLASS
                standardOutput = System.out
                errorOutput = System.err

                args '--output-dir', outputDirPath
            }
        } finally {
            // (3) Clean up the temp file regardless of success
            // or failure. The task's @OutputDirectory is the
            // canonical output; the temp jar is build-plugin
            // plumbing.
            if (tempJarFile != null && tempJarFile.exists()) {
                tempJarFile.delete()
            }
        }
    }
}
