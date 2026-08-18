package com.archipelago.plugins.react

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity

/**
 * Plugin for React modules (libraries and containers) that consume one
 * or more sibling islands' BFF OpenAPI specs and want a strongly-typed
 * Fetch client (+ optional TanStack Query hooks) generated into
 * {@code src/api/generated/<specName>/}.
 *
 * Built on top of {@code @hey-api/openapi-ts} (the rebranded
 * successor of {@code openapi-typescript}). The plugin:
 *
 *   1. Idempotently provisions {@code openapi-ts.config.ts} at the
 *      consumer's project root, configured for the per-consumer
 *      {@code target} and the full multi-spec input map.
 *   2. Idempotently patches the consumer's {@code package.json} to
 *      declare the required {@code @hey-api/*} devDependencies and
 *      rewrite the {@code generate:api} npm script to invoke the new
 *      CLI.
 *   3. Registers a {@code generateReactApiClient} task with one
 *      input file per spec (the BFF's {@code openapi.json}) and one
 *      output subdir per spec. Multi-spec support: a single
 *      consumer can wire any number of BFFs in one
 *      {@code openapiClient { specs { ... } } } block.
 *
 * **Opt-in.** This plugin is NOT auto-applied by
 * {@link ReactLibPlugin} or {@link ReactContainerPlugin}. Consumers
 * add it explicitly via:
 * <pre>
 * plugins {
 *     id 'archipelago.react-container'  // or 'archipelago.react-lib'
 *     id 'archipelago.react-openapi-client'
 * }
 *
 * openapiClient {
 *     target = 'fetch+tanstack-query'   // container default; 'fetch' for lib
 *     specs {
 *         spec('default') {
 *             // specFile defaults to the sibling BFF's openapi.json
 *             // via ApiClientSupport.deriveBffSpecFile when the
 *             // entry is named 'default' and no explicit specFile
 *             // is set. Other named entries MUST have an explicit
 *             // specFile.
 *             bffBaseUrl = 'http://localhost:8080'
 *         }
 *         spec('core') {
 *             specFile   = file('../core-spring-service/build/openapi/openapi.json')
 *             bffBaseUrl = 'http://localhost:9090'
 *         }
 *     }
 * }
 * </pre>
 *
 * When no specs are resolvable (consumer has no sibling BFF and no
 * explicit {@code specs { }} block), the plugin is a no-op: no
 * {@code openapi-ts.config.ts} is written, no
 * {@code package.json} patches are applied, and no
 * {@code generateReactApiClient} task is registered. This lets
 * non-island react modules (e.g. {@code core/react}) apply the
 * plugin without crashing.
 */
class OpenApiClientPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.react-openapi-client'
    static final String TASK_NAME = 'generateReactApiClient'

    void apply(Project project) {
        def config = OpenApiClientSupport.configure(project)

        if (!OpenApiClientSupport.hasAnySpec(config)) {
            // No-op branch: consumer has no sibling BFF and no
            // explicit specs block. The provisioners below are
            // also no-ops; we just skip them and don't register
            // a task. This is the path :core:react etc. take.
            project.logger.lifecycle(
                "Archipelago react-openapi-client: no specs configured " +
                "for ${project.path} and no sibling BFF detected — " +
                "skipping. Configure the openapiClient { } DSL block " +
                "or add the BFF project to the Gradle graph."
            )
            return
        }

        // Provision consumer-side files at apply time so a fresh
        // consumer clone has a working `./gradlew assemble` out of
        // the box. Running at apply time (vs. lazily in a task)
        // means the files are present before any task's
        // inputs/outputs are evaluated.
        OpenApiClientSupport.provisionOpenApiTsConfig(
            project, config, project.logger
        )
        OpenApiClientSupport.patchPackageJson(
            project, config, project.logger
        )

        // Register `generateReactApiClient` with one input file per
        // spec and one output subdir per spec. The existing
        // `generateApiClient` task (registered by
        // ApiClientSupport.registerGenerateApiClientTask) is
        // unchanged and still wires the BFF-side spec into the
        // consumer's pnpm-based build; the new task is a parallel
        // opt-in entry point that drives `@hey-api/openapi-ts`
        // with multi-spec support.
        project.tasks.register(TASK_NAME) { task ->
            task.group = 'documentation'
            task.description =
                "Generate strongly-typed React API client(s) from ${config.specs.size()} " +
                "BFF OpenAPI spec(s) at \${bffSpecFile.path}."

            // One input file per spec. Each input has a unique
            // property name so Gradle's incremental-check can
            // attribute changes to a specific spec.
            config.specs.eachWithIndex { entry, idx ->
                task.inputs.file(entry.specFile)
                    .withPropertyName("spec_${entry.name}_${idx}")
                    .withPathSensitivity(PathSensitivity.NONE)
            }
            // openapi-ts.config.ts is a single input that
            // affects all generated clients; if the developer
            // hand-edits it, regenerate everything.
            task.inputs.file(project.file('openapi-ts.config.ts'))
                .withPropertyName('openApiTsConfig')
                .withPathSensitivity(PathSensitivity.NONE)

            // One output subdir per spec. The `@hey-api/openapi-ts`
            // CLI is responsible for actually writing the files;
            // this task is a thin shell that runs `pnpm run
            // generate:api` (which reads the config and emits
            // one client per entry in the inputs map).
            def rootOutput = config.outputDir
            config.specs.eachWithIndex { entry, idx ->
                def subOutput = new File(rootOutput, entry.name)
                task.outputs.dir(subOutput)
                    .withPropertyName("generated_${entry.name}_${idx}")
            }

            // Run pnpm's generate:api as the task action. The
            // GITHUB_TOKEN env var is forwarded so pnpm install
            // (run as a child of pnpm run build) can authenticate
            // to GitHub Packages for cross-island @archipelago/*
            // deps. Token is optional.
            task.dependsOn 'pnpmInstall'
            task.doLast {
                def pnpmExec = ApiClientSupport.resolvePnpmExec(project)
                project.exec {
                    workingDir = project.projectDir
                    commandLine pnpmExec, 'run', 'generate:api'
                }
            }
        }
    }
}
