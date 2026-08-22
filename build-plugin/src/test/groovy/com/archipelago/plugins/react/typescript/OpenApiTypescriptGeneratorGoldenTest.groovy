package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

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
 * getting an enum union wrong, dropping a path/query/header/cookie
 * parameter from {@code operations[opId].parameters} — surfaces
 * here as a diff.
 *
 * If you intentionally change the output shape, regenerate
 * the golden by running the generator on the fixture and
 * overwriting the file; do not "fix" the test to be
 * permissive.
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

    @Test
    void operationsGetShellParametersHasRealTypes() {
        // Regression net for the Session 3b+++ fix to
        // `openapi-typescript.d.ts.vm`. The
        // `operations[opId].parameters` block must carry the
        // real `path / query / header / cookie` types per
        // the spec, NOT a `?: never` placeholder. If a
        // future change re-introduces the placeholder
        // (e.g. by reading the wrong model field, or by
        // dropping the `#foreach( $p in $locParams )`
        // block), this test catches it.
        //
        // The getShell operation in the fixture has:
        //   - path  : shellId       (required, string)
        //   - query : expand        (optional, "beach" | "none")
        //   - header: X-Trace-Id    (optional, string, kebab-case)
        //   - cookie: <none>
        //
        // Expected emitted shape (matches upstream
        // openapi-typescript v7):
        //   path: { shellId: string; };        // required location, required entry
        //   query?: { expand?: "beach" | "none"; };   // optional location, optional entry
        //   header?: { 'X-Trace-Id'?: string; };  // optional location, optional entry
        //   cookie?: never;                    // empty
        def fixture = new File(FIXTURE_PATH)
        def tmp = File.createTempFile('pagination-bff-', '.d.ts')
        tmp.deleteOnExit()
        def generated = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
            .generate(fixture, tmp)

        // Slice out the `operations.getShell` block. The
        // first `};` is the closing brace of the
        // `parameters` sub-block, NOT the operation itself.
        // Find the matching close by counting braces from
        // the `getShell: {` open.
        def opStart = generated.indexOf('getShell: {')
        assertTrue "expected 'getShell: {' in generated output", opStart >= 0
        def depth = 0
        def opEnd = -1
        for (int i = opStart; i < generated.length() - 1; i++) {
            if (generated.charAt(i) == '{') depth++
            if (generated.charAt(i) == '}' && generated.charAt(i + 1) == ';') {
                depth--
                if (depth == 0) {
                    opEnd = i + 2
                    break
                }
            }
        }
        assertTrue "could not find closing brace of getShell block", opEnd > 0
        def opBlock = generated.substring(opStart, opEnd)

        // The four parameter locations.
        assertTrue "operations.getShell.parameters must have `path: { shellId: string; }`",
            opBlock.contains('path: {')
        assertTrue "operations.getShell.parameters must have required `shellId: string;`",
            opBlock.contains('shellId: string;')
        assertEquals "shellId must not be optional (path params are required)",
            -1, opBlock.indexOf('shellId?:')

        // query location is optional because all entries are optional.
        assertTrue "operations.getShell.parameters must have `query?:` with expand",
            opBlock.contains('query?: {')
        assertTrue "operations.getShell.parameters must have `expand?:` with literal union",
            opBlock.contains('expand?: "beach" | "none";')

        // header location is optional, kebab-case name is quoted.
        assertTrue "operations.getShell.parameters must have `header?:` with X-Trace-Id",
            opBlock.contains('header?: {')
        assertTrue "operations.getShell.parameters must have quoted 'X-Trace-Id'?: string;",
            opBlock.contains("'X-Trace-Id'?: string;")
        assertEquals "unquoted `X-Trace-Id?:` is invalid TS",
            -1, opBlock.indexOf('X-Trace-Id?:')

        // cookie location is empty.
        assertTrue "operations.getShell.parameters must have `cookie?: never;`",
            opBlock.contains('cookie?: never;')
    }
}
