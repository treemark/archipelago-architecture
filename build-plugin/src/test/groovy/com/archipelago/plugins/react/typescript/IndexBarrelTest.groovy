package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Golden + shape test for the top-level per-spec barrel
 * re-export ({@code index.ts}).
 *
 * In the Session 3b++ per-tag SDK layout (see
 * {@code dev-log/pagination-class-per-tag-sdk.md}), the
 * top-level barrel re-exports from the per-tag services
 * sub-barrel:
 *
 * <pre>
 * export * from './services';
 * </pre>
 *
 * The services barrel then re-exports each per-tag class
 * file. Consumers should import runtime values
 * ({@code *Service} classes and their {@code *Init} /
 * {@code *Response} type aliases) from the top-level
 * barrel, and import types ({@code paths},
 * {@code components}, {@code operations}) from
 * {@code ./default} directly. Mixing the two into one
 * {@code export *} re-export doesn't work because
 * Vite/Rollup can't resolve a {@code .d.ts}-only module
 * at runtime; the type imports have to be type-only.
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
    void reExportsServicesBarrel() {
        // The top-level barrel re-exports runtime values
        // from the per-tag services sub-barrel so
        // consumers can write
        // `import { HelloService } from './api/generated/default'`.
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

        assertTrue "barrel must re-export './services'",
            generated.contains("export * from './services';")
        assertEquals "barrel must not re-export './default' (it is .d.ts-only)",
            -1, generated.indexOf("export * from './default';")
        // The flat `sdk.gen` re-export is gone in the
        // per-tag layout (Session 3b++). The old test
        // asserted it was present; the new layout
        // redirects to `./services` instead.
        assertEquals "barrel must not re-export './sdk.gen' (removed in Session 3b++)",
            -1, generated.indexOf("export * from './sdk.gen';")
    }
}
