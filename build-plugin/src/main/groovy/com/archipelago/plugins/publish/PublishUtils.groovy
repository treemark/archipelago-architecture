package com.archipelago.plugins.publish

import com.archipelago.plugins.git.GitSupport
import org.gradle.api.GradleException
import org.gradle.api.Project

import java.util.regex.Pattern

/**
 * Utility class for determining artifact, docker image, and version names.
 *
 * Naming Convention: The module's location in the Gradle project hierarchy defines its name.
 *  - Island: {root}-{islandName}
 *  - Spring: {root}-{islandName}-spring-lib or {root}-{islandName}-spring
 *  - React: {root}-{islandName}-react-lib or {root}-{islandName}-react
 *  - Pulumi: {root}-{islandName}-pulumi
 *
 * Examples:
 *  - core-spring-lib: archipelago-architecture/core-spring-lib
 *  - core-react-lib: archipelago-architecture/core-react-lib
 *  - myisland-spring: archipelago-architecture/myisland-spring
 *
 * Version derivation (snapshot vs release):
 *  - Release: when `githubref=refs/tags/vX.Y.Z[-(pre)][+(build)]` is set, the
 *    release version is exactly the tag's part-after-`v`. No branch suffix,
 *    no timestamp. Immutable; intended for tagged commits.
 *  - Snapshot: otherwise, `{major}.{minor}.{patch}{patchQualifier}-{branch}-SNAPSHOT`,
 *    with an optional `.{timestamp}` suffix when `addTs=true` (npm path; see
 *    the asymmetry note below).
 *
 * Snapshot uniqueness — deliberate Maven/npm asymmetry:
 *  - Maven has native `-SNAPSHOT` semantics: the displayed version is stable
 *    (`X.Y.Z-<branch>-SNAPSHOT`) and each publish lands in a per-timestamp
 *    `SNAPSHOT/<ts>-<build>/` directory under the same coordinate. The
 *    `maven-publish` plugin defaults to `<uniqueVersion>true</uniqueVersion>`
 *    for any version ending in `-SNAPSHOT`, which is what makes the second
 *    publish of the same branch not 400 against GitHub Packages.
 *  - npm has no native snapshot. The version string itself must be unique per
 *    publish, so the npm path appends `.{timestamp}` (literal in the string).
 *    Downstream consumers that use `*` or `^` ranges will pick up the latest
 *    timestamp on resolve; consumers that pin a literal snapshot version
 *    will not. This is documented in {@code NpmGithubPackagesPublishPlugin}.
 *
 * Override mechanisms (precedence, highest first):
 *  1. System property `-DpublishVersionOverride=X.Y.Z` — wins outright.
 *  2. Root project property `publishVersionOverride=X.Y.Z` (e.g. in
 *     `gradle.properties` or set by an external Gradle script).
 *  3. Normal derivation (tag → release, else → snapshot).
 *
 * Validation:
 *  - `project.version` must be a parseable `X.Y.Z[-(pre)][+(build)]` string
 *    (e.g. `0.0.1-SNAPSHOT` is allowed; `unspecified` is not — it throws).
 *  - `githubref`, if set, must match `refs/tags/vX.Y.Z[-(pre)][+(build)]`;
 *    anything else throws. This catches the "I set githubref=refs/tags/oops"
 *    foot-gun before it produces a malformed release.
 */
class PublishUtils {

    /**
     * Strict regex for the tag-version part of `githubref` (the part after
     * `refs/tags/v`). Allows SemVer pre-release and build-metadata suffixes.
     * Used by the release path to reject malformed tags early.
     */
    static final Pattern TAG_VERSION_PATTERN = Pattern.compile(
        /^(\d+)\.(\d+)\.(\d+)(?:-[A-Za-z0-9.-]+)?(?:\+[A-Za-z0-9.-]+)?$/
    )
    
    /**
     * Determines the artifact name based on Gradle project hierarchy.
     * Walks up the parent chain to build: root-island-module
     */
    static String determineArtifactName(Project p) {
        def artifactName = p.name
        while (p.parent != null) {
            p = p.parent
            artifactName = "${p.name}-${artifactName}"
        }
        return artifactName
    }
    
    /**
     * Shorthand: get just the module name without root.
     */
    static String getModuleName(Project p) {
        return p.name
    }
    
    /**
     * Get the island name (parent project if this is a tier submodule).
     */
    static String getIslandName(Project p) {
        if (p.parent != null && p.parent.name != 'archipelago-architecture') {
            return p.parent.name
        }
        return p.name
    }
    
    /**
     * Determine the tier type: spring-lib, react-lib, pulumi
     */
    static String getTierType(Project p) {
        def name = p.name
        if (name.endsWith('-spring-lib') || name.endsWith('-spring')) {
            return 'spring'
        }
        if (name.endsWith('-react-lib') || name.endsWith('-react')) {
            return 'react'
        }
        if (name.endsWith('-pulumi')) {
            return 'pulumi'
        }
        return 'unknown'
    }

