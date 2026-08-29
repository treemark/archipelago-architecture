package com.archipelago.plugins.spring

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Gradle task that produces the OpenAPI spec by running a
 * <b>bundled</b> Spring Boot fat jar in a forked child JVM.
 * Registered by {@code archipelago.spring-service-openapi} as
 * the {@code generateOpenApi} task; consumers do not apply this
 * class directly.
 *
 * <p>How it works: the build-plugin bundles a pre-built copy of
 * {@code examples/openAPI-service}'s fat jar (which contains a
 * minimal Spring Boot context: Spring web + Springdoc + Jackson,
 * zero {@code @RestController} classes, no JPA / Flyway / Hikari /
 * external services) at
 * {@code build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar}.
 * At task-execution time, this task:
 * <ol>
 *   <li>Extracts the bundled jar resource to a temp file on disk
 *       (the JVM {@code -cp} flag requires a real file, not a
 *       classloader resource URL).</li>
 *   <li>When {@code controllerPackages} is set, delegates to
 *       {@link ConsumerClasspathScanner} to find
 *       {@code @RestController}-annotated classes, then to
 *       {@link ConsumerClosureWalker} to compute the
 *       transitive type closure (controllers + their
 *       method-signature types + their supertypes). The
 *       resulting {@code .class} files are written to a temp
 *       directory that preserves the package layout. For each
 *       controller, {@link SyntheticControllerClassEmitter}
 *       writes a synthetic stub (no fields, no superclass
 *       chain, no constructor) so Spring's autowire layer
 *       doesn't try to resolve the consumer's own beans.</li>
 *   <li>Forks a child JVM with {@code -cp <bundledJar>:<tempDir>}
 *       and Spring Boot's
 *       {@code org.springframework.boot.loader.launch.JarLauncher}
 *       as the main class. {@code JarLauncher} builds a child
 *       classloader over the fat jar's nested
 *       {@code BOOT-INF/lib/*.jar} entries automatically — no
 *       manual extraction needed.</li>
 *   <li>Passes {@code --output-dir <build/openapi-base/>},
 *       {@code --controllers <f1>,<f2>,...} (when any were
 *       found), and {@code --controller-classes-dir <tempDir>}
 *       to the fat jar's {@code Start-Class}
 *       ({@code com.archielago.openAPI.StubbingOpenApiApplication}).
 *       It writes {@code openapi.json} + {@code openapi.yaml}
 *       to the output dir and exits.</li>
 *   <li>Cleans up the temp jar AND the temp class dir in
 *       {@code finally} blocks.</li>
 * </ol>
 *
 * <p>Session 25 refactor: the reflection / walking / synthetic-
 * generation logic that used to live in this file (~1200 lines
 * of private helpers) was extracted to Java classes in
 * {@code com.archipelago.plugins.spring} (this same package) so
 * the BFS / closure walker / synthetic generator can be read
 * and iterated on in Java, where the type system is a better
 * fit for the byte-walking code. This class is now strictly the
 * Gradle plumbing: task inputs, lifecycle, and the
 * {@code project.javaexec} fork. The Java helpers are:
 * <ul>
 *   <li>{@link ClasspathPaths} — string/path utilities and
 *       the FQCN-to-.class-file lookup.</li>
 *   <li>{@link ClassTypeRefs} — ASM byte-walk that extracts
 *       type references from a class file.</li>
 *   <li>{@link ConsumerClasspathScanner} — finds
 *       {@code @RestController}-annotated classes on the
 *       consumer's classpath.</li>
 *   <li>{@link ConsumerClosureWalker} — BFS that produces the
 *       minimal set of {@code .class} files the child JVM
 *       needs.</li>
 *   <li>{@link SyntheticControllerClassEmitter} — emits the
 *       synthetic-stub .class file for a controller.</li>
 * </ul>
 * See {@code dev-log/openapi-static-gen/openapi-static-gen-session-25-pickup.md}.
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
 * {@code StubbingOpenApiApplication.main(...)}. Session 16
 * added the package-restricted consumer-class scan. Session 17
 * tightened the design: instead of bringing the consumer's
 * <i>runtime</i> classpath into the child JVM (which leaked
 * JPA / Flyway / Hikari autoconfigs and required a long
 * system-property belt to suppress), the child JVM now sees
 * only the bundled fat jar plus the consumer's controller +
 * DTO + supertype {@code .class} files. The
 * {@code configurations.runtimeClasspath} is no longer on the
 * child JVM at all; the JPA / Flyway / Hikari autoconfig
 * classes are not on the classpath, so they cannot fire and the
 * system-property belt is no longer needed.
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

    /**
     * Package prefixes to scan for {@code @RestController}-annotated
     * classes. The scan is performed by the parent Gradle task
     * (not the child JVM) at task-execution time: it walks the
     * {@link #consumerClasspath} jars / .class files, parses each
     * class file's constant pool with ASM, and keeps only classes
     * whose simple name ends in {@code Controller} or
     * {@code Resource} AND whose package starts with one of
     * these prefixes. The matching FQCNs are passed to the child
     * JVM as {@code --controllers <f1>,<f2>,...} so the child
     * JVM's {@code StubbingOpenApiApplication} can register them
     * as real beans before
     * {@code RequestMappingHandlerMapping.afterPropertiesSet()}
     * runs.
     *
     * <p>Why package-restricted AND name-suffix filtered: the
     * consumer's own classes can be anywhere in the build output
     * tree; a Spring Boot BFF typically has a {@code .web}
     * package for controllers AND a {@code .stubbing} or
     * {@code .config} package for the
     * {@link com.archipelago.plugins.spring.StubbingListableBeanFactory}
     * and friends (which carry {@code @Component} as a
     * meta-annotation that the annotation-table scanner can
     * mis-identify). The package prefix bounds the scan to the
     * consumer's own packages; the suffix filter ensures only
     * classes that look like MVC controllers are picked up.
     *
     * <p>Default: empty. When empty, the scan is skipped and the
     * task produces the bundled-base-only spec (no consumer
     * controllers). The plugin wrapper auto-adds the consumer's
     * project group to this list when it can be derived, so
     * most consumers never need to set this explicitly.
     */
    @Input
    @Optional
    final ListProperty<String> controllerPackages

    /**
     * The consumer project's own compiled classes
     * ({@code build/classes/java/main}) and resolved
     * dependencies. Required to be on the child JVM's classpath
     * so the consumer's {@code @RestController} classes and
     * their DTOs resolve.
     *
     * <p>Session 17 tightening: the consumer's <i>dependency
     * jars</i> are no longer placed on the child JVM. Only the
     * specific {@code .class} files the consumer's controllers
     * (and their transitive type closure) need are extracted
     * into a temp directory that preserves the package layout.
     * The dependency jars (Spring, JPA, Flyway, etc.) stay in
     * {@link #consumerClasspath} only because that's the
     * FileCollection the scan reads {@code .class} files out
     * of; the scan filters by {@code controllerPackages}, so
     * dependency jars contribute zero entries to the closure.
     * The point of excluding the dependency jars from the child
     * JVM is to keep the JPA / Flyway / Hikari autoconfig
     * classes off the classpath — those autoconfigs cannot
     * fire if the classes that define them are not present.
     *
     * <p>Set by the plugin wrapper to
     * {@code project.sourceSets.named('main').get().runtimeClasspath},
     * mirroring {@code SpringOpenApiTask}'s source-set
     * composition (the consumer's
     * {@code configurations.runtimeClasspath} does NOT include
     * the project's own output).
     */
    @InputFiles
    @Optional
    final ConfigurableFileCollection consumerClasspath

    SpringOpenApiBaseTask() {
        group = 'documentation'
        description = 'Generates the OpenAPI spec by running the bundled openAPI-service ' +
            'fat jar in a forked child JVM. The bundled base context has no JPA / Flyway / ' +
            'Hikari / external-service dependencies, so no infrastructure is required. ' +
            'When `staticOpenApi { controllerPackages = [...] }` is set, the consumer project\'s ' +
            '@RestController classes (scanned package-restricted) are added to the child JVM ' +
            'classpath and registered as beans; the spec then includes both the base endpoints ' +
            'and the consumer\'s endpoints. Output: build/openapi/openapi.{json,yaml}.'

        this.outputDir          = project.objects.directoryProperty()
        this.controllerPackages = project.objects.listProperty(String.class)
        this.consumerClasspath  = project.files()
    }

    @TaskAction
    void generate() {
        File tempJarFile = null
        File tempClassesDir = null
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
            tempJarFile = File.createTempFile('openapi-service-base-', '.jar')
            resource.withInputStream { InputStream is ->
                Files.copy(is, tempJarFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            logger.lifecycle(
                "SpringOpenApiBaseTask: extracted bundled jar ({} bytes) to {}",
                tempJarFile.length(), tempJarFile.absolutePath)

            // (2) Build the child JVM's classpath. Base shape is
            // ALWAYS the bundled fat jar temp file. When the
            // consumer provides controllerPackages, ALSO add a
            // small temp directory containing only the consumer's
            // controller + DTO + supertype .class files.
            List<File> childClasspathFiles = [tempJarFile]
            List<String> consumerControllerFqns = []
            String controllerClassesDirPath = null
            if (controllerPackages.isPresent() && !controllerPackages.get().isEmpty()) {
                if (!consumerClasspath.isEmpty()) {
                    // (2a) Scan: package-restricted, name-suffix
                    // filtered. Delegates to the Java
                    // ConsumerClasspathScanner.
                    consumerControllerFqns = ConsumerClasspathScanner.scanForRestControllers(
                        consumerClasspath, controllerPackages.get(),
                        { String format, Object... args ->
                            logger.warn(format, args)
                        } as WarnLog)
                    logger.lifecycle(
                        "SpringOpenApiBaseTask: matched {} @RestController class(es) in packages [{}]: {}",
                        consumerControllerFqns.size(),
                        controllerPackages.get().join(','),
                        consumerControllerFqns.isEmpty() ? '(none)' : consumerControllerFqns.join(','))

                    if (!consumerControllerFqns.isEmpty()) {
                        // (2b) Transitive closure: delegates to
                        // the Java ConsumerClosureWalker.
                        List<File> consumerClassFiles = ConsumerClosureWalker.walk(
                            consumerControllerFqns,
                            new LinkedHashSet(consumerControllerFqns),
                            consumerClasspath,
                            { String format, Object... args ->
                                logger.warn(format, args)
                            } as WarnLog)
                        logger.lifecycle(
                            "SpringOpenApiBaseTask: transitive closure for controllers produced {} .class file(s)",
                            consumerClassFiles.size())

                        // (2c) Write the .class files to a temp
                        // directory, preserving the package layout
                        // so the JVM's `-cp <tempDir>` resolution
                        // finds them.
                        tempClassesDir = Files.createTempDirectory(
                            'openapi-service-classes-').toFile()
                        for (File classFile : consumerClassFiles) {
                            String relPath = ClasspathPaths.fqcnToRelativePath(classFile)
                            File outFile = new File(tempClassesDir, relPath)
                            outFile.parentFile.mkdirs()
                            // Session 20: for matched
                            // @RestController FQCNs, emit a
                            // synthetic stub class instead of
                            // copying the original (see
                            // SyntheticControllerClassEmitter).
                            // DTOs and other closure classes
                            // are copied verbatim.
                            String internalName = ClasspathPaths.fqcnToInternalName(classFile)
                            String fqcn = internalName.replaceAll('/', '.')
                            if (consumerControllerFqns.contains(fqcn)) {
                                SyntheticControllerClassEmitter.emit(classFile, outFile)
                                logger.lifecycle(
                                    "SpringOpenApiBaseTask: emitted synthetic stub for {} (omitted fields, dropped superclass chain)",
                                    internalName)
                            } else {
                                logger.lifecycle("copying classfile verbatum {}", classFile.toPath())
                                Files.copy(classFile.toPath(), outFile.toPath(),
                                    StandardCopyOption.REPLACE_EXISTING)
                            }
                        }
                        // Session 18: do NOT add the temp dir
                        // to the JVM's -cp. We pass it as the
                        // --controller-classes-dir arg, and the
                        // bundled base's main calls
                        // LaunchedClassLoader.addURL(tempDir)
                        // via reflection to add it to the
                        // LaunchedClassLoader's URL list
                        // (after the JVM has started, since
                        // we can't get the dir into the
                        // LaunchedClassLoader at JVM start
                        // time).
                        controllerClassesDirPath = tempClassesDir.absolutePath
                        logger.lifecycle(
                            "SpringOpenApiBaseTask: wrote {} .class file(s) to {}",
                            consumerClassFiles.size(), controllerClassesDirPath)
                    }
                } else {
                    logger.warn(
                        "SpringOpenApiBaseTask: controllerPackages is set ({}) but " +
                        "consumerClasspath is empty. The scan will find nothing; the " +
                        "spec will contain only the bundled base's endpoints.",
                        controllerPackages.get().join(','))
                }
            }

            // (3) Fork a child JVM with the assembled classpath.
            String outputDirPath = outputDir.get().asFile.absolutePath
            List<String> controllersArg = consumerControllerFqns
            project.javaexec {
                classpath = project.files(childClasspathFiles)
                delegate.mainClass = JAR_LAUNCHER_CLASS
                standardOutput = System.out
                errorOutput = System.err

                jvmArgs '--add-opens', 'java.base/java.net=ALL-UNNAMED'

                if (controllerClassesDirPath != null) {
                    systemProperty 'loader.path', controllerClassesDirPath
                }

                args '--output-dir', outputDirPath
                if (!controllersArg.isEmpty()) {
                    args '--controllers', controllersArg.join(',')
                    args '--controller-classes-dir', controllerClassesDirPath
                }
            }
        } finally {
            // (4) Clean up the temp files / directories regardless
            // of success or failure.
            if (tempJarFile != null && tempJarFile.exists()) {
                tempJarFile.delete()
            }
            if (tempClassesDir != null && tempClassesDir.exists()) {
                deleteRecursively(tempClassesDir)
            }
        }
    }

    /** Recursively delete a directory and all its contents.
     *  Equivalent to Apache Commons IO's FileUtils.deleteDirectory
     *  but we don't depend on commons-io. */
    private static void deleteRecursively(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles()
            if (children != null) {
                for (File c : children) {
                    deleteRecursively(c)
                }
            }
        }
        f.delete()
    }
}
