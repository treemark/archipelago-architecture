package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Golden test for the per-operation openapi-fetch SDK layer
 * (sdk.gen.ts).
 *
 * Reads the frozen pagination BFF spec at
 * {@code src/test/resources/typescript/fixtures/pagination-bff.openapi.json},
 * renders the {@code sdk.gen.ts.vm} Velocity template, and
 * asserts byte-equality with the committed golden at
 * {@code src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden}.
 *
 * The golden pins the per-operation function shape: one
 * exported `const` per operation in the spec, each one a
 * thin wrapper around `client.<METHOD>(...)` that injects
 * the spec-derived URL literal. POST/PUT/PATCH with a JSON
 * request body also inject `Content-Type: application/json`.
 * A future regression in the template (wrong method, wrong
 * URL, missing header injection, missing function for an
 * operation) surfaces here as a diff.
 *
 * If you intentionally change the output shape, regenerate
 * the golden by running the generator on the fixture and
 * overwriting the file; do not "fix" the test to be
 * permissive.
 */
class SdkGenTemplateTest {

    private static final String FIXTURE_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'
    private static final String GOLDEN_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.sdk.gen.ts.golden'

    @Test
    void generatesByteIdenticalOutput() {
        def fixture = new File(FIXTURE_PATH)
        def golden = new File(GOLDEN_PATH)
        assertTrue "Fixture missing: ${fixture.absolutePath}", fixture.exists()
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()

        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)
        // Trim a trailing newline so the golden doesn't need one.
        if (generated.endsWith('\n')) {
            generated = generated.substring(0, generated.length() - 1)
        }

        assertEquals(
            "SDK generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output (run the test with -i to see the " +
            "actual text).",
            golden.text, generated)
    }

    @Test
    void hasOneFunctionPerOperation() {
        // The fixture has two operations: GET /api/hello and
        // POST /api/seashell/page. The golden must export
        // exactly these two consts.
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        assertTrue "expected 'export const hello =' in generated SDK",
            generated.contains('export const hello =')
        assertTrue "expected 'export const postPage =' in generated SDK",
            generated.contains('export const postPage =')
    }

    @Test
    void postFunctionInjectsContentTypeJsonHeader() {
        // The postPage operation takes a JSON body. The
        // generator must inject Content-Type: application/json
        // so the consumer doesn't have to remember to.
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        assertTrue "expected postPage to use client.POST",
            generated.contains('client.POST(')
        assertTrue "expected postPage to inject Content-Type",
            generated.contains("'Content-Type': 'application/json'")
    }

    @Test
    void getFunctionDoesNotInjectContentTypeHeader() {
        // The hello operation is GET with no body. The
        // generator must not inject a Content-Type header
        // into the hello function — it'd be invalid on a GET
        // and would be visible noise in the request.
        // The postPage function (also in the fixture) IS
        // allowed to inject Content-Type, so we check the
        // hello function in isolation.
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        // Confirm hello uses client.get with the right URL.
        assertTrue "expected hello to use client.GET",
            generated.contains('client.GET(')
        assertTrue "expected hello to target /api/hello",
            generated.contains("'/api/hello'")

        // Slice out the hello function body (between
        // 'export const hello' and the next top-level
        // declaration) and assert it has no Content-Type.
        def helloStart = generated.indexOf('export const hello')
        assertTrue "expected 'export const hello' in output", helloStart >= 0
        def helloEnd = generated.indexOf(");", helloStart) + 2
        def helloBlock = generated.substring(helloStart, helloEnd)
        def msg = "hello (GET) must not inject Content-Type; got body:\n" + helloBlock
        assertEquals(msg, -1, helloBlock.indexOf('Content-Type'))
    }
}
