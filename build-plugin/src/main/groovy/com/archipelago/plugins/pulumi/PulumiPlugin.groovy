package com.archipelago.plugins.pulumi

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.MavenGithubPackagesPublishPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for Pulumi infrastructure modules.
 * Standardizes shared Pulumi patterns, VPC definitions, and messaging configurations.
 *
 * Library publishing to GitHub Packages' Maven registry is wired in via
 * {@link MavenGithubPackagesPublishPlugin}.
 */
class PulumiPlugin implements Plugin<Project> {

    void apply(Project project) {
        project.plugins.apply('java-library')

        // Version from PublishUtils
        project.version = PublishUtils.determineVersion(project)

        // Library publishing to GitHub Packages' Maven registry.
        project.plugins.apply(MavenGithubPackagesPublishPlugin.PLUGIN_ID)

        // Standard directory structure
        project.sourceSets {
            main {
                java {
                    srcDir 'src/main/java'
                }
                resources {
                    srcDir 'src/main/resources'
                }
            }
        }

        // Pulumi dependencies
        project.dependencies {
            // Pulumi SDK
            // Cloud provider SDKs
        }
    }
}