    /**
     * Local Docker image name: local/{module-name}:local-dev
     */
    static String determineLocalDockerImageName(Project project) {
        def imageName = "local/${determineArtifactName(project)}:local-dev"
        return imageName
    }

    /**
     * Registry Docker image name: {registry}/{module-name}:{version}
     */
    static String determineDockerImageName(Project project, String registry = 'docker.io') {
        def imageName = "${registry}/${determineArtifactName(project)}"
        return imageName
    }

    /**
     * ECR repository name: the Gradle project path with the root project name
     * dropped (D40) — `:examples:pacific-atoll:atoll-spring-service` becomes
     * `examples/pacific-atoll/atoll-spring-service`.
     *
     * Repositories are account-level and shared by every environment (D39), so
     * the name carries no island, env or branch segment: those live in the image
     * tag. The root project name is the framework itself, not the application.
     * `scripts/lib/ecr-repos.txt` creates exactly these names, and ECR cannot
     * rename a repository, so this string is a contract, not a preference.
     */
    static String determineEcrRepoName(Project p) {
        def segments = p.path.tokenize(':')
        if (segments.isEmpty()) {
            throw new GradleException(
                "The root project (${p.path}) has no ECR repository name. Name repositories after the " +
                "Gradle project that ships the image (D40) — see scripts/lib/ecr-repos.txt.")
        }
        return segments.join('/')
    }

    /**
     * Maven publish path: returns the stable snapshot version string. The
     * `maven-publish` plugin then handles per-publish uniqueness via its
     * default `<uniqueVersion>true</uniqueVersion>` behaviour for any version
     * ending in `-SNAPSHOT` (each publish lands in a per-timestamp
     * `SNAPSHOT/<ts>-<build>/` directory under the same coordinate).
     *
     * Format: `{major}.{minor}.{patch}{patchQualifier}-{branch}-SNAPSHOT`
     * Example: `0.0.1-main-SNAPSHOT`
     */
    static String determineVersion(Project project) {
        return determineVersionNumber(project, false)
    }

    /**
     * npm publish path: returns a per-publish-unique snapshot version. npm has
     * no native snapshot semantics, so we bake the timestamp into the version
     * string. Downstream consumers using `*` or `^` ranges will resolve to
     * the latest timestamp on install; consumers pinning a literal snapshot
     * will not. Documented in {@code NpmGithubPackagesPublishPlugin}.
     *
     * Format: `{major}.{minor}.{patch}{patchQualifier}-{branch}-SNAPSHOT.{ts}`
     * Example: `0.0.1-main-SNAPSHOT.1700000000000`
     */
    static String determineUniqueSnapshotVersion(Project project) {
        return determineVersionNumber(project, true)
    }

    /**
     * Returns the immutable release version derived from `githubref`
     * (e.g. `refs/tags/v1.2.3` → `1.2.3`). Returns `null` if no `githubref`
     * is set, or if `githubref` is not a `refs/tags/v*` ref. Used by the
     * `validatePublish` check in the publish plugins to confirm the snapshot
     * vs release state is consistent with the resolved version.
     *
     * Strict: the tag's part-after-`v` must match `TAG_VERSION_PATTERN`.
     * Malformed tags throw `GradleException`.
     */
    static String determineReleaseVersion(Project project) {
        // Honour overrides the same way the main derivation does.
        def override = resolveVersionOverride(project)
        if (override != null) return override

        def ref = project.findProperty('githubref')?.toString()
        if (ref == null) return null
        if (!ref.startsWith('refs/tags/v')) return null

        def tagVersion = ref.substring('refs/tags/v'.length())
        if (!TAG_VERSION_PATTERN.matcher(tagVersion).matches()) {
            throw new GradleException(
                "Malformed githubref '${ref}': tag version '${tagVersion}' is not " +
                "parseable as X.Y.Z[-pre][+build]. Refusing to publish."
            )
        }
        return tagVersion
    }

    /**
     * Resolves the publishVersionOverride (system property or root project
     * property). Returns the override value or null if neither is set. The
     * system property always wins, matching the precedence documented at the
     * top of this class.
     */
    private static String resolveVersionOverride(Project project) {
        if (System.getProperty('publishVersionOverride')) {
            return System.getProperty('publishVersionOverride')
        }
        if (project.rootProject.hasProperty('publishVersionOverride')) {
            return project.rootProject.getProperty('publishVersionOverride')?.toString()
        }
        return null
    }

