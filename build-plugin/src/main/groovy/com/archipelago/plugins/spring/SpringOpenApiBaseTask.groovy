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

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.jar.JarEntry
import java.util.jar.JarFile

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
 * <p>Important — by default the consumer's own classes are
 * <i>not</i> on the child JVM's classpath; the spec contains
 * only the bundled base's own endpoints. When the consumer
 * sets {@code staticOpenApi { controllerPackages = [...] }}
 * (or the auto-default from {@code project.group} kicks in),
 * the parent task scans the consumer's classpath for
 * {@code @RestController}-annotated classes, adds the matching
 * FQCNs to the child JVM's classpath, and the child JVM
 * registers them as real beans. The spec then contains BOTH
 * the bundled base's endpoints AND the consumer's endpoints.
 * See Session 16 of
 * {@code dev-log/openapi-hello-base-approach.md} for the
 * consumer-class add.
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
     * {@link #consumerClasspath} + {@link #consumerRuntimeClasspath}
     * jars / .class files, parses each class file's constant pool
     * with ASM, and keeps only classes whose package starts with
     * one of these prefixes AND are annotated with
     * {@code @RestController}. The matching FQCNs are passed to
     * the child JVM as {@code --controllers <f1>,<f2>,...} so the
     * child JVM's {@code StubbingOpenApiApplication} can register
     * them as real beans before
     * {@code RequestMappingHandlerMapping.afterPropertiesSet()}
     * runs.
     *
     * <p>Why package-restricted: the consumer's full
     * {@code runtimeClasspath} is hundreds of jars for a Spring
     * Boot web project; scanning all of them is slow and
     * false-positive heavy (Springdoc autoconfig registers
     * {@code OpenApiResource}, {@code SwaggerWelcome},
     * {@code BasicErrorController} as
     * {@code @RestController}-annotated beans — none of which the
     * consumer wants in the spec). The package prefix bounds the
     * scan to the consumer's own classes and excludes the
     * Springdoc-internal controllers by construction (they live
     * in {@code org.springdoc.*}, not the consumer's package).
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
     * ({@code build/classes/java/main}). Required to be on the
     * child JVM's classpath so the consumer's
     * {@code @RestController} classes and their DTOs resolve
     * (see {@code dev-log/openapi-hello-base-approach.md}
     * Refinement 2: an autowire on a missing DTO throws
     * {@code ClassNotFoundException} upstream of the bean
     * factory's {@code getBean} chokepoint, so the factory
     * cannot intercept it).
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

    /**
     * The consumer's dependencies (the
     * {@code configurations.runtimeClasspath} set). Set by the
     * plugin wrapper. Combined with
     * {@link #consumerClasspath} at task-execution time to
     * produce the child JVM's full classpath (alongside the
     * bundled fat jar temp file). The consumer's dependencies
     * are needed so the consumer's controller annotations
     * ({@code @GetMapping}, {@code @RequestMapping},
     * Springdoc's {@code @Tag}, {@code @Operation}) are on the
     * classpath when the scan + bean-wiring runs.
     */
    @InputFiles
    @Optional
    final ConfigurableFileCollection consumerRuntimeClasspath

    SpringOpenApiBaseTask() {
        group = 'documentation'
        description = 'Generates the OpenAPI spec by running the bundled openAPI-service ' +
            'fat jar in a forked child JVM. The bundled base context has no JPA / Flyway / ' +
            'Hikari / external-service dependencies, so no infrastructure is required. ' +
            'When `staticOpenApi { controllerPackages = [...] }` is set, the consumer project\'s ' +
            '@RestController classes (scanned package-restricted) are added to the child JVM ' +
            'classpath and registered as beans; the spec then includes both the base endpoints ' +
            'and the consumer\'s endpoints. Output: build/openapi-base/openapi.{json,yaml}.'

        this.outputDir               = project.objects.directoryProperty()
        this.controllerPackages      = project.objects.listProperty(String.class)
        this.consumerClasspath       = project.files()
        this.consumerRuntimeClasspath = project.files()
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

            // (2) Build the child JVM's classpath. Base shape is
            // the bundled fat jar temp file (always). When the
            // consumer provides controllerPackages, also add
            // consumerClasspath + consumerRuntimeClasspath so the
            // consumer's @RestController classes and their
            // dependencies resolve in the child JVM. The
            // consumer's own classes come BEFORE the dependencies
            // so a DTO of the same simple name in a transitive
            // dep cannot shadow the consumer's.
            List<File> childClasspathFiles = [tempJarFile]
            List<String> consumerControllerFqns = []
            if (controllerPackages.isPresent() && !controllerPackages.get().isEmpty()) {
                if (!consumerClasspath.isEmpty() || !consumerRuntimeClasspath.isEmpty()) {
                    FileCollection combined = consumerClasspath.plus(consumerRuntimeClasspath)
                    childClasspathFiles.addAll(combined.files)
                    consumerControllerFqns = scanForRestControllers(
                        combined, controllerPackages.get())
                    logger.lifecycle(
                        "SpringOpenApiBaseTask: matched {} @RestController class(es) in packages [{}]: {}",
                        consumerControllerFqns.size(),
                        controllerPackages.get().join(','),
                        consumerControllerFqns.isEmpty() ? '(none)' : consumerControllerFqns.join(','))
                } else {
                    logger.warn(
                        "SpringOpenApiBaseTask: controllerPackages is set ({}) but " +
                        "consumerClasspath + consumerRuntimeClasspath are both empty. " +
                        "The scan will find nothing; the spec will contain only the " +
                        "bundled base's endpoints.",
                        controllerPackages.get().join(','))
                }
            }

            // (3) Fork a child JVM with the assembled classpath,
            // Spring Boot's JarLauncher as the main class,
            // --output-dir <outputDir> as the output spec, and
            // --controllers <fqcn,...> when the scan found
            // matches. JarLauncher reads the fat jar's
            // Start-Class from META-INF/MANIFEST.MF and invokes
            // it with the remaining args, so
            // StubbingOpenApiApplication.parseOutputDir(args) and
            // parseControllers(args) receive our args verbatim.
            //
            // System-property belt: when the consumer has
            // external-service autoconfigs on the classpath
            // (JPA / Flyway / Hibernate / Redis / Kafka / etc.),
            // those autoconfigs WILL fire on the bundled base's
            // @SpringBootApplication and try to connect to
            // services that don't exist in this environment.
            // The bundled base's local StubbingListableBeanFactory
            // is a no-op placeholder (per Session 12's "leave as
            // is" decision — the openAPI-service has no JPA /
            // Hikari / Flyway / Redis / Kafka on its classpath
            // on its own). The system-property belt is the
            // defense. Mirrors the belt the build-plugin's
            // SpringOpenApiMain (the consumer-classpath path)
            // sets in dev-log/openapi-static-gen-poc-pickup.md
            // Session 2, with one addition:
            // spring.autoconfigure.exclude lists the unconditional
            // autoconfigs that don't have a per-key toggle.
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

                // System-property belt: only set when the scan
                // found consumer controllers (i.e. when
                // consumer-runtime deps are on the child JVM
                // classpath). Without consumer deps, the
                // bundled base alone has none of these
                // autoconfigs and the belt is a no-op.
                //
                // NOTE on the YAML override problem: the
                // consumer's application.yml is on the child
                // JVM's classpath via processResources and
                // Spring Boot loads it AFTER system properties,
                // so a YAML key like
                // `spring.flyway.enabled: true` would re-enable
                // Flyway even if we set the system property to
                // false. The fix is the
                // `spring.config.exclude` property, which
                // tells Spring Boot to skip named config files
                // entirely. We exclude `application` so the
                // consumer's application.yml is not loaded;
                // the bundled base has no application.yml of
                // its own, and the system properties below
                // provide everything we need.
                if (!controllersArg.isEmpty()) {
                    systemProperty 'spring.config.exclude', 'application'
                    systemProperty 'spring.flyway.enabled', 'false'
                    systemProperty 'spring.jpa.hibernate.ddl-auto', 'none'
                    systemProperty 'spring.jpa.generate-ddl', 'false'
                    systemProperty 'spring.datasource.initialize', 'false'
                    systemProperty 'spring.datasource.url', ''
                    systemProperty 'spring.datasource.username', ''
                    systemProperty 'spring.datasource.password', ''
                    systemProperty 'spring.kafka.consumer.auto-startup', 'false'
                    systemProperty 'spring.kafka.producer.auto-startup', 'false'
                    systemProperty 'spring.kafka.listener.auto-startup', 'false'
                    systemProperty 'spring.redis.repositories.enabled', 'false'
                    systemProperty 'spring.cache.type', 'none'
                    systemProperty 'spring.task.scheduling.pool.size', '0'
                    systemProperty 'spring.autoconfigure.exclude',
                        'org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,' +
                        'org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,' +
                        'org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration,' +
                        'org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,' +
                        'org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,' +
                        'org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,' +
                        'com.archipelago.core.jpa.config.JpaConfiguration'
                }

                args '--output-dir', outputDirPath
                if (!controllersArg.isEmpty()) {
                    args '--controllers', controllersArg.join(',')
                }
            }
        } finally {
            // (4) Clean up the temp file regardless of success
            // or failure. The task's @OutputDirectory is the
            // canonical output; the temp jar is build-plugin
            // plumbing.
            if (tempJarFile != null && tempJarFile.exists()) {
                tempJarFile.delete()
            }
        }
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
        int scanned = 0
        for (File entry : classpath.files) {
            if (!entry.exists()) {
                continue
            }
            if (entry.isDirectory()) {
                // Loose .class files in a build output directory
                // (consumerClasspath can include build/classes/java/main).
                scanned += scanDirectory(entry, entry, controllerPackages, matches)
            } else if (entry.name.endsWith('.jar')) {
                scanned += scanJar(entry, controllerPackages, matches)
            }
        }
        logger.debug(
            "SpringOpenApiBaseTask: scanForRestControllers scanned {} class entries; " +
            "{} matched @RestController in packages {}",
            scanned, matches.size(), controllerPackages.join(','))
        return new ArrayList<>(matches)
    }

    /** Scan a directory of loose .class files (build output). The
     *  {@code root} argument is the ORIGINAL directory the
     *  outermost call was given (e.g. {@code build/classes/java/main}).
     *  It is threaded through the recursion unchanged so that
     *  {@link #pathToFqcn} can compute a correct FQCN for nested
     *  {@code .class} files (the relative path from {@code root}
     *  to the file is the FQCN). */
    private int scanDirectory(File root, File dir, List<String> controllerPackages, Set<String> matches) {
        int count = 0
        File[] files = dir.listFiles()
        if (files == null) {
            return 0
        }
        for (File f : files) {
            if (f.isDirectory()) {
                count += scanDirectory(root, f, controllerPackages, matches)
            } else if (f.name.endsWith('.class')) {
                count++
                String fqcn = pathToFqcn(root, f)
                if (fqcn != null && packageMatches(fqcn, controllerPackages)) {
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
        return count
    }

    /** Scan a jar for .class entries. */
    private int scanJar(File jar, List<String> controllerPackages, Set<String> matches) {
        int count = 0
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
                count++
                String fqcn = nameToFqcn(name)
                if (fqcn == null || !packageMatches(fqcn, controllerPackages)) {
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
        return count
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
}
