package com.archipelago.plugins.react

import org.gradle.api.Project
import org.gradle.api.logging.Logger

/**
 * Shared wiring for the {@code archipelago.react-openapi-client} plugin.
 *
 * The plugin is **opt-in** — applied explicitly in the consumer's
 * {@code build.gradle} via {@code plugins { id
 * 'archipelago.react-openapi-client' }}. It is NOT auto-applied
 * by {@link ReactLibPlugin} or {@link ReactContainerPlugin}, so a
 * react module that doesn't need an API client (e.g. a
 * presentation-only library) does not pay for the wiring.
 *
 * When applied, the support class:
 *
 *   1. Resolves the consumer's spec list (one entry per BFF
 *      consumed; each carries a name, an OpenAPI spec file, and
 *      a per-spec BFF base URL).
 *   2. Auto-provisions an idempotent {@code openapi-ts.config.ts}
 *      at the consumer's project root, configured for the
 *      per-consumer {@code target} and the full multi-spec input
 *      map.
 *   3. Idempotently patches the consumer's {@code package.json}
 *      to declare the required {@code @hey-api/*} devDeps and to
 *      rewrite the {@code generate:api} npm script to invoke the
 *      new CLI with the resolved spec + config.
 *   4. Registers a {@code generateReactApiClient} task with one
 *      input file per spec, one output subdir per spec, and a
 *      dependency on {@code pnpmInstall} + the existing
 *      {@code generateApiClient} task (the latter is still
 *      registered by {@link ApiClientSupport} and wires the
 *      BFF-side spec into the consumer's pnpm-based build).
 *
 * The provisioner is intentionally a no-op when no specs are
 * declared and no sibling BFF project is detected (so a non-island
 * react module like {@code core/react} can apply this plugin
 * without crashing). The {@code generateReactApiClient} task is
 * only registered when at least one spec is resolvable.
 */
class OpenApiClientSupport {

    /**
     * Configurable target. Each value names the set of
     * {@code @hey-api/openapi-ts} plugins the consumer wants emitted.
     * The base set ({@code @hey-api/typescript},
     * {@code @hey-api/sdk}) is always on; the suffixes below toggle
     * the opt-in plugins.
     */
    static final List<String> VALID_TARGETS = [
        'fetch',
        'fetch+tanstack-query',
        'fetch+zod',
        'fetch+tanstack-query+zod'
    ]

    private static final String OPENAPI_TS_CLI = '@hey-api/openapi-ts'
    private static final String PLUGIN_TANSTACK = '@hey-api/tanstack-query'
    private static final String PLUGIN_ZOD = '@hey-api/zod'

