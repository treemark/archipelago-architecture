package com.archipelago.plugins.publish

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertNull
import static org.junit.Assert.assertTrue
import static org.junit.Assert.fail

/**
 * Unit tests for {@link PublishUtils}, focused on the snapshot-vs-release
 * version derivation. Uses {@link ProjectBuilder} so no real Gradle build
 * is required. Each test sets only the properties it needs and asserts on
 * the returned version string.
 *
 * Tested branches:
 *  - Tag-based release: `githubref=refs/tags/vX.Y.Z` → `X.Y.Z`
 *  - Tag-based release with pre-release / build suffix
 *  - Maven-style snapshot (no timestamp in string)
 *  - npm-style snapshot (literal `.{timestamp}` in string)
 *  - Branch-name sanitization (`feature/foo` → `feature-foo`)
 *  - Override precedence (system property > root project property)
 *  - Loud-fail validation: missing / `unspecified` / malformed version
 *  - Loud-fail validation: malformed `githubref`
 *  - `determineReleaseVersion` returns `null` when no `githubref` is set
 */
class PublishUtilsTest {

    /**
     * Builds a minimal ProjectBuilder project with the given root project
     * properties. Each test starts from a clean project so properties don't
     * leak between tests.
     *
     * Two property kinds:
     *  - `version` is a Gradle *convention* property; we set it via
     *    `project.version = ...` so that `findProperty('version')` finds it.
     *    (Setting via `project.ext.set('version', ...)` does NOT work —
     *    that sets a dynamic ext property, not the convention property.)
     *  - Everything else (`githubref`, `publishVersionOverride`) is a
     *    regular property; we set via `project.ext.set(...)`.
     */
    private static def makeProject(Map<String, ?> rootProps = [:]) {
        def project = ProjectBuilder.builder().build()
        project.group = 'com.archipelago'
        rootProps.each { k, v ->
            if (k == 'version') {
                project.version = v.toString()
            } else {
                project.ext.set(k, v)
            }
        }
        return project
    }

    // ── Tag-based release ──────────────────────────────────────────

    @Test
    void releaseVersion_simpleTag() {
        def p = makeProject(version: '0.0.1-SNAPSHOT', githubref: 'refs/tags/v1.2.3')
        assertEquals('1.2.3', PublishUtils.determineReleaseVersion(p))
        assertEquals('1.2.3', PublishUtils.determineVersion(p))
    }

    @Test
    void releaseVersion_preReleaseSuffix() {
        def p = makeProject(version: '0.0.1-SNAPSHOT', githubref: 'refs/tags/v1.2.3-rc.1')
        assertEquals('1.2.3-rc.1', PublishUtils.determineReleaseVersion(p))
        assertEquals('1.2.3-rc.1', PublishUtils.determineVersion(p))
    }

    @Test
    void releaseVersion_buildMetadata() {
        def p = makeProject(version: '0.0.1-SNAPSHOT', githubref: 'refs/tags/v1.2.3+sha.abc123')
        assertEquals('1.2.3+sha.abc123', PublishUtils.determineReleaseVersion(p))
        assertEquals('1.2.3+sha.abc123', PublishUtils.determineVersion(p))
    }

    @Test
    void determineReleaseVersion_returnsNullWhenNoGithubref() {
        def p = makeProject(version: '0.0.1-SNAPSHOT')
        assertNull(PublishUtils.determineReleaseVersion(p))
    }

    // ── Snapshot paths ─────────────────────────────────────────────

    @Test
    void snapshotMaven_stableString() {
        def p = makeProject(version: '0.0.1-SNAPSHOT')
        // The string should be stable (no literal timestamp) because the
        // maven-publish plugin's <uniqueVersion> handles per-publish
        // uniqueness server-side. Branch name is whatever the working
        // branch is in the repo (we don't assert its value here, just the
        // -SNAPSHOT suffix + base).
        def v = PublishUtils.determineVersion(p)
        assertTrue(
            "Expected version ending in -SNAPSHOT but got: ${v}",
            v.endsWith('-SNAPSHOT')
        )
        assertTrue(
            "Expected version to start with 0.0.1- but got: ${v}",
            v.startsWith('0.0.1-')
        )
    }

