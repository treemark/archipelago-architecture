package com.archipelago.plugins.react

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.NpmGithubPackagesPublishPlugin
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for React library modules.
 *
 * Standardizes shared React components and hooks following the archipelago pattern:
 * - Applies com.github.node-gradle.node for pnpm-based builds
 * - Configures Node.js and pnpm versions from properties
 * - Registers build tasks for TypeScript compilation and library packaging
 * - Optionally depends on the opt-in `archipelago.react-typescript-client`
 *   plugin's `generateTsClient` task when that plugin is also applied
 *   (JVM-side Velocity generator; no pnpm round-trip, no
 *   `pnpm run generate:api` dependency). See
 *   dev-log/2026-08-22-delete-legacy-apiclientsupport.md.
 * - Configures inputs/outputs for incremental builds
 * - Registers a polyglot `assemble` task so `./gradlew assemble` from the
 *   repo root picks up node modules alongside Java modules
 * - Library publishing to GitHub Packages' npm registry via
 *   {@link NpmGithubPackagesPublishPlugin}
 * - Auto-provisions a minimal project structure (package.json,
 *   tsconfig.json, src/index.ts) when applied to an empty directory, so
 *   `./gradlew assemble` succeeds out-of-the-box. See
 *   {@link ReactScaffoldingSupport}. Disable with
 *   `-Parchipelago.react-lib.autoProvision=false`.
 *
 * Usage in react-lib build.gradle:
 *   plugins {
 *       id 'archipelago.react-lib'
 *   }
 */
class ReactLibPlugin implements Plugin<Project> {

    void apply(Project project) {
        // Apply and configure the node Gradle plugin for pnpm/npm builds
        project.plugins.apply('com.github.node-gradle.node')

        // Version from PublishUtils
        project.version = PublishUtils.determineVersion(project)

        // Determine artifact name for publishing
        def artifactName = PublishUtils.determineArtifactName(project)

        // Auto-provision a minimal package.json / tsconfig.json /
        // src/index.ts if the developer hasn't scaffolded them yet.
        // Without a package.json, the com.github.node-gradle.node
        // plugin's PnpmInstallTask fails configuration with
        // 'packageJsonFile doesn't have a configured value'. The
        // provisioner is a no-op when any of the three files already
        // exists, so developer customisations are never overwritten.
        // Disable with -Parchipelago.react-lib.autoProvision=false.
        ReactScaffoldingSupport.provisionMinimalReactProject(project, 'library')

        // Node configuration - versions from gradle.properties with sensible defaults
        def nodeVersion = project.findProperty('node.version') ?: '22.13.0'
        def pnpmVersion = project.findProperty('pnpm.version') ?: '9.5.0'

        project.node {
            version = nodeVersion
            pnpmVersion = pnpmVersion
            download = true
            distBaseUrl = 'https://nodejs.org/dist'
        }

        // Register React library build tasks
        registerBuildTasks(project, artifactName)

        // Library publishing to GitHub Packages' npm registry. Each module
        // applies AT MOST ONE publish plugin; this one publishes Node packages.
        project.plugins.apply(NpmGithubPackagesPublishPlugin.PLUGIN_ID)

        // Configure library metadata extensions
        project.ext {
            reactLibVersion = project.version
            reactLibArtifactName = artifactName
        }
    }

