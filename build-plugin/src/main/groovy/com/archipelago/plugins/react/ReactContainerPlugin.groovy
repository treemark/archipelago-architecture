package com.archipelago.plugins.react

import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for React container modules (deployable React applications).
 * Builds and packages React apps for deployment (Docker, etc.).
 */
class ReactContainerPlugin implements Plugin<Project> {
    
    void apply(Project project) {
        // Use the third-party Node plugin (resolved from build-plugin's
        // `com.github.node-gradle:gradle-node-plugin` api dependency).
        // The bare ID 'node' does not exist in Gradle Core — this was a
        // pre-existing bug surfaced by atoll-react-ui, the first real
        // consumer of this plugin. Mirror ReactLibPlugin.apply().
        project.plugins.apply('com.github.node-gradle.node')

        // Version from PublishUtils
        project.version = PublishUtils.determineVersion(project)

        // Docker image name from PublishUtils
        project.ext.dockerImageName = PublishUtils.determineDockerImageName(project)

        // Node + pnpm configuration. Defaults mirror ReactLibPlugin so
        // every react-* consumer provisions Node/pnpm identically via
        // gradle.properties.
        def nodeVersion  = project.findProperty('node.version')  ?: '22.13.0'
        def pnpmVersion  = project.findProperty('pnpm.version')  ?: '9.5.0'
        project.node {
            version     = nodeVersion
            pnpmVersion = pnpmVersion
            download    = true
            distBaseUrl = 'https://nodejs.org/dist'
        }
        
        // React container tasks
        project.tasks.register('buildReact') {
            group = 'build'
            description = 'Build React container'
            dependsOn 'npm_install', 'npm_run_build'
        }
        
        project.tasks.register('buildImage') {
            group = 'build'
            description = 'Build Docker image'
            dependsOn 'buildReact'
        }
    }
}