    @Test
    void snapshotNpm_literalTimestamp() {
        def p = makeProject(version: '0.0.1-SNAPSHOT')
        def v = PublishUtils.determineUniqueSnapshotVersion(p)
        // npm path: X.Y.Z-<branch>-SNAPSHOT.<ts>. The =~ operator returns
        // a Matcher (which is truthy), so coerce to boolean for JUnit 4's
        // strict assertTrue. Use find() for the same effect and clarity.
        def m = (v =~ /^0\.0\.1-.+-SNAPSHOT\.\d+$/)
        assertTrue(
            "Expected version matching 0.0.1-...-SNAPSHOT.<ts> but got: ${v}",
            m.find()
        )
    }

    // ── Branch-name sanitization ───────────────────────────────────

    @Test
    void branchName_sanitizedInSnapshot() {
        // The sanitize helper is the contract; the real git lookup is
        // covered by GitSupportTest. ProjectBuilder runs from the
        // test's working directory (build-plugin/), which is inside
        // the real repo, so GitSupport returns a real branch.
        assertEquals('feature-foo', PublishUtils.sanitizeBranch('feature/foo'))
        assertEquals('main', PublishUtils.sanitizeBranch('main'))
    }

    @Test
    void snapshot_realRepoBranch_landsInVersion() {
        // The ProjectBuilder is rooted at build-plugin/, which is
        // inside the real repo. GitSupport.getWorkingBranch should
        // return the real branch (whatever the test runner is on);
        // we just assert the version starts with 0.0.1- and ends
        // with -SNAPSHOT, with a real branch name sandwiched in.
        def p = makeProject(version: '0.0.1-SNAPSHOT')
        p.rootProject.ext.set('publishTimestamp', 1234567890123L)
        def v = PublishUtils.determineVersion(p)
        assertTrue(
            "Expected version matching 0.0.1-<branch>-SNAPSHOT but got: ${v}",
            v ==~ /^0\.0\.1-.+-SNAPSHOT$/
        )
        // The version must NOT contain the placeholder 'default' branch
        // name; that was the silent-fallback bug. A real branch like
        // 'main' or 'feature-x' must appear.
        assertTrue(
            "Version must not contain 'default' (silent-fallback bug); got: ${v}",
            !v.contains('-default-SNAPSHOT')
        )
    }

    // ── ECR repository name (D40) ──────────────────────────────────

    @Test
    void ecrRepoName_dropsRootProjectName() {
        def root = ProjectBuilder.builder().withName('archipelago-architecture').build()
        def examples = ProjectBuilder.builder().withParent(root).withName('examples').build()
        def island = ProjectBuilder.builder().withParent(examples).withName('pacific-atoll').build()
        def service = ProjectBuilder.builder().withParent(island).withName('atoll-spring-service').build()
        // Account-level repositories (D39) carry no root-project, island, env or
        // branch segment — those live in the image tag. The name is the Gradle
        // project path with the root project dropped, which is exactly what
        // scripts/lib/ecr-repos.txt creates.
        assertEquals('examples/pacific-atoll/atoll-spring-service',
            PublishUtils.determineEcrRepoName(service))
        assertEquals('examples', PublishUtils.determineEcrRepoName(examples))
    }

    @Test
    void ecrRepoName_rootProjectThrows() {
        def root = ProjectBuilder.builder().withName('archipelago-architecture').build()
        try {
            PublishUtils.determineEcrRepoName(root)
            fail('Expected GradleException: the root project ships no image (D40)')
        } catch (GradleException e) {
            assertTrue("Expected a message about the root project but got: ${e.message}",
                e.message.contains('root project'))
        }
    }

    // ── Override precedence ────────────────────────────────────────

