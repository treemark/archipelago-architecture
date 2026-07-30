package com.archipelago.plugins.publish.github

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Test

import static org.junit.Assert.assertTrue
import static org.junit.Assert.fail

/**
 * Unit tests for {@link MavenGithubPackagesPublishPlugin#validatePublish}.
 * The check is a safety net against the "I bumped project.version to 1.0.0
 * locally and ran publish" foot-gun. It should:
 *  - Pass when the resolved version is a -SNAPSHOT and no githubref is set.
 *  - Pass when the resolved version is a clean release (e.g. 1.2.3) and
 *    githubref=refs/tags/v1.2.3 is set.
 *  - Throw when the resolved version is neither -SNAPSHOT nor release
 *    (e.g. someone bumped to 1.0.0 and forgot the githubref).
 *  - Throw on inconsistent state (-SNAPSHOT version + release ref).
 */
class MavenGithubPackagesPublishPluginTest {

    private static def makeProject(Map<String, ?> rootProps = [:]) {
        def p = ProjectBuilder.builder().build()
        p.group = 'com.archipelago'
        rootProps.each { k, v ->
            if (k == 'version') {
                p.version = v.toString()
            } else {
                p.ext.set(k, v)
            }
        }
        return p
    }

    @Test
    void validatePublish_snapshotNoRef_passes() {
        def p = makeProject(version: '0.0.1-SNAPSHOT')
        // Should not throw.
        MavenGithubPackagesPublishPlugin.validatePublish(p, 'test-artifact', '0.0.1-main-SNAPSHOT')
    }

    @Test
    void validatePublish_releaseWithRef_passes() {
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            githubref: 'refs/tags/v1.2.3'
        )
        // Should not throw — the resolved release version is 1.2.3 and
        // the githubref confirms it.
        MavenGithubPackagesPublishPlugin.validatePublish(p, 'test-artifact', '1.2.3')
    }

    @Test
    void validatePublish_nonSnapshotNoRef_throws() {
        def p = makeProject(version: '1.0.0')
        // 1.0.0 is not -SNAPSHOT and no githubref is set → refuse.
        try {
            MavenGithubPackagesPublishPlugin.validatePublish(p, 'test-artifact', '1.0.0')
            fail('Expected GradleException for non-snapshot, non-release publish')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about -SNAPSHOT but got: ${e.message}",
                e.message.contains('-SNAPSHOT')
            )
        }
    }

    @Test
    void validatePublish_snapshotWithRef_throws() {
        // -SNAPSHOT version AND a release ref is inconsistent: the ref
        // should have flipped the version to the tag, not kept the -SNAPSHOT.
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            githubref: 'refs/tags/v1.2.3'
        )
        try {
            MavenGithubPackagesPublishPlugin.validatePublish(p, 'test-artifact', '0.0.1-main-SNAPSHOT')
            fail('Expected GradleException for inconsistent snapshot+ref state')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about inconsistent state but got: ${e.message}",
                e.message.contains('inconsistent')
            )
        }
    }

    @Test
    void validatePublish_disabledByProperty_passes() {
        def p = makeProject(
            version: '1.0.0',
            'archipelago.publish.validatePublish': 'false'
        )
        // Even though 1.0.0 with no ref would normally fail, the opt-out
        // property bypasses the check.
        MavenGithubPackagesPublishPlugin.validatePublish(p, 'test-artifact', '1.0.0')
    }
}
