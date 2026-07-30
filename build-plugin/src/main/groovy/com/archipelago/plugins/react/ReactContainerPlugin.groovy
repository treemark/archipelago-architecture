package com.archipelago.plugins.react

import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for React container modules (deployable React applications).
 *
 * Builds and packages React apps for deployment (Docker, etc.). The plugin
 * wires the BFF→UI OpenAPI contract via ApiClientSupport (same helper
 * ReactLibPlugin uses), so every `<island>-react-container` automatically
 * depends on the sibling `<island>-spring` module's `generateOpenApiDocs`
 * task. Generated TypeScript client code lands in `src/api/generated/`,
 * which the plugin keeps out of git via an idempotent `.gitignore`
 * addendum.
 *
 * Usage in react-container build.gradle:
 *   plugins {
 *       id 'archipelago.react-container'
 *   }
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

        // BFF→UI OpenAPI contract wiring. Idempotent .gitignore addendum +
        // real `generateApiClient` task that depends on the BFF's
        // `generateOpenApiDocs` task. See ApiClientSupport for details.
        def generatedDir = project.file('src/api/generated')
        ApiClientSupport.ensureApiClientGitignore(project, generatedDir)
        ApiClientSupport.registerGenerateApiClientTask(
            project,
            ApiClientSupport.deriveBffSpecFile(project),
            generatedDir
        )

        // `pnpm_build` is the pattern-based task auto-registered by
        // `com.github.node-gradle.node` 3.5.x — it runs `pnpm run build`,
        // which is the consumer's `build` script in package.json (vite
        // build, tsc, etc.). We don't depend on it directly because
        // pattern-based tasks are only registered at first invocation
        // (i.e., `Task with path 'pnpm_build' not found` is thrown at
        // configuration time). Instead, register a concrete task that
        // calls the same `pnpm run build` and depends on
        // `generateApiClient` for spec freshness. The npm `prebuild` hook
        // in package.json also calls `pnpm run generate:api`, giving
        // belt-and-braces coverage: a developer running `pnpm run build`
        // from a terminal also gets the spec regeneration for free.
        def pnpmBuild = project.tasks.register('pnpmBuild') {
            group = 'build'
            description = "Run 'pnpm run build' for ${project.name} (the consumer's build script)."
            dependsOn 'pnpmInstall', 'generateApiClient'
            doLast {
                def pnpmExec = ApiClientSupport.resolvePnpmExec(project)
                project.exec {
                    workingDir = project.projectDir
                    commandLine pnpmExec, 'run', 'build'
                }
            }
        }

        // React container tasks
        project.tasks.register('buildReact') {
            group = 'build'
            description = 'Build React container'
            dependsOn pnpmBuild
        }

        project.tasks.register('buildImage') {
            group = 'build'
            description = 'Build Docker image'
            dependsOn 'buildReact'
        }

        // Polyglot `assemble` task. Mirrors ReactLibPlugin's; `./gradlew
        // assemble` from the repo root picks up this module as part of
        // the build-everything entry point. Depends on `buildReact` so
        // the chain is: assemble → buildReact → pnpm_run_build →
        // generateApiClient → upstream BFF's generateOpenApiDocs.
        project.tasks.register('assemble') {
            group = 'build'
            description = "Assemble the ${project.name} react container (pnpm build + generated API client)."
            dependsOn 'buildReact'
        }
    }
}
