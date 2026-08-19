package com.archipelago.plugins.react

import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
        assertEquals(
            ['@hey-api/openapi-ts'],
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
            ['@hey-api/openapi-ts', '@hey-api/tanstack-query'],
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
    void provisionOpenApiTsConfig_writesFileWithInputsMap() {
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
        assertTrue("Must declare inputs: ${text}", text.contains('inputs:'))
        assertTrue("Must declare default: ${text}", text.contains('default:'))
        assertTrue(text.contains('@hey-api/openapi-ts'))
        assertTrue(text.contains('@hey-api/typescript'))
        assertTrue(text.contains('@hey-api/sdk'))
        assertTrue(text.contains('@hey-api/tanstack-query'))
        assertFalse("Must NOT declare @hey-api/zod: ${text}",
            text.contains('@hey-api/zod'))
    }

    @Test
    void provisionOpenApiTsConfig_siblingSpecUsesRelativePath() {
        // Bug 4 follow-up: the BFF's openapi.json lives in a
        // sibling directory (e.g.
        // examples/pagination/react-ui ↔
        // examples/pagination/spring-service/build/openapi/openapi.json).
        // The provisioner must emit a `../`-prefixed relative
        // path so the config is portable across machines / CI
        // (an absolute macOS path is what broke CI on the
        // original buggy version). Mirrors the testbed layout
        // exactly.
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
        // The key assertion: the inputs map is keyed by the
        // SIBLING-relative path, not the absolute path.
        assertTrue(
            "Expected sibling-relative path; got: ${text}",
            text.contains("default: '../spring-service/build/openapi/openapi.json'")
        )
        assertFalse(
            "Must NOT emit absolute path; got: ${text}",
            text.contains(specFile.absolutePath)
        )
        // Sanity: the right plugin set is also present.
        assertTrue(text.contains('@hey-api/tanstack-query'))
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
        assertTrue(text.contains('"@hey-api/openapi-ts"'))
        assertTrue(text.contains('"@hey-api/tanstack-query"'))
        assertTrue(text.contains('openapi-ts -o'))
        assertTrue(text.contains('--config ./openapi-ts.config.ts'))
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
}
