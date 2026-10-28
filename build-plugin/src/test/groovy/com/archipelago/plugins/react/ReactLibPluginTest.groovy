package com.archipelago.plugins.react

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.internal.project.DefaultProject
import org.gradle.testfixtures.ProjectBuilder
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link ReactLibPlugin}'s
 * {@code cleanViteDepsCache} + {@code clean} wiring
 * (Session G, 2026-10-19). Mirrors
 * {@link ReactContainerPluginTest} — react-lib and
 * react-container share identical clean-test wiring, so
 * the two test classes are deliberately parallel rather
 * than a single shared suite.
 */
class ReactLibPluginTest {

    private static final String VERSION_OVERRIDE = '0.0.1-test-SNAPSHOT'

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    File consumerDir

    @BeforeClass
    static void classSetUp() {
        System.setProperty('publishVersionOverride', VERSION_OVERRIDE)
    }

    @AfterClass
    static void classTearDown() {
        System.clearProperty('publishVersionOverride')
    }

    @Before
    void setUp() {
        // Realistic react-lib consumer shape: package.json +
        // tsc build (a types-only library). Auto-provisioner
        // is a no-op because package.json exists.
        consumerDir = tmp.newFolder('react-lib')
        new File(consumerDir, 'package.json').text = '''{
  "name": "test-react-lib",
  "version": "0.0.1",
  "type": "module",
  "scripts": {
    "build": "tsc"
  },
  "dependencies": {
    "react": "^18.2.0",
    "react-dom": "^18.2.0"
  }
}
'''
    }

    /**
     * Build a fresh ProjectBuilder project for a test and
     * seed the Gradle properties required by react-lib's
     * transitive apply() of
     * {@code archipelago.publish-github-packages-npm}.
     */
    private Project buildConsumerWithPublishProps(String name) {
        def consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName(name)
            .build()
        consumer.rootProject.ext.set(
            'archipelago.publish.github-packages.npm.registry',
            'https://npm.pkg.github.com')
        consumer.rootProject.ext.set(
            'archipelago.publish.github-packages.npm.registry.host',
            'npm.pkg.github.com')
        consumer.rootProject.ext.set(
            'archipelago.publish.github-packages.npm.scope',
            '@test')
        return consumer
    }

    @Test
    void cleanViteDepsCacheTaskIsRegistered() {
        Project consumer = buildConsumerWithPublishProps(
            'react-lib-clean-basic')

        consumer.pluginManager.apply('archipelago.react-lib')
        ((DefaultProject) consumer).evaluate()

        Task cleanViteDepsCache = consumer.tasks.findByName('cleanViteDepsCache')
        assertNotNull 'cleanViteDepsCache must be registered by the plugin',
            cleanViteDepsCache
        assertEquals 'cleanViteDepsCache must be in the build group',
            'build', cleanViteDepsCache.group

        Task clean = consumer.tasks.findByName('clean')
        assertNotNull 'clean must also be registered (the typical ' +
            'react-lib consumer has no BasePlugin)', clean
    }

    @Test
    void cleanDependsOnCleanViteDepsCache() {
        Project consumer = buildConsumerWithPublishProps(
            'react-lib-clean-depends')

        consumer.pluginManager.apply('archipelago.react-lib')
        ((DefaultProject) consumer).evaluate()

        Task clean = consumer.tasks.getByName('clean')
        def cleanDeps = clean.taskDependencies.getDependencies(clean)
        assertTrue "clean must depend on cleanViteDepsCache " +
            "(actual dependsOn = $cleanDeps)",
            cleanDeps.any { it.name == 'cleanViteDepsCache' }
    }

    @Test
    void cleanAlsoDeletesBuildDir() {
        Project consumer = buildConsumerWithPublishProps(
            'react-lib-clean-builddir')

        consumer.pluginManager.apply('archipelago.react-lib')
        ((DefaultProject) consumer).evaluate()

        def markerDir = new File(consumer.buildDir, 'marker')
        markerDir.mkdirs()
        def marker = new File(markerDir, 'build-output.txt')
        marker.text = 'marker'
        assertTrue 'precondition — marker must exist', marker.exists()

        Task clean = consumer.tasks.getByName('clean')
        clean.actions.each { it.execute(clean) }

        assertFalse 'marker must be deleted by the clean doLast',
            marker.exists()
        assertFalse 'build dir itself must be deleted by clean',
            consumer.buildDir.exists()
    }

    @Test
    void cleanViteDepsCacheWipesContentsOnDoLast() {
        Project consumer = buildConsumerWithPublishProps(
            'react-lib-clean-dolast')

        consumer.pluginManager.apply('archipelago.react-lib')
        ((DefaultProject) consumer).evaluate()

        def depsDir = new File(
            new File(new File(consumerDir, 'node_modules'), '.vite'),
            'deps')
        depsDir.mkdirs()
        new File(depsDir, '_metadata.json').text =
            '{"browserHash":"04b6055f"}'
        new File(depsDir, 'chunk-B7VAMJ3U.js').text =
            '// stale _jsx37 reference'
        new File(depsDir, 'react_jsx-runtime.js').text =
            '// old-gen jsx-runtime'

        Task cleanViteDepsCache = consumer.tasks
            .getByName('cleanViteDepsCache')
        cleanViteDepsCache.actions.each { it.execute(cleanViteDepsCache) }

        assertFalse 'stale _metadata.json must be wiped',
            new File(depsDir, '_metadata.json').exists()
        assertFalse 'stale chunk-B7VAMJ3U.js must be wiped',
            new File(depsDir, 'chunk-B7VAMJ3U.js').exists()
        assertFalse 'stale react_jsx-runtime.js must be wiped',
            new File(depsDir, 'react_jsx-runtime.js').exists()
        assertTrue 'deps/ must remain (preserved)',
            depsDir.exists()
        assertEquals 'deps/ must be empty after doLast',
            0, depsDir.list().length
    }

    // NOTE: As with ReactContainerPluginTest, no
    // `cleanReusesBasePluginCleanWhenBaseFirst` case — the
    // plugin's own `assemble` registration collides with
    // BasePlugin's. See the matching NOTE in
    // ReactContainerPluginTest for the rationale.
}
