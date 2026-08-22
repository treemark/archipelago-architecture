package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Golden + shape tests for the per-operation openapi-fetch
 * SDK layer ({@code sdk.gen.ts}). The signature is the
 * controller-mirror shape (positional required args + a
 * named optional {@code options?}, direct
 * {@code Promise<successBody>} return — see
 * {@code dev-log/pagination-java-velocity-generator.md}
 * Session 3b+++ for the rationale).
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
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        assertTrue "expected 'export const hello =' in generated SDK",
            generated.contains('export const hello =')
        assertTrue "expected 'export const postPage =' in generated SDK",
            generated.contains('export const postPage =')
        assertTrue "expected 'export const getShell =' in generated SDK",
            generated.contains('export const getShell =')
    }

    @Test
    void postFunctionInjectsContentTypeJsonHeader() {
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
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        assertTrue "expected hello to use client.GET",
            generated.contains('client.GET(')
        assertTrue "expected hello to target /api/hello",
            generated.contains("'/api/hello'")

        def helloStart = generated.indexOf('export const hello')
        assertTrue "expected 'export const hello' in output", helloStart >= 0
        def helloEnd = generated.indexOf(");", helloStart) + 2
        def helloBlock = generated.substring(helloStart, helloEnd)
        def msg = "hello (GET) must not inject Content-Type; got body:\n" + helloBlock
        assertEquals(msg, -1, helloBlock.indexOf('Content-Type'))
    }

    private static List<Integer> signatureSpan(String generated, String opId) {
        def openMarker = "export const ${opId} = async ("
        def open = generated.indexOf(openMarker)
        if (open < 0) return [null, null]
        def arrow = generated.indexOf('=> {', open)
        if (arrow < 0) return [null, null]
        return [open, arrow + 4]
    }

    @Test
    void postPageSignatureMirrorsController() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'postPage')
        assertTrue "expected 'export const postPage = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        assertTrue "postPage must have positional `request:` arg",
            sig.contains('request: components["schemas"]["PaginationRequest"]')
        assertTrue "postPage must have `options?:` block",
            sig.contains('options?:')
        assertTrue "postPage options must have `signal?: AbortSignal;`",
            sig.contains('signal?: AbortSignal;')
        assertEquals "postPage body must be positional, not in options",
            -1, sig.indexOf('body:')
        assertTrue "postPage signature must include Promise<...> return annotation",
            sig.contains('Promise<NonNullable<operations["postPage"]["responses"][200]>>')
    }

    @Test
    void helloSignatureHasNoPositionalArgs() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'hello')
        assertTrue "expected 'export const hello = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        def openParen = sig.indexOf('(')
        def optionsStart = sig.indexOf('options?: {')
        assertTrue "hello must have `options?: {`", optionsStart >= 0
        def preOptions = sig.substring(openParen + 1, optionsStart).trim()
        assertEquals "hello must have no positional args; got: '${preOptions}'",
            "", preOptions
    }

    @Test
    void getShellSignatureExposesPathParamAsPositional() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'getShell')
        assertTrue "expected 'export const getShell = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        assertTrue "getShell must have positional `shellId: string,`",
            sig.contains('shellId: string,')
        assertEquals "shellId must not be optional (path param)",
            -1, sig.indexOf('shellId?:')

        def optionsStart = sig.indexOf('options?: {')
        assertTrue "getShell must have `options?: {`", optionsStart >= 0
        def optionsEnd = sig.indexOf('}', optionsStart) + 1
        def options = sig.substring(optionsStart, optionsEnd)

        assertTrue "getShell options must have `expand?: \"beach\" | \"none\";`",
            options.contains('expand?: "beach" | "none";')
        assertTrue "getShell options must have quoted `'X-Trace-Id'?: string;`",
            options.contains("'X-Trace-Id'?: string;")
        assertEquals "unquoted `X-Trace-Id?:` is invalid TS",
            -1, options.indexOf('X-Trace-Id?:')
        assertTrue "getShell options must have `signal?: AbortSignal;`",
            options.contains('signal?: AbortSignal;')
        assertTrue "client.get URL must keep {shellId} placeholder",
            generated.contains("'/api/seashell/{shellId}'")
    }

    @Test
    void getShellReturnTypeIsSuccessBody() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'getShell')
        assertTrue "expected 'export const getShell = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        assertTrue "getShell return type must be Promise<NonNullable<operations[\"getShell\"][\"responses\"][200]>>; got: '${sig}'",
            sig.contains('Promise<NonNullable<operations["getShell"]["responses"][200]>>')
    }

    @Test
    void postPageReturnTypeIsSuccessBody() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'postPage')
        assertTrue "expected 'export const postPage = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        assertTrue "postPage return type must be Promise<NonNullable<operations[\"postPage\"][\"responses\"][200]>>; got: '${sig}'",
            sig.contains('Promise<NonNullable<operations["postPage"]["responses"][200]>>')
    }

    @Test
    void helloReturnTypeIsSuccessBody() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def span = signatureSpan(generated, 'hello')
        assertTrue "expected 'export const hello = async (' in output", span[0] != null
        def sig = generated.substring((int) span[0], (int) span[1])

        assertTrue "hello return type must be Promise<NonNullable<operations[\"hello\"][\"responses\"][200]>>; got: '${sig}'",
            sig.contains('Promise<NonNullable<operations["hello"]["responses"][200]>>')
    }

    @Test
    void getShellUnwrapsResponse() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def arrowIdx = generated.indexOf('=> {', generated.indexOf('export const getShell')) + 4
        def bodyEnd = generated.indexOf('};', arrowIdx) + 2
        def body = generated.substring(arrowIdx, bodyEnd)

        // The unwrap narrows on `data` (the discriminated
        // union arm where `data?: never` is the error arm).
        // After `if (!response.data) throw response.error;`,
        // `response.data` is the success body.
        assertTrue "getShell must throw on no-data", body.contains('if (!response.data) throw response.error;')
        assertTrue "getShell must return response.data with `as` cast",
            body.contains('return response.data as NonNullable<operations["getShell"]["responses"][200]>;')
    }

    @Test
    void postPageUnwrapsResponse() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def arrowIdx = generated.indexOf('=> {', generated.indexOf('export const postPage')) + 4
        def bodyEnd = generated.indexOf('};', arrowIdx) + 2
        def body = generated.substring(arrowIdx, bodyEnd)

        assertTrue "postPage must throw on no-data", body.contains('if (!response.data) throw response.error;')
        assertTrue "postPage must return response.data with `as` cast",
            body.contains('return response.data as NonNullable<operations["postPage"]["responses"][200]>;')
    }

    @Test
    void getShellForwardsOptionalQueryAndHeader() {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.SDK_TEMPLATE, model)

        def arrowIdx = generated.indexOf('=> {', generated.indexOf('export const getShell')) + 4
        def bodyEnd = generated.indexOf('};', arrowIdx) + 2
        def body = generated.substring(arrowIdx, bodyEnd)

        assertTrue "getShell body must reference `options.expand`",
            body.contains('options.expand')
        assertTrue "getShell body must reference `options.[' + '\"X-Trace-Id\"' + ']` (computed access)",
            body.contains('options.["X-Trace-Id"]')
        assertTrue "getShell body must construct `{ expand: options.expand }`",
            body.contains('expand: options.expand')
        assertTrue "getShell body must construct `{ ' + \"'\" + 'X-Trace-Id' + \"'\" + ': options.[' + '\"X-Trace-Id\"' + '] }`",
            body.contains("'X-Trace-Id': options.[\"X-Trace-Id\"]")
    }
}
