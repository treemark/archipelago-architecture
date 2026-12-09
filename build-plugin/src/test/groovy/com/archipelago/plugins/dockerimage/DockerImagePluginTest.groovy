package com.archipelago.plugins.dockerimage

import org.gradle.api.Project
import org.gradle.api.internal.project.DefaultProject
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link DockerImagePlugin}'s extension-driven {@code dependsOn}
 * wiring (the generic "stage the payload first" knob the tier plugins use).
 */
class DockerImagePluginTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    private Project buildProject(String name) {
        ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder(name))
            .withName(name)
            .build()
    }

    @Test
    void buildContextDefaultsToProjectDir() {
        Project p = buildProject('ctx-default')
        p.pluginManager.apply('archipelago.docker-image')
        def ext = p.extensions.getByType(DockerImageExtension)
        assertEquals(p.projectDir, ext.buildContext)
    }

    @Test
    void dependsOnWiresDeclaredTasksOntoDockerBuildImage() {
        Project p = buildProject('depends')
        p.pluginManager.apply('archipelago.docker-image')
        p.tasks.register('stageFoo') { }
        p.extensions.getByType(DockerImageExtension).dependsOn = ['stageFoo']
        ((DefaultProject) p).evaluate()

        def build = p.tasks.getByName('dockerBuildImage')
        def deps = build.taskDependencies.getDependencies(build)
        assertTrue("dockerBuildImage must depend on declared tasks (actual = ${deps*.name})",
            deps.any { it.name == 'stageFoo' })
    }
}
