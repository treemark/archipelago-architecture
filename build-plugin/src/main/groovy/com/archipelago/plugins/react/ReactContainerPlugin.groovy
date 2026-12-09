package com.archipelago.plugins.react

import com.archipelago.plugins.container.ContainerScaffoldingSupport
import com.archipelago.plugins.dockerimage.DockerImageExtension
import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.publish.github.NpmGithubPackagesPublishPlugin
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Sync

/**
 * Plugin for React container modules (deployable React applications).
 *
 * Builds and packages React apps for deployment (Docker, etc.). The
 * consumer wires the BFF→UI OpenAPI contract by ALSO applying the
 * opt-in `archipelago.react-typescript-client` plugin
 * (JVM-side Velocity generator; no pnpm round-trip). When that
 * plugin is present, `pnpmBuild` automatically depends on its
 * `generateTsClient` task, so generated TypeScript client code
 * lands in `src/api/generated/<specName>/` before the consumer's
 * `pnpm run build` runs. The generated files are gitignored by
 * the consumer's existing repo-level rules; the plugin no longer
 * maintains a `.gitignore` addendum. See
 * dev-log/2026-08-22-delete-legacy-apiclientsupport.md for the
 * rationale and the deletion of the legacy `pnpm run
 * generate:api` path that previously blocked `./gradlew assemble`.
 *
 * Container-image publishing is opt-in: apply
 * {@code archipelago.publish-container-ecr} (which applies
 * {@code archipelago.docker-image}); the plugin then scaffolds a stock
 * Dockerfile + nginx.conf and stages the static bundle into
 * {@code build/docker/dist/}. Library publishing to GitHub Packages' npm
 * registry is wired in via {@link NpmGithubPackagesPublishPlugin}.
 *
 * Usage in react-container build.gradle:
 *   plugins {
 *       id 'archipelago.react-container'
 *   }
 *   // Optionally, to enable a strongly-typed API client:
 *   plugins {
 *       id 'archipelago.react-typescript-client'
 *   }
 *   tsClient {
 *       mode = 'types+fetch-client+react-query'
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

        // The `archipelago.react-typescript-client` plugin is the
        // canonical strongly-typed client path (JVM-side Velocity
        // generator; no pnpm round-trip). It is OPT-IN: consumers add it
        // via an explicit `plugins { id ... }` line in their
        // build.gradle. When applied, the plugin registers a
        // `generateTsClient` task that `pnpmBuild` will depend on
        // (see below). Containers without a BFF (e.g. a static landing
        // page) don't apply the plugin and pay no wiring cost.
        //
        // The historical `archipelago.react-openapi-client` plugin
        // (Hey API + post-generation mungers) and the legacy
        // `ApiClientSupport.registerGenerateApiClientTask` path were
        // removed in the 2026-08-22 cleanup session; see
        // dev-log/2026-08-22-delete-legacy-apiclientsupport.md.

        // Concrete `pnpmBuild` task (replaces the pattern-based `pnpm_build`
        // reference which is only resolvable at invocation time). The
        // dependency graph for this task depends on whether the
        // consumer also applies the (opt-in) typescript-client
        // plugin:
        //   - If applied: pnpmBuild → pnpmInstall → generateTsClient.
        //     The generated files are produced in-JVM (Velocity) so
        //     they are guaranteed up-to-date before the consumer's
        //     `pnpm run build` runs.
        //   - If not applied: pnpmBuild → pnpmInstall only. No API
        //     client is generated; the consumer is responsible for
        //     any generation tooling it needs in its own package.json.
        def pnpmBuild = project.tasks.register('pnpmBuild') {
            group = 'build'
            description = "Run 'pnpm run build' for ${project.name} (the consumer's build script)."
            dependsOn 'pnpmInstall'
            // Conditionally depend on the JVM-side generator's task
            // (no pnpm round-trip, no broken generate:api script).
            // The plugin id is referenced as a String so this code
            // compiles even if the consumer's build.gradle hasn't
            // applied the plugin yet (afterEvaluate resolves the
            // presence check).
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

        // Container image packaging is opt-in: apply
        // archipelago.publish-container-ecr (or archipelago.docker-image) and
        // the plugin scaffolds a stock Dockerfile + nginx.conf and stages the
        // static bundle into build/docker/dist/. See
        // ContainerScaffoldingSupport + configureContainerPackaging below.
        configureContainerPackaging(project)

        // Library publishing to GitHub Packages' npm registry. Each module
        // applies AT MOST ONE publish plugin; this one publishes Node packages.
        // Container-image publishing is opt-in (see configureContainerPackaging).
        project.plugins.apply(NpmGithubPackagesPublishPlugin.PLUGIN_ID)

        // Polyglot `assemble` task. Mirrors ReactLibPlugin's; `./gradlew
        // assemble` from the repo root picks up this module as part of
        // the build-everything entry point. Depends on `buildReact` so
        // the chain is: assemble → buildReact → pnpmBuild → (optional)
        // generateTsClient → upstream BFF's generateOpenApi.
        project.tasks.register('assemble') {
            group = 'build'
            description = "Assemble the ${project.name} react container (pnpm build + generated API client)."
            dependsOn 'buildReact'
        }

        // `cleanViteDepsCache` + `clean` (Session G, 2026-10-19).
        //
        // The consumer's Vite dev-server pre-bundle lives in
        // <projectDir>/node_modules/.vite/deps/. The chunk URLs served
        // to the browser carry a `?v=<browserHash>` pin that comes from
        // Vite's `_metadata.json`; if the consumer's lockfile changes
        // between dev-server restarts, an in-flight chunk can hold a
        // stale slot assignment (e.g. `_jsx37`) that no longer resolves
        // to anything in the new metadata — surfacing as
        // `TypeError: _jsx37 is not a function` on the first render
        // through a Module Federation boundary. Wiping the contents of
        // .vite/deps/ forces Vite to rebuild the pre-bundle graph on
        // the next dev-server start. Mirrors the precedent set by
        // archipelago.react-typescript-client's cleanTsClient +
        // `clean.dependsOn 'cleanTsClient'` wiring (see
        // TypescriptClientPlugin.groovy lines 131-242 and
        // TypescriptClientSupportTest.groovy).
        //
        // The `clean` task finding-vs-registering follows the same
        // two-case logic as TypescriptClientPlugin: if BasePlugin is
        // already on the project (rare for the typical
        // react-container consumer), the existing `clean` is reused and
        // we just add the dependency; if `clean` does NOT exist (the
        // typical case — react-container registers its own `assemble`
        // and does NOT transitively apply `base`), we register our own
        // `clean` task that mirrors BasePlugin.clean's
        // `doLast { project.delete(project.buildDir) }` behaviour so
        // `./gradlew clean` from the root cleans both the build output
        // AND the Vite cache in one pass.
        //
        // We cannot apply `base` ourselves because the `assemble` task
        // it registers would collide with react-container's
        // pre-existing `assemble` registration (verified empirically;
        // LifecycleBasePlugin throws "Cannot add task 'assemble' as a
        // task with that name already exists.").
        def cleanViteDepsCacheProvider = project.tasks.register('cleanViteDepsCache') {
            group = 'build'
            description =
                'Deletes the contents of node_modules/.vite/deps/ ' +
                '(the Vite dev-server pre-bundle cache). The ' +
                '.vite/deps/ directory itself is preserved so Vite ' +
                'does not need to re-mkdir on the next dev-server ' +
                'start. Wired to the standard `clean` task; can also ' +
                'be invoked directly.'
        }
        def existingCleanRC = project.tasks.findByName('clean')
        def cleanTaskRC = existingCleanRC ?: project.tasks.register('clean') {
            group = 'build'
            description =
                'Deletes the project build directory AND wipes the ' +
                'Vite dev-server pre-bundle cache ' +
                '(node_modules/.vite/deps/).'
        }
        project.afterEvaluate {
            // Capture projectDir as a private variable so the
            // doLast closure below can resolve it via Groovy's
            // enclosing-variable scoping (`project.projectDir`
            // inside doLast resolves to `this.projectDir` on
            // the Task delegate, which doesn't exist → that
            // would throw "Could not get unknown property
            // 'projectDir' for task" at execution time).
            def capturedProjectDir = project.projectDir
            cleanViteDepsCacheProvider.configure {
                doLast {
                    ReactViteDepsCacheSupport.wipeViteDepsContents(capturedProjectDir)
                }
            }
            if (existingCleanRC == null) {
                cleanTaskRC.configure {
                    dependsOn 'cleanViteDepsCache'
                    doLast {
                        if (project.buildDir.exists()) {
                            project.delete(project.buildDir)
                        }
                    }
                }
            } else {
                cleanTaskRC.configure { dependsOn 'cleanViteDepsCache' }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Container packaging (opt-in via archipelago.docker-image)
    // -------------------------------------------------------------------------

    private void configureContainerPackaging(Project project) {
        project.pluginManager.withPlugin('archipelago.docker-image') {
            ContainerScaffoldingSupport.provisionDockerfile(project, 'react-container')
            ContainerScaffoldingSupport.registerScaffoldTask(project, 'react-container')

            def staticDir = project.findProperty('archipelago.container.staticDir') ?: 'dist'
            def stageDir = ContainerScaffoldingSupport.contextDir(project)
            project.tasks.register('stageContainerContext', Sync) {
                group = 'docker'
                description = "Stages ${staticDir}/ → build/docker/dist/ (and nginx.conf) for the Dockerfile COPY."
                from(new File(project.projectDir, staticDir)) { into 'dist' }
                from(project.file('nginx.conf')) { into '.' }
                into(stageDir)
                dependsOn 'pnpmBuild', 'scaffoldContainerDockerfile'
            }
            def dockerImage = project.extensions.getByType(DockerImageExtension)
            dockerImage.buildContext = stageDir
            dockerImage.dependsOn = ['stageContainerContext', 'scaffoldContainerDockerfile']
        }
    }
}
