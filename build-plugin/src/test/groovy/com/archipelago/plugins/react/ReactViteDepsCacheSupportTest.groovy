package com.archipelago.plugins.react

import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link ReactViteDepsCacheSupport}.
 *
 * <p>Mirrors the shape of
 * {@link com.archipelago.plugins.react.typescript.TypescriptClientSupportTest}
 * — the tests invoke the static helper directly because
 * {@code Task.execute()} is not part of Gradle's public API
 * in recent versions, so the higher-level
 * {@code cleanViteDepsCache} task is exercised in
 * {@link ReactContainerPluginTest} and {@link ReactLibPluginTest}
 * via the {@code doLast} body call rather than via
 * {@code Task.execute()}.
 *
 * <p>Session G (2026-10-19) introduced this helper to make
 * {@code ./gradlew clean} wipe Vite's pre-bundle cache
 * ({@code node_modules/.vite/deps/}) so a stale slot like
 * {@code _jsx37} doesn't fall in after a lockfile change.
 */
class ReactViteDepsCacheSupportTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    File projectDir
    File depsDir
    File viteDir

    @Before
    void setUp() {
        projectDir = tmp.newFolder('react-ui')
        viteDir = new File(projectDir, 'node_modules/.vite')
        depsDir = new File(viteDir, 'deps')
    }

    /**
     * Pre-populate the deps directory with a realistic chunk
     * layout (one chunk file, the pre-bundled react.js
     * facade, the `_metadata.json`, and the deps-local
     * `package.json`). Helps the tests verify the wipe
     * matches what Vite actually writes on disk.
     */
    private void seedRealisticDepsDir() {
        depsDir.mkdirs()
        new File(depsDir, '_metadata.json').text =
            '{"hash":"e9f79861","optimized":{}}'
        new File(depsDir, 'package.json').text =
            '{"name":"vite-deps"}'
        new File(depsDir, 'react.js').text = 'export {};'
        new File(depsDir, 'react.js.map').text = '{}'
        new File(depsDir, 'chunk-B7VAMJ3U.js').text =
            'export function jsx(){}'
    }

    @Test
    void wipeViteDepsContents_clearsAllFilesButKeepsTheDepsDirectory() {
        // Pre-condition: a seeded deps directory with the
        // realistic chunk layout.
        seedRealisticDepsDir()
        assertTrue 'precondition — _metadata.json must exist',
            new File(depsDir, '_metadata.json').exists()
        assertTrue 'precondition — react.js must exist',
            new File(depsDir, 'react.js').exists()
        assertTrue 'precondition — chunk file must exist',
            new File(depsDir, 'chunk-B7VAMJ3U.js').exists()

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        // Every seeded file is gone.
        assertFalse 'chunk file must be deleted',
            new File(depsDir, 'chunk-B7VAMJ3U.js').exists()
        assertFalse 'pre-bundled react.js must be deleted',
            new File(depsDir, 'react.js').exists()
        assertFalse 'react.js.map must be deleted',
            new File(depsDir, 'react.js.map').exists()
        assertFalse '_metadata.json must be deleted ' +
            '(it pins browserHash; stale pins are the symptom)',
            new File(depsDir, '_metadata.json').exists()
        assertFalse 'deps-local package.json must be deleted',
            new File(depsDir, 'package.json').exists()

        // The deps/ directory itself must remain (Vite does
        // not need to re-mkdir on next dev-server start).
        assertTrue 'node_modules/.vite/deps/ must remain',
            depsDir.exists()
        assertTrue 'node_modules/.vite/deps/ must remain a dir',
            depsDir.isDirectory()
        assertEquals 'deps/ must be empty after the wipe',
            0, depsDir.list().length
    }

    @Test
    void wipeViteDepsContents_isDefensiveAgainstPlainFileAtDepsPath() {
        // If something odd put a regular file at the deps
        // path, the helper should NOT recurse into it (the
        // contract is: only descends when deps is actually a
        // directory).
        def projectDirOdd = tmp.newFolder('odd')
        def fileAtDepsPath = new File(
            new File(new File(projectDirOdd, 'node_modules'), '.vite'),
            'deps')
        fileAtDepsPath.parentFile.mkdirs()
        fileAtDepsPath.text = 'not a directory'
        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDirOdd)
        assertTrue 'file at the deps path must remain untouched',
            fileAtDepsPath.exists()
    }

    @Test
    void wipeViteDepsContents_handlesNestedSubdirWithinDeps() {
        // Defensive: Vite's deps/ normally has only flat
        // files, but if a future Vite adds a nested subdir
        // (e.g. for a CSS dep), the helper must still wipe
        // its contents.
        seedRealisticDepsDir()
        def nested = new File(depsDir, 'nested')
        nested.mkdirs()
        new File(nested, 'css.js').text = 'export {};'

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        assertFalse 'nested subdir must be wiped',
            nested.exists()
        assertFalse 'file inside nested subdir must be wiped',
            new File(nested, 'css.js').exists()
        assertTrue 'top-level deps/ must remain',
            depsDir.exists()
    }

    @Test
    void wipeViteDepsContents_doesNotTouchSiblingViteSubdirs() {
        // Forward-compat scope discipline: helper only touches
        // .vite/deps/. If a future Vite adds .vite/dev/ or
        // similar, those directories are NOT affected by this
        // helper.
        seedRealisticDepsDir()
        def devDir = new File(viteDir, 'dev')
        devDir.mkdirs()
        new File(devDir, 'index.js').text = 'dev-only state'
        // Top-level `dep-cache.json` (an unlikely but
        // possible sibling file) must also survive.
        new File(viteDir, 'dep-cache.json').text = 'global'

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        assertTrue '.vite/deps/ must remain',
            depsDir.exists()
        assertTrue '.vite/dev/ sibling must survive the wipe',
            devDir.exists()
        assertTrue '.vite/dev/index.js must survive the wipe',
            new File(devDir, 'index.js').exists()
        assertTrue '.vite/dep-cache.json sibling must survive',
            new File(viteDir, 'dep-cache.json').exists()
}

