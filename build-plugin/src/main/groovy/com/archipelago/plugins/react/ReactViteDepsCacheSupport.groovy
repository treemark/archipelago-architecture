package com.archipelago.plugins.react

import java.io.File

/**
 * Shared helpers for wiping Vite's pre-bundle cache.
 *
 * <p>Vite stores its dep pre-bundle outputs in
 * {@code <projectDir>/node_modules/.vite/deps/}. Each
 * pre-bundled dep file is served with a version-pinned URL
 * ({@code ?v=<browserHash>}) sourced from
 * {@code .vite/deps/_metadata.json}. When the consumer's
 * {@code pnpm-lock.yaml} changes between Vite restarts,
 * an in-flight chunk can hold a stale slot name (e.g.
 * {@code _jsx37}) that no longer maps to anything in the
 * new metadata — surfacing on the host SPA as
 * {@code TypeError: _jsx37 is not a function} at the very
 * first render through a Module Federation boundary.
 *
 * <p>Wiping the contents of {@code .vite/deps/} forces Vite
 * to rebuild the pre-bundle graph from a clean state on the
 * next dev-server start. Idempotent by design — mirrors the
 * {@link com.archipelago.plugins.react.typescript.TypescriptClientSupport#wipeOutputDir}
 * shape used by {@code archipelago.react-typescript-client}'s
 * {@code cleanTsClient} task. Wired to {@code cleanViteDepsCache}
 * from {@link ReactContainerPlugin} and {@link ReactLibPlugin}.
 *
 * <p>Scope note: this helper touches ONLY
 * {@code .vite/deps/}. Sibling {@code .vite/} subdirectories
 * (e.g. {@code .vite/dev/}, present in newer Vite versions)
 * are NOT touched; the federation-fix concern is scoped to
 * the pre-bundle cache, and broader cache policy belongs to a
 * separate session if needed.
 */
class ReactViteDepsCacheSupport {

    private static final String NODE_MODULES = 'node_modules'
    private static final String VITE_DIR = '.vite'
    private static final String VITE_DEPS_DIR = 'deps'

    /**
     * Wipe the CONTENTS of
     * {@code <projectDir>/node_modules/.vite/deps/} — chunk
     * files, the optimized-dep pre-bundle files,
     * {@code _metadata.json}, and the {@code package.json}
     * Vite writes into the deps dir. The {@code deps/}
     * directory itself is preserved so Vite does not need to
     * re-mkdir on the next dev-server start.
     *
     * <p>Idempotent. Missing {@code node_modules/},
     * {@code .vite/}, or {@code deps/} are no-ops. Missing
     * {@code projectDir} is a no-op (defensive — guards
     * against misuse from tests).
     *
     * @param projectDir the Gradle project's directory
     *                   (typically {@code project.projectDir}).
     */
    static void wipeViteDepsContents(File projectDir) {
        if (projectDir == null) {
            return
        }
        def depsDir = new File(
            new File(new File(projectDir, NODE_MODULES), VITE_DIR),
            VITE_DEPS_DIR)
        if (!depsDir.exists() || !depsDir.isDirectory()) {
            return
        }
        def entries = depsDir.listFiles()
        if (entries == null) {
            return
        }
        entries.each { File entry ->
            if (entry == null) {
                return
            }
            if (entry.isDirectory()) {
                // deleteDir() is Groovy's built-in recursive
                // delete on File; on a Java 8+ JVM backed by
                // Files.delete() it is robust to non-empty
                // subtrees (Vite's deps/ normally contains
                // only flat files, but versbose defensiveness
                // costs nothing).
                entry.deleteDir()
            } else {
                entry.delete()
            }
        }
    }
}