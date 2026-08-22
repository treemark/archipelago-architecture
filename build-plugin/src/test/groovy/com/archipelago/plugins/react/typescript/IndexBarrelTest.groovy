package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Golden test for the per-spec barrel re-export
 * (index.ts).
 *
 * The barrel is the consumer's import surface: a single
 * `import { hello, paths } from './api/generated'` covers
 * both the SDK functions and the type surface without
 * reaching into the per-file `default` / `sdk.gen` internals.
 *
 * The golden is short (two `export * from …` lines plus a
 * header), but pinning it explicitly guards against a
 * future refactor that accidentally drops one of the
 * re-exports or renames a file.
 */
class IndexBarrelTest {

    private static final String FIXTURE_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'
    private static final String GOLDEN_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.index.ts.golden'

    @Test
    void generatesByteIdenticalOutput() {
        def fixture = new File(FIXTURE_PATH)
        def golden = new File(GOLDEN_PATH)
        assertTrue "Fixture missing: ${fixture.absolutePath}", fixture.exists()
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()

        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.BARREL_TEMPLATE, model)
        if (generated.endsWith('\n')) {
            generated = generated.substring(0, generated.length() - 1)
        }

        assertEquals(
            "Barrel generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output.",
            golden.text, generated)
    }

    @Test
    void reExportsSdk() {
        // The barrel re-exports runtime values from
        // `sdk.gen.ts` so consumers can write
        // `import { hello } from './api/generated/default'`.
        // It deliberately does NOT re-export from the
        // type-only `./default` (the `.d.ts` file); a
        // `export * from './default'` would fail at
        // Vite/Rollup build time because Rollup can't
        // resolve a `.d.ts`-only module at runtime.
        // Consumers import types via
        // `import type { paths } from './api/generated/default/default'`.
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.BARREL_TEMPLATE, model)

        assertTrue "barrel must re-export './sdk.gen'",
            generated.contains("export * from './sdk.gen';")
        assertEquals "barrel must not re-export './default' (it is .d.ts-only)",
            -1, generated.indexOf("export * from './default';")
    }
}