    @Test
    void override_systemPropertyWins() {
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            publishVersionOverride: '0.0.9-root'
        )
        try {
            System.setProperty('publishVersionOverride', '9.9.9-system')
            assertEquals('9.9.9-system', PublishUtils.determineVersion(p))
            assertEquals('9.9.9-system', PublishUtils.determineUniqueSnapshotVersion(p))
            assertEquals('9.9.9-system', PublishUtils.determineReleaseVersion(p))
        } finally {
            System.clearProperty('publishVersionOverride')
        }
    }

    @Test
    void override_rootProjectPropertyWinsWhenNoSystem() {
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            publishVersionOverride: '0.0.9-root'
        )
        assertEquals('0.0.9-root', PublishUtils.determineVersion(p))
        assertEquals('0.0.9-root', PublishUtils.determineUniqueSnapshotVersion(p))
        assertEquals('0.0.9-root', PublishUtils.determineReleaseVersion(p))
    }

    // ── Validation: project.version ────────────────────────────────

    @Test
    void validation_missingVersion_throws() {
        def p = ProjectBuilder.builder().build()
        p.group = 'com.archipelago'
        // Note: do NOT set 'version' on the root project.
        try {
            PublishUtils.determineVersion(p)
            fail('Expected GradleException for missing project.version')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about project.version but got: ${e.message}",
                e.message.contains('project.version')
            )
        }
    }

    @Test
    void validation_unspecifiedVersion_throws() {
        // 'unspecified' is what Gradle reports for `project.version` when no
        // value was ever set. We simulate this by setting the root ext
        // property explicitly to the string 'unspecified'.
        def p = makeProject(version: 'unspecified')
        try {
            PublishUtils.determineVersion(p)
            fail('Expected GradleException for unspecified project.version')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about unspecified but got: ${e.message}",
                e.message.contains('unspecified')
            )
        }
    }

    @Test
    void validation_invalidVersionFormat_throws() {
        def p = makeProject(version: 'not-a-version')
        try {
            PublishUtils.determineVersion(p)
            fail('Expected GradleException for invalid version format')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about X.Y.Z format but got: ${e.message}",
                e.message.contains('X.Y.Z')
            )
        }
    }

    // ── Validation: githubref ──────────────────────────────────────

    @Test
    void validation_malformedGithubref_nonTagPrefix_throws() {
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            githubref: 'refs/heads/main'
        )
        try {
            PublishUtils.determineVersion(p)
            fail('Expected GradleException for non-tag githubref')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about refs/tags/v but got: ${e.message}",
                e.message.contains('refs/tags/v')
            )
        }
    }

    @Test
    void validation_malformedGithubref_unparseableTagVersion_throws() {
        // refs/tags/vnot-a-version starts with refs/tags/v (so the prefix
        // check passes) but the version part 'not-a-version' fails the
        // TAG_VERSION_PATTERN regex. This exercises the second branch of
        // the githubref validation.
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            githubref: 'refs/tags/vnot-a-version'
        )
        try {
            PublishUtils.determineVersion(p)
            fail('Expected GradleException for unparseable tag version')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about malformed githubref but got: ${e.message}",
                e.message.contains('Malformed githubref')
            )
        }
    }

    @Test
    void validation_malformedGithubref_unparseableTagVersion_determineReleaseVersionThrows() {
        // Same input as above; determineReleaseVersion uses the same regex.
        def p = makeProject(
            version: '0.0.1-SNAPSHOT',
            githubref: 'refs/tags/vnot-a-version'
        )
        try {
            PublishUtils.determineReleaseVersion(p)
            fail('Expected GradleException for unparseable tag version')
        } catch (GradleException e) {
            assertTrue(
                "Expected message about malformed githubref but got: ${e.message}",
                e.message.contains('Malformed githubref')
            )
        }
    }

    // ── Pattern sanity ─────────────────────────────────────────────

    @Test
    void tagVersionPattern_matchesExpectedShapes() {
        assertTrue(PublishUtils.TAG_VERSION_PATTERN.matcher('1.2.3').matches())
        assertTrue(PublishUtils.TAG_VERSION_PATTERN.matcher('0.0.1').matches())
        assertTrue(PublishUtils.TAG_VERSION_PATTERN.matcher('1.2.3-rc.1').matches())
        assertTrue(PublishUtils.TAG_VERSION_PATTERN.matcher('1.2.3+sha.abc').matches())
        assertTrue(PublishUtils.TAG_VERSION_PATTERN.matcher('1.2.3-rc.1+sha.abc').matches())
        assertNotNull(PublishUtils.TAG_VERSION_PATTERN)
    }
}