    /**
     * Registers build tasks for React library compilation and packaging.
     */
    private void registerBuildTasks(Project project, String artifactName) {
        // Clean task for generated artifacts
        project.tasks.register('cleanReactLib') {
            group = 'build'
            description = 'Clean React library build artifacts'
            doLast {
                def generatedDir = project.file('src/api/generated')
                if (generatedDir.exists()) {
                    project.delete(generatedDir)
                }
                def distDir = project.file('dist')
                if (distDir.exists()) {
                    project.delete(distDir)
                }
                def libDir = project.file('lib')
                if (libDir.exists()) {
                    project.delete(libDir)
                }
            }
        }

        // The `archipelago.react-typescript-client` plugin is the
        // canonical strongly-typed client path (JVM-side Velocity
        // generator; no pnpm round-trip). It is OPT-IN: consumers add it
        // via an explicit `plugins { id ... }` line in their
        // build.gradle. When applied, the plugin registers a
        // `generateTsClient` task that `pnpmBuild` will depend on
        // (see below). Libraries without a BFF don't apply the plugin
        // and pay no wiring cost.
        //
        // The historical `archipelago.react-openapi-client` plugin
        // (Hey API + post-generation mungers) and the legacy
        // `ApiClientSupport.registerGenerateApiClientTask` path were
        // removed in the 2026-08-22 cleanup session; see
        // dev-log/2026-08-22-delete-legacy-apiclientsupport.md.

        // Concrete `pnpmBuild` task that runs `pnpm run build` (the
        // consumer's build script in package.json). We register this
        // instead of depending on the pattern-based `pnpm_build` task
        // directly, because pattern-based tasks are only registered at
        // first invocation — referencing them at configuration time
        // throws `Task with path 'pnpm_build' not found`. Same logic
        // applies to the prebuild hook in package.json: a developer
        // running `pnpm run build` from a terminal still gets spec
        // regeneration via the npm `prebuild` hook, so the spec is
        // always fresh regardless of the entry point.
        def pnpmBuild = project.tasks.register('pnpmBuild') {
            group = 'build'
            description = "Run 'pnpm run build' for ${project.name} (the consumer's build script)."
            dependsOn 'pnpmInstall'
            // Conditionally depend on the JVM-side generator's task
            // (no pnpm round-trip, no broken generate:api script).
            // Mirrors the same logic in ReactContainerPlugin.
            if (project.plugins.hasPlugin(
                'archipelago.react-typescript-client'
            )) {
                dependsOn 'generateTsClient'
            }
            doLast {
                // pnpmExec resolution moved to
                // NpmGithubPackagesPublishPlugin.resolvePnpmExec
                // (the canonical home; mirrors what
                // ApiClientSupport.resolvePnpmExec used to do).
                def pnpmExec = NpmGithubPackagesPublishPlugin.resolvePnpmExec(project)
                // Pass GITHUB_TOKEN as an env var so pnpm install (run as a
                // child of pnpm run build) can authenticate to GitHub
                // Packages for the cross-island @archipelago/* deps. The
                // project-local .npmrc (written by NpmGithubPackagesPublishPlugin
                // .configureNpmAuth) also has the token, but child processes
                // spawned by pnpm are the canonical channel for env vars.
                // Token is optional here: a local build without GITHUB_TOKEN
                // still works for in-monorepo deps; only GitHub Packages
                // fetches need the env var.
                def buildToken = NpmGithubPackagesPublishPlugin.resolveToken(project)
                try {
                    ShellUtils.execute(
                        [pnpmExec, 'run', 'build'] as String[],
                        project.projectDir,
                        buildToken ? ['GITHUB_TOKEN': buildToken] : [:]
                    )
                } catch (RuntimeException e) {
                    throw new GradleException("pnpm run build failed: ${e.message}", e)
                }
            }
        }

        // Build React library (TypeScript compilation, bundling).
        project.tasks.register('buildReactLib') {
            group = 'build'
            description = 'Build React library for distribution'
            dependsOn pnpmBuild

            // Inputs for incremental builds
            inputs.file('package.json')
            def tsconfig = project.file('tsconfig.json')
            if (tsconfig.exists()) {
                inputs.file(tsconfig)
            }
            inputs.dir('src')

            // Outputs
            outputs.dir('dist')
            outputs.dir('lib')  // CommonJS/ESM output

            doLast {
                project.logger.lifecycle("Building React library: ${artifactName}")
            }
        }

        // Package library for npm publication (the .tgz artifact; the
        // archipelago.publish-github-packages-npm plugin's `publish` task
        // does the actual registry upload).
        project.tasks.register('packReactLib') {
            group = 'build'
            description = 'Package React library as .tgz for npm publication'
            dependsOn 'buildReactLib'

            inputs.dir('dist')
            inputs.file('package.json')

            outputs.file("dist/${artifactName}.tgz")
        }

        // Polyglot `assemble` task. `./gradlew assemble` from the repo root
        // is the canonical "build everything" entry point; this task wires
        // the react module into that lifecycle so a single invocation from
        // the root builds Java (bootJar / jar), Node (pnpm run build), and
        // Pulumi (jar) modules uniformly. The task itself is empty — the
        // real work is the dependency on `buildReactLib`, which transitively
        // depends on `pnpmBuild` → (optional) `generateTsClient` → the
        // BFF's `generateOpenApi`.
        project.tasks.register('assemble') {
            group = 'build'
            description = "Assemble the ${project.name} react library (pnpm build + generated API client)."
            dependsOn 'buildReactLib'
        }
    }
}
