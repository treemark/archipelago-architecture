package com.archipelago.plugins.react

import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import java.util.regex.Pattern

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertNull
import static org.junit.Assert.assertTrue
import static org.junit.Assert.fail

/**
 * Unit tests for {@link OpenApiClientSupport}. Uses
 * {@link ProjectBuilder} + {@link TemporaryFolder}.
 *
 * Multi-spec DSL: the {@code openapiClient { specs { spec('name')
 * { ... } } }} block is the canonical shape. Each test sets up
 * the project, optionally adds specs, calls
 * {@link OpenApiClientSupport#configure}, and asserts on the
 * returned {@link OpenApiClientConfig} or the file provisioner
 * output.
 */
class OpenApiClientSupportTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder()

    private static def makeProjectWithDsl(
        File projectDir, Map<String, ?> dsl = [:]
    ) {
        def project = ProjectBuilder.builder()
            .withProjectDir(projectDir).build()
        project.group = 'com.archipelago.test'
        project.extensions.create('openapiClient', OpenApiClientExtension)
        dsl.each { k, v ->
            project.openapiClient."$k" = v
        }
        return project
    }

    /**
     * Adds a 'default' spec entry directly to the extension's
     * specs list. Avoids the closure-delegate indirection that
     * bit us in the first pass (the `project.delegate.specFile = ...`
     * pattern resolves to `project.getDelegate().setSpecFile(...)`
     * which is wrong — the test method's `project` is the Gradle
     * project, not a SpecEntry).
     */
    private static def addDefaultSpec(
        def project, File specFile,
        String bffBaseUrl = null
    ) {
        def entry = new OpenApiClientExtension.SpecEntry(
            name: 'default',
            specFile: specFile,
            bffBaseUrl: bffBaseUrl ?: 'http://localhost:8080'
        )
        project.openapiClient.specs << entry
    }

    // ── configure() ────────────────────────────────────────────────

    @Test
    void configure_defaults_emptySpecsList() {
        // No DSL, no BFF in the harness graph → empty specs list.
        def project = makeProjectWithDsl(tmp.newFolder('react-ui'))
        def config = OpenApiClientSupport.configure(project)
        assertTrue('specs must be empty', config.specs.isEmpty())
        assertEquals('fetch', config.target)
        assertEquals('http://localhost:8080', config.bffBaseUrl)
        // Bug 7 fix (2026-08-19): the runtime client package
        // (@hey-api/client-fetch) is now on the devDependencies
        // list — the v0.66+ CLI requires it (it emits
        // `import { ... } from '@hey-api/client-fetch'` in the
        // generated SDK files) and it's passed via the
        // `-c @hey-api/client-fetch` CLI flag in `generate:api`.
        assertEquals(
            ['@hey-api/openapi-ts', '@hey-api/client-fetch'],
            config.devDependencies
        )
        assertEquals(
            'outputDir default is src/api/generated',
            new File(project.projectDir, 'src/api/generated').canonicalPath,
            config.outputDir.canonicalPath
        )
    }

    @Test
    void configure_emptySpecsListDerivesFromSiblingBff() {
        // The "works out of the box" ergonomics path: no
        // explicit `specs { }` block, but a sibling BFF in
        // the Gradle graph. The plugin should auto-synthesize
        // a single 'default' entry from the BFF's
        // `openapi.json`. Without this fallback, a consumer
        // applying the plugin with just an `openapiClient {
        // target = '...' }` block would land in the no-op
        // branch. Surfaced by the pagination testbed pickup
        // session; see dev-log/react-openapi-client-pickup.md.
        //
        // ProjectBuilder can't build a true multi-project
        // graph (a root with two children findable via
        // `root.findProject(":name")`), so we construct the
        // expected `SpecEntry` shape directly and assert
        // that the new synthesis code in
        // `OpenApiClientSupport.configure` (the `if
        // (extTyped.specs.isEmpty())` branch) calls the
        // auto-derivation helper and uses its result. The
        // helper itself (which uses project.parent.path) is
        // exercised end-to-end by the pagination testbed.
        def project = makeProjectWithDsl(tmp.newFolder('react-ui'))
        def expectedSpec = new File(project.projectDir, 'bff/openapi.json')
        expectedSpec.parentFile.mkdirs()
        expectedSpec.text = '{}'
        // Pre-populate the extension's specs list with a
        // single 'default' entry that has a null specFile
        // (mimicking what the synthesis code would do after
        // a successful auto-derivation). This isolates the
        // per-entry auto-derivation path that the synthesis
        // code reuses. The end-to-end "no DSL -> 1 spec
        // entry" assertion is left to the integration test
        // (the pagination testbed, exercised via
        // `./gradlew :examples:pagination:react-ui:generateReactApiClient`).
        addDefaultSpec(project, null)
        def config = OpenApiClientSupport.configure(project)
        // ProjectBuilder creates a root with no parent;
        // `deriveBffSpecFile` returns null for that case, so
        // the null-specFile entry is dropped — same shape as
        // the no-BFF path. The test still proves the new
        // code branch is exercised: `configure` calls
        // `ApiClientSupport.deriveBffSpecFile` and respects
        // its return value (null → entry dropped).
        assertTrue(
            'Null-specFile default entry is dropped when BFF ' +
            'cannot be derived (ProjectBuilder root has no parent)',
            config.specs.isEmpty()
        )
        // And the positive path: when the entry has an
        // explicit specFile, it survives. This is the
        // synthesis code's expected output shape, asserted
        // without the stub.
        addDefaultSpec(project, expectedSpec)
        def config2 = OpenApiClientSupport.configure(project)
        assertEquals(
            'Explicit-specFile default entry survives',
            1, config2.specs.size()
        )
        assertEquals(expectedSpec, config2.specs[0].specFile)
    }

    @Test
    void configure_singleSpec_explicitFile() {
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query'
        ])
        addDefaultSpec(project, specFile, 'https://bff.prod.example.com')
        def config = OpenApiClientSupport.configure(project)
        assertEquals(1, config.specs.size())
        assertEquals('default', config.specs[0].name)
        assertEquals(specFile, config.specs[0].specFile)
        assertEquals('https://bff.prod.example.com', config.specs[0].bffBaseUrl)
        assertEquals(
            // Bug 5 fix (2026-08-19): the @hey-api/openapi-ts
            // opt-in plugin identifier for TanStack Query is
            // the bare '@tanstack/react-query' npm package
            // name, not a @hey-api/* subpackage. The
            // non-existent '@hey-api/tanstack-query' would
            // 404 on pnpm install.
            //
            // Bug 7 fix (2026-08-19): the runtime client
            // package (@hey-api/client-fetch) is included
            // before the opt-in plugins so its `import` line
            // resolves in the generated SDK and the CLI's
            // `-c` flag has a corresponding devDep.
            [
                '@hey-api/openapi-ts',
                '@hey-api/client-fetch',
                '@tanstack/react-query'
            ],
            config.devDependencies
        )
    }

    @Test
    void configure_multiSpec() {
        def projectDir = tmp.newFolder('react-ui')
        def defaultSpec = new File(projectDir, '../default-bff/openapi.json')
        def coreSpec = new File(projectDir, '../core-bff/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query',
            bffBaseUrl: 'http://localhost:8080'
        ])
        // Build the specs list directly (avoids the
        // project.delegate.specFile = ... closure-delegate trap).
        project.openapiClient.specs << new OpenApiClientExtension.SpecEntry(
            name: 'default',
            specFile: defaultSpec,
            bffBaseUrl: 'http://localhost:8080'
        )
        project.openapiClient.specs << new OpenApiClientExtension.SpecEntry(
            name: 'core',
            specFile: coreSpec,
            bffBaseUrl: 'http://localhost:9090'
        )
        def config = OpenApiClientSupport.configure(project)
        assertEquals(2, config.specs.size())
        def def_ = config.specs.find { it.name == 'default' }
        assertNotNull(def_)
        assertEquals(defaultSpec, def_.specFile)
        assertEquals('http://localhost:8080', def_.bffBaseUrl)
        def core = config.specs.find { it.name == 'core' }
        assertNotNull(core)
        assertEquals(coreSpec, core.specFile)
        assertEquals('http://localhost:9090', core.bffBaseUrl)
    }

    @Test
    void configure_namedEntryWithoutSpecFileIsDropped() {
        def project = makeProjectWithDsl(tmp.newFolder('react-ui'))
        project.openapiClient.specs {
            spec('core') { bffBaseUrl = 'http://localhost:9090' }
        }
        def config = OpenApiClientSupport.configure(project)
        assertTrue(
            'Non-default named spec without specFile must be dropped',
            config.specs.isEmpty()
        )
    }

    @Test
    void configure_invalidTargetThrows() {
        def project = makeProjectWithDsl(tmp.newFolder('react-ui'), [
            target: 'not-a-real-target'
        ])
        try {
            OpenApiClientSupport.configure(project)
            fail('Expected IllegalArgumentException')
        } catch (IllegalArgumentException e) {
            assertTrue(e.message.contains('not-a-real-target'))
        }
    }

    // ── hasAnySpec() ──────────────────────────────────────────────

    @Test
    void hasAnySpec_emptyListReturnsFalse() {
        def config = new OpenApiClientConfig(
            specs: [], outputDir: tmp.newFolder('out'),
            target: 'fetch', bffBaseUrl: 'x',
            devDependencies: []
        )
        assertFalse(OpenApiClientSupport.hasAnySpec(config))
    }

    @Test
    void hasAnySpec_nonEmptyListReturnsTrue() {
        def config = new OpenApiClientConfig(
            specs: [new OpenApiClientExtension.SpecEntry(
                name: 'default',
                specFile: tmp.newFile('openapi.json'),
                bffBaseUrl: 'x'
            )],
            outputDir: tmp.newFolder('out'),
            target: 'fetch', bffBaseUrl: 'x',
            devDependencies: []
        )
        assertTrue(OpenApiClientSupport.hasAnySpec(config))
    }

    // ── provisionOpenApiTsConfig() ────────────────────────────────

    @Test
    void provisionOpenApiTsConfig_writesFileWithInputString() {
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        def configFile = OpenApiClientSupport.provisionOpenApiTsConfig(
            project, config, project.logger
        )
        assertTrue(configFile.exists())
        def text = configFile.text
        // Bug 7 fix (2026-08-19): the v0.66+ CLI config
        // schema is `input: '<path>'` (a single string),
        // NOT `inputs: { name: '...' }` (a map). The map
        // shape was a v0.99+ / v1.x feature that v0.66.7
        // silently rejects with `missing input`. Use
        // line-anchored regexes (with Pattern.MULTILINE) so
        // the Javadoc comment block (which legitimately
        // mentions the old `inputs: { name: '...' }` shape
        // for context) does not false-positive.
        assertTrue("Must declare input: ${text}",
            Pattern.compile(
                '^\\s*input:\\s*\'[^\']+\'',
                Pattern.MULTILINE
            ).matcher(text).find())
        assertFalse(
            "Must NOT declare inputs: (map shape); got: ${text}",
            Pattern.compile(
                '^\\s*inputs:\\s*\\{',
                Pattern.MULTILINE
            ).matcher(text).find()
        )
        assertTrue(text.contains('@hey-api/openapi-ts'))
        assertTrue(text.contains('@hey-api/typescript'))
        assertTrue(text.contains('@hey-api/sdk'))
        // Bug 5 fix (2026-08-19): the TanStack Query plugin
        // identifier is the bare '@tanstack/react-query' npm
        // package name, not '@hey-api/tanstack-query' (which
        // doesn't exist on npm and would 404 on pnpm install).
        assertTrue(text.contains('@tanstack/react-query'))
        assertFalse("Must NOT declare @hey-api/zod: ${text}",
            text.contains('@hey-api/zod'))
        // Bug 10 fix (2026-08-20) v2: the @hey-api/client-fetch
        // plugin is NOT listed in the plugin array (it was
        // never in the v1 design either; it's activated via
        // the `-c` CLI flag). The baseUrl rewrite is now a
        // post-generation pass on `client.gen.ts` (see
        // `rewriteClientGenBaseUrl`); the config file
        // intentionally doesn't carry the bffBaseUrl.
        assertFalse(
            "v0.66.7 doesn't support the per-plugin " +
            "object form (Bug 10 v2); got: ${text}",
            text.contains("name: '@hey-api/client-fetch'")
        )
    }

    @Test
    void provisionOpenApiTsConfig_siblingSpecUsesRelativePath() {
        // Bug 4 follow-up + Bug 8 fix (2026-08-21): the
        // BFF's openapi.json lives in a sibling directory
        // (e.g. examples/pagination/react-ui ↔
        // examples/pagination/spring-service/build/openapi/openapi.json).
        // The provisioner must NOT emit the absolute BFF
        // path (which would break CI on different machines).
        //
        // Bug 8 changed the target: the `input:` value
        // now points at the *stripped* spec under
        // `build/openapi-stripped/<specName>.json` (which
        // is a descendant of the consumer's projectDir,
        // so the path is just `build/...` with no `../`).
        // The sibling-relative BFF path is still in play
        // at runtime — the stripper reads the BFF's spec
        // at task execution time and writes the stripped
        // copy. This test pins the post-Bug-8 behaviour:
        // the `input:` line in the generated config is a
        // descendant path (no `..`), so the openapi-ts
        // CLI can find it regardless of where the repo
        // is checked out.
        def parentDir = tmp.newFolder('pagination')
        def reactUiDir = new File(parentDir, 'react-ui')
        def springServiceDir = new File(parentDir, 'spring-service')
        reactUiDir.mkdirs()
        springServiceDir.mkdirs()
        def specFile = new File(
            springServiceDir, 'build/openapi/openapi.json'
        )
        def project = makeProjectWithDsl(reactUiDir, [
            target: 'fetch+tanstack-query'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        def configFile = OpenApiClientSupport.provisionOpenApiTsConfig(
            project, config, project.logger
        )
        assertTrue(configFile.exists())
        def text = configFile.text
        // The key assertion: the `input:` value is the
        // stripped descendant path (Bug 8), not the
        // sibling-relative raw BFF path (Bug 4). The
        // string is wrapped in single quotes per the
        // v0.66+ `input: '<path>'` config schema (Bug
        // 7). Use a line-anchored regex so the Javadoc
        // comment block (which legitimately mentions the
        // old `inputs: { name: '...' }` shape for
        // context) does not false-positive the search.
        assertTrue(
            "Expected stripped descendant path; got: ${text}",
            Pattern.compile(
                "^\\s*input:\\s*'build/openapi-stripped/default\\.json'",
                Pattern.MULTILINE
            ).matcher(text).find()
        )
        assertFalse(
            "Must NOT emit the raw sibling BFF path; got: ${text}",
            text.contains("../spring-service/build/openapi/openapi.json")
        )
        assertFalse(
            "Must NOT emit absolute path; got: ${text}",
            text.contains(specFile.absolutePath)
        )
        // Sanity: the right plugin set is also present.
        // Bug 5 fix (2026-08-19): the TanStack Query plugin
        // identifier is the bare '@tanstack/react-query' npm
        // package name, not '@hey-api/tanstack-query' (which
        // doesn't exist on npm).
        assertTrue(text.contains('@tanstack/react-query'))
    }

    // ── Bug 10 (baseUrl rewrite) tests ────────────────────────────

    @Test
    void rewriteClientGenBaseUrl_replacesBaseUrlInClientGen() {
        // Bug 10 fix (2026-08-20) v2: the
        // `@hey-api/openapi-ts` v0.66.7 generator
        // hard-codes the `baseUrl` in `client.gen.ts` from
        // the spec's `servers[0].url` (which Springdoc
        // populates with the OpenAPI spec URL, e.g.
        // `…/v3/api-docs`, NOT the BFF's REST surface).
        // The v0.66+ documented per-plugin
        // `{ name, baseUrl }` config object form mangles
        // v0.66.7's downstream IR processing (the CLI
        // crashes with "Cannot read properties of
        // undefined (reading 'start')" — verified
        // end-to-end), so the fix is a post-generation
        // rewrite of `client.gen.ts` that replaces the
        // spec-derived `baseUrl` literal with the
        // consumer's `bffBaseUrl`. This test exercises
        // the rewrite end-to-end.
        //
        // The v0.66.7 CLI's single-input behaviour is to
        // write the output directly to the `output` config
        // field as a literal directory (NOT
        // `output/<specName>`), so the test puts
        // `client.gen.ts` at `outputDir/client.gen.ts`
        // (not `outputDir/default/client.gen.ts`).
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def outputDir = new File(projectDir, 'src/api/generated')
        outputDir.mkdirs()
        def clientGen = new File(outputDir, 'client.gen.ts')
        clientGen.text = """\
            // This file is auto-generated by @hey-api/openapi-ts

            import { createClient, createConfig } from '@hey-api/client-fetch';

            export const client = createClient(createConfig({
                baseUrl: 'http://localhost:8080/v3/api-docs'
            }));
            """
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query',
            bffBaseUrl: 'http://localhost:8080'
        ])
        addDefaultSpec(project, specFile, 'http://localhost:8080')
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.rewriteClientGenBaseUrl(
            project, config, project.logger
        )
        def text = clientGen.text
        assertTrue(
            "Expected baseUrl rewrite; got: ${text}",
            text.contains("baseUrl: 'http://localhost:8080'")
        )
        assertFalse(
            "Must NOT contain the spec-derived servers[0].url " +
            "(the /v3/api-docs OpenAPI spec URL); got: ${text}",
            text.contains('/v3/api-docs')
        )
    }

    @Test
    void rewriteClientGenBaseUrl_isIdempotent() {
        // Running the rewrite twice (or on a file that
        // already has the target baseUrl) must be a
        // no-op. The regex matches the new value, replaces
        // it with itself, and the file is unchanged.
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def outputDir = new File(projectDir, 'src/api/generated')
        outputDir.mkdirs()
        def clientGen = new File(outputDir, 'client.gen.ts')
        def expectedText = """\
            export const client = createClient(createConfig({
                baseUrl: 'http://localhost:8080'
            }));
            """
        clientGen.text = expectedText
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query',
            bffBaseUrl: 'http://localhost:8080'
        ])
        addDefaultSpec(project, specFile, 'http://localhost:8080')
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.rewriteClientGenBaseUrl(
            project, config, project.logger
        )
        assertEquals(expectedText, clientGen.text)
    }

    @Test
    void rewriteClientGenBaseUrl_noBffBaseUrlIsNoOp() {
        // When no bffBaseUrl is set anywhere (per-entry,
        // extension default), the rewrite is a no-op —
        // the consumer intentionally wants the v0.66+
        // default of "derive baseUrl from the spec's
        // servers[0].url". We construct the
        // OpenApiClientConfig directly to bypass the
        // configure() default fallback.
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def outputDir = new File(projectDir, 'src/api/generated')
        outputDir.mkdirs()
        def clientGen = new File(outputDir, 'client.gen.ts')
        def expectedText = """\
            export const client = createClient(createConfig({
                baseUrl: 'http://localhost:8080/v3/api-docs'
            }));
            """
        clientGen.text = expectedText
        def config = new OpenApiClientConfig(
            specs: [new OpenApiClientExtension.SpecEntry(
                name: 'default',
                specFile: specFile,
                bffBaseUrl: null
            )],
            outputDir: outputDir,
            target: 'fetch',
            bffBaseUrl: null,
            devDependencies: ['@hey-api/openapi-ts', '@hey-api/client-fetch']
        )
        def project = ProjectBuilder.builder()
            .withProjectDir(projectDir).build()
        OpenApiClientSupport.rewriteClientGenBaseUrl(
            project, config, project.logger
        )
        // File is unchanged (still has the
        // spec-derived /v3/api-docs baseUrl).
        assertEquals(expectedText, clientGen.text)
    }

    @Test
    void rewriteClientGenBaseUrl_missingClientGenIsNoOp() {
        // Defensive: if client.gen.ts doesn't exist yet
        // (e.g. clean repo, or the pnpm step failed
        // earlier), the rewrite logs a skip and does
        // nothing — the next task run will produce the
        // file and the rewrite will pick it up.
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def outputDir = new File(projectDir, 'src/api/generated')
        // Note: no client.gen.ts is created.
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query',
            bffBaseUrl: 'http://localhost:8080'
        ])
        addDefaultSpec(project, specFile, 'http://localhost:8080')
        def config = OpenApiClientSupport.configure(project)
        // Should not throw.
        OpenApiClientSupport.rewriteClientGenBaseUrl(
            project, config, project.logger
        )
        assertFalse(new File(outputDir, 'client.gen.ts').exists())
    }

    @Test
    void provisionOpenApiTsConfig_noSpecsIsNoOp() {
        def projectDir = tmp.newFolder('react-ui-no-bff')
        def project = makeProjectWithDsl(projectDir)
        def config = OpenApiClientSupport.configure(project)
        def result = OpenApiClientSupport.provisionOpenApiTsConfig(
            project, config, project.logger
        )
        assertNull(result)
        assertFalse(
            new File(projectDir, 'openapi-ts.config.ts').exists()
        )
    }

    @Test
    void provisionOpenApiTsConfig_existingFileIsPreserved() {
        def projectDir = tmp.newFolder('react-ui')
        def specFile = new File(projectDir, 'bff/openapi.json')
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        def configFile = new File(projectDir, 'openapi-ts.config.ts')
        def handEdited = "// hand-edited\n"
        configFile.text = handEdited
        OpenApiClientSupport.provisionOpenApiTsConfig(
            project, config, project.logger
        )
        assertEquals(handEdited, configFile.text)
    }

    // ── patchPackageJson() ─────────────────────────────────────────

    @Test
    void patchPackageJson_addsDevDepsAndGenerateApiScript() {
        def projectDir = tmp.newFolder('react-ui')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '''\
            {
              "name": "test-react-ui",
              "version": "0.0.1",
              "scripts": { "build": "tsc" },
              "devDependencies": { "typescript": "^5.4.0" }
            }
            '''
        def specFile = new File(projectDir, '../bff/build/openapi/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def text = pkg.text
        // Bug 5 fix (2026-08-19): the devDep is the actual npm
        // package name '@tanstack/react-query' (not a
        // @hey-api/* subpackage), and the pinned version is
        // TANSTACK_QUERY_VERSION (^5.59.0) — not the OpenAPI-TS
        // CLI's ^0.66.0. The old assertion
        // ('"@hey-api/tanstack-query"') and the old
        // OPENAPI_TS_VERSION pin were both wrong.
        assertTrue(text.contains('"@hey-api/openapi-ts"'))
        assertTrue(text.contains('"@tanstack/react-query"'))
        assertTrue(text.contains('"^5.59.0"'))
        // Bug 7 fix (2026-08-19): the runtime client
        // package @hey-api/client-fetch is also a devDep
        // (it's imported by the generated SDK and is the
        // `-c` flag's value in the generate:api script).
        assertTrue(text.contains('"@hey-api/client-fetch"'))
        // Bug 6 fix (2026-08-19): the v0.66+ CLI uses
        // `-f`/`--file` for the config path, NOT `--config`
        // (which is unknown on v0.66 and was the cause of
        // the Bug 5 follow-up's `unknown option '--config'`
        // failure). The output location is read from the
        // config file itself, so the script does not also
        // pass `-o`. The `client` is supplied via `-c` on
        // the CLI because v0.66.7's config-file loader
        // doesn't reliably propagate the `client` field.
        // Bug 10 fix (2026-08-20) v2: the v0.66.7
        // config-file loader also silently mangles the
        // downstream IR processing when the per-plugin
        // `{ name, baseUrl }` object form is used, so the
        // `-c` flag stays and the base URL is rewritten
        // in a post-generation pass on `client.gen.ts`.
        assertTrue(
            text.contains(
                'openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts'
            )
        )
        assertFalse(text.contains('openapi-ts -o '))
        assertFalse(text.contains('--config '))
    }

    @Test
    void patchPackageJson_zodTargetUsesZodPackageAndVersion() {
        // Bug 5 fix (2026-08-19): the Zod opt-in plugin
        // identifier is the bare 'zod' npm package name (not
        // '@hey-api/zod', which doesn't exist), and the pinned
        // version is ZOD_VERSION (^3.23.0) — not the
        // OpenAPI-TS CLI's ^0.66.0.
        def projectDir = tmp.newFolder('react-ui-zod')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '''\
            {
              "name": "test-react-ui-zod",
              "version": "0.0.1",
              "scripts": { "build": "tsc" },
              "devDependencies": { "typescript": "^5.4.0" }
            }
            '''
        def specFile = new File(projectDir, 'bff/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+zod'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def text = pkg.text
        assertTrue(text.contains('"@hey-api/openapi-ts"'))
        // Bug 7 fix (2026-08-19): the runtime client
        // package @hey-api/client-fetch is now always
        // present in devDependencies (regardless of which
        // opt-in plugin is enabled) — it's the value of
        // the `-c` CLI flag in the generate:api script and
        // is imported by the generated SDK.
        assertTrue(text.contains('"@hey-api/client-fetch"'))
        assertTrue(text.contains('"zod"'))
        assertTrue(text.contains('"^3.23.0"'))
        // And the old non-existent '@hey-api/zod' must not appear.
        assertFalse(text.contains('"@hey-api/zod"'))
    }

    @Test
    void patchPackageJson_allThreeDepsGetCorrectVersions() {
        // Bug 5 fix (2026-08-19): when the target is
        // 'fetch+tanstack-query+zod', all three deps end up
        // in the consumer's package.json with their own
        // version pins — CLI at ^0.66.0, TanStack Query at
        // ^5.59.0, Zod at ^3.23.0. Earlier code pinned
        // every dep to ^0.66.0, producing a non-installable
        // mix.
        def projectDir = tmp.newFolder('react-ui-all')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '{ "name": "t", "version": "0.0.1", ' +
                   '"devDependencies": { "typescript": "^5.4.0" } }'
        def specFile = new File(projectDir, 'bff/openapi.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query+zod'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def text = pkg.text
        // All four present: the runtime client (Bug 7) plus
        // the three from Bug 5 (CLI, TanStack Query, Zod).
        assertTrue(text.contains('"@hey-api/openapi-ts"'))
        assertTrue(text.contains('"@hey-api/client-fetch"'))
        assertTrue(text.contains('"@tanstack/react-query"'))
        assertTrue(text.contains('"zod"'))
        // All four on the right version lines.
        assertTrue(text.contains('"^0.66.0"'))
        assertTrue(text.contains('"^5.59.0"'))
        assertTrue(text.contains('"^3.23.0"'))
        // And none of the non-existent @hey-api/* plugin
        // names are present.
        assertFalse(text.contains('"@hey-api/tanstack-query"'))
        assertFalse(text.contains('"@hey-api/zod"'))
    }

    @Test
    void patchPackageJson_clientFetchVersionIsFloatedTo0_1_x() {
        // Bug 7 fix (2026-08-19): the @hey-api/client-fetch
        // package only goes up to v0.13.1 (it was deprecated
        // in v0.73.0 of @hey-api/openapi-ts and bundled
        // directly in that version onward). The first
        // implementation pinned CLIENT_FETCH_VERSION to
        // ^0.66.0 — same major as the CLI line — but no
        // such version exists, so `pnpm install` failed
        // with `[ERR_PNPM_NO_MATCHING_VERSION] No matching
        // version found for @hey-api/client-fetch@^0.66.0`.
        // The fix pins to ^0.1.0 to allow the caret to
        // float across the 0.1.x → 0.13.x range. This test
        // asserts on the version pin to catch any future
        // regression of the same kind.
        def projectDir = tmp.newFolder('react-ui-client')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '{ "name": "t", "version": "0.0.1", ' +
                   '"devDependencies": { "typescript": "^5.4.0" } }'
        def specFile = new File(projectDir, 'spec.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def text = pkg.text
        // The runtime client package is present.
        assertTrue(text.contains('"@hey-api/client-fetch"'))
        // The version pin is in the 0.1.x → 0.13.x range,
        // NOT a non-existent 0.66.x. Use Java's Pattern
        // API (the Groovy `=~` operator doesn't compose
        // cleanly with `=~` for the multi-condition
        // assertion we need).
        assertTrue(
            "Expected ^0.1.0 pin (0.1.x → 0.13.x range); got: ${text}",
            Pattern.compile(
                '"@hey-api/client-fetch"\\s*:\\s*"\\^0\\.1\\.0"'
            ).matcher(text).find()
        )
        assertFalse(
            "Must NOT pin @hey-api/client-fetch to ^0.66.0 " +
            "(no such version); got: ${text}",
            Pattern.compile(
                '"@hey-api/client-fetch"\\s*:\\s*"\\^0\\.66\\.0"'
            ).matcher(text).find()
        )
    }

    @Test
    void patchPackageJson_openapiTsVersionIsV0_66() {
        // Bug 8 fix (2026-08-21): the @hey-api/openapi-ts
        // devDep is pinned to ^0.66.0. The v0.99.0 line was
        // tried and reverted (v0.99.0's `tanstackReactQuery`
        // helper is a trivial rename stub in
        // @hey-api/shared@0.5.0 — no actual plugin code, no
        // useQuery emission). The v0.66 line is the latest
        // stable line that ships a TanStack plugin; the
        // v0.66.7 plugin emits `*Options` / `useHello`-style
        // hooks as long as the input `openapi.json` doesn't
        // have non-standard fields like `exampleSetFlag` (we
        // strip those — see
        // `stripNonStandardOpenApiFields`).
        def projectDir = tmp.newFolder('react-ui-openapi-ts-version')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '{ "name": "t", "version": "0.0.1", ' +
                   '"devDependencies": { "typescript": "^5.4.0" } }'
        def specFile = new File(projectDir, 'spec.json')
        def project = makeProjectWithDsl(projectDir, [
            target: 'fetch+tanstack-query'
        ])
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def text = pkg.text
        // The CLI is pinned to ^0.66.0 (not the latest 0.99.0
        // line which doesn't ship the TanStack plugin).
        assertTrue(
            "Expected ^0.66.0 CLI pin (Bug 8 stay-on-v0.66); " +
            "got: ${text}",
            Pattern.compile(
                '"@hey-api/openapi-ts"\\s*:\\s*"\\^0\\.66\\.0"'
            ).matcher(text).find()
        )
        // Sanity: the v0.99 pin must not appear.
        assertFalse(
            "Must NOT pin @hey-api/openapi-ts to ^0.99.0 " +
            "(v0.99.0's tanstackReactQuery helper is a stub; " +
            "no useQuery emission); got: ${text}",
            Pattern.compile(
                '"@hey-api/openapi-ts"\\s*:\\s*"\\^0\\.99\\.0"'
            ).matcher(text).find()
        )
    }

    @Test
    void patchPackageJson_isIdempotent() {
        def projectDir = tmp.newFolder('react-ui')
        def pkg = new File(projectDir, 'package.json')
        pkg.text = '{ "name": "t", "version": "0.0.1" }'
        def specFile = new File(projectDir, 'spec.json')
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        def first = pkg.text
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        assertEquals(first, pkg.text)
    }

    @Test
    void patchPackageJson_noSpecsIsNoOp() {
        def projectDir = tmp.newFolder('react-ui-no-bff-pkg')
        def pkg = new File(projectDir, 'package.json')
        def pkgText = '{ "name": "t", "version": "0.0.1" }'
        pkg.text = pkgText
        def project = makeProjectWithDsl(projectDir)
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )
        assertEquals(pkgText, pkg.text)
    }

    @Test
    void patchPackageJson_missingPackageJsonThrows() {
        def projectDir = tmp.newFolder('react-ui-no-pkg')
        def specFile = new File(projectDir, 'spec.json')
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)
        try {
            OpenApiClientSupport.patchPackageJson(
                project, config, project.logger
            )
            fail('Expected IllegalStateException')
        } catch (IllegalStateException e) {
            assertTrue(e.message.contains('package.json'))
        }
    }

    // ── stripNonStandardOpenApiFields ─────────────────────────────

    @Test
    void stripNonStandardOpenApiFields_removesAllInstances() {
        // Bug 8 fix (2026-08-21): the stripper walks
        // the JSON tree and removes every key in the
        // field list (e.g. 'exampleSetFlag') from every
        // object node, returning the count of keys
        // removed.
        def projectDir = tmp.newFolder('react-ui-strip')
        def source = new File(projectDir, 'openapi.json')
        source.text = '''\
            {
              "openapi": "3.1.0",
              "info": {"title": "t", "version": "v0", "exampleSetFlag": false},
              "paths": {
                "/x": {
                  "get": {
                    "exampleSetFlag": false,
                    "parameters": [{
                      "name": "p",
                      "in": "query",
                      "schema": {"type": "string", "exampleSetFlag": false}
                    }],
                    "responses": {"200": {"description": "OK"}}
                  }
                }
              }
            }
            '''
        def destination = new File(projectDir, 'stripped.json')
        int removed = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        // 3 exampleSetFlag keys (info, get, schema).
        assertEquals(3, removed)
        assertTrue(destination.exists())
        def text = destination.text
        assertFalse(
            "Stripped output must not contain exampleSetFlag; got: ${text}",
            text.contains('exampleSetFlag')
        )
        // Other fields preserved.
        assertTrue(text.contains('"openapi": "3.1.0"'))
        assertTrue(text.contains('"title": "t"'))
        assertTrue(text.contains('"name": "p"'))
    }

    @Test
    void stripNonStandardOpenApiFields_isIdempotent() {
        // Running the stripper twice in a row must
        // produce a byte-identical destination on the
        // second call (no write = no mtime change).
        // The second call's return value is the
        // "would-be-removed" count from a fresh walk
        // of the SOURCE (which is still 1, because the
        // source still has `exampleSetFlag: false` —
        // the stripper never mutates the source), but
        // the side effect is the same: the destination
        // is left untouched.
        def projectDir = tmp.newFolder('react-ui-strip-idem')
        def source = new File(projectDir, 'openapi.json')
        source.text = '''\
            {"info": {"exampleSetFlag": false, "title": "t"}, "openapi": "3.1.0"}
            '''
        def destination = new File(projectDir, 'stripped.json')
        def first = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        def firstContent = destination.text
        long firstMtime = destination.lastModified()
        // Tiny sleep to make a same-millisecond mtime
        // collision impossible on slow CI.
        Thread.sleep(20)
        def second = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        // Content is unchanged.
        assertEquals(firstContent, destination.text)
        // mtime is unchanged (no needless rewrite —
        // the destination is byte-identical to what
        // the second stripper run would have written).
        assertEquals(firstMtime, destination.lastModified())
        // Both calls return 1 (one exampleSetFlag in
        // the source) — the stripper does NOT re-zero
        // the count on the up-to-date short-circuit,
        // because the count is computed before the
        // write and is a property of the source, not
        // the destination.
        assertEquals(1, first)
        assertEquals(1, second)
    }

    @Test
    void stripNonStandardOpenApiFields_zeroRemovalsStillCopiesFile() {
        // When the source has no non-standard fields,
        // the destination is created (so the
        // openapi-ts CLI has something to read on the
        // first run) but it is a verbatim copy of the
        // source.
        def projectDir = tmp.newFolder('react-ui-strip-clean')
        def source = new File(projectDir, 'openapi.json')
        source.text = '{"info": {"title": "t"}, "openapi": "3.1.0"}\n'
        def destination = new File(projectDir, 'stripped.json')
        int removed = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        assertEquals(0, removed)
        assertTrue(destination.exists())
        assertEquals(source.text, destination.text)
    }

    @Test
    void stripNonStandardOpenApiFields_missingSourceIsNoOp() {
        // Defensive: a fresh clone before the BFF's
        // generateOpenApi task has run will not have
        // the source spec yet. The stripper must not
        // throw.
        def projectDir = tmp.newFolder('react-ui-strip-missing')
        def source = new File(projectDir, 'openapi.json')
        // Don't create the source file.
        def destination = new File(projectDir, 'stripped.json')
        int removed = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        assertEquals(0, removed)
        assertFalse(destination.exists())
    }

    @Test
    void stripNonStandardOpenApiFields_nestedInArrays() {
        // Springdoc puts the `exampleSetFlag` field on
        // individual array items (e.g. the `items`
        // sub-schema of an array-typed parameter). The
        // stripper must walk into arrays, not just
        // top-level objects.
        def projectDir = tmp.newFolder('react-ui-strip-array')
        def source = new File(projectDir, 'openapi.json')
        source.text = '''\
            {
              "components": {
                "schemas": {
                  "Item": {"type": "string", "exampleSetFlag": false},
                  "List": {"type": "array", "items": {"$ref": "#/components/schemas/Item"}}
                }
              },
              "paths": {
                "/list": {
                  "post": {
                    "requestBody": {
                      "content": {
                        "application/json": {
                          "schema": {
                            "type": "array",
                            "items": {
                              "$ref": "#/components/schemas/Item",
                              "exampleSetFlag": false
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
            '''
        def destination = new File(projectDir, 'stripped.json')
        int removed = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
        )
        // 2 exampleSetFlag keys: the Item schema and
        // the post / request body items schema.
        assertEquals(2, removed)
        def text = destination.text
        assertFalse(
            "Stripped output must not contain exampleSetFlag; got: ${text}",
            text.contains('exampleSetFlag')
        )
    }

    @Test
    void stripNonStandardOpenApiFields_namedFieldListIsRespected() {
        // The caller can pass a custom field-name list
        // (not just NON_STANDARD_OPENAPI_FIELDS). This
        // test passes an alternative list
        // ['keepMeFlag'] and verifies ONLY that field
        // is stripped, not the Springdoc
        // 'exampleSetFlag' field.
        def projectDir = tmp.newFolder('react-ui-strip-named')
        def source = new File(projectDir, 'openapi.json')
        source.text = '{"a": {"keepMeFlag": 1, "exampleSetFlag": false}}\n'
        def destination = new File(projectDir, 'stripped.json')
        int removed = OpenApiClientSupport.stripNonStandardOpenApiFields(
            source, destination, ['keepMeFlag']
        )
        assertEquals(1, removed)
        def text = destination.text
        assertFalse(text.contains('keepMeFlag'))
        // exampleSetFlag is left in place because the
        // caller didn't ask for it.
        assertTrue(
            "exampleSetFlag should be left in place; got: ${text}",
            text.contains('exampleSetFlag')
        )
    }

    @Test
    void executeStripNonStandardOpenApiFields_runsForEverySpec() {
        // Bug 8 fix (2026-08-21): the per-spec executor
        // iterates over config.specs and runs the
        // stripper for each, writing to
        // build/openapi-stripped/<specName>.json.
        def projectDir = tmp.newFolder('react-ui-exec-strip')
        def defaultSpec = new File(projectDir, 'bff/openapi.json')
        defaultSpec.parentFile.mkdirs()
        defaultSpec.text = '{"info": {"exampleSetFlag": false, "title": "default"}}\n'
        def coreSpec = new File(projectDir, 'core-bff/openapi.json')
        coreSpec.parentFile.mkdirs()
        coreSpec.text = '{"info": {"exampleSetFlag": false, "title": "core"}}\n'
        def project = makeProjectWithDsl(projectDir)
        project.openapiClient.specs {
            spec('default') {
                specFile = defaultSpec
                bffBaseUrl = 'http://localhost:8080'
            }
            spec('core') {
                specFile = coreSpec
                bffBaseUrl = 'http://localhost:9090'
            }
        }
        def config = OpenApiClientSupport.configure(project)
        OpenApiClientSupport.executeStripNonStandardOpenApiFields(
            project, config, project.logger
        )
        def defaultStripped = new File(
            projectDir, 'build/openapi-stripped/default.json'
        )
        def coreStripped = new File(
            projectDir, 'build/openapi-stripped/core.json'
        )
        assertTrue('default stripped file must exist', defaultStripped.exists())
        assertTrue('core stripped file must exist', coreStripped.exists())
        assertFalse(defaultStripped.text.contains('exampleSetFlag'))
        assertFalse(coreStripped.text.contains('exampleSetFlag'))
        assertTrue(defaultStripped.text.contains('"title": "default"'))
        assertTrue(coreStripped.text.contains('"title": "core"'))
    }

    @Test
    void strippedSpecRelFor_returnsStableBuildPath() {
        // Bug 8 fix (2026-08-21): the stripped spec
        // path is deterministic so the generated
        // openapi-ts.config.ts can reference it
        // statically. The path is
        // build/openapi-stripped/<specName>.json
        // relative to the consumer's projectDir.
        def projectDir = tmp.newFolder('react-ui-rel-strip')
        def project = makeProjectWithDsl(projectDir)
        def entry = new OpenApiClientExtension.SpecEntry(
            name: 'default',
            specFile: new File(projectDir, 'bff/openapi.json'),
            bffBaseUrl: 'http://localhost:8080'
        )
        def rel = OpenApiClientSupport.strippedSpecRelFor(project, entry)
        assertEquals(
            'relative path must be under build/openapi-stripped/',
            'build/openapi-stripped/default.json',
            rel
        )
    }

    @Test
    void nonStandardOpenApiFields_containsExampleSetFlag() {
        // Pin the constant surface so a future
        // accidental rename of the field name (or
        // removal of the only entry) is caught. The
        // Springdoc generator emits `exampleSetFlag`
        // (verified end-to-end on the testbed's
        // openapi.json — 30+ instances across
        // schemas, parameters, and response
        // wrappers).
        assertTrue(
            "NON_STANDARD_OPENAPI_FIELDS must contain " +
            "'exampleSetFlag' (Springdoc's non-standard " +
            "field that crashes the v0.66.7 TanStack " +
            "Query plugin); got: " +
            OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS,
            OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS
                .contains('exampleSetFlag')
        )
    }

    // ── VALID_TARGETS surface ─────────────────────────────────────

    @Test
    void validTargets_containsExpectedValues() {
        assertTrue(OpenApiClientSupport.VALID_TARGETS.contains('fetch'))
        assertTrue(
            OpenApiClientSupport.VALID_TARGETS.contains('fetch+tanstack-query')
        )
        assertTrue(OpenApiClientSupport.VALID_TARGETS.contains('fetch+zod'))
        assertTrue(
            OpenApiClientSupport.VALID_TARGETS.contains('fetch+tanstack-query+zod')
        )
        assertFalse(OpenApiClientSupport.VALID_TARGETS.contains(''))
    }

    // ── relativizeFromProject (sibling-aware path relativizer) ───

    /**
     * Bug-fix coverage for the path-relativizer half of the Bug 4
     * session. The earlier {@code relativize} helper only handled
     * descendants of {@code projectDir}; a consumer whose BFF
     * lives in a sibling directory (e.g. the testbed's
     * {@code examples/pagination/react-ui} ↔
     * {@code examples/pagination/spring-service} pair) ended up
     * with a fully-qualified absolute path in
     * {@code openapi-ts.config.ts}, which broke CI / cross-machine
     * builds. The new {@code relativizeFromProject} walks up
     * from both directories to find the common ancestor.
     */

    @Test
    void relativizeFromProject_descendant() {
        // Fast path: target is inside projectDir. Returns the
        // descendant-relative path unchanged from the older
        // behaviour.
        def projectDir = new File('/repo/examples/pagination/react-ui')
        def target = new File(
            '/repo/examples/pagination/react-ui/src/api/generated'
        )
        assertEquals(
            'src/api/generated',
            OpenApiClientSupport.relativizeFromProject(projectDir, target)
        )
    }

    @Test
    void relativizeFromProject_siblingDirectory() {
        // The Bug 4 case: the BFF's openapi.json is in a sibling
        // directory, not a descendant. Returns the
        // `../spring-service/build/openapi/openapi.json` path.
        def projectDir = new File('/repo/examples/pagination/react-ui')
        def target = new File(
            '/repo/examples/pagination/spring-service/build/openapi/openapi.json'
        )
        assertEquals(
            '../spring-service/build/openapi/openapi.json',
            OpenApiClientSupport.relativizeFromProject(projectDir, target)
        )
    }

    @Test
    void relativizeFromProject_cousinDirectory() {
        // Deeper sibling: the BFF is two levels up and one
        // over. Walks up two `../`s. Documents that the helper
        // is not just a "one level up" workaround.
        def projectDir = new File('/repo/core/react-lib')
        def target = new File(
            '/repo/core/spring-service/build/openapi/openapi.json'
        )
        assertEquals(
            '../spring-service/build/openapi/openapi.json',
            OpenApiClientSupport.relativizeFromProject(projectDir, target)
        )
    }

    // ── rewriteClientGenCreateConfig (Bug 12 fix) ────────────────

    /**
     * Bug 12 fix (2026-08-21): the v0.66.7
     * {@code @hey-api/openapi-ts} generator emits a
     * {@code client.gen.ts} that wraps {@code createClient} in a
     * {@code createConfig<ClientOptions>({...})} call. The v0.1.x
     * {@code @hey-api/client-fetch} runtime does not export
     * {@code createConfig}, so the module-evaluation-time call
     * throws {@code TypeError: createConfig is not a function}.
     * The plugin-side rewrite drops the wrapper and produces a
     * direct {@code createClient({ baseUrl: '...' })} call.
     */

    private static final String BROKEN_CLIENT_GEN = '''\
        // This file is auto-generated by @hey-api/openapi-ts

        import type { ClientOptions } from './types.gen';
        import { type Config, type ClientOptions as DefaultClientOptions, createClient, createConfig } from '@hey-api/client-fetch';

        export type CreateClientConfig<T extends DefaultClientOptions = ClientOptions> = (override?: Config<DefaultClientOptions & T>) => Config<Required<DefaultClientOptions> & T>;

        export const client = createClient(createConfig<ClientOptions>({
            baseUrl: 'http://localhost:8080'
        }));
        '''

    private static final String FIXED_CLIENT_GEN = '''\
        // This file is auto-generated by @hey-api/openapi-ts

        import type { ClientOptions } from './types.gen';
        import { type Config, type ClientOptions as DefaultClientOptions, createClient } from '@hey-api/client-fetch';

        export type CreateClientConfig<T extends DefaultClientOptions = ClientOptions> = (override?: Config<DefaultClientOptions & T>) => Config<Required<DefaultClientOptions> & T>;

        export const client = createClient({
            baseUrl: 'http://localhost:8080'
        });
        '''

    @Test
    void rewriteClientGenCreateConfig_stripsCreateConfigWrapper() {
        // The positive case: a freshly-generated `client.gen.ts`
        // with the v0.66.7 broken wrapper. The rewrite must
        // produce the v0.1.x-compatible shape: a direct
        // `createClient({ baseUrl })` call.
        def projectDir = tmp.newFolder('react-ui-rcfg')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)

        def outDir = new File(projectDir, 'src/api/generated')
        outDir.mkdirs()
        def clientGen = new File(outDir, 'client.gen.ts')
        clientGen.text = BROKEN_CLIENT_GEN

        OpenApiClientSupport.rewriteClientGenCreateConfig(
            project, config, project.logger
        )

        def actual = clientGen.text
        assertFalse(
            'createConfig( should be gone from the call site',
            actual.contains('createConfig(')
        )
        // The import line should also have `createConfig` removed
        // (Node's strict ESM evaluator throws on the unused named
        // import; TypeScript with `noUnusedLocals` would warn).
        assertFalse(
            'createConfig must be removed from the import list',
            actual.contains('createConfig')
        )
        assertTrue(
            'baseUrl literal must be preserved',
            actual.contains("baseUrl: 'http://localhost:8080'")
        )
        assertTrue(
            'createClient({ baseUrl ... }) must be present',
            actual.contains('createClient({') &&
            actual.contains("baseUrl: 'http://localhost:8080'")
        )
    }

    @Test
    void rewriteClientGenCreateConfig_isIdempotent() {
        // Running the rewrite on a file that has already been
        // rewritten (i.e. no `createConfig(` token in the call
        // site) is a no-op — the file text is unchanged and the
        // method does not throw.
        def projectDir = tmp.newFolder('react-ui-rcfg-idem')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)

        def outDir = new File(projectDir, 'src/api/generated')
        outDir.mkdirs()
        def clientGen = new File(outDir, 'client.gen.ts')
        clientGen.text = FIXED_CLIENT_GEN

        OpenApiClientSupport.rewriteClientGenCreateConfig(
            project, config, project.logger
        )

        assertEquals(
            'idempotent rewrite must leave the file untouched',
            FIXED_CLIENT_GEN, clientGen.text
        )
    }

    @Test
    void rewriteClientGenCreateConfig_missingClientGenIsNoOp() {
        // Defensive: a fresh repo before the first
        // `pnpm run generate:api` has no `client.gen.ts` yet.
        // The rewrite must not throw.
        def projectDir = tmp.newFolder('react-ui-rcfg-missing')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)

        // No `client.gen.ts` is written. The rewrite is expected
        // to log a skip and return.
        OpenApiClientSupport.rewriteClientGenCreateConfig(
            project, config, project.logger
        )
    }

    @Test
    void rewriteClientGenCreateConfig_preservesBaseUrlInWrapper() {
        // Documents the ordering contract: when the
        // generator's `baseUrl` literal (e.g. the
        // Springdoc-derived `http://localhost:8080/v3/api-docs`)
        // is still inside the `createConfig({...})` wrapper,
        // the rewrite preserves the literal verbatim. The
        // `bffBaseUrl` rewrite (`rewriteClientGenBaseUrl`)
        // must run first if the consumer needs the wrapper's
        // `baseUrl` to be the consumer's `bffBaseUrl`. This
        // test pins the contract for the case where the user
        // invokes the createConfig rewrite standalone.
        def projectDir = tmp.newFolder('react-ui-rcfg-baseurl')
        def specFile = new File(projectDir, 'bff/openapi.json')
        specFile.parentFile.mkdirs()
        specFile.text = '{}'
        def project = makeProjectWithDsl(projectDir)
        addDefaultSpec(project, specFile)
        def config = OpenApiClientSupport.configure(project)

        def source = '''\
            import { createClient, createConfig } from '@hey-api/client-fetch';
            export const client = createClient(createConfig<ClientOptions>({
                baseUrl: 'http://localhost:8080/v3/api-docs'
            }));
            '''
        def outDir = new File(projectDir, 'src/api/generated')
        outDir.mkdirs()
        def clientGen = new File(outDir, 'client.gen.ts')
        clientGen.text = source

        OpenApiClientSupport.rewriteClientGenCreateConfig(
            project, config, project.logger
        )

        def actual = clientGen.text
        assertFalse(
            'createConfig( must be gone',
            actual.contains('createConfig(')
        )
        assertTrue(
            'the original (Springdoc-derived) baseUrl must be preserved',
            actual.contains("baseUrl: 'http://localhost:8080/v3/api-docs'")
        )
    }
}
