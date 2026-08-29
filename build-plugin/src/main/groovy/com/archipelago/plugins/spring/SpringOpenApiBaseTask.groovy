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
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.LinkedHashSet
import java.util.LinkedList
import java.util.jar.JarEntry
import java.util.jar.JarFile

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
 *   <li>When {@code controllerPackages} is set, runs a
 *       package-restricted ASM scan of the consumer's
 *       {@link #consumerClasspath} to discover
 *       {@code @RestController}-annotated classes, then walks a
 *       transitive closure (controllers + their method-signature
 *       types + their supertypes) and writes the resulting
 *       {@code .class} files into a temp directory that
 *       preserves the package layout.</li>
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

            // (2) Build the child JVM's classpath. Base shape is
            // ALWAYS the bundled fat jar temp file (it carries
            // the @SpringBootApplication, Spring web, Springdoc,
            // Jackson, and the JarLauncher). When the consumer
            // provides controllerPackages, ALSO add a small temp
            // directory containing only the consumer's controller
            // + DTO + supertype .class files (no dependency jars).
            //
            // The child JVM's classpath therefore has exactly the
            // autoconfig surface of the bundled base (Spring web +
            // Springdoc + Jackson, no JPA / Flyway / Hikari). The
            // system-property belt that Session 16 used to suppress
            // external-service autoconfigs is no longer needed:
            // those autoconfigs cannot fire because the classes
            // that define them are not on the classpath.
            List<File> childClasspathFiles = [tempJarFile]
            List<String> consumerControllerFqns = []
            String controllerClassesDirPath = null
            if (controllerPackages.isPresent() && !controllerPackages.get().isEmpty()) {
                if (!consumerClasspath.isEmpty()) {
                    // (2a) Scan: package-restricted, name-suffix
                    // filtered. Only classes that look like
                    // Spring MVC controllers are picked up.
                    consumerControllerFqns = scanForRestControllers(
                        consumerClasspath, controllerPackages.get())
                    logger.lifecycle(
                        "SpringOpenApiBaseTask: matched {} @RestController class(es) in packages [{}]: {}",
                        consumerControllerFqns.size(),
                        controllerPackages.get().join(','),
                        consumerControllerFqns.isEmpty() ? '(none)' : consumerControllerFqns.join(','))

                    if (!consumerControllerFqns.isEmpty()) {
                        // (2b) Transitive closure: walk each
                        // controller's class file with ASM, collect
                        // the type refs (superclass, interfaces,
                        // method descriptors, field descriptors,
                        // annotation values), and include any
                        // in-package FQN we haven't seen yet. Repeat
                        // until the set is stable. The result is a
                        // small list of .class files that is
                        // exactly what Springdoc needs to populate
                        // the consumer's paths + schemas.
                        List<File> consumerClassFiles = collectConsumerClassesForOpenApi(
                            consumerControllerFqns,
                            new LinkedHashSet<String>(consumerControllerFqns),
                            consumerClasspath,
                            controllerPackages.get())
                        logger.lifecycle(
                            "SpringOpenApiBaseTask: transitive closure for controllers produced {} .class file(s)",
                            consumerClassFiles.size())

                        // (2c) Write the .class files to a temp
                        // directory, preserving the package layout
                        // so the JVM's `-cp <tempDir>` resolution
                        // finds them. Directory shape:
                        //   <tempDir>/com/archipelago/.../Foo.class
                        //   <tempDir>/com/archipelago/.../Foo$Bar.class
                        tempClassesDir = Files.createTempDirectory(
                            'openapi-service-classes-').toFile()
                        for (File classFile : consumerClassFiles) {
                            // The FQN is the path relative to
                            // consumerClasspath's build-output
                            // root, e.g.
                            // "com/archipelago/.../HelloController.class".
                            // We resolve the FQN by reading the
                            // class file's own package header (the
                            // helper computed the File; we need to
                            // recompute the FQN here because the
                            // helper returns Files, not FQCNs).
                            // Simpler: the FQN-as-relative-path is
                            // `<package>/<SimpleName>.class` where
                            // package is the file's package header
                            // and SimpleName is the file's simple
                            // name. We read it back via ASM to be
                            // exact (handles nested records and
                            // inner classes correctly).
                            String relPath = fqcnToRelativePath(classFile)
                            File outFile = new File(tempClassesDir, relPath)
                            outFile.parentFile.mkdirs()
                            // DEBUG: log the FQN of every classFile being processed
                            logger.lifecycle("DEBUG tempfile: fqcn={}, fqcnToInternalName={}, isController={}",
                                fqcnToRelativePath(classFile),
                                fqcnToInternalName(classFile),
                                consumerControllerFqns.contains(fqcnToInternalName(classFile)))
                            // Session 20: for matched
                            // @RestController FQCNs, emit a
                            // synthetic stub class instead of
                            // copying the original (see
                            // emitSyntheticControllerClass).
                            // DTOs and other closure classes
                            // are copied verbatim.
                            String internalName=fqcnToInternalName(classFile).replaceAll("/",".");

                            if (consumerControllerFqns.contains(
                                    internalName  )) {
                                emitSyntheticControllerClass(
                                    classFile, outFile)
                                logger.lifecycle(
                                    "SpringOpenApiBaseTask: emitted synthetic stub for {} (omitted fields, dropped superclass chain)",
                                    fqcnToInternalName(classFile))
                            } else {
                                logger.lifecycle("copying classfile verbatum {}",classFile.toPath());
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
                        // time). If we ALSO put the dir on
                        // the JVM's -cp, the AppClassLoader
                        // (parent of LaunchedClassLoader)
                        // would find the class first via
                        // parent-first delegation and the
                        // LaunchedClassLoader would never be
                        // the defining loader — and
                        // AnnotationMetadata.introspect would
                        // see empty metadata (no @RestController
                        // on AppClassLoader's classpath). So:
                        // -cp = <bundledJar> only; the temp
                        // dir lives on the LaunchedClassLoader
                        // only.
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
            // JarLauncher reads the fat jar's Start-Class from
            // META-INF/MANIFEST.MF and invokes it with the
            // remaining args, so
            // StubbingOpenApiApplication.parseOutputDir(args) /
            // parseControllers(args) / parseControllerClassesDir(args)
            // receive our args verbatim.
            //
            // No system-property belt: the new classpath shape
            // has exactly the bundled base's autoconfig surface,
            // and the consumer's application.yml is NOT on the
            // classpath (only the .class files are in the temp
            // dir; resource files stay in the consumer's own
            // build output). Hikari / Flyway / JPA autoconfigs
            // cannot fire because the classes that define them
            // are not on the classpath.
            //
            // Session 18: the consumer's controller + DTO +
            // supertype .class files (the temp dir) MUST be on
            // the LaunchedClassLoader's classpath, NOT on the
            // JVM's system classpath. Reason: the bean factory
            // resolves the consumer's controller class via the
            // LaunchedClassLoader, but if the temp dir is on the
            // JVM's -cp (i.e. the AppClassLoader), then
            // Class.forName(fqcn) from inside the bundled base
            // loads the class via the AppClassLoader (parent-first
            // delegation), and the resulting Class<?> has
            // AppClassLoader as its defining loader. Spring's
            // AnnotationMetadata.introspect(...) then can't see
            // the controller's annotations (@RestController,
            // @RequestMapping) because those annotation classes
            // live in BOOT-INF/lib/spring-web-*.jar (loaded by
            // LaunchedClassLoader), not in AppClassLoader. The
            // metadata ends up empty, the bean is invisible to
            // getBeansWithAnnotation(RestController.class) and
            // to RequestMappingHandlerMapping, and the spec
            // comes out empty. Setting -Dloader.path=<tempDir>
            // adds the dir to the LaunchedClassLoader's URLs
            // (per Spring Boot 3.x JarLauncher convention), so
            // any classloader that needs the controller's class
            // sees it on the LaunchedClassLoader — the AppClass
            // loader doesn't see it at all (no -cp entry), so
            // parent-first delegation can't short-circuit.
            String outputDirPath = outputDir.get().asFile.absolutePath
            List<String> controllersArg = consumerControllerFqns
            project.javaexec {
                // Same hoisting pattern as SpringOpenApiTask: the
                // bare `mainClass` reference would resolve to the
                // JavaExecSpec's mainClass, not the constant. We
                // use `delegate.mainClass = ...` for clarity.
                classpath = project.files(childClasspathFiles)
                delegate.mainClass = JAR_LAUNCHER_CLASS
                standardOutput = System.out
                errorOutput = System.err

                // Session 18: the bundled base's main calls
                // URLClassLoader.addURL(URL) reflectively to add
                // the consumer's classes dir to the
                // LaunchedClassLoader's URL list (so the consumer's
                // class is defined by the LaunchedClassLoader, the
                // same classloader as @RestController et al. —
                // without this, parent-first delegation to
                // AppClassLoader gives us an empty
                // AnnotationMetadata). Java 17+ requires
                // --add-opens java.base/java.net=ALL-UNNAMED for
                // setAccessible(true) on URLClassLoader.addURL
                // to succeed. Open the module to the unnamed
                // module so the reflection call lands.
                jvmArgs '--add-opens', 'java.base/java.net=ALL-UNNAMED'

                if (controllerClassesDirPath != null) {
                    // loader.path is a Spring Boot JarLauncher
                    // convention: comma-separated list of
                    // additional classpath entries for the
                    // LaunchedClassLoader. We pass the temp dir
                    // so the consumer's .class files are on the
                    // same classloader as @RestController et al.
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
            // of success or failure. The task's @OutputDirectory
            // is the canonical output; the temp jar and temp
            // classes dir are build-plugin plumbing.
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
     *  but we don't depend on commons-io (avoids a build-plugin
     *  dependency just for the cleanup path). */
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

    // ---------------------------------------------------------------------
    // Package-restricted @RestController auto-scan
    // ---------------------------------------------------------------------

    /**
     * FQCN of the {@code @RestController} annotation we scan for.
     * Must match the constant pool entry ASM reads out of each
     * class file: an annotation reference is stored as a
     * {@code CONSTANT_Utf8} constant whose value is the internal
     * form of the FQCN ({@code L...;}) for class-typed
     * annotations.
     */
    private static final String REST_CONTROLLER_DESCRIPTOR =
        'Lorg/springframework/web/bind/annotation/RestController;'

    /**
     * Walks every {@code .jar} and {@code .class} entry in
     * {@code classpath} and returns the FQCNs of every class that
     * (a) is directly annotated with {@code @RestController}
     * (the annotation must be on the class itself, not inherited
     * from a meta-annotation — {@code @RestController} is not
     * meta-annotated, so this is the right granularity for our
     * use case), AND (b) whose package matches one of
     * {@code controllerPackages} (either equal to one of the
     * prefixes, or a sub-package thereof).
     *
     * <p>Implementation: opens each entry as a stream, reads the
     * first 8 bytes as the class-file magic + minor version, then
     * hands the rest to ASM's {@link ClassReader#ClassReader(byte[])}.
     * ASM walks the constant pool and visits each annotation; we
     * match by descriptor. This is the standard read-only
     * class-file-inspection flow and does NOT load the class (no
     * class initialisation, no Spring involvement, no network).
     *
     * <p>Performance: O(classes in the consumer's own packages)
     * — bounded by the package filter. For a typical Spring Boot
     * BFF the scan is <100ms.
     *
     * <p>Robustness: classes that fail to parse (truncated jar
     * entries, malformed class files, unsupported class-file
     * versions) are logged at WARN and skipped. A single bad
     * class cannot fail the whole scan.
     *
     * @return the matching FQCNs, deduplicated and sorted.
     */
    private List<String> scanForRestControllers(
            FileCollection classpath, List<String> controllerPackages) {
        Set<String> matches = new TreeSet<>()
        for (File entry : classpath.files) {
            if (!entry.exists()) {
                continue
            }
            if (entry.isDirectory()) {
                // Loose .class files in a build output directory
                // (consumerClasspath can include build/classes/java/main).
                scanDirectory(entry, entry, controllerPackages, matches)
            } else if (entry.name.endsWith('.jar')) {
                scanJar(entry, controllerPackages, matches)
            }
        }
        return new ArrayList<>(matches)
    }

    /** Scan a directory of loose .class files (build output). The
     *  {@code root} argument is the ORIGINAL directory the
     *  outermost call was given (e.g. {@code build/classes/java/main}).
     *  It is threaded through the recursion unchanged so that
     *  {@link #pathToFqcn} can compute a correct FQCN for nested
     *  {@code .class} files (the relative path from {@code root}
     *  to the file is the FQCN). */
    private void scanDirectory(File root, File dir, List<String> controllerPackages, Set<String> matches) {
        File[] files = dir.listFiles()
        if (files == null) {
            return
        }
        for (File f : files) {
            if (f.isDirectory()) {
                scanDirectory(root, f, controllerPackages, matches)
            } else if (f.name.endsWith('.class')) {
                String fqcn = pathToFqcn(root, f)
                if (fqcn != null && packageMatches(fqcn, controllerPackages)
                        && classSimpleNameMatches(fqcn)) {
                    try {
                        if (classHasRestController(f)) {
                            matches.add(fqcn)
                        }
                    } catch (Exception e) {
                        logger.warn("SpringOpenApiBaseTask: failed to scan {}: {}",
                            f.absolutePath, e.toString())
                    }
                }
            }
        }
    }

    /** Scan a jar for .class entries. */
    private void scanJar(File jar, List<String> controllerPackages, Set<String> matches) {
        JarFile jarFile = null
        try {
            jarFile = new JarFile(jar)
            Enumeration<JarEntry> entries = jarFile.entries()
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement()
                String name = entry.name
                if (!name.endsWith('.class')) {
                    continue
                }
                String fqcn = nameToFqcn(name)
                if (fqcn == null || !packageMatches(fqcn, controllerPackages)
                        || !classSimpleNameMatches(fqcn)) {
                    continue
                }
                InputStream is = jarFile.getInputStream(entry)
                try {
                    if (classHasRestController(is)) {
                        matches.add(fqcn)
                    }
                } catch (Exception e) {
                    logger.warn("SpringOpenApiBaseTask: failed to scan {} in {}: {}",
                        name, jar.name, e.toString())
                } finally {
                    is.close()
                }
            }
        } catch (java.io.IOException e) {
            logger.warn("SpringOpenApiBaseTask: failed to open jar {}: {}",
                jar.absolutePath, e.toString())
        } finally {
            if (jarFile != null) {
                try { jarFile.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    /**
     * Session 17 name-suffix filter: a class is a candidate
     * controller only if its simple name ends in {@code Controller}
     * or {@code Resource}. This excludes support classes that
     * happen to be in the consumer's packages (e.g.
     * {@code StubbingListableBeanFactory}, {@code StubbingExampleApplication},
     * {@code ExampleApplication}) whose annotation tables might
     * contain {@code @Component} as a meta-annotation. The
     * annotation-table scan only sees a descriptor, not the
     * meta-annotation relationship, so the suffix filter is
     * the right second line of defense.
     *
     * <p>DTOs / records that share a name with a controller
     * (e.g. {@code HelloController$HelloResponse} ends in
     * {@code Response} and is therefore NOT picked up here) are
     * added by the transitive closure
     * ({@link #collectConsumerClassesForOpenApi}), not the scan.
     * The scan is controller-only.
     */
    private static boolean classSimpleNameMatches(String fqcn) {
        int dot = fqcn.lastIndexOf('.')
        String simple = (dot < 0) ? fqcn : fqcn.substring(dot + 1)
        return simple.endsWith('Controller') || simple.endsWith('Resource')
    }

    /**
     * Returns true if the class file behind the given input stream
     * is directly annotated with {@code @RestController}. Uses
     * ASM's {@link ClassReader} with a SKIP_CODE + SKIP_FRAMES +
     * SKIP_DEBUG visitor that only records annotation visits
     * (we don't need the bytecode body or the stack frames — just
     * the annotation list). Reads the entire class into memory
     * once; this is the standard pattern for class-file metadata
     * inspection and is what every Java tool (javap, ProGuard,
     * etc.) does.
     */
    private static boolean classHasRestController(File classFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(classFile)
            return classHasRestController(fis)
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    private static boolean classHasRestController(InputStream is) throws java.io.IOException {
        byte[] bytes = is.readAllBytes()
        ClassReader cr = new ClassReader(bytes)
        final boolean[] found = { false }
        cr.accept(new org.objectweb.asm.ClassVisitor(
                org.objectweb.asm.Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                    String descriptor, boolean visible) {
                if (REST_CONTROLLER_DESCRIPTOR.equals(descriptor)) {
                    found[0] = true
                }
                return null
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG)
        return found[0]
    }

    /** True if {@code fqcn}'s package equals one of the prefixes or is a sub-package thereof. */
    private static boolean packageMatches(String fqcn, List<String> controllerPackages) {
        int dot = fqcn.lastIndexOf('.')
        if (dot < 0) {
            return false
        }
        String pkg = fqcn.substring(0, dot)
        for (String prefix : controllerPackages) {
            if (pkg.equals(prefix) || pkg.startsWith(prefix + '.')) {
                return true
            }
        }
        return false
    }

    /** Convert a loose .class file path (relative to a root) to an FQCN. */
    private static String pathToFqcn(File root, File classFile) {
        String rootPath = root.absolutePath
        String filePath = classFile.absolutePath
        if (!filePath.startsWith(rootPath)) {
            return null
        }
        String rel = filePath.substring(rootPath.length())
        // Strip leading separator.
        if (rel.startsWith(File.separator) || rel.startsWith('/')) {
            rel = rel.substring(1)
        }
        // Replace path separators with dots and trim .class.
        String fqcn = rel.replace(File.separatorChar, '.' as char).replace('/', '.')
        if (fqcn.endsWith('.class')) {
            fqcn = fqcn.substring(0, fqcn.length() - '.class'.length())
        }
        return fqcn
    }

    /** Convert a jar entry name (e.g. {@code com/foo/Bar.class}) to an FQCN. */
    private static String nameToFqcn(String entryName) {
        if (!entryName.endsWith('.class')) {
            return null
        }
        String fqcn = entryName.substring(0, entryName.length() - '.class'.length())
        return fqcn.replace('/', '.')
    }

    // ---------------------------------------------------------------------
    // Transitive type closure for consumer controllers (Session 17)
    // ---------------------------------------------------------------------

    /**
     * Reads the given class file with ASM and returns the set of
     * <i>internal-form</i> class references it makes: the
     * superclass, every implemented interface, every method
     * parameter + return type, every field type, and the
     * class-typed value of every annotation (a
     * {@code @RestController} reference on a method, for
     * example, lives in the annotation table of the method
     * rather than the class itself). The descriptor is the
     * internal form (e.g. {@code Lcom/foo/Bar;}); we strip the
     * leading {@code L} and trailing {@code ;} before returning.
     *
     * <p>Same SKIP_CODE | SKIP_FRAMES | SKIP_DEBUG pattern as
     * the annotation-only scan. We register a
     * {@link org.objectweb.asm.ClassVisitor} whose only job is
     * to record the type refs from the constant pool; the
     * bytecode body is irrelevant.
     *
     * <p>Limitations (intentional, scoped for Session 17):
     * <ul>
     *   <li>Generic type arguments in field / method
     *       {@code Signature} attributes are not walked. A
     *       field declared as
     *       {@code List<MyDto> foo;} would record only
     *       {@code java.util.List}, not {@code MyDto}. For the
     *       pagination example, all DTOs are simple records
     *       (no generics), so this is not exercised today. If
     *       a real consumer needs it, add a
     *       {@code visitSignature(...)} hook to the visitor.</li>
     *   <li>Array types are recorded as their element type
     *       (one entry per array descriptor).</li>
     *   <li>Primitive descriptors ({@code I}, {@code J}, etc.)
     *       are not in the set; the method/field/annotation
     *       visitor doesn't call back for them.</li>
     * </ul>
     */
    private static Set<String> classTypeNames(File classFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(classFile)
            return classTypeNames(fis)
        } catch (java.io.IOException e) {
            // Logged by the caller; a single unparseable class
            // cannot fail the whole closure walk.
            return Collections.emptySet()
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    /**
     * Walk a generic JVM {@code Signature} attribute string and
     * append every class-type argument to {@code refs}.
     *
     * <p>ASM's {@link org.objectweb.asm.signature.SignatureReader}
     * parses a signature like
     * {@code Ljava/util/List<TSortBy;>;} or
     * {@code <T:Ljava/lang/Object;>Ljava/lang/Object;} and invokes
     * the {@code visitClassType(String)} callback on a
     * {@link org.objectweb.asm.signature.SignatureVisitor} for every
     * class-type argument encountered. The {@code name} argument is
     * in internal form (slashes) — exactly what {@link #refs} stores.
     *
     * <p>This is the Session 21 add called out in
     * {@code dev-log/openapi-static-gen-session-17-pickup.md}
     * "Recommended next steps" (line 479) and
     * {@code dev-log/openapi-static-gen-session-20-pickup.md}: the
     * existing {@link #classTypeNames} and
     * {@link #classMethodSignatureAndSuperTypesOnly} walked only
     * descriptors, which carry raw types and lose generic type
     * arguments. The pagination example's
     * {@code ShellPaginationController.getPage(PaginationRequest)
     * PaginationResponse<ShellRow>} surfaced this as
     * {@code ClassNotFoundException: ShellRow} and {@code SortBy}
     * at child-JVM startup.
     *
     * <p>Null-safe: a {@code null} or empty signature is a no-op.
     */
    private static void addSignatureRefs(String signature, Set<String> refs) {
        if (signature == null || signature.isEmpty()) {
            return
        }
        try {
            org.objectweb.asm.signature.SignatureReader sr =
                new org.objectweb.asm.signature.SignatureReader(signature)
            sr.accept(new org.objectweb.asm.signature.SignatureVisitor(
                    org.objectweb.asm.Opcodes.ASM9) {
                @Override
                public void visitClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.add(name)
                    }
                }

                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitArrayType() {
                    return this
                }

                @Override
                public void visitInnerClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.add(name)
                    }
                }

                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitTypeArgument(char wildcard) {
                    return this
                }
            })
        } catch (Exception ignored) {
            // Malformed signature is a bytecode-level bug in
            // the input class. The descriptor walk still covers
            // raw types. Same defensive posture as the rest of
            // the helpers.
        }
    }

    private static Set<String> classTypeNames(InputStream is) throws java.io.IOException {
        byte[] bytes = is.readAllBytes()
        ClassReader cr = new ClassReader(bytes)
        final Set<String> refs = new TreeSet<>()
        cr.accept(new org.objectweb.asm.ClassVisitor(
                org.objectweb.asm.Opcodes.ASM9) {

            private void addTypeRef(String descriptor) {
                if (descriptor == null) {
                    return
                }
                // Internal-form class ref: Lcom/foo/Bar;
                if (descriptor.startsWith('L') && descriptor.endsWith(';')) {
                    refs.add(descriptor.substring(1, descriptor.length() - 1))
                    return
                }
                // Array-of-class: [Lcom/foo/Bar; or [[Lcom/foo/Bar;
                if (descriptor.startsWith('[')) {
                    // Strip leading '[' and recurse once via
                    // the descriptor's tail. The tail is either
                    // a primitive ('I', 'J', ...) or a class
                    // ref. We only care about class refs.
                    String tail = descriptor.replaceFirst('^\\[+', '')
                    if (tail.startsWith('L') && tail.endsWith(';')) {
                        refs.add(tail.substring(1, tail.length() - 1))
                    }
                }
            }

            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName, String[] interfaces) {
                if (superName != null) {
                    refs.add(superName)
                }
                if (interfaces != null) {
                    for (String iface : interfaces) {
                        refs.add(iface)
                    }
                }
                // Session 21: class-level generic signature.
                // Captures generic type params declared on the
                // class (e.g. <T> in PaginationResponse<T>) and
                // any generic superclass/interface args. The
                // descriptor walk above only records the raw
                // superclass / interfaces.
                addSignatureRefs(signature, refs)
            }

            @Override
            public org.objectweb.asm.FieldVisitor visitField(
                    int access, String name, String descriptor,
                    String signature, Object value) {
                addTypeRef(descriptor)
                // Session 21: generic type args on the field's
                // declared type (e.g. `List<SortBy> sortBy`
                // — descriptor `Ljava/util/List;`, signature
                // `Ljava/util/List<TSortBy;>;`). The descriptor
                // walk only sees the raw List.
                addSignatureRefs(signature, refs)
                return null
            }

            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                // Method descriptor encodes (paramTypes)retType
                // in internal form: e.g. (Lcom/foo/A;Lcom/foo/B;)V.
                // We parse it manually because ASM's Type helper
                // isn't on the classpath of the build-plugin at
                // runtime; this is a 10-line function.
                if (descriptor != null) {
                    int paren = descriptor.indexOf('(')
                    int closeParen = descriptor.indexOf(')')
                    if (paren >= 0 && closeParen > paren) {
                        String params = descriptor.substring(paren + 1, closeParen)
                        // Walk the parameter descriptor string,
                        // extracting each type. The walker
                        // handles the L...; class refs, the [
                        // ...; array refs, and skips primitive
                        // refs (one-char each).
                        int i = 0
                        while (i < params.length()) {
                            char c = params.charAt(i)
                            if (c == 'L') {
                                int semi = params.indexOf(';', i)
                                if (semi < 0) break
                                refs.add(params.substring(i + 1, semi))
                                i = semi + 1
                            } else if (c == '[') {
                                // Array: skip [ prefix, then
                                // either a primitive char or an
                                // L...; class ref.
                                i++
                                while (i < params.length() && params.charAt(i) == '[') i++
                                if (i < params.length() && params.charAt(i) == 'L') {
                                    int semi = params.indexOf(';', i)
                                    if (semi < 0) break
                                    refs.add(params.substring(i + 1, semi))
                                    i = semi + 1
                                } else if (i < params.length()) {
                                    i++  // primitive
                                }
                            } else {
                                // Primitive (one char: I, J, Z, ...)
                                i++
                            }
                        }
                        // Return type: everything after the
                        // closing paren.
                        String ret = descriptor.substring(closeParen + 1)
                        addTypeRef(ret)
                    }
                }
                // Session 21: generic type args on the method's
                // signature (e.g. `PaginationResponse<ShellRow>
                // getPage(...)` — descriptor `(LPaginationRequest;)LPaginationResponse;`,
                // signature `(LPaginationRequest;)LPaginationResponse<TShellRow;>;`).
                // Without this, the controller's return type
                // argument (ShellRow) is invisible to the BFS.
                addSignatureRefs(signature, refs)
                if (exceptions != null) {
                    for (String ex : exceptions) {
                        refs.add(ex)
                    }
                }
                return null
            }

            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                    String descriptor, boolean visible) {
                addTypeRef(descriptor)
                return null
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG)
        return refs
    }

    /**
     * Same as {@link #classTypeNames(InputStream)} but does NOT walk
     * field types. Used by the BFS when processing the original
     * controller class file (the synthetic class presented to the
     * child JVM has no fields, so the field walk would only pull in
     * framework types like Spring Data's {@code Repository} marker
     * via the {@code @Autowired SeaShellRepository} field's
     * superclass chain, which would re-trigger the
     * {@code JpaRepositoriesAutoConfiguration} and break the
     * Session 17 autoconfig-isolation guarantee).
     */
    private static Set<String> classMethodSignatureAndSuperTypesOnly(File classFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(classFile)
            return classMethodSignatureAndSuperTypesOnly(fis)
        } catch (java.io.IOException e) {
            return Collections.emptySet()
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    private static Set<String> classMethodSignatureAndSuperTypesOnly(InputStream is) throws java.io.IOException {
        byte[] bytes = is.readAllBytes()
        ClassReader cr = new ClassReader(bytes)
        final Set<String> refs = new TreeSet<>()
        cr.accept(new org.objectweb.asm.ClassVisitor(
                org.objectweb.asm.Opcodes.ASM9) {
            private void addTypeRef(String descriptor) {
                if (descriptor == null) return
                if (descriptor.startsWith('L') && descriptor.endsWith(';')) {
                    refs.add(descriptor.substring(1, descriptor.length() - 1))
                    return
                }
                if (descriptor.startsWith('[')) {
                    String tail = descriptor.replaceFirst('^\\[+', '')
                    if (tail.startsWith('L') && tail.endsWith(';')) {
                        refs.add(tail.substring(1, tail.length() - 1))
                    }
                }
            }
            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName, String[] interfaces) {
                if (superName != null) refs.add(superName)
                if (interfaces != null) for (String iface : interfaces) refs.add(iface)
                // Session 21: class-level generic signature
                // (generic superclass / interface args).
                addSignatureRefs(signature, refs)
            }
            @Override
            public org.objectweb.asm.FieldVisitor visitField(
                    int access, String name, String descriptor,
                    String signature, Object value) {
                // Deliberately a no-op: skip field types
                // (preserved from the Session 20 design — the
                // @Autowired repository field's type chain
                // would pull Spring Data into the closure and
                // re-trigger JpaRepositoriesAutoConfiguration).
                // The signature walk is ALSO skipped here for
                // the same reason: a field declared as
                // `List<Repository<X>> foo;` would have its
                // generic args exposed, which is the same
                // pull-in we are guarding against.
                return null
            }
            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if (descriptor != null) {
                    int paren = descriptor.indexOf('(')
                    int closeParen = descriptor.indexOf(')')
                    if (paren >= 0 && closeParen > paren) {
                        String params = descriptor.substring(paren + 1, closeParen)
                        int i = 0
                        while (i < params.length()) {
                            char c = params.charAt(i)
                            if (c == 'L') {
                                int semi = params.indexOf(';', i)
                                if (semi < 0) break
                                refs.add(params.substring(i + 1, semi))
                                i = semi + 1
                            } else if (c == '[') {
                                i++
                                while (i < params.length() && params.charAt(i) == '[') i++
                                if (i < params.length() && params.charAt(i) == 'L') {
                                    int semi = params.indexOf(';', i)
                                    if (semi < 0) break
                                    refs.add(params.substring(i + 1, semi))
                                    i = semi + 1
                                } else if (i < params.length()) { i++ }
                            } else { i++ }
                        }
                        String ret = descriptor.substring(closeParen + 1)
                        addTypeRef(ret)
                    }
                }
                // Session 21: generic type args on the method's
                // signature. The descriptor walk above only sees
                // the raw `PaginationResponse`; the signature
                // walk adds `ShellRow` from
                // `PaginationResponse<ShellRow>`. The same
                // Spring-Data guard from visitField applies:
                // the controller's own method signatures
                // (e.g. `getPage`) only reference in-project
                // DTOs (`PaginationRequest`, `ShellRow`),
                // not framework Repository types. The
                // controller does not @Override any Spring
                // Data method (it has none), so the generic
                // arg space is bounded to the consumer's own
                // types.
                addSignatureRefs(signature, refs)
                return null
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG)
        return refs
    }

    /**
     * BFS over the consumer's controllers to compute the
     * minimal set of {@code .class} files the child JVM needs
     * on its classpath to populate the OpenAPI spec for the
     * given controller FQCNs. The set includes:
     * <ol>
     *   <li>The controller {@code .class} files themselves.</li>
     *   <li>Every type referenced by the controllers' method
     *       signatures (parameters + return type) that lives
     *       in one of {@code controllerPackages} (the closure
     *       is bounded to the consumer's own packages — we
     *       never pull in framework types from the consumer's
     *       classpath; framework classes are on the bundled
     *       base's classpath already).</li>
     *   <li>Every superclass of (1) and (2), recursively up
     *       to {@code java.lang.Object}. Springdoc's schema
     *       generator walks the class hierarchy for inherited
     *       fields / annotations and would throw
     *       {@code NoClassDefFoundError} on a missing
     *       intermediate class.</li>
     * </ol>
     *
     * <p>Implementation: ASM byte-walk only. No class
     * loading. Same {@link #classHasRestController} pattern we
     * use for the initial scan, but generalised.
     *
     * <p>The FQN-as-package filter (the
     * {@code packageMatches(...)} check inside the loop) is
     * what bounds the closure: a DTO inside
     * {@code com.archipelago.pagination.example.web} is
     * included; a {@code java.util.List} or an
     * {@code org.springframework.http.ResponseEntity} is not
     * (those are framework types and live in the bundled
     * base's classpath). For an in-package type that extends a
     * framework type (e.g. a DTO that extends
     * {@code org.springframework.http.ResponseEntity}), the
     * superclass is recorded in the refs but filtered out by
     * the package check — we don't try to put
     * {@code ResponseEntity.class} on the classpath because
     * the bundled base's classpath already has it.
     */
    private List<File> collectConsumerClassesForOpenApi(
            List<String> controllerFqns,
            Set<String> consumerControllerFqns,
            FileCollection consumerClasspath,
            List<String> controllerPackages) {
        Set<String> visited = new LinkedHashSet<>()
        LinkedList<String> queue = new LinkedList<>(controllerFqns)
        while (!queue.isEmpty()) {
            String fqcn = queue.poll()
            if (!visited.add(fqcn)) {
                continue
            }
            // Look up the .class file in the consumer's classpath.
            File classFile = findClassFile(fqcn, consumerClasspath)
            if (classFile == null) {
                // Controller or supertype is in
                // controllerPackages but we can't find the .class
                // file. Either (a) the type lives in a jar
                // we didn't scan, or (b) the FQN was wrong. Log
                // and skip; the child JVM will fail with a
                // noisier NoClassDefFoundError if the type is
                // actually needed.
                logger.warn(
                    "SpringOpenApiBaseTask: closure walk could not locate .class for {}",
                    fqcn)
                continue
            }
            // Enqueue the type refs that are in controllerPackages.
            // We do NOT enqueue framework types (out-of-package)
            // because the bundled base's classpath already has
            // them; the child JVM's classloader finds them via
            // the bundled jar's BOOT-INF/lib/ entries.
            try {
                // Session 20 (final): for matched controller FQCNs,
                // use the field-less helper so the @Autowired field
                // type (and its Spring Data superclass chain) is NOT
                // pulled into the closure. The synthetic class we
                // emit has no fields, so the field walk is irrelevant
                // to what the child JVM sees. For non-controller
                // FQNs (DTOs pulled in via the controller's method
                // signature), use the full helper so the DTO's field
                // types (e.g. ShellRow -> Size) are added to the
                // closure.
                boolean isController = consumerControllerFqns.contains(fqcn)
                Set<String> refs = isController
                    ? classMethodSignatureAndSuperTypesOnly(classFile)
                    : classTypeNames(classFile)
                for (String ref : refs) {
                    if (visited.contains(ref)) {
                        continue
                    }
                    // Convert internal form (com/foo/Bar) to
                    // FQCN (com.foo.Bar) for the filter.
                    // Session 20 (final): use findClassFile != null
                    // as the filter — the synthetic-stub design
                    // eliminated the JPA-autoconfig regression that
                    // previously made this filter unsafe (the
                    // synthetic has no fields, so Spring Data's
                    // `Repository` marker cannot be dragged into
                    // the closure via a field type). This filter
                    // naturally excludes framework types (e.g.
                    // org.springframework.http.ResponseEntity) —
                    // they are not on the consumer's classpath as
                    // loose .class files — and naturally includes
                    // sibling project library types (e.g.
                    // com.archipelago.core.pagination.model.PaginationRequest)
                    // that appear as loose .class files in the
                    // sibling module's build/classes/java/main and
                    // are referenced by the controller's method
                    // signature.
                    String refFqcn = ref.replace('/', '.')
                    if (findClassFile(refFqcn, consumerClasspath) != null) {
                        queue.add(refFqcn)
                    }
                }
            } catch (Exception e) {
                logger.warn(
                    "SpringOpenApiBaseTask: closure walk failed to read types from {}: {}",
                    classFile.absolutePath, e.toString())
            }
        }
        // Materialise the visited set as a list of Files in
        // the same order they were added. The order is not
        // semantically significant (the JVM classloads each
        // class on demand), but stable order makes the
        // lifecycle log line easier to read.
        List<File> out = new ArrayList<>(visited.size())
        for (String fqcn : visited) {
            File f = findClassFile(fqcn, consumerClasspath)
            if (f != null) {
                out.add(f)
            }
        }
        return out
    }

    /**
     * Resolve a FQCN to a {@code .class} {@link File} within
     * {@code classpath}. Tries loose {@code .class} files
     * first (the consumer's build output), then a jar entry
     * (rare for in-package types; included for robustness in
     * case the build output isn't there). Returns null if not
     * found.
     *
     * <p>Inner-class FQCNs like
     * {@code com.archipelago.pagination.example.web.HelloController$HelloResponse}
     * map to the file
     * {@code <root>/com/archipelago/pagination/example/web/HelloController$HelloResponse.class}
     * — the {@code $} is a legal file-system char on macOS /
     * Linux, so the JVM's classloader can find it on
     * {@code -cp <tempDir>}. The simple-name-to-path conversion
     * (everything after the last {@code .} in the FQN) is
     * exactly the file's simple name, including the
     * {@code $Inner} suffix.
     */
    private static File findClassFile(String fqcn, FileCollection classpath) {
        int dot = fqcn.lastIndexOf('.')
        if (dot < 0) {
            return null
        }
        // Build the relative path. Avoid Groovy's
        // String.replace(char, char) overload confusion by
        // using StringBuilder explicitly — Groovy's
        // type-inference can otherwise pick the
        // (CharSequence, CharSequence) overload and choke
        // on a Character argument with a confusing
        // "No signature of method" error.
        StringBuilder pkgPath = new StringBuilder(fqcn.length())
        for (int i = 0; i < dot; i++) {
            char c = fqcn.charAt(i)
            pkgPath.append(c == '.' ? File.separatorChar : c)
        }
        String simpleName = fqcn.substring(dot + 1)
        String relPath = pkgPath.toString() + File.separator + simpleName + '.class'

        for (File root : classpath.files) {
            if (!root.exists()) {
                continue
            }
            if (root.isDirectory()) {
                File candidate = new File(root, relPath)
                if (candidate.exists()) {
                    return candidate
                }
            } else if (root.name.endsWith('.jar')) {
                // Loose .class files in build output is the
                // common path; jars on consumerClasspath are
                // the consumer's own dependencies, which
                // wouldn't carry the consumer's own classes
                // (those are in build/classes). We do the
                // jar lookup for robustness, but the
                // controller-package filter means the result
                // is usually null.
                JarFile jarFile = null
                try {
                    jarFile = new JarFile(root)
                    String entryName = relPath.replace(File.separatorChar, '/' as char).replace('\\', '/')
                    JarEntry entry = jarFile.getJarEntry(entryName)
                    if (entry != null) {
                        // Extract to a temp file so we have a
                        // stable File reference. The file is
                        // extracted to the system temp dir
                        // under our task's own temp name; it's
                        // cleaned up when the JVM exits
                        // (we don't own its lifecycle, but the
                        // OS cleans /tmp periodically).
                        File tmp = File.createTempFile('openapi-consumer-class-', '.class')
                        InputStream is = jarFile.getInputStream(entry)
                        try {
                            Files.copy(is, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        } finally {
                            is.close()
                        }
                        return tmp
                    }
                } catch (java.io.IOException ignored) {
                    // Skip this jar; try the next root.
                } finally {
                    if (jarFile != null) {
                        try { jarFile.close() } catch (java.io.IOException ignored) {}
                    }
                }
            }
        }
        return null
    }

    /**
     * Read a {@code .class} file's package + simple name via
     * ASM and return the path-relative form
     * {@code <package>/<SimpleName>.class} (e.g.
     * {@code com/archipelago/pagination/example/web/HelloController.class}).
     * Used by the {@code generate(...)} temp-dir writer to
     * place each {@code .class} file at the path the JVM's
     * {@code -cp <tempDir>} resolution expects.
     *
     * <p>Internal-form names from ASM are
     * {@code com/archipelago/pagination/example/web/HelloController}
     * (slashes, no {@code .class} suffix). We append the
     * suffix here. For inner classes the simple name is
     * already {@code HelloController$HelloResponse} (the
     * {@code InnerClasses} attribute), and the file path is
     * preserved.
     */
    private static String fqcnToRelativePath(File classFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(classFile)
            final String[] internalName = { null }
            // InputStream.readAllBytes() is a Java 9+ method;
            // the build-plugin's Groovy 4.0.23 runs on Java 21.
            // Read the class into a byte[] before constructing
            // the ClassReader so the InputStream can be closed
            // before the visitor runs (avoid keeping the file
            // handle open longer than needed).
            byte[] bytes = fis.readAllBytes()
            new ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(
                    org.objectweb.asm.Opcodes.ASM9) {
                    @Override
                    public void visit(int version, int access, String name,
                            String signature, String superName, String[] interfaces) {
                        internalName[0] = name
                    }
                },
                ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG)
            // internalName is "com/foo/Bar" (slashes). Convert
            // to the file-system path form and append ".class".
            return internalName[0] + ".class"
        } catch (java.io.IOException e) {
            // Defensive: a truncated or unreadable .class
            // file. Fall back to the file's name (the .class
            // file's simple name is the right FQN tail for the
            // common case where the package header is missing).
            return classFile.name
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    // ---------------------------------------------------------------------
    // Synthetic controller-class generator (Session 20)
    // ---------------------------------------------------------------------

    /**
     * Read the class file's internal name (e.g.
     * {@code com/archipelago/pagination/example/shell/ShellPaginationController})
     * via ASM. Returns the internal form as-is — slashes, not dots. Used by
     * the temp-dir-write step to look up whether a class file is one of the
     * matched {@code @RestController} FQCNs (those are stored in internal
     * form by the BFS).
     */
    private static String fqcnToInternalName(File classFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(classFile)
            final String[] internalName = { null }
            byte[] bytes = fis.readAllBytes()
            new ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(
                    org.objectweb.asm.Opcodes.ASM9) {
                    @Override
                    public void visit(int version, int access, String name,
                            String signature, String superName, String[] interfaces) {
                        internalName[0] = name
                    }
                },
                ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG)
            return internalName[0]
        } catch (java.io.IOException e) {
            return null
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }

    /**
     * Emit a synthetic stub {@code .class} file to {@code outputFile} for
     * {@code originalClassFile}, a {@code @RestController} class. The
     * synthetic has the same FQN, class-level annotations, method
     * signatures (access flags, name, descriptor, signature attribute,
     * exceptions, method-level annotations, parameter annotations) as
     * the original — but no fields, no superclass (extends
     * {@code java.lang.Object}), no interfaces, and minimal method bodies
     * ({@code return;} for void, {@code return null;} for object-return
     * methods) so the JVM verifier accepts the class file.
     *
     * <p>Why this is the right design: the consumer's
     * {@code @RestController} classes may have {@code @Autowired} fields
     * whose types (e.g. Spring Data {@code JpaRepository} subtypes) are
     * NOT on the child JVM's classpath. The original class file's
     * {@code Class.getDeclaredFields()} call would fail with
     * {@code NoClassDefFoundError} for those field types, and even
     * successful field-walks would drag the Spring Data
     * {@code Repository} marker interface into the closure, triggering
     * {@code JpaRepositoriesAutoConfiguration} and breaking the
     * Session 17 autoconfig-isolation guarantee. The synthetic stub
     * has no fields, so the field walk can't fire, and the JPA
     * autoconfig isn't triggered. Springdoc's
     * {@code RequestMappingHandlerMapping} sees the controller's
     * {@code @GetMapping}/{@code @PostMapping} annotations (preserved
     * by the synthetic) and populates the spec.
     *
     * <p>Implementation: ASM's {@link org.objectweb.asm.ClassReader} +
     * {@link org.objectweb.asm.ClassVisitor} +
     * {@link org.objectweb.asm.ClassWriter} (with
     * {@code COMPUTE_MAXS} so we don't have to compute
     * {@code max_stack}/{@code max_locals} for the synthetic bodies).
     * The custom {@code ClassVisitor} rewrites the class header
     * (super = Object, no interfaces) and intercepts
     * {@code visitMethod} to return a custom
     * {@link org.objectweb.asm.MethodVisitor} that omits the original
     * bytecode body but re-emits the annotations + parameter
     * annotations + the {@code Signature} attribute, then emits a
     * one-instruction body.
     *
     * <p>Opcodes: {@code V21} (Java 21, matches the project's build
     * target). ASM 9.x is binary-compatible across 9.x for the
     * read-only {@code ClassReader} / write-only {@code ClassWriter}
     * API surface used here.
     */
    private static void emitSyntheticControllerClass(
            File originalClassFile, File outputFile) {
        FileInputStream fis = null
        try {
            fis = new FileInputStream(originalClassFile)
            byte[] bytes = fis.readAllBytes()
            ClassReader cr = new ClassReader(bytes)
            ClassWriter cw = new ClassWriter(
                org.objectweb.asm.ClassWriter.COMPUTE_MAXS
                    | org.objectweb.asm.ClassWriter.COMPUTE_FRAMES)
            cr.accept(new org.objectweb.asm.ClassVisitor(
                    org.objectweb.asm.Opcodes.ASM9, cw) {
                // Force superclass = java/lang/Object, no interfaces.
                // The original's superclass is also java/lang/Object
                // (no consumer extends a framework type as a
                // @RestController), but we set it explicitly to
                // defend against the unexpected case and to make
                // the synthetic's superclass chain obviously empty
                // to anyone reading the bytecode.
                @Override
                public void visit(int version, int access, String name,
                        String signature, String superName, String[] interfaces) {
                    super.visit(version, access, name, null,
                        "java/lang/Object", new String[0])
                }
                // No fields. The synthetic has zero fields — this
                // is the whole point of the stub.
                @Override
                public org.objectweb.asm.FieldVisitor visitField(
                        int access, String name, String descriptor,
                        String signature, Object value) {
                    return null
                }
                // Re-emit each method with the same access + name +
                // signature + exceptions, but with a minimal body and
                // ALL annotations preserved. The MethodVisitor base
                // on the ClassWriter handles annotation-default
                // values + parameter annotations + type annotations
                // via the standard visit calls; we forward them by
                // NOT overriding those callbacks.
                //
                // Session 23 change: constructors (`<init>`) and
                // static initialisers (`<clinit>`) are intercepted
                // and DROPPED. The synthetic has a single
                // no-arg `<init>` re-emitted below the
                // constructor-handling branch; static initialisers
                // are omitted entirely (the synthetic has no static
                // state). The original constructor's descriptor
                // (e.g.
                // `(Lcom/archipelago/pagination/example/form/ShellFormService;)V`)
                // and its parameter annotations (e.g. `@Autowired`
                // on a parameter) are stripped so Spring's
                // `AutowiredAnnotationBeanPostProcessor` cannot
                // autowire the constructor arguments — there are
                // no such beans on the bundled fat jar's child
                // JVM classpath, and the only way to keep the
                // synthetic's bean factory from throwing
                // `UnsatisfiedDependencyException` at context-refresh
                // time is to remove the constructor arguments
                // themselves. Session 20's field-dropping fix
                // covered the `@Autowired` field-injection case;
                // this Session 23 change covers the
                // constructor-injection case (e.g.
                // `ShellFormController(ShellFormService service)`).
                // See
                // `dev-log/openapi-static-gen/openapi-static-gen-session-23-pickup.md`.
                @Override
                public org.objectweb.asm.MethodVisitor visitMethod(
                        int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    if ("<clinit>".equals(name)) {
                        // Drop static initialisers entirely.
                        return null
                    }
                    if ("<init>".equals(name)) {
                        // Drop the original constructor. Re-emit a
                        // no-arg public `<init>` below — the
                        // ClassWriter is given the descriptor
                        // `()V`, so the original parameter list
                        // (and any parameter annotations like
                        // `@Autowired`) never appears in the
                        // synthetic. Constructor-level annotations
                        // are also dropped (not passed through);
                        // we don't override `visitAnnotation` on
                        // the returned MethodVisitor, so any
                        // annotation the ClassWriter would have
                        // written for the new no-arg `<init>` is
                        // exactly the empty set.
                        //
                        // Critical: the returned MethodVisitor
                        // is a *dedicated* wrapper that IGNORES
                        // all of the ClassReader's visitXxxInsn
                        // callbacks for the original constructor
                        // body (those instructions reference the
                        // original parameter slot and the field
                        // we dropped, so forwarding them would
                        // produce a class the JVM verifier
                        // rejects). The wrapper only emits the
                        // prologue (`aload_0; invokespecial
                        // java/lang/Object.<init>:()V`) and a
                        // `return`. The default MethodVisitor
                        // base is a no-op for every other
                        // callback, so annotations /
                        // annotation-default / parameter
                        // annotations / try-catch etc. are all
                        // dropped automatically.
                        org.objectweb.asm.MethodVisitor stubMv =
                            super.visitMethod(
                                org.objectweb.asm.Opcodes.ACC_PUBLIC,
                                "<init>",
                                "()V",
                                null,
                                null)
                        return new org.objectweb.asm.MethodVisitor(
                                org.objectweb.asm.Opcodes.ASM9, stubMv) {
                            boolean codeStarted = false
                            @Override
                            public void visitCode() {
                                if (codeStarted) {
                                    // Defensive: the
                                    // ClassReader shouldn't call
                                    // visitCode twice, but if it
                                    // does, ignore the second
                                    // call.
                                    return
                                }
                                codeStarted = true
                                super.visitCode()
                                // Prologue: every constructor
                                // must call a super or
                                // alternative <init> before any
                                // return, or the JVM verifier
                                // rejects the .class file with
                                // "Constructor must call super()
                                // or this() before return".
                                super.visitVarInsn(
                                    org.objectweb.asm.Opcodes.ALOAD, 0)
                                super.visitMethodInsn(
                                    org.objectweb.asm.Opcodes.INVOKESPECIAL,
                                    "java/lang/Object",
                                    "<init>",
                                    "()V",
                                    false)
                                // Body: a bare return. The
                                // descriptor is `()V`, so a
                                // `RETURN` instruction is the
                                // valid terminator. The
                                // ClassWriter's COMPUTE_FRAMES
                                // will recompute the stack/local
                                // table from the emitted
                                // instructions.
                                super.visitInsn(
                                    org.objectweb.asm.Opcodes.RETURN)
                            }
                        }
                    }
                    org.objectweb.asm.MethodVisitor mv = super.visitMethod(
                        access, name, descriptor, signature, exceptions)
                    return new org.objectweb.asm.MethodVisitor(
                            org.objectweb.asm.Opcodes.ASM9, mv) {
                        @Override
                        public void visitCode() {
                            super.visitCode()
                            // <init> (constructor) prologue. The JVM
                            // verifier requires every constructor to
                            // invoke a super or alternative constructor
                            // before any return. The synthetic's
                            // superclass is hard-coded to java/lang/Object
                            // in the enclosing visit() override, so we
                            // call Object.<init>() here. Without this,
                            // the verifier rejects the .class file with
                            // "Constructor must call super() or this()
                            // before return" (reproducible for
                            // examples:pagination:spring-service: the
                            // ShellPaginationController constructor
                            // trips the verifier at child-JVM startup).
                            if ("<init>".equals(name)) {
                                super.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0)
                                super.visitMethodInsn(
                                    org.objectweb.asm.Opcodes.INVOKESPECIAL,
                                    "java/lang/Object",
                                    "<init>",
                                    "()V",
                                    false)
                            }
                            // Body: bare return for void, return null
                            // for object-return. Primitives return 0
                            // (their default value) via the appropriate
                            // opcode. The one-instruction body satisfies
                            // the JVM verifier (every non-abstract
                            // method must have a return).
                            org.objectweb.asm.Type ret =
                                org.objectweb.asm.Type.getReturnType(descriptor)
                            int sort = ret.getSort()
                            if (sort == org.objectweb.asm.Type.VOID) {
                                super.visitInsn(org.objectweb.asm.Opcodes.RETURN)
                            } else if (sort == org.objectweb.asm.Type.BOOLEAN
                                    || sort == org.objectweb.asm.Type.CHAR
                                    || sort == org.objectweb.asm.Type.BYTE
                                    || sort == org.objectweb.asm.Type.SHORT
                                    || sort == org.objectweb.asm.Type.INT) {
                                super.visitInsn(org.objectweb.asm.Opcodes.ICONST_0)
                                super.visitInsn(org.objectweb.asm.Opcodes.IRETURN)
                            } else if (sort == org.objectweb.asm.Type.LONG) {
                                super.visitInsn(org.objectweb.asm.Opcodes.LCONST_0)
                                super.visitInsn(org.objectweb.asm.Opcodes.LRETURN)
                            } else if (sort == org.objectweb.asm.Type.FLOAT) {
                                super.visitInsn(org.objectweb.asm.Opcodes.FCONST_0)
                                super.visitInsn(org.objectweb.asm.Opcodes.FRETURN)
                            } else if (sort == org.objectweb.asm.Type.DOUBLE) {
                                super.visitInsn(org.objectweb.asm.Opcodes.DCONST_0)
                                super.visitInsn(org.objectweb.asm.Opcodes.DRETURN)
                            } else {
                                // Object return: push null, areturn.
                                super.visitInsn(org.objectweb.asm.Opcodes.ACONST_NULL)
                                super.visitInsn(org.objectweb.asm.Opcodes.ARETURN)
                            }
                            super.visitMaxs(0, 0)
                        }
                    }
                }
            }, 0)  // 0 = don't skip anything; we need annotations.
            byte[] syntheticBytes = cw.toByteArray()
            Files.write(outputFile.toPath(), syntheticBytes)
        } catch (java.io.IOException e) {
            throw new RuntimeException(
                "Failed to emit synthetic controller class for "
                + originalClassFile.absolutePath, e)
        } finally {
            if (fis != null) {
                try { fis.close() } catch (java.io.IOException ignored) {}
            }
        }
    }
}
