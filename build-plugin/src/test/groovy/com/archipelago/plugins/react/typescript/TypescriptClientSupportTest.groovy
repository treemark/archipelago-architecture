package com.archipelago.plugins.react.typescript

import org.gradle.testfixtures.ProjectBuilder
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertNull
import static org.junit.Assert.assertSame
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link TypescriptClientSupport}.
 *
 * <p>Spec entries are now fully explicit (2026-10-07 explicit-deps
 * session, see
 * dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md).
 * The implicit auto-spec synthesis from a sibling BFF is gone; the
 * tests assert the explicit shape.
 */
class TypescriptClientSupportTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    File consumerDir
    File packageJson

    @Before
    void setUp() {
        consumerDir = tmp.newFolder('react-ui')
        packageJson = new File(consumerDir, 'package.json')
        packageJson.text = '''{
  "name": "test-consumer",
  "version": "0.0.1",
  "dependencies": {
    "react": "^18.0.0"
  },
  "devDependencies": {
    "typescript": "^5.0.0",
    "@hey-api/openapi-ts": "^0.66.0",
    "@hey-api/client-fetch": "^0.1.0",
    "@hey-api/tanstack-query": "^0.1.0"
  }
}
'''
    }

    @Test
    void configureDefaultsAreApplied() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertNotNull cfg
        assertEquals 'types+fetch-client+react-query', cfg.mode
        // Compare via getAbsoluteFile() — macOS resolves
        // TemporaryFolder paths through /var -> /private/var
        // and a path-aware comparison would otherwise fail
        // even though the underlying File is the same.
        assertEquals new File(consumerDir, 'src/api/generated')
                .getCanonicalFile(),
            cfg.outputDir.getCanonicalFile()
        // Specs must NOT be auto-synthesised from a sibling BFF.
        // Consumers declare every spec they consume explicitly.
        assertTrue 'specs must be empty by default — ' +
            'consumers declare specs explicitly',
            cfg.specs.isEmpty()
        // The base URL is consumer code now; the DSL no
        // longer carries a bffBaseUrl field. (`hasProperty`
        // returns null for absent properties, not false.)
        assertNull 'DSL must not carry bffBaseUrl any more',
            cfg.hasProperty('bffBaseUrl')
    }

    @Test
    void configureInvalidModeThrows() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.mode = 'fetch+tanstack+zod-nonsense'
        def support = new TypescriptClientSupport()
        try {
            support.configure(project, ext)
            assert false : 'Expected IllegalArgumentException'
        } catch (IllegalArgumentException expected) {
            assertTrue expected.message.contains('invalid mode')
        }
    }

    @Test
    void configureTypesOnlyModeHasNoReactQueryDeps() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.mode = 'types'
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertEquals 1, cfg.runtimeDependencies.size()
        assertTrue cfg.runtimeDependencies[0].startsWith('openapi-fetch:')
    }

    @Test
    void configureFetchClientModeHasOpenapiFetchOnly() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.mode = 'types+fetch-client'
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertEquals 1, cfg.runtimeDependencies.size()
    }

    @Test
    void configureExplicitSpecsArePassedThrough() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        def specFile = new File(consumerDir, 'external-spec.json')
        specFile.text = '{}'
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'default',
            specFile: specFile,
            producerProject: ':examples:foo:spring-service',
            producerTaskName: 'generateOpenApi')
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertEquals 1, cfg.specs.size()
        def entry = cfg.specs[0]
        assertEquals 'default', entry.name
        assertSame specFile, entry.specFile
        assertEquals ':examples:foo:spring-service',
            entry.producerProject
        assertEquals 'generateOpenApi', entry.producerTaskName
    }

    @Test
    void configureExternalSpecWithoutProducerIsPassedThrough() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        def specFile = new File(consumerDir, 'partner.yaml')
        specFile.text = 'openapi: 3.0.0'
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'partner',
            specFile: specFile)
        // No producerProject / producerTaskName — the spec is treated
        // as a static file.
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertEquals 1, cfg.specs.size()
        def entry = cfg.specs[0]
        assertSame specFile, entry.specFile
        assertNull entry.producerProject
        assertNull entry.producerTaskName
    }

    @Test
    void configureMultiSpecPassesAllThroughInOrder() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'default',
            specFile: new File(consumerDir, 'a.json'))
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'shared-core',
            specFile: new File(consumerDir, 'b.json'),
            producerProject: ':core:spring:some-service',
            producerTaskName: 'generateOpenApi')
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertEquals 2, cfg.specs.size()
        assertEquals 'default', cfg.specs[0].name
        assertEquals 'shared-core', cfg.specs[1].name
    }

    @Test
    void patchPackageJsonAddsRuntimeDepsAndRemovesHeyApi() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'default',
            specFile: new File(consumerDir, 'spec.json'))
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        TypescriptClientSupport.patchPackageJson(project, cfg)
        def pkg = new groovy.json.JsonSlurper().parse(packageJson)
        assertTrue pkg.dependencies.containsKey('openapi-fetch')
        assertTrue pkg.dependencies.containsKey('openapi-react-query')
        assertTrue pkg.dependencies.containsKey('@tanstack/react-query')
        assertFalse pkg.devDependencies.containsKey('@hey-api/openapi-ts')
        assertFalse pkg.devDependencies.containsKey('@hey-api/client-fetch')
        assertFalse pkg.devDependencies.containsKey('@hey-api/tanstack-query')
        assertTrue pkg.dependencies.containsKey('react')
        assertTrue pkg.devDependencies.containsKey('typescript')
    }

    @Test
    void patchPackageJsonIsIdempotent() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        ext.specs << new TypescriptClientExtension.SpecEntry(
            name: 'default',
            specFile: new File(consumerDir, 'spec.json'))
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        TypescriptClientSupport.patchPackageJson(project, cfg)
        def firstRun = packageJson.text
        TypescriptClientSupport.patchPackageJson(project, cfg)
        def secondRun = packageJson.text
        assertEquals firstRun, secondRun
    }

    @Test
    void patchPackageJsonIsNoOpWhenNoSpecs() {
        def project = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .build()
        def ext = new TypescriptClientExtension()
        def support = new TypescriptClientSupport()
        def cfg = support.configure(project, ext)
        assertTrue cfg.specs.isEmpty()
        def before = packageJson.text
        TypescriptClientSupport.patchPackageJson(project, cfg)
        def after = packageJson.text
        assertEquals before, after
    }

    @Test
    void validModesContainsExpectedValues() {
        assertTrue TypescriptClientSupport.VALID_MODES.contains('types')
        assertTrue TypescriptClientSupport.VALID_MODES.contains('types+fetch-client')
        assertTrue TypescriptClientSupport.VALID_MODES.contains('types+fetch-client+react-query')
    }
}