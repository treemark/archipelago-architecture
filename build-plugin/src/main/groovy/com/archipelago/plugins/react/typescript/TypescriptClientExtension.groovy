package com.archipelago.plugins.react.typescript

/**
 * DSL extension for the {@code tsClient { }} block, consumed by
 * {@link TypescriptClientPlugin} via {@link TypescriptClientSupport#configure}.
 *
 * <p><b>Spec entries are now fully explicit.</b> Consumers must
 * declare every spec they consume via {@code tsClient { specs {
 * spec('name') { ... } } }}; the previous implicit-auto-synthesis
 * branch (derive the default entry from a sibling BFF) was deleted
 * in the 2026-10-07 explicit-deps session. See
 * {@code dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md}.
 *
 * <p>Single-BFF example (the common case):
 * <pre>
 * tsClient {
 *     specs {
 *         spec('default') {
 *             specFile        = file('../spring-service/build/openapi/openapi.json')
 *             producerProject = ':examples:my-island:spring-service'
 *             producerTaskName = 'generateOpenApi'
 *         }
 *     }
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 *
 * <p>Multi-BFF example (a react-ui that consumes two internal BFFs):
 * <pre>
 * tsClient {
 *     specs {
 *         spec('default') {
 *             specFile        = file('../my-island-spring-service/build/openapi/openapi.json')
 *             producerProject = ':examples:my-island:spring-service'
 *             producerTaskName = 'generateOpenApi'
 *         }
 *         spec('shared-core') {
 *             specFile        = file('../core-spring-service/build/openapi.json')
 *             producerProject = ':core:spring:some-service'
 *             producerTaskName = 'generateOpenApi'
 *         }
 *     }
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 *
 * <p>External-source example (a manually-authored spec with no
 * Gradle producer — e.g. an external partner's OpenAPI YAML):
 * <pre>
 * tsClient {
 *     specs {
 *         spec('partner') {
 *             specFile = file('specs/external-partner.yaml')
 *             // No producerProject / producerTaskName — the plugin
 *             // treats this as a static file: `inputs.file(specFile)`
 *             // captures it for UP-TO-DATE checks, but no
 *             // `dependsOn` is wired.
 *         }
 *     }
 *     mode = 'types+fetch-client+react-query'
 * }
 * </pre>
 *
 * <p>The {@code name} of each spec is also used as a subdir name in
 * the output directory, so a react-ui that consumes two BFFs ends
 * up with two generated clients
 * ({@code src/api/generated/default/} and
 * {@code src/api/generated/shared-core/}).
 *
 * <p>The base URL is <b>not</b> a DSL concern — it lives in the
 * consumer's hand-maintained {@code src/api/client.ts}. The
 * generator only emits the per-operation SDK functions and the
 * type surface; the {@code createClient({ baseUrl })} singleton is
 * consumer code so the same generated SDK can be reused in tests,
 * Storybook stories, and dev with different base URLs.
 */
class TypescriptClientExtension {
    /**
     * Per-spec entries. Each entry has a {@code name} (used as the
     * output subdir), a {@code specFile} (the OpenAPI 3.x spec to
     * consume), and optional {@code producerProject} +
     * {@code producerTaskName} fields that wire
     * {@code generateTsClient.dependsOn} to the upstream Gradle
     * task that produces the spec.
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

    /**
     * One entry in the {@link TypescriptClientExtension#specs} list.
     * Mutable Groovy bean so the closure setter pattern works.
     */
    static class SpecEntry {
        /** Subdir name in the output dir; required. */
        String name
        /**
         * OpenAPI 3.x spec file. Required. May be a path
         * relative to the consumer's projectDir or absolute;
         * the plugin treats it as a Gradle {@code File} input
         * for UP-TO-DATE checks.
         */
        File specFile
        /**
         * Optional. Gradle project path (e.g.
         * {@code ':examples:my-island:spring-service'}) that
         * produces this spec. When set together with
         * {@link #producerTaskName}, the plugin auto-wires
         * {@code generateTsClient.dependsOn
         * '<producerProject>:<producerTaskName>'}, ensuring the
         * spec file exists before the generator reads it.
         *
         * <p>If unset, the spec is treated as a static file (e.g.
         * a manually-authored external spec) — no Gradle edge,
         * but {@code inputs.file(specFile)} still captures it.
         */
        String producerProject
        /**
         * Optional. Gradle task name on {@link #producerProject}
         * that produces the spec. Almost always
         * {@code 'generateOpenApi'} (the
         * {@code archipelago.spring-service-openapi} plugin's
         * task name). Required when {@link #producerProject} is
         * set.
         *
         * <p>Named {@code producerTaskName} (not {@code producerTask})
         * so the Groovy DSL on {@link TypescriptClientExtension}
         * does not try to auto-cast a String to a Gradle
         * {@code Task} (Groovy bean properties ending in
         * {@code Task} are interpreted as
         * {@code org.gradle.api.Task} references by the
         * extension decorator).
         */
        String producerTaskName
    }
}
