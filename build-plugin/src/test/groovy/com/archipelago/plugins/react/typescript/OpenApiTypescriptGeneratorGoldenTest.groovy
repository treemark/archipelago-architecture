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
        // Session 31: the previous home of this test was
        // the `getShell` operation on the
        // `/api/seashell/{shellId}` path, which carried
        //   - path  : shellId       (required, string)
        //   - query : expand        (optional, "beach" | "none")
        //   - header: X-Trace-Id    (optional, string, kebab-case)
        //   - cookie: <none>
        // That operation was retired when the form
        // controller became the single read surface
        // (the old read endpoint was a straight
        // SeaShell-by-UUID; the form's read surfaces a
        // full form DTO with id + version). The test
        // migrates to `putSeashellFormById`, which
        // carries the same kind of multi-location
        // parameter mix:
        //   - path  : id              (required, string, uuid)
        //   - header: X-Archipelago-Form-Intent  (optional, string, enum)
        //   - query : <none>
        //   - cookie: <none>
        // The kebab-case header name still gets the
        // single-quote test, and the path-entry-required
        // invariant still has a check.
        //
        // Expected emitted shape (matches upstream
        // openapi-typescript v7):
        //   path: { id: string; };                 // required location, required entry
        //   header?: { 'X-Archipelago-Form-Intent'?: "SUBMIT_VALIDATE" | "LIVE_VALIDATE"; };
        //                                              // optional location, optional entry
        //   query?: never;                         // empty
        //   cookie?: never;                        // empty
        def fixture = new File(FIXTURE_PATH)
        def tmp = File.createTempFile('pagination-bff-', '.d.ts')
        tmp.deleteOnExit()
        def generated = new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
            .generate(fixture, tmp)

        // Slice out the `operations.putSeashellFormById`
        // block. The first `};` is the closing brace of
        // the `parameters` sub-block, NOT the operation
        // itself. Find the matching close by counting
        // braces from the `putSeashellFormById: {` open.
        def opStart = generated.indexOf('putSeashellFormById: {')
        assertTrue "expected 'putSeashellFormById: {' in generated output", opStart >= 0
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
        assertTrue "could not find closing brace of putSeashellFormById block", opEnd > 0
        def opBlock = generated.substring(opStart, opEnd)

        // The four parameter locations.
        assertTrue "operations.putSeashellFormById.parameters must have `path: { id: string; }`",
            opBlock.contains('path: {')
        assertTrue "operations.putSeashellFormById.parameters must have required `id: string;`",
            opBlock.contains('id: string;')
        assertEquals "id must not be optional (path params are required)",
            -1, opBlock.indexOf('id?:')

        // header location is optional, kebab-case name is quoted.
        assertTrue "operations.putSeashellFormById.parameters must have `header?:` with X-Archipelago-Form-Intent",
            opBlock.contains('header?: {')
        assertTrue "operations.putSeashellFormById.parameters must have quoted 'X-Archipelago-Form-Intent'?: ...;",
            opBlock.contains("'X-Archipelago-Form-Intent'?:")
        assertEquals "unquoted `X-Archipelago-Form-Intent?:` is invalid TS",
            -1, opBlock.indexOf('X-Archipelago-Form-Intent?:')

        // query + cookie locations are empty for this op.
        assertTrue "operations.putSeashellFormById.parameters must have `query?: never;`",
            opBlock.contains('query?: never;')
        assertTrue "operations.putSeashellFormById.parameters must have `cookie?: never;`",
            opBlock.contains('cookie?: never;')
    }
}
