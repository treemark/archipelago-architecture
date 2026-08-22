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
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 *
 * Example (multi-BFF):
 * <pre>
 * tsClient {
 *     specs {
 *         spec('default') {
 *             specFile = file('../atoll-spring-service/build/openapi/openapi.json')
 *         }
 *         spec('core') {
 *             specFile = file('../core-spring-service/build/openapi/openapi.json')
 *         }
 *     }
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 *
 * The base URL is **not** a DSL concern — it lives in the
 * consumer's hand-maintained {@code src/api/client.ts}. The
 * generator only emits the per-operation SDK functions and
 * the type surface; the {@code createClient({ baseUrl })}
 * singleton is consumer code so the same generated
 * {@code sdk.gen.ts} can be reused in tests, Storybook
 * stories, and dev with different base URLs.
 */
class TypescriptClientExtension {
    /**
     * Per-spec entries. Each entry has a `name` (used as the
     * output subdir) and a `specFile` (the OpenAPI 3.x spec
     * to consume).
     */
    final List<SpecEntry> specs = []
    /** Output directory root. Each spec lands in its own subdir. */
    File outputDir
    /**
     * Generator mode. One of:
     * <ul>
     *   <li>{@code 'types'} — emit only the {@code .d.ts} types</li>
     *   <li>{@code 'types+fetch-client'} — also provision a
     *       hand-maintained {@code src/api/client.ts} that wires
     *       {@code openapi-fetch}'s {@code createClient}</li>
     *   <li>{@code 'types+fetch-client+react-query'} — also
     *       provision a {@code QueryClientProvider} mount
     *       documentation in the consumer's {@code main.tsx}
     *       and add {@code openapi-react-query} as a runtime dep</li>
     * </ul>
     */
    String mode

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
    }
}
