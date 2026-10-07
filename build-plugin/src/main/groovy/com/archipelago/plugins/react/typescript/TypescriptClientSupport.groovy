package com.archipelago.plugins.react.typescript

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import org.gradle.api.Project

import java.io.IOException

/** Shared wiring for archipelago.react-typescript-client. */
class TypescriptClientSupport {

    static final List<String> VALID_MODES = [
        'types',
        'types+fetch-client',
        'types+fetch-client+react-query',
    ]

    static final String OPENAPI_FETCH_VERSION = '^0.13.0'
    static final String OPENAPI_REACT_QUERY_VERSION = '^0.5.0'
    static final String TANSTACK_REACT_QUERY_VERSION = '^5.59.0'


    TypescriptClientConfig configure(Project project,
                                     TypescriptClientExtension ext) {
        // Specs are now fully explicit — no implicit synthesis from
        // a sibling BFF. Consumers must declare every spec they
        // consume via `tsClient { specs { spec('name') { ... } } }`
        // and supply the upstream Gradle producer
        // (`producerProject` + `producerTask`) so the plugin can
        // wire `generateTsClient.dependsOn` correctly. See
        // dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md
        // for the rationale and migration notes.
        def mode = ext.mode ?: 'types+fetch-client+react-query'
        if (!VALID_MODES.contains(mode)) {
            throw new IllegalArgumentException(
                "archipelago.react-typescript-client: invalid mode " +
                "'${mode}'. Valid: ${VALID_MODES}")
        }
        if (ext.outputDir == null) {
            ext.outputDir = new File(project.projectDir,
                'src/api/generated')
        }
        def runtimeDeps = ['openapi-fetch: ' + OPENAPI_FETCH_VERSION]
        if (mode == 'types+fetch-client+react-query') {
            runtimeDeps << 'openapi-react-query: ' + OPENAPI_REACT_QUERY_VERSION
            runtimeDeps << '@tanstack/react-query: ' + TANSTACK_REACT_QUERY_VERSION
        }
        return new TypescriptClientConfig(
            specs: ext.specs,
            outputDir: ext.outputDir,
            mode: mode,
            runtimeDependencies: runtimeDeps,
        )
    }

    private static final String PACKAGE_JSON_REL = 'package.json'
    private static final String GITIGNORE_REL = '.gitignore'
    private static final String GITKEEP_FILE = '.gitkeep'

    /**
     * Sentinel comment marking an auto-managed {@code .gitignore}
     * addendum. The idempotency check looks for this exact line
     * so re-runs do not duplicate the rule.
     */
    static final String GITIGNORE_MARKER =
        '# archipelago.react-typescript-client — auto-managed'
    /** Header written above the ignore rule (one-time, on first apply). */
    static final String GITIGNORE_HEADER =
        '# archipelago.react-typescript-client — auto-managed'

    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(SerializationFeature.INDENT_OUTPUT)

    /**
     * Idempotently maintain the consumer's {@code .gitignore} so
     * the generated SDK tree is ignored by default while the
     * {@code .gitkeep} placeholder remains tracked. Skipped when
     * the project has no {@code .gitignore} (we never create
     * one — absence is a signal the consumer wants nothing
     * auto-managed).
     *
     * <p>Idempotency rules:
     * <ol>
     *   <li>If the {@link #GITIGNORE_MARKER} sentinel is present,
     *       the addendum is already ours — no-op.</li>
     *   <li>If the rule for the resolved relative output dir is
     *       already in the file (regardless of who wrote it),
     *       append only the sentinel + a "(already present)"
     *       note. The next run no-ops on rule (1).</li>
     *   <li>Otherwise append the full block (sentinel + ignore
     *       rule + carve-out), terminated by a blank line.</li>
     * </ol>
     *
     * <p>Also ensures {@code <outputDir>/.gitkeep} exists on
     * disk so the carve-out is meaningful; re-creates it if a
     * prior {@code cleanTsClient} wiped the directory tree.
     */
    static void ensureGitignore(Project project, File outputDir) {
        def projectDir = project.projectDir
        def gitignoreFile = new File(projectDir, GITIGNORE_REL)
        if (!gitignoreFile.exists()) {
            // No .gitignore — the consumer has opted out of
            // auto-management. Still create the .gitkeep so the
            // generated tree's directory is tracked once a
            // consumer .gitignore does appear.
            ensureGitkeep(outputDir)
            return
        }
        def existing = gitignoreFile.text
        if (existing.contains(GITIGNORE_MARKER)) {
            // Already auto-managed — re-create .gitkeep only
            // (cleanTsClient may have wiped it).
            ensureGitkeep(outputDir)
            return
        }
        def relOutputDir = computeRelPath(projectDir, outputDir)
            ?: outputDir.absolutePath
        def ignoreRule = relOutputDir + '/'
        def keepRule = '!' + relOutputDir + '/' + GITKEEP_FILE
        def ruleAlreadyPresent = existing.lines()
            .any { it.trim() == ignoreRule }
        StringBuilder addendum = new StringBuilder()
        if (!existing.endsWith('\n')) {
            addendum.append('\n')
        }
        addendum.append('\n') // blank separator line
        if (ruleAlreadyPresent) {
            // Consumer (or a previous manual edit) already has
            // the rule. Append only the sentinel so future runs
            // no-op on rule (1) of the idempotency contract.
            addendum.append(GITIGNORE_HEADER).append(' (already present)').append('\n')
            addendum.append(GITIGNORE_MARKER).append('\n')
        } else {
            addendum.append(GITIGNORE_HEADER).append('\n')
            addendum.append(GITIGNORE_MARKER).append('\n')
            addendum.append(ignoreRule).append('\n')
            addendum.append(keepRule).append('\n')
        }
        gitignoreFile.text = existing + addendum.toString()
        project.logger.lifecycle(
            "archipelago.react-typescript-client: patched " +
            "${GITIGNORE_REL} for output dir '${relOutputDir}'")
        ensureGitkeep(outputDir)
    }

