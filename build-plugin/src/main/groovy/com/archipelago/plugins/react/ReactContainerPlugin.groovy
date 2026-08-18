package com.archipelago.plugins.react

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.NpmGithubPackagesPublishPlugin
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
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
 * Container-image publishing to ECR/GHCR is a separate, later task.
 * Library publishing to GitHub Packages' npm registry is wired in via
 * {@link NpmGithubPackagesPublishPlugin}.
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

        // Auto-provision a minimal package.json / tsconfig.json /
        // src/index.ts if the developer hasn't scaffolded them yet.
        // Same rationale as ReactLibPlugin: the com.github.node-gradle.node
        // plugin's PnpmInstallTask fails configuration without a
        // package.json. No-op when any of the three files already
        // exists. Disable with
        // -Parchipelago.react-container.autoProvision=false.
        ReactScaffoldingSupport.provisionMinimalReactProject(project, 'container')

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

        // The `archipelago.react-openapi-client` plugin is OPT-IN:
        // consumers add it via an explicit `plugins { id ... }` line in
        // their build.gradle when they want a strongly-typed client
        // (multi-spec, opt-in plugins for TanStack Query / Zod). It's
        // NOT auto-applied here, so containers without a BFF (e.g. a
        // static landing page) don't pay for the wiring.

        // Concrete `pnpmBuild` task (replaces the pattern-based `pnpm_build`
        // reference which is only resolvable at invocation time). The npm
        // `prebuild` hook in package.json also calls `pnpm run generate:api`,
        // so a developer running `pnpm run build` from a terminal also gets
        // the spec regeneration for free.
        def pnpmBuild = project.tasks.register('pnpmBuild') {
            group = 'build'
            description = "Run 'pnpm run build' for ${project.name} (the consumer's build script)."
            dependsOn 'pnpmInstall', 'generateApiClient'
            doLast {
                def pnpmExec = ApiClientSupport.resolvePnpmExec(project)
                // Pass GITHUB_TOKEN as an env var so pnpm install (run as a
                // child of pnpm run build) can authenticate to GitHub
                // Packages for the cross-island @archipelago/* deps. See
                // the matching comment in ReactLibPlugin for the full
                // rationale. Token is optional; local in-monorepo builds
                // work without it.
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

        // React container tasks
        project.tasks.register('buildReact') {
            group = 'build'
            description = 'Build React container'
            dependsOn pnpmBuild
        }

        // Container image build (placeholder; actual Docker build wiring
        // is a separate, later task tracked in the open-questions file).
        project.tasks.register('buildImage') {
            group = 'build'
            description = 'Build container image (DOCKERFILE WIRING PENDING — see open-questions file)'
            dependsOn 'buildReact'
        }

        // Library publishing to GitHub Packages' npm registry. Each module
        // applies AT MOST ONE publish plugin; this one publishes Node packages.
        // Container-image publishing is a separate, later task.
        project.plugins.apply(NpmGithubPackagesPublishPlugin.PLUGIN_ID)

        // Polyglot `assemble` task. Mirrors ReactLibPlugin's; `./gradlew
        // assemble` from the repo root picks up this module as part of
        // the build-everything entry point. Depends on `buildReact` so
        // the chain is: assemble → buildReact → pnpmBuild →
        // generateApiClient → upstream BFF's generateOpenApiDocs.
        project.tasks.register('assemble') {
            group = 'build'
            description = "Assemble the ${project.name} react container (pnpm build + generated API client)."
            dependsOn 'buildReact'
        }
    }
}