@Test
    void wipeViteDepsContents_missingNodeModulesIsNoOp() {
        // Consumer's project directory exists, but pnpm
        // install has not run yet — no node_modules/. Helper
        // must not throw.
        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)
        assertFalse 'no .vite dir must be created as side effect',
            new File(projectDir, 'node_modules').exists()
    }

    @Test
    void wipeViteDepsContents_missingViteDirIsNoOp() {
        // node_modules exists but pnpm/vite has not optimised
        // anything yet — no .vite/. No-op.
        new File(projectDir, 'node_modules').mkdirs()
        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)
        assertFalse 'no .vite dir must be created as side effect',
            new File(projectDir, 'node_modules/.vite').exists()
    }

    @Test
    void wipeViteDepsContents_missingDepsDirIsNoOp() {
        // .vite/ exists but has no deps/ subdir (Vite never
        // optimised, or a sibling dev/ only). No-op.
        viteDir.mkdirs()
        new File(viteDir, 'dev').mkdirs()

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        assertTrue '.vite/dev/ must survive as side effect',
            new File(viteDir, 'dev').isDirectory()
    }

    @Test
    void wipeViteDepsContents_nullProjectDirIsNoOp() {
        // Defensive: helper guards against misuse (a null
        // projectDir would NPE on .exists()/mkdirs()). No-op.
        ReactViteDepsCacheSupport.wipeViteDepsContents(null)
    }

    @Test
    void wipeViteDepsContents_emptyDepsDirIsNoOp() {
        // Empty deps/ dir → wipe is a harmless success.
        depsDir.mkdirs()
        assertTrue 'precondition — deps/ must exist empty',
            depsDir.list().length == 0

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        assertTrue 'deps/ must still exist after empty wipe',
            depsDir.exists()
        assertEquals 'deps/ must be empty',
            0, depsDir.list().length
    }

    /**
     * Sanity: a single realistic cache (matching the actual
     * shape described in the user's Session G bug report —
     * one chunk file that uses `_jsx37`, the
     * {@code react_jsx-runtime.js} the chunk imports from
     * with an old `?v=` pin, a {@code _metadata.json} that
     * no longer matches that pin). After a wipe, ALL of
     * these are gone, including the chunk file itself.
     */
    @Test
    void wipeViteDepsContents_realisticSessionGScenario() {
        depsDir.mkdirs()
        new File(depsDir, '_metadata.json').text =
            "{\"browserHash\":\"04b6055f\"}"
        new File(depsDir, 'react_jsx-runtime.js').text =
            "// old-generation jsx-runtime facade"
        new File(depsDir, 'chunk-B7VAMJ3U.js').text =
            "// holds a stale _jsx37 reference " +
            "import { jsx as _jsx37 } from './react_jsx-runtime.js?v=04b6055f';"
        new File(depsDir, '_Users_treemark_..._deps.js').text =
            'export {};'

        ReactViteDepsCacheSupport.wipeViteDepsContents(projectDir)

        assertFalse 'stale _metadata.json (old browserHash) ' +
            'must be wiped', new File(depsDir, '_metadata.json').exists()
        assertFalse 'stale react_jsx-runtime.js (old pin) ' +
            'must be wiped', new File(depsDir, 'react_jsx-runtime.js').exists()
        assertFalse 'stale chunk-B7VAMJ3U.js (the file that ' +
            'throws _jsx37 is not a function) must be wiped',
            new File(depsDir, 'chunk-B7VAMJ3U.js').exists()
        assertTrue 'deps/ must still exist (preserved)',
            depsDir.exists()
    }
}

