package com.archipelago.plugins.container

import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/**
 * Direct coverage of {@link ContainerScaffoldingSupport}'s template content and
 * idempotency. Mirrors the static-helper test style of
 * {@code ReactViteDepsCacheSupportTest}; the tier-wiring paths are exercised by
 * {@code SpringServicePluginTest} and {@code DockerImagePluginTest}.
 */
class ContainerScaffoldingSupportTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder()

    private Project buildProject(String name) {
        ProjectBuilder.builder()
            .withProjectDir(tmp.newFolder(name))
            .withName(name)
            .build()
    }

    // ---- template content (pure static) ---------------------------------

    @Test
    void springDockerfileDeclaresNoPort() {
        def text = ContainerScaffoldingSupport.buildDockerfile('spring-service')
        assertTrue(text.contains('COPY app.jar app.jar'))
        assertTrue(text.contains('ENTRYPOINT ["java","-jar","/app/app.jar"]'))
        assertFalse('the Java image must not bake a port (D45)', text.contains('EXPOSE'))
        assertFalse('must not COPY from build/libs (D43)', text.contains('build/libs'))
    }

    @Test
    void reactDockerfileServesDistAndNginxConf() {
        def text = ContainerScaffoldingSupport.buildDockerfile('react-container')
        assertTrue(text.contains('COPY nginx.conf /etc/nginx/conf.d/default.conf'))
        assertTrue(text.contains('COPY dist/ /usr/share/nginx/html/'))
        assertTrue(text.contains('EXPOSE 80'))
    }

    @Test
    void nginxConfHasSpaFallbackAndNoCacheIndex() {
        def text = ContainerScaffoldingSupport.buildNginxConf()
        assertTrue(text.contains('try_files $uri $uri/ /index.html;'))
        assertTrue(text.contains('add_header Cache-Control "no-cache";'))
        assertTrue(text.contains('listen 80;'))
    }

    // ---- provision / idempotency ----------------------------------------

    @Test
    void provisionCreatesSpringDockerfileWhenMissing() {
        Project p = buildProject('spring-missing')
        def created = ContainerScaffoldingSupport.provisionDockerfile(p, 'spring-service')
        assertEquals(1, created.size())
        def dockerfile = new File(p.projectDir, 'Dockerfile')
        assertTrue(dockerfile.exists())
        assertEquals(ContainerScaffoldingSupport.buildDockerfile('spring-service'), dockerfile.text)
    }

    @Test
    void provisionCreatesDockerfileAndNginxConfForReact() {
        Project p = buildProject('react-missing')
        def created = ContainerScaffoldingSupport.provisionDockerfile(p, 'react-container')
        assertEquals(2, created.size())
        assertTrue(new File(p.projectDir, 'Dockerfile').exists())
        assertTrue(new File(p.projectDir, 'nginx.conf').exists())
    }

    @Test
    void provisionIsIdempotentWhenDockerfileExists() {
        Project p = buildProject('spring-custom')
        def dockerfile = new File(p.projectDir, 'Dockerfile')
        dockerfile.text = 'FROM custom-base\n'
        def created = ContainerScaffoldingSupport.provisionDockerfile(p, 'spring-service')
        assertTrue(created.isEmpty())
        assertEquals('FROM custom-base\n', dockerfile.text)
    }

    @Test
    void escapeHatchDisablesProvisioning() {
        Project p = buildProject('spring-disabled')
        p.ext.set('archipelago.spring-service.scaffoldDockerfile', 'false')
        def created = ContainerScaffoldingSupport.provisionDockerfile(p, 'spring-service')
        assertTrue(created.isEmpty())
        assertFalse(new File(p.projectDir, 'Dockerfile').exists())
    }

    @Test
    void overwriteRegeneratesExistingDockerfile() {
        Project p = buildProject('spring-overwrite')
        def dockerfile = new File(p.projectDir, 'Dockerfile')
        dockerfile.text = 'FROM stale-base\n'
        p.ext.set('overwrite', 'true')
        def created = ContainerScaffoldingSupport.scaffoldDockerfile(p, 'spring-service')
        assertEquals(1, created.size())
        assertEquals(ContainerScaffoldingSupport.buildDockerfile('spring-service'), dockerfile.text)
    }

    @Test
    void contextDirIsBuildDocker() {
        Project p = buildProject('ctx')
        assertEquals(
            new File(p.buildDir, 'docker').absolutePath,
            ContainerScaffoldingSupport.contextDir(p).absolutePath)
    }
}
