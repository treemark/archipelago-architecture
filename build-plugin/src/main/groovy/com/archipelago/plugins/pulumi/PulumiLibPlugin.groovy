package com.archipelago.plugins.pulumi

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.MavenGithubPackagesPublishPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Library half of the Pulumi tier (D29): a publishable {@code java-library} that
 * compiles against the Pulumi SDK.
 *
 * <p>Applied by {@code core/pulumi} and (from M3) by every
 * {@code core/pulumi/platform*} module. It registers **no** tasks and no
 * extension — the lifecycle lives in {@link PulumiStackPlugin}. Library
 * publishing to GitHub Packages' Maven registry is wired in via
 * {@link MavenGithubPackagesPublishPlugin}.
 */
class PulumiLibPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.pulumi-lib'

    /** Keep in step with build-plugin/build.gradle's own `api` dep. */
    static final String DEFAULT_SDK_VERSION = '1.17.0'

    /** Consumers may move the pin without touching the plugin. */
    static final String SDK_VERSION_PROPERTY = 'archipelago.pulumi.sdk.version'

    static String sdkVersion(Project project) {
        return (project.findProperty(SDK_VERSION_PROPERTY) ?: DEFAULT_SDK_VERSION).toString()
    }

    @Override
    void apply(Project project) {
        project.plugins.apply('java-library')

        // Version from PublishUtils
        project.version = PublishUtils.determineVersion(project)

        // Library publishing to GitHub Packages' Maven registry.
        project.plugins.apply(MavenGithubPackagesPublishPlugin.PLUGIN_ID)

        // `java-library` already sets the conventional `src/main/java` /
        // `src/main/resources` source directories; re-adding them here made
        // `processResources` copy `META-INF/services/*` twice for modules that
        // ship one (observed on core/pulumi/environment/aws).

        def sdk = sdkVersion(project)
        project.dependencies {
            // `api`, not `implementation`: the bean/interface signature mentions
            // com.pulumi.Context, so consumers need the SDK on their compile
            // classpath (a stack module declares no SDK dependency of its own
            // beyond its provider SDK).
            api "com.pulumi:pulumi:${sdk}"
        }
    }
}
