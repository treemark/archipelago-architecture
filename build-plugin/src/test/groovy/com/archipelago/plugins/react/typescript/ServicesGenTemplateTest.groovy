package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Golden + shape tests for the per-tag
 * {@code services/<tag>.gen.ts} class file template
 * ({@code services.gen.ts.vm}) — the Session 3b++ per-tag
 * SDK layout that replaces the flat {@code sdk.gen.ts}.
 *
 * One file per unique OpenAPI {@code tags[0]} value,
 * exporting a {@code *Service} class with one strongly-typed
 * {@code async} method per operation. See
 * {@code dev-log/pagination-class-per-tag-sdk.md} for the
 * full design rationale.
 */
class ServicesGenTemplateTest {

    private static final String FIXTURE_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'

    private static String renderService(String tag) {
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        return generator.renderForTag(
            OpenApiTypescriptGenerator.SERVICES_TEMPLATE, model, tag)
    }

    @Test
    void seashellServiceByteIdenticalToGolden() {
        def golden = new File('src/test/resources/typescript/fixtures/pagination-bff.services.seashell.gen.ts.golden')
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()
        def generated = renderService('seashell')
        // Velocity emits a trailing blank line after the
        // closing `}` of the class. Strip ALL trailing
        // whitespace so the comparison is robust to
        // whitespace-only differences at end-of-file.
        generated = generated.replaceAll(/\s+$/, '')
        assertEquals(
            "seashell service generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output.",
            golden.text.replaceAll(/\s+$/, ''), generated)
    }

    @Test
    void helloServiceByteIdenticalToGolden() {
        def golden = new File('src/test/resources/typescript/fixtures/pagination-bff.services.hello.gen.ts.golden')
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()
        def generated = renderService('hello')
        generated = generated.replaceAll(/\s+$/, '')
        assertEquals(
            "hello service generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output.",
            golden.text.replaceAll(/\s+$/, ''), generated)
    }

    @Test
    void typesGenByteIdenticalToGolden() {
        def golden = new File('src/test/resources/typescript/fixtures/pagination-bff.types.gen.ts.golden')
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def generated = generator.renderWithHeader(
            OpenApiTypescriptGenerator.TYPES_GEN_TEMPLATE, model)
        generated = generated.replaceAll(/\s+$/, '')
        assertEquals(
            "types.gen.ts generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output.",
            golden.text.replaceAll(/\s+$/, ''), generated)
    }

    @Test
    void servicesIndexByteIdenticalToGolden() {
        def golden = new File('src/test/resources/typescript/fixtures/pagination-bff.services.index.ts.golden')
        assertTrue "Golden missing: ${golden.absolutePath}", golden.exists()
        def fixture = new File(FIXTURE_PATH)
        def generator = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
        def model = generator.parseModel(fixture)
        def tags = new com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator.TemplateUtil()
            .uniqueTags(model)
        def generated = generator.renderServicesBarrel(model, tags)
        generated = generated.replaceAll(/\s+$/, '')
        assertEquals(
            "services/index.ts generator output diverged from golden. " +
            "Diff the two files at ${golden.absolutePath} vs " +
            "the rendered output.",
            golden.text.replaceAll(/\s+$/, ''), generated)
    }
}
