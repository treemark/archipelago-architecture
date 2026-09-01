package com.archipelago.plugins.spring;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Read-only "is this FQCN loadable by the child JVM?" probe
 * over the bundled Spring Boot fat jar's classpath. Used by
 * {@code SpringOpenApiBaseTask.generate} to skip emitting
 * a synthetic stub for types the child JVM already has on
 * its classpath (framework types like
 * {@code org.springframework.http.ResponseEntity} that the
 * BFS closure walker visits as DTO / superclass refs, but
 * whose real .class file lives in the bundled fat jar's
 * {@code BOOT-INF/lib/}).
 *
 * <p>Session 34 (revised after the production run hit the
 * Spring Boot 3.4 {@code JarUrlConnection.<clinit>}
 * "unknown protocol: nested" failure in the long-lived
 * Gradle daemon worker — see the dev-log file for the
 * full diagnosis): build a plain {@link URLClassLoader}
 * over the bundled fat jar's {@code BOOT-INF/lib/*.jar}
 * entries, each extracted to a per-instance temp file.
 * The standard {@code URLClassLoader} consumes standard
 * {@code file:} URLs without going through Spring Boot's
 * {@code LaunchedClassLoader} / {@code JarUrlConnection}
 * machinery, so no {@code Handlers.register()} dance is
 * required and no {@code nested:} protocol handler is
 * needed.
 *
 * <p>Extracted temp files are registered for
 * {@link File#deleteOnExit()} (the session 32
 * {@code ClasspathPaths.findClassFile} jar-branch pattern)
 * so the JVM cleans them up on shutdown. The leak is
 * bounded to the JVM's lifetime.
 *
 * <p>Lookups are cached per-instance for the second+ call
 * on the same FQCN. The BFS closure walker visits every
 * ref once and would re-hit the loader for the same FQCN
 * across multiple DTOs; the cache keeps the per-entry
 * emission loop O(1) per FQCN.
 *
 * <p>Thread-safety: not thread-safe. The Groovy task
 * invokes {@link #isOnClasspath} serially from a single
 * thread.
 */
public final class ChildJvmClasspath implements AutoCloseable {

    private final URLClassLoader loader;
    private final JarFile bundledJar;
    private final Set<String> positiveCache = new HashSet<>();
    private int lookupCount;
    private boolean closed;

    /**
     * Open the bundled fat jar with a standard
     * {@link JarFile}, extract every {@code BOOT-INF/lib/}
     * entry that ends in {@code .jar} to a per-instance
     * temp file (with {@code deleteOnExit()}), and build a
     * {@link URLClassLoader} over the extracted file URLs.
     *
     * @throws IOException if the file is missing or any
     *     extraction fails.
     */
    public ChildJvmClasspath(File bundledJarFile) throws IOException {
        if (bundledJarFile == null || !bundledJarFile.isFile()) {
            throw new IOException(
                "ChildJvmClasspath: bundled jar file is missing: "
                + bundledJarFile);
        }
        this.bundledJar = new JarFile(bundledJarFile);
        Set<URL> extractedUrls = new HashSet<>();
        try {
            Enumeration<JarEntry> entries = this.bundledJar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (!name.startsWith("BOOT-INF/lib/")
                        || !name.endsWith(".jar")) {
                    continue;
                }
                File tmp = extractToTempFile(name);
                extractedUrls.add(tmp.toURI().toURL());
            }
        } catch (IOException e) {
            try { this.bundledJar.close(); } catch (IOException ignored) {}
            throw new IOException(
                "ChildJvmClasspath: failed to enumerate / extract "
                + "BOOT-INF/lib entries from " + bundledJarFile
                + ": " + e, e);
        }
        this.loader = new URLClassLoader(
            extractedUrls.toArray(new URL[0]),
            ChildJvmClasspath.class.getClassLoader());
    }

    /**
     * Extract a single entry from the bundled fat jar to
     * a per-instance temp file and register it for
     * {@link File#deleteOnExit()}. Mirrors the session 32
     * pattern in {@code ClasspathPaths.findClassFile}'s
     * jar branch.
     */
    private File extractToTempFile(String entryName) throws IOException {
        File tmp = File.createTempFile(
            "openapi-child-jvm-classpath-", ".jar");
        // Session 32 pattern: deleteOnExit() bounds the
        // temp-file leak to the JVM's lifetime.
        tmp.deleteOnExit();
        try (InputStream is = this.bundledJar.getInputStream(
                this.bundledJar.getEntry(entryName));
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        return tmp;
    }

    /**
     * True if {@code fqcn} (dot-separated) is on the
     * child JVM's classpath as a class file. Returns
     * false for {@code null} or empty input.
     *
     * <p>Uses {@link ClassLoader#getResource(String)} (a
     * structural resource lookup) rather than
     * {@link ClassLoader#loadClass(String)} (which would
     * trigger static initialisers). The resource path is
     * {@code fqcn.replace('.', '/') + ".class"}; positive
     * results are cached for the lifetime of this
     * {@code ChildJvmClasspath} instance.
     */
    public boolean isOnClasspath(String fqcn) {
        if (closed) {
            throw new IllegalStateException(
                "ChildJvmClasspath is closed");
        }
        if (fqcn == null || fqcn.isEmpty()) {
            return false;
        }
        lookupCount++;
        if (positiveCache.contains(fqcn)) {
            return true;
        }
        String resourceName = fqcn.replace('.', '/') + ".class";
        URL resource = loader.getResource(resourceName);
        if (resource != null) {
            positiveCache.add(fqcn);
            return true;
        }
        return false;
    }

    /**
     * Number of {@link #isOnClasspath} calls made on
     * this instance (cache misses + cache hits; not the
     * number of {@link ClassLoader#getResource} lookups
     * the underlying loader performed).
     *
     * <p>Exposed for the session 34 white-box test
     * ({@code ChildJvmClasspathTest.isOnClasspath_isCachedAcrossCalls}),
     * mirroring the session 32
     * {@code walkRegistersDeleteOnExitForJarExtractedFiles}
     * source-level-guard pattern.
     */
    public int lookupCount() {
        return lookupCount;
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        try {
            loader.close();
        } catch (IOException ignored) {
            // best-effort
        } finally {
            bundledJar.close();
        }
    }
}