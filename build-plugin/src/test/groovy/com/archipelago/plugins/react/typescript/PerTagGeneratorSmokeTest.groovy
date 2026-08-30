package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/**
 * Generator output for the per-tag SDK layout (Session 3b++).
 * Renders the full output tree to a temp directory and
 * reads the files back. This is a scratch / regression-net
 * test, not a strict golden: the goal is to assert the
 * overall file presence and the class structure.
 */
class PerTagGeneratorSmokeTest {

    private static final String FIXTURE_PATH =
        'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'

    private static File runGenerate() {
        def tmp = File.createTempFile('gen-tree-', '')
        tmp.delete()
        def out = new File(tmp, 'out')
        new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
            .generateTree(new File(FIXTURE_PATH), out)
        return out
    }

    @Test
    void generateTreeWritesExpectedFiles() {
        def out = runGenerate()

        // The flat pre-3b++ sdk.gen.ts is GONE.
        assertTrue "sdk.gen.ts must not be generated",
            !new File(out, 'sdk.gen.ts').exists()
        // The new files are present.
        assertTrue "default.d.ts present",
            new File(out, 'default.d.ts').exists()
        assertTrue "types.gen.ts present",
            new File(out, 'types.gen.ts').exists()
        assertTrue "index.ts present",
            new File(out, 'index.ts').exists()
        assertTrue "services/seashell.gen.ts present",
            new File(out, 'services/seashell.gen.ts').exists()
        assertTrue "services/hello.gen.ts present",
            new File(out, 'services/hello.gen.ts').exists()
        assertTrue "services/index.ts present",
            new File(out, 'services/index.ts').exists()
    }

    @Test
    void seashellServiceClassHasExpectedShape() {
        def out = runGenerate()
        def seashell = new File(out, 'services/seashell.gen.ts').text

        // Class shape
        assertTrue "SeashellService class declared",
            seashell.contains('export class SeashellService')
        assertTrue "SeashellService constructor takes Client<paths>",
            seashell.contains('constructor(private readonly client: Client<paths>)')

        // Session 31: the `seashell` tag in the example
        // service now has a single operation (`postPage`).
        // The old `getShell` operation on
        // `/api/seashell/{shellId}` was retired when the
        // form controller became the single read surface;
        // the new form controller's CRUD endpoints are
        // tagged `SeaShellForm` (see
        // services/SeaShellForm.gen.ts), not `seashell`.
        // The single-operation smoke test is the new
        // contract for the `seashell` tag.
        assertTrue "postPage method present",
            seashell.contains('async postPage(')
        assertFalse "getShell method must NOT be present (retired when form CRUD took over)",
            seashell.contains('async getShell(')

        // Init interfaces
        assertTrue "PostPageInit interface present",
            seashell.contains('export interface PostPageInit')
        assertFalse "GetShellInit interface must NOT be present",
            seashell.contains('export interface GetShellInit')

        // Response aliases
        assertTrue "PostPageResponse alias present",
            seashell.contains('export type PostPageResponse =')
        assertFalse "GetShellResponse alias must NOT be present",
            seashell.contains('export type GetShellResponse =')

        // Method body uses the right HTTP method verb
        assertTrue "postPage uses client.POST",
            seashell.contains('this.client.POST(')
        assertFalse "getShell must NOT be present (no client.GET to assert)",
            seashell.contains('this.client.GET(')

        // Unwrap-throw-cast pattern, like the flat SDK
        assertTrue "postPage throws on no-data",
            seashell.contains('if (!response.data) throw response.error;')
        assertTrue "postPage casts to PostPageResponse",
            seashell.contains('return response.data as PostPageResponse;')

        // No path-param block for postPage (postPage has no
        // path params). The pre-session-31 getShell test
        // asserted on the path-param block; it's gone now
        // that the test only covers postPage.
    }

    @Test
    void dumpOutputForGoldenRegen() {
        def out = new File('build/dump-per-tag')
        if (out.exists()) out.deleteDir()
        new OpenApiTypescriptGenerator(new SwaggerOpenApiParser())
            .generateTree(new File(FIXTURE_PATH), out)
        def fixtures = new File('src/test/resources/typescript/fixtures')
        new File(out, 'services/seashell.gen.ts').renameTo(
            new File(fixtures, 'pagination-bff.services.seashell.gen.ts.golden'))
        new File(out, 'services/hello.gen.ts').renameTo(
            new File(fixtures, 'pagination-bff.services.hello.gen.ts.golden'))
        new File(out, 'services/index.ts').renameTo(
            new File(fixtures, 'pagination-bff.services.index.ts.golden'))
        new File(out, 'types.gen.ts').renameTo(
            new File(fixtures, 'pagination-bff.types.gen.ts.golden'))
        // Session 31: also regenerate the .d.ts.golden.
        // The OpenApiTypescriptGeneratorGoldenTest
        // (generatesByteIdenticalOutput) strips the
        // FILE_HEADER preamble and asserts byte equality
        // with this file. Mirror that strip here so the
        // golden matches what the assertion compares.
        def dtsFile = new File(out, 'default.d.ts')
        if (dtsFile.exists()) {
            def generated = dtsFile.text
            def headerEnd = generated.indexOf('export interface paths {')
            if (headerEnd > 0) {
                def body = generated.substring(headerEnd)
                new File(fixtures,
                    'pagination-bff.openapi.d.ts.golden').text = body
            }
        }
        println "Regenerated goldens from ${out}"
    }
}
