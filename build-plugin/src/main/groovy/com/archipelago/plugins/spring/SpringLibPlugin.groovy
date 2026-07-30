package com.archipelago.plugins.spring

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.MavenGithubPackagesPublishPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for Spring library modules.
 * Standardizes shared Spring logic, base configurations, and utilities.
 *
 * Library publishing is wired in via
 * {@link MavenGithubPackagesPublishPlugin} (GitHub Packages' Maven registry).
 * Other publish targets (Maven Central, JitPack) would replace or supplement
 * this with their own plugin from `publish/<registry>/`.
 */
class SpringLibPlugin implements Plugin<Project> {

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

        // Spring library dependencies
        project.dependencies {
            // Spring Framework base
            // Common Spring utilities
        }
    }
}
