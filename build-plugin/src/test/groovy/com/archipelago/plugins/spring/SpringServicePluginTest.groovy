package com.archipelago.plugins.spring

import com.archipelago.plugins.dockerimage.DockerImageExtension
import org.gradle.api.Project
import org.gradle.api.internal.project.DefaultProject
import org.gradle.testfixtures.ProjectBuilder
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertNull
import static org.junit.Assert.assertTrue

/**
 * Coverage for {@link SpringServicePlugin}'s opt-in container packaging: no
 * docker wiring without {@code archipelago.docker-image}, and the
 * staged-context + scaffold wiring when it is applied.
 *
 * <p>{@code spring-service}'s {@code apply()} calls
 * {@code PublishUtils.determineVersion(project)}, which throws without a git
 * repo, so every test sets the {@code publishVersionOverride} escape hatch
 * (mirrors {@code ReactContainerPluginTest}).
 */
class SpringServicePluginTest {

    private static final String VERSION_OVERRIDE = '0.0.1-test-SNAPSHOT'

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    @BeforeClass
    static void classSetUp() {
        System.setProperty('publishVersionOverride', VERSION_OVERRIDE)
    }

    @AfterClass
    static void classTearDown() {
        System.clearProperty('publishVersionOverride')
    }

    private Project buildProject(String name) {
        ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder(name))
            .withName(name)
            .build()
    }

    @Test
    void noContainerWiringWithoutDockerImage() {
        Project p = buildProject('spring-plain')
        p.pluginManager.apply('archipelago.spring-service')
        ((DefaultProject) p).evaluate()

        assertNull('stageContainerContext must not exist without docker-image',
            p.tasks.findByName('stageContainerContext'))
        assertNull(p.tasks.findByName('scaffoldContainerDockerfile'))
        assertNull(p.tasks.findByName('dockerBuildImage'))
        assertFalse('no Dockerfile must be scaffolded without docker-image',
            new File(p.projectDir, 'Dockerfile').exists())
    }

    @Test
    void dockerImageOptInRegistersStagingAndScaffolding() {
        Project p = buildProject('spring-container')
        p.pluginManager.apply('archipelago.spring-service')
        p.pluginManager.apply('archipelago.docker-image')
        ((DefaultProject) p).evaluate()

        def stage = p.tasks.findByName('stageContainerContext')
        assertNotNull('stageContainerContext must be registered', stage)
        assertEquals('docker', stage.group)
        assertNotNull('scaffoldContainerDockerfile must be registered',
            p.tasks.findByName('scaffoldContainerDockerfile'))

        def ext = p.extensions.getByType(DockerImageExtension)
        assertEquals(
            new File(p.buildDir, 'docker').absolutePath,
            ext.buildContext.absolutePath)

        def dockerfile = new File(p.projectDir, 'Dockerfile')
        assertTrue('a stock Dockerfile must be scaffolded', dockerfile.exists())

        def build = p.tasks.getByName('dockerBuildImage')
        def deps = build.taskDependencies.getDependencies(build)
        assertTrue('dockerBuildImage must depend on stageContainerContext',
            deps.any { it.name == 'stageContainerContext' })
    }
}
