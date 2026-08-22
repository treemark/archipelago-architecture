package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals

/**
 * Golden test for the openapi-typescript v7 .d.ts output.
 *
 * Reads the frozen pagination BFF spec at
 * {@code src/test/resources/typescript/fixtures/pagination-bff.openapi.json},
 * renders the {@code openapi-typescript.d.ts.vm} Velocity template,
 * and asserts byte-equality with the committed golden at
 * {@code src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden}.
 *
 * The golden was hand-written once to match the canonical
 * {@code openapi-typescript} v7 output shape (cross-checked against
 * {@code atoll/atoll-react-lib/src/api/generated/index.ts}). A
 * future regression in the generator that changes the shape —
 * missing a {@code ?:} marker, mis-ordering the eight HTTP methods,
 * getting an enum union wrong — surfaces here as a diff.
 *
 * If you intentionally change the output shape, regenerate the
 * golden by running the generator on the fixture and overwriting
 * the file; do not "fix" the test to be permissive.
 */
class OpenApiTypescriptGeneratorGoldenTest {

    private static final String FIXTURE_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'
    private static final String GOLDEN_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden'

    @Test
    void generatesByteIdenticalOutput() {
        def fixture = new File(FIXTURE_PATH)
        def golden = new File(GOLDEN_PATH)
        assert fixture.exists() : "Fixture missing: ${fixture.absolutePath}"
        assert golden.exists() : "Golden missing: ${golden.absolutePath}"

        def tmp = File.createTempFile('pagination-bff-', '.d.ts')
        tmp.deleteOnExit()
        def generated = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
            .generate(fixture, tmp)

        // Strip the FILE_HEADER preamble (the file header contains a
        // "do not edit" comment + the generator version; the golden
        // starts with the model output). This keeps the golden
        // stable across header changes.
        def headerEnd = generated.indexOf('export interface paths {')
        assert headerEnd > 0 : "Generated file missing 'paths' export"
        def generatedBody = generated.substring(headerEnd)
        def goldenBody = golden.text

        assertEquals(
            "Generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the temp file ${tmp.absolutePath}.",
            goldenBody, generatedBody)
    }
}
