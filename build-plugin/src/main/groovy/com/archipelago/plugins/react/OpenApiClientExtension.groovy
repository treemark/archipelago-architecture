package com.archipelago.plugins.react

/**
 * DSL extension for the {@code openapiClient { }} block, consumed by
 * {@link OpenApiClientPlugin} via {@link OpenApiClientSupport#configure}.
 *
 * Example (single BFF — the common case):
 * <pre>
 * openapiClient {
 *     // Defaults: name = 'default', spec derived from the sibling BFF
 *     // project (via ApiClientSupport.deriveBffSpecFile).
 *     target     = 'fetch+tanstack-query'
 *     bffBaseUrl = 'http://localhost:8080'
 * }
 * </pre>
 *
 * Example (multi-BFF — a react-ui that consumes more than one BFF
 * or a shared core spec plus a per-island spec):
 * <pre>
 * openapiClient {
 *     specs {
 *         // Each spec lands in its own subdir of the outputDir.
 *         // The first entry is the "default" subdir; the rest
 *         // are named explicitly.
 *         spec('default') {
 *             specFile = file('../atoll-spring-service/build/openapi/openapi.json')
 *             bffBaseUrl = 'http://localhost:8080'
 *         }
 *         spec('core') {
 *             specFile = file('../core-spring-service/build/openapi/openapi.json')
 *             bffBaseUrl = 'http://localhost:9090'
 *         }
 *     }
 *     target = 'fetch+tanstack-query'
 * }
 * </pre>
 *
 * The `name` of each spec is also used as a subdir name in the
 * output directory, so a react-ui that consumes two BFFs ends up
 * with two generated clients (`src/api/generated/default/` and
 * `src/api/generated/core/`).
 */
class OpenApiClientExtension {
    /**
     * Per-spec entries. Each entry has a `name` (used as the
     * output subdir) and a `specFile` (the OpenAPI 3.x spec
     * to consume). The `bffBaseUrl` is the runtime base URL
     * for the spec's client; consumers can read it from the
     * generated client wrapper.
     */
    final List<SpecEntry> specs = []
    /** Output directory root. Each spec lands in its own subdir. */
    File outputDir
    /**
     * Generator target. One of:
     * <ul>
     *   <li>{@code 'fetch'} — types + strongly-typed Fetch SDK (default)</li>
     *   <li>{@code 'fetch+tanstack-query'} — adds TanStack Query hooks</li>
     *   <li>{@code 'fetch+zod'} — adds Zod validators</li>
     *   <li>{@code 'fetch+tanstack-query+zod'} — adds both</li>
     * </ul>
     */
    String target
    /**
     * Default BFF base URL (used when a {@code SpecEntry} does
     * not specify its own). Default: {@code http://localhost:8080}.
     */
    String bffBaseUrl

    /**
     * Container for the {@code specs { spec('name') { ... } }}
     * DSL block. The closure runs with the extension as the
     * delegate, so the body can call {@code spec('name') { ... }}
     * directly.
     */
    void specs(Closure closure) {
        closure.delegate = this
        closure.resolveStrategy = Closure.DELEGATE_FIRST
        closure.call()
    }

    /**
     * Adds a spec entry. The first call without an explicit
     * `name` gets the default name {@code 'default'}; subsequent
     * calls must name themselves. Mirrors the "first arg is
     * positional" pattern of `tasks.register('foo') { }`.
     */
    def spec(String name, Closure configBlock) {
        def entry = new SpecEntry(name: name)
        configBlock.delegate = entry
        configBlock.resolveStrategy = Closure.DELEGATE_FIRST
        configBlock(entry)
        specs << entry
        return entry
    }

    def spec(Closure configBlock) {
        return spec('default', configBlock)
    }

    def spec(String name) {
        return spec(name, {})
    }

    def spec() {
        return spec('default', {})
    }

    /**
     * One entry in the {@link OpenApiClientExtension#specs} list.
     * Mutable Groovy bean so the closure setter pattern works.
     */
    static class SpecEntry {
        /** Subdir name in the output dir; required. */
        String name
        /** OpenAPI 3.x spec file. Required unless the consumer
         *  has a sibling BFF project and accepts the auto-derived
         *  path. */
        File specFile
        /** BFF base URL for this spec. Optional; falls back to
         *  the extension's default. */
        String bffBaseUrl
    }
}