    /**
     * Core version derivation. Prefer calling {@link #determineVersion},
     * {@link #determineUniqueSnapshotVersion}, or {@link #determineReleaseVersion}
     * from new code; this method is kept for callers that need both the
     * `addTs` flag and the full snapshot/release branching in one call.
     *
     * @param project the Gradle project being published
     * @param addTs if true, append `.{timestamp}` to snapshot versions (npm path);
     *              if false, the snapshot version is stable (Maven path)
     * @return the version string to publish
     * @throws GradleException if `project.version` is missing, is `unspecified`,
     *         is not parseable as X.Y.Z, or if `githubref` is set but malformed
     */
    static String determineVersionNumber(Project project, boolean addTs = false) {
        // Override (system property > root project property)
        def override = resolveVersionOverride(project)
        if (override != null) {
            project.version = override
            return project.version
        }

        // Timestamp (only consulted for snapshot paths; release ignores it)
        if (!project.rootProject.hasProperty('publishTimestamp')) {
            project.rootProject.ext.publishTimestamp = System.currentTimeMillis()
        }
        def now = project.rootProject.property('publishTimestamp')

        // Branch name (only used for snapshots). GitSupport.getWorkingBranch
        // returns null for detached HEAD, no-git-tree, and other ambiguous
        // states. We refuse to publish a snapshot in that case (the
        // version string would carry the wrong branch name, and consumer
        // semver ranges like ^0.0.1-main-SNAPSHOT would never resolve to
        // the published artifact). For CI/tag flows, the caller should set
        // -DpublishVersionOverride=<version> to bypass the snapshot branch
        // derivation entirely.
        def rawBranch = GitSupport.getWorkingBranch(project)
        if (rawBranch == null) {
            throw new GradleException(
                "Could not determine the current git branch from ${project.projectDir}. " +
                "Snapshot publishes require a branch name. Either checkout a real " +
                "branch (a normal repo, not a detached HEAD), or set " +
                "-DpublishVersionOverride=<version> for tag-based or CI publishes."
            )
        }
        def branchName = rawBranch.replaceAll('/', '-')

        // Parse current version. The 'unspecified' value appears when
        // project.version is never set anywhere (e.g. a build script that
        // never reads gradle.properties). Refuse to silently substitute 1.0.0.
        def currentVersion = project.rootProject.findProperty('version')
        if (currentVersion == null) {
            throw new GradleException(
                "project.version is not set. Set 'project.version' in gradle.properties " +
                "(e.g. 'project.version=0.0.1-SNAPSHOT') before publishing."
            )
        }
        if (currentVersion == 'unspecified') {
            throw new GradleException(
                "project.version is 'unspecified' — gradle.properties did not provide a " +
                "value and no plugin set it. Set 'project.version' in gradle.properties " +
                "(e.g. 'project.version=0.0.1-SNAPSHOT') before publishing."
            )
        }
        def sanitized = currentVersion.replaceAll('-SNAPSHOT', '')
        def versionParts = sanitized.split('\\.')

        if (versionParts.length < 3) {
            throw new GradleException(
                "Version must be X.Y.Z: '${sanitized}' (from project.version='${currentVersion}'). " +
                "Refusing to publish."
            )
        }

        def major = versionParts[0].toInteger()
        def minor = versionParts[1].toInteger()
        def patchQualifier = versionParts[2].replaceAll('^(\\d+)', '')
        def patch = versionParts[2].replaceAll('[^\\d]', '').toInteger()

        // Release path: githubref is a tag. Strict validation via the same
        // regex used by determineReleaseVersion, so a bad ref throws here
        // (not later, at the network call).
        def ref = project.findProperty('githubref')?.toString()
        if (ref != null) {
            if (!ref.startsWith('refs/tags/v')) {
                throw new GradleException(
                    "githubref is set to '${ref}' but does not start with 'refs/tags/v'. " +
                    "Only tag refs (refs/tags/v*) are supported as release triggers. " +
                    "Unset githubref for snapshot publishes, or point it at a real tag."
                )
            }
            def tagVersion = ref.substring('refs/tags/v'.length())
            if (!TAG_VERSION_PATTERN.matcher(tagVersion).matches()) {
                throw new GradleException(
                    "Malformed githubref '${ref}': tag version '${tagVersion}' is not " +
                    "parseable as X.Y.Z[-pre][+build]. Refusing to publish."
                )
            }
            return tagVersion
        }

        // Snapshot path
        return "${major}.${minor}.${patch}${patchQualifier}-${branchName}-SNAPSHOT${addTs ? '.' + now : ''}"
    }

    /**
     * Sanitizes a branch name for embedding in a version string: replaces
     * `/` with `-` (e.g. `feature/foo` → `feature-foo`). Used internally;
     * also exposed for tests.
     */
    static String sanitizeBranch(String s) {
        return s.replaceAll('/', '-')
    }
}
