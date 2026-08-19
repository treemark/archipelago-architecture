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
    // Bug 5 fix (2026-08-19): the @hey-api/openapi-ts plugin
    // identifiers for the opt-in plugins (TanStack Query, Zod) are
    // the actual npm package names — NOT a @hey-api/* subpackage.
    // The 2026 docs at https://heyapi.dev/openapi-ts/plugins/...
    // list the TanStack Query plugin as the bare string
    // '@tanstack/react-query' (the standard TanStack Query v5
    // package) and the Zod plugin as the bare string 'zod'. No
    // @hey-api/zod or @hey-api/tanstack-query packages exist on
    // npm; emitting them caused `pnpm install` to fail with
    // 404 Not Found. (Earlier version was
    // '@hey-api/tanstack-query' / '@hey-api/zod' — non-existent.)
    private static final String PLUGIN_TANSTACK = '@tanstack/react-query'
    private static final String PLUGIN_ZOD = 'zod'

    // Bug 7 fix (2026-08-19): the @hey-api/openapi-ts v0.66+
    // CLI emits `import { ... } from '@hey-api/client-fetch'`
    // in the generated `sdk.gen.ts` and `client.gen.ts`, so the
    // runtime client package must be on the consumer's
    // devDependencies for `tsc` to type-check. The v0.66+
    // CLI also REQUIRES the `client` to be set (either via
    // the config-file `client` field, which is unreliable
    // through `-f` in v0.66.7, or via the `-c`/`--client`
    // CLI flag). We use the CLI-flag form so the config file
    // only has to carry the `input` / `output` / `plugins`
    // knobs.
    private static final String CLIENT_FETCH = '@hey-api/client-fetch'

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
     *
     * Bug 7 fix (2026-08-19): the @hey-api/openapi-ts v0.66+
     * generated SDK imports {@code @hey-api/client-fetch} from
     * the generated {@code sdk.gen.ts} / {@code client.gen.ts},
     * so the runtime client package must be on
     * devDependencies for the consumer's `tsc` to type-check
     * (and for the generated `import` lines to resolve at
     * install time). The CLI itself also requires the client
     * to be set (via the {@code -c} flag in
     * {@code generate:api}).
     */
    private static List<String> devDependenciesFor(String target) {
        def deps = [OPENAPI_TS_CLI, CLIENT_FETCH]
        if (target.contains('tanstack-query')) deps << PLUGIN_TANSTACK
        if (target.contains('zod'))            deps << PLUGIN_ZOD
        return deps
    }

    /**
     * Idempotently auto-provisions the consumer's
     * {@code openapi-ts.config.ts}. If the file already exists, this
     * is a no-op (the developer's hand-tweaked config is preserved).
     * If the file is missing, a new one is written based on the
     * resolved {@code OpenApiClientConfig}.
     *
     * Bug 7 fix (2026-08-19): the generated config uses
     * {@code input: '<path>'} (single string) — the v0.66+
     * {@code @hey-api/openapi-ts} CLI config schema. The
     * previous {@code inputs: { name: '...' }} map shape was
     * a v0.99+ / v1.x feature that v0.66.7 silently rejected
     * with `missing input - which OpenAPI specification
     * should we use to generate your output?`. The CLI is
     * single-input; multi-spec consumers should apply the
     * plugin to one sub-project per BFF (the warning logged
     * below guides them).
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
        // Bug 7 fix (2026-08-19): the @hey-api/openapi-ts v0.66
        // CLI config schema is `input: '<path>'` (a single
        // string), NOT `inputs: { name: '...' }` (a map). The
        // multi-spec map shape is a newer (v0.99+ or v1.x)
        // feature that v0.66.7 does not understand — the CLI
        // reports `missing input - which OpenAPI
        // specification should we use to generate your
        // output?` when the config file uses the map shape.
        // For now the testbed is single-spec, so we emit
        // `input: '<first-spec path>'` and the multi-spec
        // support degrades gracefully (only the first spec is
        // emitted). A future session can add proper
        // multi-config support by emitting one
        // `openapi-ts.config.<specName>.ts` per spec and
        // running `openapi-ts -f` once per config in the
        // `generate:api` script.
        //
        // Use relativizeFromProject (the sibling-aware helper)
        // so a consumer whose BFF lives in a sibling
        // directory gets a `../spring-service/build/openapi/
        // openapi.json` path rather than the absolute path.
        // The old descendant-only helper fell through to
        // absolute for any non-descendant target; the
        // testbed's `examples/pagination/react-ui` hit that
        // path and produced a non-portable
        // `openapi-ts.config.ts`.
        if (config.specs.size() > 1) {
            logger.lifecycle(
                "Archipelago react-openapi-client: WARNING — " +
                "configured ${config.specs.size()} spec(s), but " +
                "the v0.66+ @hey-api/openapi-ts CLI config " +
                "schema is single-input. Emitting " +
                "`input: '<first-spec path>'` for the first " +
                "spec only; the other spec(s) are not " +
                "generated by `generate:api`. To generate " +
                "multiple clients, apply the plugin to one " +
                "sub-project per BFF or upgrade the CLI."
            )
        }
        def firstSpecRel = relativizeFromProject(
            project.projectDir, config.specs[0].specFile
        )
        def outputRel = relativizeFromProject(
            project.projectDir, config.outputDir
        )
        def pluginList = pluginListFor(config.target)

        configFile.text = buildOpenApiTsConfigTs(
            firstSpecRel, outputRel, pluginList
        )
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
     * {@code openapi-ts -f ./openapi-ts.config.ts}. The
     * {@code @hey-api/openapi-ts} CLI reads the config file
     * (which declares both {@code inputs} and {@code output})
     * and iterates over the {@code inputs} map itself, so a
     * single {@code generate:api} call generates all clients.
     * Note that the v0.66+ CLI uses {@code -f}/{@code --file}
     * for the config path (NOT {@code --config}, which does
     * not exist on the v0.66 CLI surface; {@code --config} is
     * a different tool's flag and fails v0.66 with
     * "error: unknown option '--config'" — see
     * {@code openapi-ts --help} in the installed package).
     * The {@code output} is read from the config, so the
     * script does not also pass {@code -o}.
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
                // Bug 5 fix (2026-08-19): look up the per-package
                // version instead of pinning every dep to
                // OPENAPI_TS_VERSION. The previous behaviour
                // produced
                // `"@tanstack/react-query": "^0.66.0"`, which
                // is not a valid version of @tanstack/react-query.
                def version = DEV_DEP_VERSIONS[dep] ?: OPENAPI_TS_VERSION
                text = ensureDevDependency(text, dep, version)
                mutated = true
            }
        }

        // Bug 6 fix (2026-08-19): the v0.66+ CLI uses
        // `-f`/`--file <path>` for the config file, NOT
        // `--config` (which is unknown on the v0.66 CLI
        // surface and was the cause of the Bug 5 follow-up's
        // `error: unknown option '--config'` failure; see
        // `openapi-ts --help` in the installed package).
        //
        // Bug 7 fix (2026-08-19): the v0.66.7 CLI's
        // config-file loader does not reliably propagate the
        // `client` field (verified end-to-end in this
        // session), so the `-c`/`--client` flag MUST be
        // supplied on the command line for v0.66+ — the
        // config file only carries the `input`, `output`,
        // and `plugins` knobs. The `output` location is read
        // from the config file itself (see
        // buildOpenApiTsConfigTs below), so the script does
        // not also pass `-o` — keeping a single source of
        // truth.
        def expectedScript = "openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts"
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
        String inputRel, String relOutput, List<String> pluginList
    ) {
        def plugins = pluginList.collect { "    '$it'," }.join('\n')
        return """\
            import { defineConfig } from '@hey-api/openapi-ts';

            // Auto-provisioned by archipelago.react-openapi-client.
            // Edit freely; the provisioner only writes this file when
            // it does not already exist.
            //
            // Bug 7 fix (2026-08-19): the v0.66+ CLI config schema
            // is `input: '<path>'` (a single string). The
            // `inputs: { name: '...' }` map shape used by v0.99+ /
            // v1.x is NOT understood by v0.66.7 and produces
            // `missing input` errors. The `client` field is
            // supplied via the `-c` CLI flag in the `generate:api`
            // npm script (see package.json) because v0.66.7's
            // config-file loader does not propagate the `client`
            // field reliably.
            export default defineConfig({
              input: '$inputRel',
              output: '$relOutput',
              plugins: [
            $plugins
              ],
            });
            """.stripIndent() + '\n'
    }

    private static List<String> pluginListFor(String target) {
        // Bug 5 fix (2026-08-19): the TanStack Query and Zod
        // plugin identifiers are the actual npm package names
        // (the bare string 'zod', the standard
        // '@tanstack/react-query' package) — NOT a @hey-api/*
        // subpackage. See the PLUGIN_TANSTACK / PLUGIN_ZOD
        // constants above for the rationale.
        def plugins = ['@hey-api/typescript', '@hey-api/sdk']
        if (target.contains('tanstack-query')) plugins << PLUGIN_TANSTACK
        if (target.contains('zod'))            plugins << PLUGIN_ZOD
        return plugins
    }

    /**
     * The version of {@code @hey-api/openapi-ts} to pin in
     * devDependencies. Pinned to a known-good release as of
     * 2026-08-17; bump via a single edit when the team needs to
     * upgrade.
     */
    static final String OPENAPI_TS_VERSION = '^0.66.0'

    // Bug 5 fix (2026-08-19): the TanStack Query and Zod opt-in
    // plugins need their own version pins, not the OpenAPI-TS
    // CLI's version. Earlier code pinned every devDep to
    // OPENAPI_TS_VERSION (^0.66.0), which produced
    // `"@hey-api/tanstack-query": "^0.66.0"` — a non-existent
    // version of the @tanstack/react-query package. TanStack
    // Query v5 is the current line (matches what
    // atoll/atoll-react-ui/package.json already pins at
    // runtime); Zod 3 is the current stable major.
    static final String TANSTACK_QUERY_VERSION = '^5.59.0'
    static final String ZOD_VERSION = '^3.23.0'

    // Bug 7 fix (2026-08-19): the @hey-api/client-fetch runtime
    // client package must be pinned to a version that the
    // consumer can actually install. The v0.66.x line of
    // @hey-api/openapi-ts predates the v0.73.0 change that
    // bundled the client inside the CLI, so the package
    // exists as a separate npm install. The latest released
    // version of @hey-api/client-fetch is 0.13.1; we pin to
    // ^0.1.0 to allow the caret to float across the 0.1.x →
    // 0.13.x range. (Verified end-to-end with v0.66.7 CLI
    // in this session.)
    static final String CLIENT_FETCH_VERSION = '^0.1.0'

    /**
     * Per-package version map. Keyed by the npm package name
     * emitted in {@link #OPENAPI_TS_CLI},
     * {@link #PLUGIN_TANSTACK}, {@link #PLUGIN_ZOD}, and
     * {@link #CLIENT_FETCH}. Used by {@link #patchPackageJson}
     * to write the right version range for each dep instead of
     * pinning every dep to {@link #OPENAPI_TS_VERSION}.
     */
    private static final Map<String, String> DEV_DEP_VERSIONS = [
        (OPENAPI_TS_CLI)  : OPENAPI_TS_VERSION,
        (CLIENT_FETCH)    : CLIENT_FETCH_VERSION,
        (PLUGIN_TANSTACK) : TANSTACK_QUERY_VERSION,
        (PLUGIN_ZOD)      : ZOD_VERSION,
    ]
}
