package com.archipelago.plugins.spring;

import org.gradle.api.file.FileCollection;
import org.objectweb.asm.ClassReader;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Pure string/path utilities for the consumer-classpath scan and
 * BFS closure walk. No ASM beyond a one-shot read of the class
 * file's package header (for {@link #fqcnToInternalName} and
 * {@link #fqcnToRelativePath}); no logging, no I/O beyond reading
 * the class file and the optional jar-entry extraction in
 * {@link #findClassFile}.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25 (see
 * {@code dev-log/openapi-static-gen/openapi-static-gen-session-25-pickup.md})
 * for readability.
 */
public final class ClasspathPaths {

    private ClasspathPaths() {}

    /**
     * True if {@code fqcn}'s package equals one of the prefixes
     * or is a sub-package thereof.
     */
    public static boolean packageMatches(String fqcn, List<String> controllerPackages) {
        int dot = fqcn.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        String pkg = fqcn.substring(0, dot);
        for (String prefix : controllerPackages) {
            if (pkg.equals(prefix) || pkg.startsWith(prefix + '.')) {
                return true;
            }
        }
        return false;
    }

    /**
     * Session 17 name-suffix filter: a class is a candidate
     * controller only if its simple name ends in {@code Controller}
     * or {@code Resource}.
     */
    public static boolean classSimpleNameMatches(String fqcn) {
        int dot = fqcn.lastIndexOf('.');
        String simple = (dot < 0) ? fqcn : fqcn.substring(dot + 1);
        return simple.endsWith("Controller") || simple.endsWith("Resource");
    }

    /** Convert a loose .class file path (relative to a root) to an FQCN. */
    public static String pathToFqcn(File root, File classFile) {
        String rootPath = root.getAbsolutePath();
        String filePath = classFile.getAbsolutePath();
        if (!filePath.startsWith(rootPath)) {
            return null;
        }
        String rel = filePath.substring(rootPath.length());
        if (rel.startsWith(File.separator) || rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        String fqcn = rel.replace(File.separatorChar, '.').replace('/', '.');
        if (fqcn.endsWith(".class")) {
            fqcn = fqcn.substring(0, fqcn.length() - ".class".length());
        }
        return fqcn;
    }

    /** Convert a jar entry name (e.g. {@code com/foo/Bar.class}) to an FQCN. */
    public static String nameToFqcn(String entryName) {
        if (!entryName.endsWith(".class")) {
            return null;
        }
        String fqcn = entryName.substring(0, entryName.length() - ".class".length());
        return fqcn.replace('/', '.');
    }

    /**
     * Read a {@code .class} file's package + simple name via ASM
     * and return the path-relative form
     * {@code <package>/<SimpleName>.class}.
     */
    public static String fqcnToRelativePath(File classFile) {
        String internalName = fqcnToInternalName(classFile);
        if (internalName == null) {
            return null;
        }
        return internalName + ".class";
    }

    /**
     * Read a {@code .class} file's package + simple name via ASM
     * and return it in internal form (slashes).
     */
    public static String fqcnToInternalName(File classFile) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            final String[] internalName = { null };
            byte[] bytes = fis.readAllBytes();
            new ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    @Override
                    public void visit(int version, int access, String name,
                            String signature, String superName, String[] interfaces) {
                        internalName[0] = name;
                    }
                },
                ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
            return internalName[0];
        } catch (IOException e) {
            return null;
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    /**
     * Resolve a FQCN to a {@code .class} {@link File} within
     * the given classpath roots (loose .class files in build
     * output dirs, or dependency jars). Tries loose .class files
     * first, then jar entry lookup. Returns null if not found.
     *
     * <p>Inner-class FQCNs like
     * {@code com.archipelago.pagination.example.web.HelloController$HelloResponse}
     * map to the file
     * {@code <root>/com/archipelago/pagination/example/web/HelloController$HelloResponse.class}
     * — the {@code $} is a legal file-system char on macOS /
     * Linux. The simple-name-to-path conversion (everything after
     * the last {@code .} in the FQN) is exactly the file's simple
     * name, including the {@code $Inner} suffix.
     *
     * <p>Jar entries are extracted to a per-call temp file
     * under the system temp dir and registered for
     * {@code deleteOnExit()} so the JVM cleans them up
     * on shutdown. Pre-session-32 the files leaked forever
     * (one per jar-resolved FQCN per build); the leak is
     * now bounded to the JVM's lifetime.
     */
    public static File findClassFile(String fqcn, Iterable<File> classpathRoots) {
        int dot = fqcn.lastIndexOf('.');
        if (dot < 0) {
            return null;
        }
        StringBuilder pkgPath = new StringBuilder(fqcn.length());
        for (int i = 0; i < dot; i++) {
            char c = fqcn.charAt(i);
            pkgPath.append(c == '.' ? File.separatorChar : c);
        }
        String simpleName = fqcn.substring(dot + 1);
        String relPath = pkgPath.toString() + File.separator + simpleName + ".class";

        for (File root : classpathRoots) {
            if (!root.exists()) {
                continue;
            }
            if (root.isDirectory()) {
                File candidate = new File(root, relPath);
                if (candidate.exists()) {
                    return candidate;
                }
            } else if (root.getName().endsWith(".jar")) {
                // Loose .class files in build output is the
                // common path; jars on consumerClasspath are
                // the consumer's own dependencies, which
                // wouldn't carry the consumer's own classes
                // (those are in build/classes). We do the
                // jar lookup for robustness, but the
                // controller-package filter means the result
                // is usually null.
                try (JarFile jarFile = new JarFile(root)) {
                    String entryName = relPath.replace(File.separatorChar, '/').replace('\\', '/');
                    JarEntry entry = jarFile.getJarEntry(entryName);
                    if (entry != null) {
                        File tmp = File.createTempFile(
                            "openapi-consumer-class-", ".class");
                        // Session 32: deleteOnExit() bounds
                        // the previously-unbounded temp-file
                        // leak to the JVM's lifetime.
                        tmp.deleteOnExit();
                        try (InputStream is = jarFile.getInputStream(entry)) {
                            Files.copy(is, tmp.toPath(),
                                StandardCopyOption.REPLACE_EXISTING);
                        }
                        return tmp;
                    }
                } catch (IOException ignored) {
                    // Skip this jar; try the next root.
                }
            }
        }
        return null;
    }

    /**
     * Convenience overload for the Groovy call site that still
     * has a {@link FileCollection} (the {@code consumerClasspath}
     * task input). Delegates to the {@code List<File>} form by
     * materialising the {@code FileCollection.files} once. Kept
     * here so the Groovy task can pass the {@code FileCollection}
     * through without calling {@code .files} itself.
     */
    public static File findClassFile(String fqcn, FileCollection classpath) {
        return findClassFile(fqcn, classpath.getFiles());
    }
}