    /** Create {@code <outputDir>/.gitkeep} if absent. Idempotent.
     *  Also ensures {@code outputDir} exists on disk. */
    static void ensureGitkeep(File outputDir) {
        if (!outputDir.exists()) {
            outputDir.mkdirs()
        }
        def gitkeep = new File(outputDir, GITKEEP_FILE)
        if (!gitkeep.exists()) {
            gitkeep.text = ''
        }
    }

    /**
     * Wipe {@code outputDir} (deleting the entire tree) and
     * re-create the {@code .gitkeep} placeholder so the
     * directory remains tracked by git. Idempotent. Wired to
     * the {@code cleanTsClient} task's {@code doLast} body and
     * invoked by tests via direct call (avoiding
     * {@code Task.execute()}, which is not part of the public
     * API in recent Gradle versions).
     */
    static void wipeOutputDir(File outputDir) {
        if (outputDir.exists()) {
            outputDir.deleteDir()
        }
        ensureGitkeep(outputDir)
    }

    /** Best-effort relative-path computation from {@code base} to
     *  {@code target}. Returns null when {@code target} is not
     *  under {@code base} (caller should fall back to the absolute
     *  path). */
    private static String computeRelPath(File base, File target) {
        try {
            def basePath = base.canonicalFile.toPath()
            def targetPath = target.canonicalFile.toPath()
            if (!targetPath.startsWith(basePath)) return null
            return basePath.relativize(targetPath).toString()
        } catch (IOException ignored) {
            return null
        }
    }

    static void patchPackageJson(Project project,
                                 TypescriptClientConfig config) {
        if (config.specs.isEmpty()) return
        def pkgFile = new File(project.projectDir, PACKAGE_JSON_REL)
        if (!pkgFile.exists()) {
            throw new IllegalStateException(
                "archipelago.react-typescript-client: ${pkgFile.path} " +
                "not found. The plugin expects a Vite + pnpm-style " +
                "consumer with a package.json at the project root.")
        }
        def pkg = JSON.readValue(pkgFile, Map)
        def deps = (pkg.dependencies as Map<String, String>) ?: [:]
        def changed = false
        config.runtimeDependencies.each { entry ->
            def parts = entry.split(':', 2)
            def name = parts[0].trim()
            def version = parts[1].trim()
            if (deps[name] != version) {
                deps[name] = version
                changed = true
            }
        }
        def devDeps = (pkg.devDependencies as Map<String, String>) ?: [:]
        ['@hey-api/openapi-ts', '@hey-api/client-fetch',
         '@hey-api/tanstack-query'].each { heyDep ->
            if (devDeps.containsKey(heyDep)) {
                devDeps.remove(heyDep)
                changed = true
            }
        }
        if (!changed) return
        pkg.dependencies = deps
        pkg.devDependencies = devDeps
        pkgFile.text = JSON.writeValueAsString(pkg) + '\n'
        project.logger.lifecycle(
            "archipelago.react-typescript-client: patched " +
            "${pkgFile.name} with runtime dependencies " +
            "${config.runtimeDependencies}")
    }
}

