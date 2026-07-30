package com.archipelago.plugins.publish.github

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.plugins.MavenPublishPlugin
import com.archipelago.plugins.publish.PublishUtils

/**
 * Publishes a Java/Spring/Pulumi library to GitHub Packages' Maven registry.
 *
 * Applies the standard `maven-publish` plugin, configures a single `mavenJava`
 * publication whose coordinates come from {@link PublishUtils}, and registers
 * a GitHub Packages Maven repository with credentials resolved from
 * `github_token` (Gradle property) or `GITHUB_TOKEN` (env var).
 *
 * Configuration is property-driven (no hardcoded URLs in the plugin source):
 *   - `archipelago.publish.github-packages.maven.url`     REQUIRED. e.g. `https://maven.pkg.github.com/treemark/archipelago-architecture`
 *   - `archipelago.publish.github-packages.maven.repoName` OPTIONAL. Display name for the repo (default: `GitHubPackages`).
 *
 * Consumers set these in their own `gradle.properties` (this repo's
 * `gradle.properties` provides the values for the archipelago-architecture
 * project itself; other consumers override).
 *
 * Usage in a Java library build.gradle:
 *   plugins {
 *       id 'archipelago.publish-github-packages-maven'
 *   }
 *
 * The `publish` task is the standard `maven-publish` task; it requires a real
 * `GITHUB_TOKEN` with `write:packages` scope. The check is deferred to the
 * task's `doLast` (not to apply time) so `./gradlew publishToMavenLocal` works
 * for developers without a token configured.
 *
 * Container modules (`archipelago.spring-service`, `archipelago.react-container`)
 * do NOT apply this plugin — they have no library artifact to publish.
 * Container image publishing is a separate, later task.
 *
 * Each module applies AT MOST ONE of:
 *   - `archipelago.publish-github-packages-maven` (Java libraries)
 *   - `archipelago.publish-github-packages-npm`    (Node libraries)
 * similar to how `archipelago.spring-lib` and `archipelago.react-lib` are
 * applied separately per tier. Future publish plugins for other registries
 * (Maven Central, npmjs, JitPack, etc.) should follow the same convention
 * and live in their own `publish/<registry>/` subpackage.
 */
class MavenGithubPackagesPublishPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.publish-github-packages-maven'
    static final String PROP_URL      = 'archipelago.publish.github-packages.maven.url'
    static final String PROP_REPO     = 'archipelago.publish.github-packages.maven.repoName'
    static final String DEFAULT_REPO  = 'GitHubPackages'

    @Override
    void apply(Project project) {
        project.pluginManager.apply(MavenPublishPlugin.class)

        def artifactName = PublishUtils.determineArtifactName(project)
        def version      = project.version
        def repoUrl      = resolveUrl(project)
        def repoName     = project.findProperty(PROP_REPO)?.toString() ?: DEFAULT_REPO

        project.extensions.configure(PublishingExtension.class) { PublishingExtension publishing ->
            publishing.repositories { repos ->
                repos.maven { repo ->
                    repo.name = repoName
                    // `url` is a URI property; assign the string directly.
                    // `uri(...)` is a Project-level helper, not a method on
                    // DefaultMavenArtifactRepository, so calling `uri(repoUrl)`
                    // here throws `Could not find method uri() for arguments [...]`
                    // at apply time (surfaced by atoll-pulumi being the first
                    // real consumer of the new apply path).
                    repo.url = repoUrl
                    repo.credentials { creds ->
                        creds.username = 'token'
                        creds.password = resolveToken(project)
                    }
                }
            }

            publishing.publications { publications ->
                publications.create('mavenJava', MavenPublication.class) { MavenPublication pub ->
                    pub.groupId    = project.group.toString()
                    pub.artifactId = artifactName
                    pub.version    = version
                    pub.from(project.components.named('java').get())
                }
            }
        }

        // Token check is deferred to the publish task's doLast so
        // publishToMavenLocal works without a token.
        project.afterEvaluate {
            def publishTask = project.tasks.findByName('publish')
            if (publishTask != null) {
                publishTask.doLast {
                    def token = resolveToken(project)
                    if (token == null || token.isEmpty()) {
                        throw new GradleException(
                            "GITHUB_TOKEN not found in environment variables or project properties " +
                            "('github_token' Gradle property or GITHUB_TOKEN env var). " +
                            "Required for `./gradlew publish` to GitHub Packages. " +
                            "If you only want to publish locally, run `./gradlew publishToMavenLocal`."
                        )
                    }
                    project.logger.lifecycle(
                        "Publishing ${project.group}:${artifactName}:${version} to ${repoName} (${repoUrl})"
                    )
                }
            }
        }
    }

    /**
     * Resolves the GitHub Packages URL from the
     * `archipelago.publish.github-packages.maven.url` Gradle property. Throws
     * if missing — there is no default because the plugin is a framework;
     * the URL is consumer-specific.
     */
    static String resolveUrl(Project project) {
        def url = project.findProperty(PROP_URL)?.toString()
        if (!url) {
            throw new GradleException(
                "Required property '${PROP_URL}' is not set. " +
                "Add it to gradle.properties (e.g. " +
                "'${PROP_URL}=https://maven.pkg.github.com/<org>/<repo>'). " +
                "This plugin is part of the archipelago build framework and does " +
                "not hardcode repository URLs."
            )
        }
        return url
    }

    /**
     * Resolves the GitHub Packages token from the standard chain:
     *   1. `github_token` Gradle property
     *   2. `GITHUB_TOKEN` environment variable
     * Returns null if neither is set (the publish task will throw at invocation
     * time; publishToMavenLocal does not need a token).
     */
    static String resolveToken(Project project) {
        if (project.hasProperty('github_token')) {
            def t = project.property('github_token')?.toString()
            if (t) return t
        }
        return System.getenv('GITHUB_TOKEN')
    }
}