    /**
     * Reads the {@code openapiClient { }} DSL block and applies the
     * consumer-side configuration. Returns a small DTO with the
     * resolved values for the plugin to use in the
     * {@code generateReactApiClient} task wiring.
     *
     * Specs are resolved in this order:
     *   1. Explicit entries in the {@code specs { spec(...) { } }}
     *      DSL block.
     *   2. If the list is still empty and the consumer has a
     *      sibling BFF project in the Gradle graph (via
     *      {@link ApiClientSupport#deriveBffSpecFile}), a single
     *      'default' entry is added with that spec.
     *   3. If both are empty, the returned config has an empty
     *      specs list. The plugin's no-op branch handles this.
     */
    static OpenApiClientConfig configure(Project project) {
        def ext = project.extensions.findByName('openapiClient')
        if (ext == null) {
            // Auto-create the extension with defaults so the plugin
            // works out of the box when applied without an explicit
            // DSL block. A consumer that applies the plugin but
            // never calls `openapiClient { }` ends up with an empty
            // spec list and falls into the no-op path (just like
            // core/react does today).
            ext = project.extensions.create('openapiClient', OpenApiClientExtension)
        }
        def extTyped = (OpenApiClientExtension) ext

        // Resolve the spec list. Explicit entries first; if
        // empty, try the auto-derivation from the sibling BFF
        // (the legacy single-spec path). The auto-derivation
        // also kicks in when the user provides an explicit
        // `openapiClient { }` block but no `specs { ... }` block
        // — the "works out of the box" ergonomics path documented
        // on OpenApiClientExtension (line 9-14).
        def resolvedSpecs
        if (extTyped.specs.isEmpty()) {
            // No explicit spec entries — try the BFF
            // auto-derivation. If that also fails, leave the
            // list empty and the plugin falls into the no-op
            // branch. Synthesized entries use the extension's
            // own bffBaseUrl (or the default), not a per-entry
            // override, because there are no per-entry settings
            // to override.
            def bffSpec = ApiClientSupport.deriveBffSpecFile(project)
            def bffUrl = extTyped.bffBaseUrl ?: 'http://localhost:8080'
            resolvedSpecs = bffSpec != null
                ? [new OpenApiClientExtension.SpecEntry(
                    name: 'default',
                    specFile: bffSpec,
                    bffBaseUrl: bffUrl
                )]
                : []
        } else {
            resolvedSpecs = extTyped.specs.collect { entry ->
                // Per-entry: specFile defaults to the BFF-derivation
                // helper ONLY if the spec is named 'default' AND no
                // explicit specFile was set. Other named entries
                // require an explicit specFile.
                def file = entry.specFile
                if (file == null && entry.name == 'default') {
                    file = ApiClientSupport.deriveBffSpecFile(project)
                }
                // Per-entry bffBaseUrl: entry value wins, else the
                // extension's default bffBaseUrl.
                def bffUrl = entry.bffBaseUrl
                    ?: extTyped.bffBaseUrl
                    ?: 'http://localhost:8080'
                new OpenApiClientExtension.SpecEntry(
                    name: entry.name,
                    specFile: file,
                    bffBaseUrl: bffUrl
                )
            }
        }
        // Strip entries with no resolvable specFile (e.g. a
        // named entry without an explicit specFile and no
        // auto-derivation). The plugin treats the resulting
        // empty list as a no-op.
        resolvedSpecs = resolvedSpecs.findAll { it.specFile != null }

        def outputDir = extTyped.outputDir
            ?: project.file('src/api/generated')
        def target = extTyped.target ?: 'fetch'
        if (!VALID_TARGETS.contains(target)) {
            throw new IllegalArgumentException(
                "openapiClient { target = '$target' } is not a valid value. " +
                "Valid values: ${VALID_TARGETS.join(', ')}."
            )
        }
        def bffBaseUrl = extTyped.bffBaseUrl ?: 'http://localhost:8080'
        def devDeps = devDependenciesFor(target)

        return new OpenApiClientConfig(
            specs: resolvedSpecs,
            outputDir: outputDir,
            target: target,
            bffBaseUrl: bffBaseUrl,
            devDependencies: devDeps
        )
    }

    /**
     * Returns true when the consumer has at least one resolvable
     * spec. The plugin's no-op branch returns false; the
     * {@code generateReactApiClient} task is only registered when
     * this is true.
     */
    static boolean hasAnySpec(OpenApiClientConfig config) {
        return config.specs != null && !config.specs.isEmpty()
    }

    /**
     * Returns the set of {@code @hey-api/*} devDependencies the
     * consumer needs for the given target. The base CLI is always
     * present; the opt-in plugins are added based on the target
     * suffix.
     */
    private static List<String> devDependenciesFor(String target) {
        def deps = [OPENAPI_TS_CLI]
        if (target.contains('tanstack-query')) deps << PLUGIN_TANSTACK
        if (target.contains('zod'))            deps << PLUGIN_ZOD
        return deps
    }

