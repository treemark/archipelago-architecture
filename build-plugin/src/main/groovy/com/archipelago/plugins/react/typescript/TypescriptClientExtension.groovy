package com.archipelago.plugins.react.typescript

/**
 * DSL extension for the {@code tsClient { }} block, consumed by
 * {@link TypescriptClientPlugin} via {@link TypescriptClientSupport#configure}.
 *
 * Example (single BFF — the common case):
 * <pre>
 * tsClient {
 *     // Defaults: name = 'default', spec derived from the sibling BFF
 *     // project (via ApiClientSupport.deriveBffSpecFile).
 *     mode       = 'types+fetch-client+react-query'
 *     bffBaseUrl = 'http://localhost:8080'
 * }
 * </pre>
 *
 * Example (multi-BFF):
 * <pre>
 * tsClient {
 *     specs {
 *         spec('default') {
 *             specFile = file('../atoll-spring-service/build/openapi/openapi.json')
 *             bffBaseUrl = 'http://localhost:8080'
 *         }
 *         spec('core') {
 *             specFile = file('../core-spring-service/build/openapi/openapi.json')
 *             bffBaseUrl = 'http://localhost:9090'
 *         }
 *     }
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 */
class TypescriptClientExtension {
    /**
     * Per-spec entries. Each entry has a `name` (used as the
     * output subdir) and a `specFile` (the OpenAPI 3.x spec
     * to consume). The `bffBaseUrl` is the runtime base URL
     * the {@code openapi-fetch} client should target.
     */
    final List<SpecEntry> specs = []
    /** Output directory root. Each spec lands in its own subdir. */
    File outputDir
    /**
     * Generator mode. One of:
     * <ul>
     *   <li>{@code 'types'} — emit only the {@code .d.ts} types</li>
     *   <li>{@code 'types+fetch-client'} — also provision a
     *       {@code src/api/<spec>.client.ts} that wires
     *       {@code openapi-fetch}'s {@code createClient<paths>}</li>
     *   <li>{@code 'types+fetch-client+react-query'} — also provision
     *       a {@code src/api/<spec>.$api.ts} that wires
     *       {@code openapi-react-query}'s {@code createClient(fetchClient)}</li>
     * </ul>
     */
    String mode
    /**
     * Default BFF base URL (used when a {@code SpecEntry} does
     * not specify its own). Default: {@code http://localhost:8080}.
     */
    String bffBaseUrl

    /**
     * Container for the {@code specs { spec('name') { ... } }}
     * DSL block. The closure runs with the extension as the
     * delegate.
     */
    void specs(Closure closure) {
        closure.delegate = this
        closure.resolveStrategy = Closure.DELEGATE_FIRST
        closure.call()
    }

    /** Adds a spec entry. The first call without an explicit
     *  name gets the default name {@code 'default'}. */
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

    /** Mutable Groovy bean so the closure setter pattern works. */
    static class SpecEntry {
        String name
        File specFile
        String bffBaseUrl
    }
}
