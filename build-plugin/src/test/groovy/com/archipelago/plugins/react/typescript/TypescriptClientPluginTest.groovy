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
}