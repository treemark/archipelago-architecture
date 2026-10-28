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
 * Coverage for {@link ReactContainerPlugin}'s
 * {@code cleanViteDepsCache} + {@code clean} wiring
 * (Session G, 2026-10-19).
 *
 * <p>Mirrors the shape of
 * {@link com.archipelago.plugins.react.typescript.TypescriptClientPluginTest}.
 * ProjectBuilder-based tests exercise the plugin's
 * task-registration and dependsOn-wiring paths. The actual
 * file-system wipe is exercised via
 * {@link ReactViteDepsCacheSupportTest} (direct call to the
 * static helper) — invoking {@code Task.execute()} directly
 * is not part of Gradle's public API in recent versions.
 *
 * <p>{@code react-container}'s {@code apply()} calls
 * {@code PublishUtils.determineVersion(project)}, which
 * throws if the project directory is not under a git repo
 * with a real branch. ProjectBuilder's tmp dirs are not
 * git repos, so every test sets the documented
 * {@code -DpublishVersionOverride} escape hatch via a
 * static {@link BeforeClass} setup and clears it in
 * {@link AfterClass} so it does not leak to other test
 * classes sharing the JVM.
 */
class ReactContainerPluginTest {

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
        // Realistic react-container consumer shape: a
        // package.json at the root so
        // ReactScaffoldingSupport's auto-provisioner is a
        // no-op.
        consumerDir = tmp.newFolder('react-ui')
        new File(consumerDir, 'package.json').text = '''{
  "name": "test-react-container",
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
     * seed the Gradle properties required by react-container's
     * transitive apply() of
     * {@code archipelago.publish-github-packages-npm}.
     *
     * <p>The publish plugin (applied unconditionally by
     * react-container) reads three required properties via
     * {@code project.findProperty(...)}:
     * <ul>
     *   <li>{@code archipelago.publish.github-packages.npm.registry}</li>
     *   <li>{@code archipelago.publish.github-packages.npm.registry.host}</li>
     *   <li>{@code archipelago.publish.github-packages.npm.scope}</li>
     * </ul>
     * Production consumers set these in {@code gradle.properties};
     * ProjectBuilder-based tests set them as
     * {@code ext.set(...)} on the root project (gradle
     * properties propagate through {@code findProperty} via
     * the root-project → subproject chain).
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
        // Pure registration pin: applying the plugin must
        // register `cleanViteDepsCache` with group 'build'
        // so it shows up in `./gradlew tasks --all` and is
        // invocable via
        // `./gradlew :<consumer>:cleanViteDepsCache`.
        Project consumer = buildConsumerWithPublishProps(
            'react-container-clean-basic')

        consumer.pluginManager.apply('archipelago.react-container')
        ((DefaultProject) consumer).evaluate()

        Task cleanViteDepsCache = consumer.tasks.findByName('cleanViteDepsCache')
        assertNotNull 'cleanViteDepsCache must be registered by the plugin',
            cleanViteDepsCache
        assertEquals 'cleanViteDepsCache must be in the build group',
            'build', cleanViteDepsCache.group

        Task clean = consumer.tasks.findByName('clean')
        assertNotNull 'clean must also be registered (the typical ' +
            'react-container consumer has no BasePlugin and ' +
            'the plugin registers its own)', clean
    }

    @Test
    void cleanDependsOnCleanViteDepsCache() {
        // `./gradlew clean` from the root aggregator must
        // pick up `cleanViteDepsCache` so the Vite cache is
        // wiped in the same pass as the build dir.
        Project consumer = buildConsumerWithPublishProps(
            'react-container-clean-depends')

        consumer.pluginManager.apply('archipelago.react-container')
        ((DefaultProject) consumer).evaluate()

        Task clean = consumer.tasks.getByName('clean')
        def cleanDeps = clean.taskDependencies.getDependencies(clean)
        assertTrue "clean must depend on cleanViteDepsCache " +
            "(actual dependsOn = $cleanDeps)",
            cleanDeps.any { it.name == 'cleanViteDepsCache' }
    }

    @Test
    void cleanAlsoDeletesBuildDir() {
        // Mirrors TypescriptClientPluginTest's
        // `cleanTaskAlsoDeletesBuildDir`. The plugin's own
        // `clean` (registered because BasePlugin is not
        // applied) must mirror BasePlugin.clean's
        // `doLast { project.delete(project.buildDir) }`
        // behaviour so `./gradlew clean` cleans the build
        // dir in addition to the Vite cache.
        Project consumer = buildConsumerWithPublishProps(
            'react-container-clean-builddir')

        consumer.pluginManager.apply('archipelago.react-container')
        ((DefaultProject) consumer).evaluate()

        // Pre-create a marker inside the build dir.
        def markerDir = new File(consumer.buildDir, 'marker')
        markerDir.mkdirs()
        def marker = new File(markerDir, 'build-output.txt')
        marker.text = 'marker'
        assertTrue 'precondition — marker must exist', marker.exists()

        // Run the doLast actions directly via the action
        // list (Task.execute() is not part of the public
        // Gradle API).
        Task clean = consumer.tasks.getByName('clean')
        clean.actions.each { it.execute(clean) }

        assertFalse 'marker must be deleted by the clean doLast',
            marker.exists()
        assertFalse 'build dir itself must be deleted by clean',
            consumer.buildDir.exists()
    }

    @Test
    void cleanViteDepsCacheWipesContentsOnDoLast() {
        // Pin the doLast behaviour: invoking the
        // cleanViteDepsCache task's action list must wipe
        // the contents of node_modules/.vite/deps/ end-to-end.
        // We seed a realistic cache mirroring the user's
        // Session G bug shape (`_metadata.json`,
        // `chunk-B7VAMJ3U.js`, `react_jsx-runtime.js`)
        // and assert every file is gone after the doLast runs.
        Project consumer = buildConsumerWithPublishProps(
            'react-container-clean-dolast')

        consumer.pluginManager.apply('archipelago.react-container')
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

    // NOTE: We deliberately do NOT mirror
    // TypescriptClientPluginTest's
    // `cleanReusesBasePluginCleanWhenBaseFirst` here.
    // That test passes because the typescript-client plugin
    // does NOT register an `assemble` task — it only adds
    // the cleanTask dependency. The `archipelago.react-container`
    // plugin DOES register its own `assemble` task (the
    // polyglot assemble), so applying BasePlugin first (which
    // registers `assemble` via LifecycleBasePlugin) and
    // then applying `archipelago.react-container` would
    // throw "Cannot add task 'assemble' as a task with
    // that name already exists" — a structural
    // incompatibility. The cleanViteDepsCache + clean wiring
    // itself composes correctly with BasePlugin (because
    // we find-or-register `clean`); the incompatibility is
    // at the assemble step, not at clean. Documented in the
    // react-container plugin's class-level Javadoc (search
    // for `We cannot apply base ourselves`).
}
