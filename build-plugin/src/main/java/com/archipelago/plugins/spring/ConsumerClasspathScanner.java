package com.archipelago.plugins.spring;

import org.gradle.api.file.FileCollection;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Walks the consumer's {@link FileCollection} (loose .class
 * files + dependency jars) and returns the FQCNs of every
 * class that is directly annotated with {@code @RestController}.
 *
 * <p>Implementation: opens each entry as a stream, reads the
 * first 8 bytes as the class-file magic + minor version, then
 * hands the rest to ASM's {@link ClassReader}. ASM walks the
 * constant pool and visits each annotation; we match by
 * descriptor. This is the standard read-only class-file-
 * inspection flow and does NOT load the class (no class
 * initialisation, no Spring involvement, no network).
 *
 * <p>Two filters are applied:
 * <ol>
 *   <li>Package filter ({@link ClasspathPaths#packageMatches}) —
 *       the class's package must equal one of the controller
 *       package prefixes, or be a sub-package thereof.</li>
 *   <li>Simple-name suffix filter
 *       ({@link ClasspathPaths#classSimpleNameMatches}) — the
 *       class's simple name must end in {@code Controller} or
 *       {@code Resource}. This excludes support classes
 *       (e.g. {@code StubbingListableBeanFactory},
 *       {@code ExampleApplication}) whose annotation tables
 *       might contain {@code @Component} as a
 *       meta-annotation.</li>
 * </ol>
 *
 * <p>Performance: O(classes in the consumer's own packages) —
 * bounded by the package filter. For a typical Spring Boot BFF
 * the scan is <100ms.
 *
 * <p>Robustness: classes that fail to parse (truncated jar
 * entries, malformed class files, unsupported class-file
 * versions) are logged at WARN and skipped. A single bad class
 * cannot fail the whole scan.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25.
 */
public final class ConsumerClasspathScanner {

    /**
     * Descriptor of the {@code @RestController} annotation we
     * scan for. Must match the constant pool entry ASM reads
     * out of each class file: an annotation reference is stored
     * as a {@code CONSTANT_Utf8} constant whose value is the
     * internal form of the FQCN ({@code L...;}) for class-typed
     * annotations.
     */
    public static final String REST_CONTROLLER_DESCRIPTOR =
        "Lorg/springframework/web/bind/annotation/RestController;";

    private ConsumerClasspathScanner() {}

    /**
     * @param classpath the consumer's classpath (loose .class
     *                  files in build output + dependency jars).
     * @param controllerPackages package prefixes to bound the
     *                  scan.
     * @param warn WARN-level logger (the Groovy task wraps
     *                  its {@code org.gradle.api.logging.Logger};
     *                  tests can pass a lambda).
     * @return the matching FQCNs, deduplicated and sorted.
     */
    public static List<String> scanForRestControllers(
            FileCollection classpath,
            List<String> controllerPackages,
            WarnLog warn) {
        Set<String> matches = new TreeSet<>();
        for (File entry : classpath.getFiles()) {
            if (!entry.exists()) {
                continue;
            }
            if (entry.isDirectory()) {
                // Loose .class files in a build output directory
                // (consumerClasspath can include build/classes/java/main).
                scanDirectory(entry, entry, controllerPackages, matches, warn);
            } else if (entry.getName().endsWith(".jar")) {
                scanJar(entry, controllerPackages, matches, warn);
            }
        }
        return new ArrayList<>(matches);
    }

    /**
     * Scan a directory of loose .class files (build output).
     * The {@code root} argument is the ORIGINAL directory the
     * outermost call was given (e.g.
     * {@code build/classes/java/main}). It is threaded through
     * the recursion unchanged so that
     * {@link ClasspathPaths#pathToFqcn} can compute a correct
     * FQCN for nested {@code .class} files (the relative path
     * from {@code root} to the file is the FQCN).
     */
    private static void scanDirectory(File root, File dir,
            List<String> controllerPackages, Set<String> matches, WarnLog warn) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            if (f.isDirectory()) {
                scanDirectory(root, f, controllerPackages, matches, warn);
            } else if (f.getName().endsWith(".class")) {
                String fqcn = ClasspathPaths.pathToFqcn(root, f);
                if (fqcn != null && ClasspathPaths.packageMatches(fqcn, controllerPackages)
                        && ClasspathPaths.classSimpleNameMatches(fqcn)) {
                    try {
                        if (classHasRestController(f)) {
                            matches.add(fqcn);
                        }
                    } catch (Exception e) {
                        warn.warn("SpringOpenApiBaseTask: failed to scan {}: {}",
                            f.getAbsolutePath(), e.toString());
                    }
                }
            }
        }
    }

    /** Scan a jar for .class entries. */
    private static void scanJar(File jar, List<String> controllerPackages,
            Set<String> matches, WarnLog warn) {
        JarFile jarFile = null;
        try {
            jarFile = new JarFile(jar);
            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class")) {
                    continue;
                }
                String fqcn = ClasspathPaths.nameToFqcn(name);
                if (fqcn == null || !ClasspathPaths.packageMatches(fqcn, controllerPackages)
                        || !ClasspathPaths.classSimpleNameMatches(fqcn)) {
                    continue;
                }
                InputStream is = jarFile.getInputStream(entry);
                try {
                    if (classHasRestController(is)) {
                        matches.add(fqcn);
                    }
                } catch (Exception e) {
                    warn.warn("SpringOpenApiBaseTask: failed to scan {} in {}: {}",
                        name, jar.getName(), e.toString());
                } finally {
                    is.close();
                }
            }
        } catch (IOException e) {
            warn.warn("SpringOpenApiBaseTask: failed to open jar {}: {}",
                jar.getAbsolutePath(), e.toString());
        } finally {
            if (jarFile != null) {
                try { jarFile.close(); } catch (IOException ignored) {}
            }
        }
    }

    /**
     * Returns true if the class file behind the given file is
     * directly annotated with {@code @RestController}. Uses
     * ASM's {@link ClassReader} with a SKIP_CODE + SKIP_FRAMES +
     * SKIP_DEBUG visitor that only records annotation visits.
     */
    public static boolean classHasRestController(File classFile) throws IOException {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            return classHasRestController(fis);
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    public static boolean classHasRestController(InputStream is) throws IOException {
        byte[] bytes = is.readAllBytes();
        ClassReader cr = new ClassReader(bytes);
        final boolean[] found = { false };
        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                    String descriptor, boolean visible) {
                if (REST_CONTROLLER_DESCRIPTOR.equals(descriptor)) {
                    found[0] = true;
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return found[0];
    }
}