    /**
     * Idempotently auto-provisions the consumer's
     * {@code openapi-ts.config.ts}. If the file already exists, this
     * is a no-op (the developer's hand-tweaked config is preserved).
     * If the file is missing, a new one is written based on the
     * resolved {@code OpenApiClientConfig}. Multi-spec: the
     * generated config declares an {@code inputs: { name: '...', ... }}
     * map so {@code @hey-api/openapi-ts} emits one client per
     * spec.
     */
    static File provisionOpenApiTsConfig(
        Project project, OpenApiClientConfig config, Logger logger
    ) {
        if (!hasAnySpec(config)) {
            logger.lifecycle(
                "Archipelago react-openapi-client: no specs configured " +
                "for ${project.path} and no sibling BFF detected — " +
                "skipping openapi-ts.config.ts provisioning. " +
                "Configure the openapiClient { } DSL block or add the " +
                "BFF project to the Gradle graph."
            )
            return null
        }

        def configFile = project.file('openapi-ts.config.ts')
        if (configFile.exists()) {
            logger.lifecycle(
                "Archipelago react-openapi-client: openapi-ts.config.ts " +
                "already exists at ${configFile.path} — leaving as-is."
            )
            return configFile
        }

        // Build the per-spec relative paths for the config file.
        // @hey-api/openapi-ts supports an `inputs: { name: '...' }`
        // map (a recent addition) that emits one client per
        // entry. If the API doesn't support it, the consumer can
        // hand-edit the file post-provision; the
        // provisionOpenApiTsConfig_existingFileIsPreserved test
        // exercises that path.
        //
        // Use relativizeFromProject (the sibling-aware helper) so
        // a consumer whose BFF lives in a sibling directory gets
        // a `../spring-service/build/openapi/openapi.json` path
        // rather than the absolute path. The old descendant-only
        // helper fell through to absolute for any non-descendant
        // target; the testbed's `examples/pagination/react-ui`
        // hit that path and produced a non-portable
        // `openapi-ts.config.ts`.
        def inputsMap = config.specs.collectEntries { entry ->
            [(entry.name): relativizeFromProject(
                project.projectDir, entry.specFile
            )]
        }
        def outputRel = relativizeFromProject(
            project.projectDir, config.outputDir
        )
        def pluginList = pluginListFor(config.target)

        configFile.text = buildOpenApiTsConfigTs(inputsMap, outputRel, pluginList)
        logger.lifecycle(
            "Archipelago react-openapi-client: wrote " +
            "${project.relativePath(configFile)} (target=${config.target}, " +
            "${config.specs.size()} spec(s))."
        )
        return configFile
    }

    /**
     * Idempotently patches the consumer's {@code package.json}:
     *   1. Adds the resolved devDependencies (skips any already present).
     *   2. Rewrites the {@code generate:api} script to invoke the new
     *      CLI with the resolved spec + config. If the script already
     *      points at the new CLI, this is a no-op.
     *
     * Multi-spec note: the {@code generate:api} script uses
     * {@code openapi-ts -o <outputDir> --config ./openapi-ts.config.ts}.
     * The {@code @hey-api/openapi-ts} CLI reads the config file and
     * iterates over the {@code inputs} map itself, so a single
     * {@code generate:api} call generates all clients.
     */
    static void patchPackageJson(
        Project project, OpenApiClientConfig config, Logger logger
    ) {
        if (!hasAnySpec(config)) {
            logger.lifecycle(
                "Archipelago react-openapi-client: no specs configured " +
                "for ${project.path} and no sibling BFF detected — " +
                "skipping package.json patch."
            )
            return
        }

        def pkgFile = project.file('package.json')
        if (!pkgFile.exists()) {
            throw new IllegalStateException(
                "Archipelago react-openapi-client: no package.json at " +
                "${pkgFile.path}. The react-container or react-lib " +
                "plugin's scaffolding support should have created one " +
                "first; this is a build-plugin bug if you see it."
            )
        }

        def text = pkgFile.text
        def mutated = false

        for (String dep : config.devDependencies) {
            if (!text.contains("\"$dep\"")) {
                text = ensureDevDependency(text, dep, OPENAPI_TS_VERSION)
                mutated = true
            }
        }

        def expectedScript = "openapi-ts -o " +
            relativize(project.projectDir, config.outputDir) +
            " --config ./openapi-ts.config.ts"
        if (!text.contains(expectedScript)) {
            text = ensureGenerateApiScript(text, expectedScript)
            mutated = true
        }

        if (mutated) {
            pkgFile.text = text
            logger.lifecycle(
                "Archipelago react-openapi-client: patched " +
                "${project.relativePath(pkgFile)} (added " +
                "${config.devDependencies.size()} devDep(s), rewrote " +
                "generate:api script)."
            )
        } else {
            logger.lifecycle(
                "Archipelago react-openapi-client: ${project.relativePath(pkgFile)} " +
                "already up to date — no changes."
            )
        }
    }

