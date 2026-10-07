package com.archipelago.plugins.react.typescript

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.internal.project.DefaultProject
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link TypescriptClientPlugin}. ProjectBuilder-based
 * tests for the {@code generateTsClient} task's dependency wiring
 * (the 2026-10-07 explicit-deps session added the
 * {@code producerProject} + {@code producerTaskName} fields to
 * {@code SpecEntry}; this test pins the resulting task graph).
 *
 * <p>The plugin declares {@code generateTsClient.dependsOn
 * '<producerProject>:<producerTaskName>'} for every spec entry whose
 * {@code producerProject} is set. Specs without a producer (static
 * external files) get no edge. See
 * dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md.
 *
 * <p>This class also pins the plugin's {@code clean.dependsOn
 * 'cleanTsClient'} wiring and the {@code cleanTsClient} task's
 * directory-wipe + {@code .gitkeep} re-create behaviour.
 */
class TypescriptClientPluginTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    File consumerDir
    File specFile

    @Before
    void setUp() {
        consumerDir = tmp.newFolder('react-ui')
        new File(consumerDir, 'package.json').text = '''{
  "name": "test-consumer",
  "version": "0.0.1",
  "dependencies": {
    "react": "^18.0.0"
  },
  "devDependencies": {
    "typescript": "^5.0.0"
  }
}
'''
        specFile = new File(consumerDir, 'spec.json')
        specFile.text = '{"openapi":"3.0.0"}'
    }

    @Test
    void generateTsClientDependsOnProducerTask() {
        // Build a tiny two-project graph: a fake 'producer' that
        // registers a `generateOpenApi` task, and a 'consumer'
        // that applies the typescript-client plugin with the
        // producer wired explicitly.
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer')
            .build()
        Project producer = ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder('producer'))
            .withName('producer')
            .withParent(consumer.rootProject)
            .build()
        Task producerTask = producer.tasks.register('generateOpenApi').get()

        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            // Gradle's extension decorator makes the `final
            // List<SpecEntry> specs` field read-only. Use the
            // `specs { }` DSL to populate it; the inner closure
            // has `SpecEntry` as the delegate so the property
            // assignments go to the bean.
            ext.specs {
                spec('default') {
                    specFile        = specFile
                    producerProject = ':producer'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        Task genTask = consumer.tasks.getByName('generateTsClient')
        assertNotNull genTask
        def depends = genTask.taskDependencies.getDependencies(genTask)
        assertTrue "generateTsClient must depend on the producer's " +
            "generateOpenApi task; dependsOn = $depends",
            depends.contains(producerTask)
    }
@Test
    void generateTsClientHasNoDependsOnForExternalSpec() {
        // Spec without producerProject / producerTaskName — treated
        // as a static file. No `dependsOn` edge is wired.
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-isolated')
            .build()
        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('partner') {
                    specFile = specFile
                    // No producerProject / producerTaskName —
                    // external / statically-authored spec.
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        Task genTask = consumer.tasks.getByName('generateTsClient')
        assertNotNull genTask
        def depends = genTask.taskDependencies.getDependencies(genTask)
        assertEquals "external spec must produce no dependsOn edge; " +
            "got $depends", 0, depends.size()
    }

    @Test
    void generateTsClientAcceptsMultipleProducerSpecs() {
        // Two specs, two producers, both `dependsOn` edges wired.
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-multi')
            .build()
        Project producer1 = ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder('producer1'))
            .withName('producer1')
            .withParent(consumer.rootProject)
            .build()
        Project producer2 = ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder('producer2'))
            .withName('producer2')
            .withParent(consumer.rootProject)
            .build()
        Task task1 = producer1.tasks.register('generateOpenApi').get()
        Task task2 = producer2.tasks.register('generateOpenApi').get()

        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('default') {
                    specFile        = specFile
                    producerProject = ':producer1'
                    producerTaskName = 'generateOpenApi'
                }
                spec('shared') {
                    specFile        = new File(consumerDir, 'shared-spec.json')
                    producerProject = ':producer2'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        Task genTask = consumer.tasks.getByName('generateTsClient')
        def depends = genTask.taskDependencies.getDependencies(genTask)
        assertTrue "must depend on producer1's task; got $depends",
            depends.contains(task1)
        assertTrue "must depend on producer2's task; got $depends",
            depends.contains(task2)
    }

    @Test
    void cleanTaskDependsOnCleanTsClient() {
        // The plugin registers a `clean` task itself (the
        // typical `react-container` / `react-lib` consumer
        // does NOT have `BasePlugin` applied). The `clean`
        // task must depend on `cleanTsClient` so the root
        // `./gradlew clean` aggregator picks up the wipe.
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-clean')
            .build()
        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('default') {
                    specFile = specFile
                    producerProject = ':does-not-exist'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        Task cleanTask = consumer.tasks.getByName('clean')
        def cleanDepends = cleanTask.taskDependencies
            .getDependencies(cleanTask)
        Task cleanTsClient = consumer.tasks.getByName('cleanTsClient')
        assertTrue "clean must depend on cleanTsClient; " +
            "dependsOn = $cleanDepends",
            cleanDepends.any { it.name == 'cleanTsClient' }
        assertNotNull "cleanTsClient must be registered eagerly " +
            "(visible before generateTsClient's afterEvaluate body)",
            cleanTsClient
    }

    @Test
    void cleanTsClientDeletesOutputDirContents() {
        // Pre-populate the output dir with a stale file.
        // `cleanTsClient` (delegating to
        // `TypescriptClientSupport.wipeOutputDir`) should (a)
        // delete the stale file and (b) re-create the
        // .gitkeep placeholder so the dir remains tracked.
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-clean-wipe')
            .build()
        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('default') {
                    specFile = specFile
                    producerProject = ':does-not-exist'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        def outputDir = new File(consumerDir, 'src/api/generated')
        def specDir = new File(outputDir, 'default')
        specDir.mkdirs()
        def stale = new File(specDir, 'stale.d.ts')
        stale.text = '// stale SDK from a previous run'
        assertTrue "precondition — stale file must exist",
            stale.exists()
        // ensureGitignore ran during apply (B1 idempotency
        // rule #2 — the seashell-island-shape addendum was not
        // present in this test consumer, so the full block was
        // appended). The .gitkeep should now exist too.
        assertTrue ".gitkeep must exist after apply",
            new File(outputDir, '.gitkeep').exists()

        // `cleanTsClient` IS registered; its `doLast` body delegates
        // to TypescriptClientSupport.wipeOutputDir. Invoke
        // that helper directly here (Task.execute() is not part
        // of the public API in recent Gradle versions).
        def cleanTsClient = consumer.tasks.getByName('cleanTsClient')
        assertNotNull cleanTsClient
        TypescriptClientSupport.wipeOutputDir(outputDir)
        assertFalse "stale file must be deleted by wipeOutputDir",
            stale.exists()
        assertTrue ".gitkeep must be re-created after the wipe",
            new File(outputDir, '.gitkeep').exists()
        assertTrue "output dir itself must still exist (for git tracking)",
            outputDir.exists()
    }

    @Test
    void cleanTaskAlsoDeletesBuildDir() {
        // The plugin-registered `clean` task mirrors the
        // conventional `BasePlugin.clean` behaviour by also
        // deleting `project.buildDir` on `doLast`. Pre-create
        // a marker file inside the build dir, then verify
        // it's gone after the wipe. We invoke the action
        // list directly rather than `task.execute()` (which
        // is not part of the public Gradle API in recent
        // versions).
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-clean-builddir')
            .build()
        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('default') {
                    specFile = specFile
                    producerProject = ':does-not-exist'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        def markerDir = new File(consumer.buildDir, 'marker')
        markerDir.mkdirs()
        def marker = new File(markerDir, 'build-output.txt')
        marker.text = 'marker'
        assertTrue "precondition — marker must exist",
            marker.exists()

        // Run the doLast actions directly. Task.execute()
        // is not part of the public API in recent Gradle
        // versions; iterating and executing each Action
        // preserves the semantics for the test.
        Task cleanTask = consumer.tasks.getByName('clean')
        cleanTask.actions.each { it.execute(cleanTask) }

        assertFalse "marker must be deleted by the clean doLast",
            marker.exists()
        assertFalse "build dir itself must be deleted by clean",
            consumer.buildDir.exists()
    }

    @Test
    void cleanReusesBasePluginCleanWhenPresent() {
        // If the consumer's plugin chain applies `BasePlugin`
        // before this plugin runs (a hypothetical case — the
        // typical `react-container` consumer does not), the
        // existing `clean` task is reused and only the
        // `cleanTsClient` dependency is added. The plugin
        // does NOT try to re-register `clean` (which would
        // throw) and does NOT add a redundant
        // `project.delete(project.buildDir)` (which
        // `BasePlugin.clean` already does).
        Project consumer = ProjectBuilder.builder()
            .withProjectDir(consumerDir)
            .withName('consumer-clean-basefirst')
            .build()
        consumer.pluginManager.apply('base')
        consumer.pluginManager.apply('archipelago.react-typescript-client')
        consumer.extensions.configure(TypescriptClientExtension) { ext ->
            ext.specs {
                spec('default') {
                    specFile = specFile
                    producerProject = ':does-not-exist'
                    producerTaskName = 'generateOpenApi'
                }
            }
            ext.mode = 'types+fetch-client+react-query'
        }
        ((DefaultProject) consumer).evaluate()

        Task cleanTask = consumer.tasks.getByName('clean')
        def cleanDepends = cleanTask.taskDependencies
            .getDependencies(cleanTask)
        Task cleanTsClient = consumer.tasks.getByName('cleanTsClient')
        assertTrue "clean must depend on cleanTsClient when " +
            "BasePlugin is pre-applied; dependsOn = $cleanDepends",
            cleanDepends.any { it.name == 'cleanTsClient' }
        // Sanity: cleanTsClient is still registered by the
        // plugin, not collapsed into clean.
        assertNotNull cleanTsClient
    }
}