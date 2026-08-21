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

    // Bug 8 fix (2026-08-21): Springdoc's OpenAPI generator
    // emits a non-standard `exampleSetFlag` field on every
    // schema and parameter it generates (it's a Springdoc
    // extension used to track whether an example was set on
    // the original Java field). The @hey-api/openapi-ts
    // v0.66.7 TanStack Query plugin crashes on the field
    // with `Cannot read properties of undefined (reading
    // 'start')` in its parameter-pagination pass — verified
    // end-to-end on the testbed's openapi.json (which has
    // 30+ `exampleSetFlag` keys across schemas, parameters,
    // and response wrappers). The fix is to strip these
    // non-standard fields from the BFF's spec before the
    // openapi-ts CLI sees them, by writing a sanitised copy
    // to `build/openapi-stripped/<specName>.json` and
    // pointing the generated `openapi-ts.config.ts` at that
    // file instead of the raw BFF output. The strip is a
    // task `doFirst` — idempotent, defensive (no-op if the
    // on-disk stripped file already matches), and only
    // operates on the consumer's local copy (it does NOT
    // mutate the BFF's `build/openapi/openapi.json`).
    static final List<String> NON_STANDARD_OPENAPI_FIELDS = [
        'exampleSetFlag',
    ]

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
     *
     * Bug 8 fix (2026-08-21): the {@code input: '<path>'}
     * line points at the consumer's
     * {@code build/openapi-stripped/<specName>.json} (the
     * stripped copy), NOT the raw BFF spec. The stripped
     * copy is produced by
     * {@link #executeStripNonStandardOpenApiFields} in the
     * task's action body, before the pnpm call, so the
     * {@code @hey-api/openapi-ts} CLI never sees the
     * Springdoc non-standard {@code exampleSetFlag} field
     * (which crashes the v0.66.7 TanStack Query plugin).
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
                "`input: '<stripped-first-spec path>'` for the first " +
                "spec only; the other spec(s) are not " +
                "generated by `generate:api`. To generate " +
                "multiple clients, apply the plugin to one " +
                "sub-project per BFF or upgrade the CLI."
            )
        }
        // Bug 8 fix (2026-08-21): the `input:` in the
        // generated config points at the *stripped* spec
        // (under `build/openapi-stripped/<specName>.json`),
        // not the raw BFF spec. The stripped file is
        // produced by
        // `executeStripNonStandardOpenApiFields` in the
        // task's action body, BEFORE the pnpm call, so the
        // CLI always sees a clean spec (the v0.66.7
        // TanStack Query plugin crashes on Springdoc's
        // non-standard `exampleSetFlag` field).
        def outputRel = relativizeFromProject(
            project.projectDir, config.outputDir
        )
        def pluginList = pluginListFor(config.target)
        // Bug 10 fix (2026-08-20): the @hey-api/client-fetch
        // plugin's `baseUrl` field is the per-plugin knob that
        // overrides the spec-derived `servers[0].url`. We pass
        // the first spec's `bffBaseUrl` (which `configure()` has
        // already resolved from the per-entry value, the
        // extension-level default, or the hardcoded fallback in
        // that order) so the generated `client.gen.ts` is bound
        // to the real BFF base rather than Springdoc's
        // `/v3/api-docs` spec URL. The single-spec testbed
        // (`examples/pagination/react-ui`) only ever has one
        // spec, so the "first entry" lookup is unambiguous; the
        // multi-spec branch (Bug 7 follow-up) will need a
        // separate config per spec when it lands, and the
        // first-entry `baseUrl` will apply to the first config
        // (the multi-spec warning above still stands).
        def firstBffBaseUrl = config.specs[0].bffBaseUrl
            ?: config.bffBaseUrl

        configFile.text = buildOpenApiTsConfigTs(
            strippedSpecRelFor(project, config.specs[0]),
            outputRel, pluginList, firstBffBaseUrl
        )
        logger.lifecycle(
            "Archipelago react-openapi-client: wrote " +
            "${project.relativePath(configFile)} (target=${config.target}, " +
            "${config.specs.size()} spec(s), bffBaseUrl=${firstBffBaseUrl ?: '<unset>'})."
        )
        return configFile
    }

    /**
     * Returns the relative path (from the consumer's
     * {@code projectDir}) to the stripped spec file for the
     * given spec entry. The path is deterministic so the
     * generated {@code openapi-ts.config.ts} can reference it
     * statically (the file is rewritten every task run by
     * {@link #executeStripNonStandardOpenApiFields}).
     *
     * Bug 8 fix (2026-08-21): the {@code @hey-api/openapi-ts}
     * v0.66.7 TanStack Query plugin crashes on Springdoc's
     * non-standard {@code exampleSetFlag} field. The stripped
     * spec is a copy of the BFF's {@code openapi.json} with
     * the offending fields removed; the CLI sees the stripped
     * copy and emits working hooks.
     *
     * Path scheme: {@code build/openapi-stripped/<specName>.json}.
     * Lives under the consumer's {@code build/} (not the BFF's
     * {@code build/}) so the BFF's spec file is never
     * mutated — a clean cross-project separation.
     */
    static String strippedSpecRelFor(
        Project project, OpenApiClientExtension.SpecEntry entry
    ) {
        def strippedDir = project.file("build/openapi-stripped")
        return relativizeFromProject(
            project.projectDir,
            new File(strippedDir, "${entry.name}.json")
        )
    }

    /**
     * Runs the {@link #stripNonStandardOpenApiFields} transform
     * for every configured spec. Called from the
     * {@code generateReactApiClient} task's action body, BEFORE
     * the {@code pnpm run generate:api} invocation, so the CLI
     * sees the sanitised spec.
     *
     * Bug 8 fix (2026-08-21): this is the consumer-side half
     * of the v0.66.7 TanStack-Query-plugin crash fix. The
     * BFF's raw {@code openapi.json} is left untouched; only
     * the local copy at
     * {@code <consumer>/build/openapi-stripped/<specName>.json}
     * is overwritten.
     */
    static void executeStripNonStandardOpenApiFields(
        Project project, OpenApiClientConfig config, Logger logger
    ) {
        if (!hasAnySpec(config)) {
            return
        }
        config.specs.eachWithIndex { entry, idx ->
            def stripped = project.file(strippedSpecRelFor(project, entry))
            int removed = stripNonStandardOpenApiFields(
                entry.specFile, stripped, NON_STANDARD_OPENAPI_FIELDS
            )
            if (removed > 0) {
                logger.lifecycle(
                    "Archipelago react-openapi-client: stripped " +
                    "${removed} non-standard field(s) from " +
                    "${entry.name} spec (${entry.specFile.name} → " +
                    "${project.relativePath(stripped)}). " +
                    "Fields removed: ${NON_STANDARD_OPENAPI_FIELDS.join(', ')}."
                )
            } else {
                logger.lifecycle(
                    "Archipelago react-openapi-client: no " +
                    "non-standard fields to strip in ${entry.name} " +
                    "spec (${entry.specFile.name}); using " +
                    "${project.relativePath(stripped)} verbatim."
                )
            }
        }
    }

    /**
     * Reads {@code source}, recursively removes the keys named
     * in {@code fieldNames}, and writes the result to
     * {@code destination}. The write is skipped when the
     * on-disk {@code destination} already matches the new
     * content byte-for-byte (idempotency + a small perf win
     * for incremental builds).
     *
     * The transform is JSON-shape-preserving: the destination
     * is the same JSON document with the named keys removed
     * from every object in the tree. The order of remaining
     * keys is preserved (Gson's / Jackson's default behaviour
     * — the BFF's Springdoc-generated {@code openapi.json}
     * uses insertion order, so this matches the on-disk
     * shape for unchanged fields).
     *
     * Returns the number of keys removed (zero when the spec
     * was already clean OR the destination was already
     * up-to-date).
     */
    static int stripNonStandardOpenApiFields(
        File source, File destination, List<String> fieldNames
    ) {
        if (!source.exists()) {
            // Defensive: a fresh clone before the BFF's
            // `generateOpenApi` task has run will not have
            // the spec file. The task's `dependsOn` chain
            // guarantees this doesn't happen in practice, but
            // the stripper must not throw on the missing
            // file — the existing pnpm run will then fail
            // with a clearer "missing input" error.
            return 0
        }
        // Parse the spec. Use Groovy's built-in
        // `groovy.json.JsonSlurper` / `JsonOutput` — no extra
        // deps required (Jackson's `jackson-databind` is NOT
        // on the build-plugin classpath; only
        // `jackson-dataformat-xml` is, per `build.gradle`).
        def slurper = new groovy.json.JsonSlurper()
        def root = slurper.parse(source)
        int[] removed = new int[1]
        stripFromTree(root, fieldNames, removed)
        if (removed[0] == 0) {
            // Nothing to strip. The destination may not
            // exist yet (first run); create it as a verbatim
            // copy of the source so the openapi-ts CLI has
            // something to read. Subsequent runs no-op.
            if (!destination.exists()) {
                destination.parentFile.mkdirs()
                destination.bytes = source.bytes
            }
            return 0
        }
        // Re-serialise with pretty printing to match the
        // Springdoc output style (so diffs against the
        // committed `openapi.json` look natural).
        def output = groovy.json.JsonOutput.prettyPrint(
            groovy.json.JsonOutput.toJson(root)
        )
        def newContent = (output + '\n').getBytes('UTF-8')
        if (destination.exists() && destination.bytes == newContent) {
            // Already up-to-date; skip the write so
            // file-system mtime doesn't change (matters
            // for Gradle's incremental build).
            return removed[0]
        }
        destination.parentFile.mkdirs()
        destination.bytes = newContent
        return removed[0]
    }

    /**
     * Recursive helper for {@link #stripNonStandardOpenApiFields}.
     * Walks the JSON tree and removes every key in
     * {@code fieldNames} from every object node. Arrays are
     * walked element-by-element. The counter
     * {@code removedCount[0]} is incremented for each removed
     * key (so the caller can log a summary).
     */
    private static void stripFromTree(
        def node, List<String> fieldNames, int[] removedCount
    ) {
        if (node instanceof Map) {
            fieldNames.each { name ->
                if (node.containsKey(name)) {
                    node.remove(name)
                    removedCount[0]++
                }
            }
            node.values().each { v -> stripFromTree(v, fieldNames, removedCount) }
        } else if (node instanceof List) {
            node.each { v -> stripFromTree(v, fieldNames, removedCount) }
        }
        // Scalars (String / Number / Boolean / null) are leaves.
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
        //
        // Bug 10 fix (2026-08-20) v2: the v0.66.7
        // config-file loader also silently mangles the
        // downstream IR processing when the per-plugin
        // `{ name, baseUrl }` object form is used (this
        // session's first attempt at the Bug 10 fix), so
        // the `-c` flag stays (Bug 7's workaround) and the
        // base URL is rewritten in a post-generation pass
        // on `client.gen.ts` (see
        // `OpenApiClientSupport.rewriteClientGenBaseUrl`).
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

    /**
     * Post-generation rewrite of {@code client.gen.ts}'s
     * {@code baseUrl} literal. Bug 10 (2026-08-20) v2: the
     * {@code @hey-api/openapi-ts} v0.66.7 generator hard-codes
     * {@code baseUrl} in {@code client.gen.ts} from the spec's
     * {@code servers[0].url} field. Springdoc populates
     * {@code servers[0].url} with the OpenAPI spec URL (e.g.
     * {@code http://localhost:8080/v3/api-docs}), NOT the BFF's
     * REST surface — so a generated client that follows the
     * default calls {@code …/v3/api-docs/api/hello} and 404s.
     *
     * The v0.66+ documented fix is the per-plugin
     * {@code { name, baseUrl }} object form in the config
     * file's {@code plugins: [...]} entry, but v0.66.7's
     * config-file loader silently mangles the downstream IR
     * processing when the object form is used (the CLI
     * crashes with "Cannot read properties of undefined
     * (reading 'start')" on the generated `HelloResponse`
     * schema; verified end-to-end in this session). The
     * v0.66.7-compatible fix is a post-generation rewrite:
     * replace the spec-derived {@code baseUrl} literal in
     * {@code client.gen.ts} with the consumer's
     * {@code bffBaseUrl} via a regex substitution.
     *
     * The {@code baseUrl} literal in {@code client.gen.ts}
     * is always on a single line of the form
     * {@code baseUrl: '<some-url>'} (verified across the
     * v0.66.x line), so a single-line regex anchored on
     * {@code baseUrl: '<old-url>'} is sufficient and
     * doesn't touch the type-helper literal in
     * {@code types.gen.ts} (which uses
     * {@code baseUrl: '<old-url>' | (string & {})} — a
     * different shape that we intentionally leave alone;
     * the type-helper literal is auto-narrowed by the
     * compiler when the {@code client.gen.ts} literal
     * changes).
     *
     * Idempotent: rewriting the same {@code bffBaseUrl} is
     * a no-op (the regex matches the new value, replaces it
     * with itself). Idempotency is verified by the testbed's
     * {@code ./gradlew :examples:pagination:react-ui:generateReactApiClient}
     * run after the first invocation.
     */
    static void rewriteClientGenBaseUrl(
        Project project, OpenApiClientConfig config, Logger logger
    ) {
        if (!hasAnySpec(config)) {
            // No-op branch (same as provisionOpenApiTsConfig).
            return
        }
        // Use the first spec's bffBaseUrl (per-entry value
        // wins; falls back to the extension's default; falls
        // back to the hardcoded 'http://localhost:8080' the
        // configure() path always sets). The single-spec
        // testbed only ever has one spec, so the "first
        // entry" lookup is unambiguous.
        def bffBaseUrl = config.specs[0].bffBaseUrl
            ?: config.bffBaseUrl
        if (bffBaseUrl == null || bffBaseUrl.isEmpty()) {
            // Consumer intentionally wants the v0.66+ default
            // (derive baseUrl from the spec's servers[0].url
            // — the OpenAPI spec URL). Skip the rewrite.
            logger.lifecycle(
                "Archipelago react-openapi-client: no bffBaseUrl " +
                "set for ${project.path} — leaving client.gen.ts " +
                "baseUrl as the spec-derived value."
            )
            return
        }
        config.specs.eachWithIndex { entry, idx ->
            // The @hey-api/openapi-ts v0.66.7 CLI's
            // behaviour for a single-input config is to
            // write the output directly to the `output`
            // config field as a literal directory (not
            // `output/<specName>`). The multi-spec case
            // (when the v0.66+ `inputs: { name: '...' }`
            // map shape is supported — currently a
            // follow-up per Bug 7's multi-spec branch)
            // would land each spec in its own subdir. We
            // handle BOTH: prefer the per-entry subdir
            // (multi-spec), fall back to the literal
            // outputDir (single-spec, the testbed).
            def perEntryClient = new File(
                new File(config.outputDir, entry.name),
                'client.gen.ts'
            )
            def flatClient = new File(
                config.outputDir, 'client.gen.ts'
            )
            def clientGen = perEntryClient.exists()
                ? perEntryClient
                : flatClient
            if (!clientGen.exists()) {
                logger.lifecycle(
                    "Archipelago react-openapi-client: ${project.relativePath(clientGen)} " +
                    "does not exist yet — skipping baseUrl rewrite " +
                    "(the generateReactApiClient task's pnpm step " +
                    "will produce it on the next run)."
                )
                return
            }
            def original = clientGen.text
            // Regex anchored to the single-line
            // `baseUrl: '<old-url>'` literal. Use a negative
            // character class for the old URL (so the
            // substitution stops at the first single-quote
            // — URLs can contain `:` and `/` but not `'`,
            // so this is safe).
            def rewritten = original.replaceAll(
                /baseUrl:\s*'[^']*'/,
                "baseUrl: '${bffBaseUrl}'"
            )
            if (rewritten == original) {
                logger.lifecycle(
                    "Archipelago react-openapi-client: ${project.relativePath(clientGen)} " +
                    "baseUrl already matches '${bffBaseUrl}' — no rewrite needed."
                )
                return
            }
            clientGen.text = rewritten
            logger.lifecycle(
                "Archipelago react-openapi-client: rewrote " +
                "${project.relativePath(clientGen)} baseUrl to " +
                "'${bffBaseUrl}' (spec=${entry.name})."
            )
        }
    }

    /**
     * Bug 12 fix (2026-08-21): the v0.66.7 {@code @hey-api/openapi-ts}
     * generator emits a {@code client.gen.ts} that imports
     * {@code createConfig} and {@code TDataShape} from
     * {@code @hey-api/client-fetch} and calls
     * {@code createClient(createConfig<ClientOptions>({ baseUrl: ... }))}
     * at module-evaluation time. The {@code ^0.1.0} runtime we pin
     * (latest {@code 0.1.14} on npm) only exports
     * {@code createClient}, {@code Config}, {@code Client},
     * {@code formDataBodySerializer}, {@code jsonBodySerializer},
     * and {@code urlSearchParamsBodySerializer} — it does NOT
     * export {@code createConfig} or {@code TDataShape}. So the
     * generated module-evaluation-time call throws
     * {@code TypeError: createConfig is not a function}, the
     * {@code import { hello } from './api/generated'} in
     * {@code HelloPanel.tsx} never resolves, and React's
     * {@code createRoot} mounts an empty div (blank page).
     *
     * <p>The fix is a post-generation rewrite that turns the broken
     * wrapper into a direct {@code createClient} call. The
     * {@code createConfig} helper only contributes default values
     * ({@code parseAs: 'auto'}, {@code fetch: globalThis.fetch},
     * {@code baseUrl: ''}, etc.) that the v0.1.x runtime already
     * applies internally — the call is redundant. The
     * {@code createClient({ baseUrl: '...' })} shape is exactly
     * what the v0.1.x runtime accepts.
     *
     * <p>Idempotent: matching the new shape is a no-op. Defensive:
     * skips the file if it does not exist (clean repo before the
     * first {@code pnpm run generate:api} — {@link #rewriteClientGenBaseUrl}
     * does the same). The {@code <T>} generic is matched
     * optionally (the generator emits {@code <ClientOptions>}, but
     * a future version might drop it or use a different name).
     *
     * <p>Future-proofing: when the team upgrades to a Hey API
     * toolchain version that exports {@code createConfig} and
     * {@code TDataShape} (the dev-log's "Recommended next steps"
     * forward), this rewrite is a no-op (the new shape is
     * detected and the file is left alone). The method can then
     * be removed in the same PR that bumps the toolchain.
     */
    static void rewriteClientGenCreateConfig(
        Project project, OpenApiClientConfig cfg, Logger logger
    ) {
        def perEntryClient = new File(cfg.outputDir, 'default/client.gen.ts')
        def flatClient     = new File(cfg.outputDir, 'client.gen.ts')
        cfg.specs.each { entry ->
            def clientGen = cfg.specs.size() > 1 ? perEntryClient : flatClient
            if (!clientGen.exists()) {
                logger.lifecycle(
                    "Archipelago react-openapi-client: ${project.relativePath(clientGen)} " +
                    "does not exist yet — skipping createConfig rewrite " +
                    "(the generateReactApiClient task's pnpm step " +
                    "will produce it on the next run)."
                )
                return
            }
            def original = clientGen.text
            // Match the broken wrapper: `createConfig<...>({ ... })`.
            // The inner `{ ... }` block is kept verbatim (it carries
            // the `baseUrl` literal that rewriteClientGenBaseUrl
            // has already normalized). The optional `<...>` generic
            // is dropped — `createClient` takes a plain `Config`
            // object in v0.1.x.
            //
            // The `(?s)` flag makes `.` match newlines so the
            // balanced `{}` argument survives across a single
            // multi-line call (the generator emits it on one line,
            // but defending against future formatter changes is
            // cheap).
            def rewritten = original.replaceAll(
                /createConfig(<[^>]*>)?\((\{[\s\S]*?\})\)/,
                '$2'
            )
            // Also strip `createConfig` from the `import { ... }
            // from '@hey-api/client-fetch'` line. After the
            // wrapper is dropped, `createConfig` is unused; the
            // import becomes a strict-mode error in Node's ESM
            // evaluator (and a `noUnusedLocals` warning in
            // TypeScript). The generator's import line shape
            // (after dropping `createConfig`):
            //   `import { type Config, type ClientOptions as DefaultClientOptions, createClient } from '@hey-api/client-fetch';`
            // The regex matches the named-export list inside the
            // import and removes `createConfig` plus any trailing
            // comma/space artifacts. Idempotent: running on a
            // file that already has `createConfig` stripped is a
            // no-op.
            rewritten = rewritten.replaceAll(
                /import\s*\{([^}]*)\}\s*from\s*['"]@hey-api\/client-fetch['"]/,
                { m ->
                    def inner = stripCreateConfigFromImportList(m[1])
                    return "import { ${inner} } from '@hey-api/client-fetch'"
                }
            )
            if (rewritten == original) {
                logger.lifecycle(
                    "Archipelago react-openapi-client: ${project.relativePath(clientGen)} " +
                    "createConfig wrapper already removed — no rewrite needed."
                )
                return
            }
            clientGen.text = rewritten
            logger.lifecycle(
                "Archipelago react-openapi-client: rewrote " +
                "${project.relativePath(clientGen)} to drop the " +
                "createConfig wrapper (the v0.1.x runtime does not " +
                "export it; createClient({ baseUrl }) works directly)."
            )
        }
    }

    /**
     * Helper for {@link #rewriteClientGenCreateConfig}: given the
     * inner contents of a named-export import list (e.g.
     * {@code type Config, type ClientOptions as DefaultClientOptions, createClient, createConfig}),
     * returns a cleaned version with {@code createConfig} removed
     * and any trailing comma/space artefacts tidied.
     *
     * <p>The output preserves the original comma-and-space
     * formatting (no re-flowing). Defensive: any malformed input
     * is returned unchanged.
     */
    private static String stripCreateConfigFromImportList(String list) {
        if (list == null) return list
        // Split on commas, trim each token, drop the `createConfig`
        // token, rejoin with `, `.
        def tokens = list.split(',').collect { it.trim() }.findAll { it && it != 'createConfig' }
        return tokens.join(', ')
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
        String inputRel, String relOutput, List<String> pluginList,
        String bffBaseUrl
    ) {
        // Bug 10 fix (2026-08-20) v2: v0.66.7's
        // config-file loader accepts the `{ name, baseUrl }`
        // per-plugin object form (the .d.ts UserPlugins
        // type union includes it) but then mangles the
        // downstream IR processing — verified end-to-end in
        // this session, the CLI crashes with
        // "Cannot read properties of undefined (reading
        // 'start')" when the form is used. The per-plugin
        // object form is a v0.99+ / v1.x feature; v0.66.7
        // only documents the bare-string `plugins: [...]`
        // array (see the package's README, lines 122-162).
        //
        // The fix in this session is two-part:
        //   1. Keep `buildOpenApiTsConfigTs` emitting the
        //      bare-string plugin list (the v0.66.7
        //      supported shape).
        //   2. Have the `generateReactApiClient` task
        //      **post-process** the generated
        //      `client.gen.ts` after `pnpm run generate:api`
        //      completes, rewriting the `baseUrl` literal
        //      to the consumer's `bffBaseUrl` via a regex
        //      substitution. This is robust across Hey API
        //      versions (the v0.99+ shape will already
        //      contain the right baseUrl, and the regex
        //      matches the same single-line literal).
        //
        // `bffBaseUrl` is still plumbed through to the task
        // (see `provisionOpenApiTsConfig`) so the
        // post-processor can read it. It's only used as a
        // fallback in `buildOpenApiTsConfigTs` for log /
        // trace purposes; the actual rewrite happens in the
        // task's `doLast` block (see
        // `OpenApiClientPlugin.apply`).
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
            //
            // Bug 10 fix (2026-08-20) v2: the per-plugin
            // `{ name, baseUrl }` object form is the
            // v0.99+ / v1.x shape; v0.66.7's config-file
            // loader silently mangles the downstream IR
            // processing when the object form is used
            // (verified end-to-end: the CLI crashes with
            // "Cannot read properties of undefined (reading
            // 'start')" on the generated `HelloResponse`
            // schema). The fix is a post-generation rewrite
            // of `client.gen.ts` that replaces the
            // spec-derived `baseUrl` literal with the
            // consumer's `bffBaseUrl` (see
            // `OpenApiClientPlugin.apply`'s task `doLast`).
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
        //
        // Bug 10 fix (2026-08-20): the @hey-api/client-fetch
        // plugin is intentionally NOT in this list — it's
        // activated via the `-c @hey-api/client-fetch` CLI
        // flag in `generate:api` (Bug 7's v0.66.7 workaround
        // for the config-file loader's `client` field bug).
        // The earlier v2 design (this session's first
        // attempt) added the plugin to the list and tried to
        // use the per-plugin `{ name, baseUrl }` object
        // form, but v0.66.7's config-file loader silently
        // mangles the downstream IR processing when the
        // object form is used (verified end-to-end: the CLI
        // crashes with "Cannot read properties of
        // undefined (reading 'start')" on the generated
        // `HelloResponse` schema). The post-generation
        // rewrites of `client.gen.ts` in
        // `OpenApiClientSupport.rewriteClientGenBaseUrl`
        // (Bug 10 v2) and
        // `OpenApiClientSupport.rewriteClientGenCreateConfig`
        // (Bug 12) are the v0.66.7-compatible fixes; see
        // `buildOpenApiTsConfigTs` for the full rationale.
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
     *
     * Bug 8 fix (2026-08-21): the v0.99.0 line was tried and
     * reverted. The v0.99.0 npm release does NOT ship the
     * {@code @tanstack/react-query} plugin code — the
     * {@code tanstackReactQuery} helper in v0.99.0 is a
     * trivial rename stub
     * ({@code (config) => ({ ...config, name })} in
     * {@code @hey-api/shared@0.5.0/dist/index.mjs}) and
     * {@code @hey-api/codegen-core@0.9.1} contains no
     * react-query / tanstack / useQuery code at all. The
     * documentation at
     * https://heyapi.dev/openapi-ts/plugins/tanstack-query
     * shows {@code useQuery} / {@code *Options} examples, but
     * the v0.99.0 release is a documentation-only feature
     * for this plugin (a {@code next} tag at
     * {@code 0.0.0-next-20260819153534} exists but is not
     * production-ready). End-to-end verification on the
     * testbed with v0.99.0 confirmed no TanStack hooks are
     * emitted, only the bare SDK functions. So we stay on
     * the v0.66 line and fix Bug 8 by post-processing the
     * BFF's {@code openapi.json} instead — see
     * {@link #stripNonStandardOpenApiFields}.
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