    private static String ensureDevDependency(String text, String name, String version) {
        def match = text =~ /("devDependencies"\s*:\s*\{)([^{}]*)(\})/
        if (!match.find()) {
            return text
        }
        def head = match.group(1)
        def body = match.group(2)
        def tail = match.group(3)
        def insertion = body.endsWith('\n') || body.isEmpty()
            ? "    \"$name\": \"$version\"\n"
            : ",\n    \"$name\": \"$version\""
        return text.replaceFirst(
            /("devDependencies"\s*:\s*\{)([^{}]*)(\})/,
            head + body + insertion + tail
        )
    }

    private static String ensureGenerateApiScript(String text, String newScript) {
        def replaced = text.replaceFirst(
            /"generate:api"\s*:\s*"[^"]*"/,
            "\"generate:api\": \"$newScript\""
        )
        if (replaced != text) {
            return replaced
        }
        def match = text =~ /("scripts"\s*:\s*\{)([^{}]*)(\})/
        if (!match.find()) {
            return text
        }
        def head = match.group(1)
        def body = match.group(2)
        def tail = match.group(3)
        def insertion = body.endsWith('\n') || body.isEmpty()
            ? "    \"generate:api\": \"$newScript\"\n"
            : ",\n    \"generate:api\": \"$newScript\""
        return text.replaceFirst(
            /("scripts"\s*:\s*\{)([^{}]*)(\})/,
            head + body + insertion + tail
        )
    }

    /**
     * Returns a relative path from {@code baseDir} to {@code target},
     * or the absolute path string if the target is not a descendant
     * of {@code baseDir}.
     *
     * Used by the early-return branches; the cross-project
     * provisioning helpers (provisionOpenApiTsConfig +
     * patchPackageJson) prefer {@link #relativizeFromProject},
     * which handles sibling directories too.
     */
    private static String relativize(File baseDir, File target) {
        def abs = target.absolutePath
        def base = baseDir.absolutePath
        // Note: in Groovy, String.length is a method, NOT a
        // property. Use base.length() explicitly.
        if (abs.startsWith(base + File.separator)) {
            return abs.substring(base.length() + 1)
        }
        return abs
    }

    /**
     * Returns a relative path from {@code projectDir} to {@code target},
     * walking up from both to find the common ancestor. Handles the
     * common case where the BFF's {@code openapi.json} lives in a
     * sibling directory (e.g.
     * {@code examples/pagination/react-ui → ../spring-service/build/openapi/openapi.json}),
     * which the older descendant-only {@link #relativize} couldn't
     * resolve and would fall through to the absolute path on.
     *
     * Behaviour:
     * <ul>
     *   <li>If {@code target} is a descendant of {@code projectDir},
     *     returns the descendant-relative path (the common fast
     *     path).</li>
     *   <li>Otherwise, walks the split-path arrays of both
     *     {@code projectDir} and {@code target} from the root, finds
     *     the longest common prefix, and returns a
     *     {@code ../}-prefixed path that navigates from
     *     {@code projectDir} up to the common ancestor and back down
     *     to {@code target}.</li>
     *   <li>If the two paths share no common ancestor (rare for
     *     in-repo BFF specs), returns the absolute path of
     *     {@code target}.</li>
     * </ul>
     *
     * The output uses the platform-specific path separator
     * ({@link java.io.File#separator}); consumers (the
     * {@code @hey-api/openapi-ts} CLI) are happy with either, and
     * the relative path is intended for machine consumption only
     * (the developer never sees it).
     */
    static String relativizeFromProject(File projectDir, File target) {
        def abs = target.absolutePath
        def base = projectDir.absolutePath
        // Fast path: target is a descendant of projectDir.
        if (abs.startsWith(base + File.separator)) {
            return abs.substring(base.length() + 1)
        }
        // Walk the split-path arrays to find the longest common
        // prefix. Split on either separator so the helper works on
        // macOS / Linux (/) and Windows (\) without special-casing.
        // Note: Windows path entries that mix / and \ (e.g.
        // C:\Users\foo\bar) are split on / only — the Windows case
        // is rare for in-repo BFF specs, and the common-ancestor
        // fallthrough to absolute is safe.
        def baseParts   = base.split("[/\\\\]")
        def targetParts = abs.split("[/\\\\]")
        // Drop trailing empty strings (a path ending in / splits to
        // [..., ''] which would otherwise throw the common-prefix
        // walk off).
        if (baseParts.length > 0 && baseParts[-1] == '') {
            baseParts = baseParts[0..-2]
        }
        if (targetParts.length > 0 && targetParts[-1] == '') {
            targetParts = targetParts[0..-2]
        }
        // Use canonicalPath so symlinks (e.g. macOS /var →
        // /private/var) don't make the common-prefix walk fail
        // when the two paths share the same canonical root but
        // differ in their textual representation. The
        // ProjectBuilder's projectDir and the spec file's
        // absolutePath can disagree on the /var vs /private/var
        // spelling, and the resulting `common = 0` would
        // emit 12 `../`s in the testbed.
        def baseCanon   = projectDir.canonicalPath.split("[/\\\\]")
        def targetCanon = target.canonicalPath.split("[/\\\\]")
        if (baseCanon.length > 0 && baseCanon[-1] == '') {
            baseCanon = baseCanon[0..-2]
        }
        if (targetCanon.length > 0 && targetCanon[-1] == '') {
            targetCanon = targetCanon[0..-2]
        }
        int common = 0
        int minLen = Math.min(baseCanon.length, targetCanon.length)
        while (common < minLen &&
               baseCanon[common] == targetCanon[common]) {
            common++
        }
        int ups = baseCanon.length - common
        if (ups <= 0) {
            // No ancestor to walk up to, or target is above
            // projectDir. Falls through to the absolute path.
            return abs
        }
        def downs = targetCanon[common..-1].join(File.separator)
        return ('..' + File.separator) * ups + downs
    }

    private static String buildOpenApiTsConfigTs(
        Map<String, String> inputsMap, String relOutput, List<String> pluginList
    ) {
        def plugins = pluginList.collect { "    '$it'," }.join('\n')
        def inputsLines = inputsMap.collect { k, v -> "    $k: '$v'," }.join('\n')
        return """\
            import { defineConfig } from '@hey-api/openapi-ts';

            // Auto-provisioned by archipelago.react-openapi-client.
            // Edit freely; the provisioner only writes this file when
            // it does not already exist.
            export default defineConfig({
              inputs: {
            $inputsLines
              },
              output: '$relOutput',
              plugins: [
            $plugins
              ],
            });
            """.stripIndent() + '\n'
    }

    private static List<String> pluginListFor(String target) {
        def plugins = ['@hey-api/typescript', '@hey-api/sdk']
        if (target.contains('tanstack-query')) plugins << '@hey-api/tanstack-query'
        if (target.contains('zod'))            plugins << '@hey-api/zod'
        return plugins
    }

    /**
     * The version of {@code @hey-api/openapi-ts} to pin in
     * devDependencies. Pinned to a known-good release as of
     * 2026-08-17; bump via a single edit when the team needs to
     * upgrade.
     */
    static final String OPENAPI_TS_VERSION = '^0.66.0'
}
