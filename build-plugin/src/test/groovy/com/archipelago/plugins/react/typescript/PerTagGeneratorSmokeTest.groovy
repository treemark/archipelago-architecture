package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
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

        // Two operations: postPage and getShell
        assertTrue "postPage method present",
            seashell.contains('async postPage(')
        assertTrue "getShell method present",
            seashell.contains('async getShell(')

        // Init interfaces
        assertTrue "PostPageInit interface present",
            seashell.contains('export interface PostPageInit')
        assertTrue "GetShellInit interface present",
            seashell.contains('export interface GetShellInit')

        // Response aliases
        assertTrue "PostPageResponse alias present",
            seashell.contains('export type PostPageResponse =')
        assertTrue "GetShellResponse alias present",
            seashell.contains('export type GetShellResponse =')

        // Method bodies use the right HTTP method verb
        assertTrue "postPage uses client.POST",
            seashell.contains('this.client.POST(')
        assertTrue "getShell uses client.GET",
            seashell.contains('this.client.GET(')

        // Unwrap-throw-cast pattern, like the flat SDK
        assertTrue "postPage throws on no-data",
            seashell.contains('if (!response.data) throw response.error;')
        assertTrue "postPage casts to PostPageResponse",
            seashell.contains('return response.data as PostPageResponse;')

        // Path-param block for getShell
        assertTrue "getShell emits path: init.path block",
            seashell.contains('path: init.path,')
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
        println "Regenerated goldens from ${out}"
    }
}
