package com.archipelago.plugins.react.typescript

import org.gradle.testfixtures.ProjectBuilder
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertTrue
import static org.junit.Assert.assertFalse

/** Coverage for {@link TypescriptClientSupport}. */
class TypescriptClientSupportTest {

    @Rule
    final TemporaryFolder tmp = new TemporaryFolder()

    File consumerDir
    File packageJson

    @Before
    void setUp() {
        consumerDir = tmp.newFolder('react-ui')
        packageJson = new File(consumerDir, 'package.json')
        packageJson.text = '''{
  "name": "test-consumer",
  "version": "0.0.1",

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
        assertEquals new File(consumerDir, 'src/api/generated'),
            cfg.outputDir
        // The base URL is consumer code now; the DSL no
        // longer carries a bffBaseUrl field.
        assertFalse 'DSL must not carry bffBaseUrl any more',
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
}
