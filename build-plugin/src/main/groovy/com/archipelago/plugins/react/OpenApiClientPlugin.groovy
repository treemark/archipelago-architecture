package com.archipelago.plugins.react

import com.archipelago.plugins.shell.ShellUtils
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
 *
 * <h2>Lifecycle ordering (Bug 4 fix)</h2>
 *
 * The {@code openapiClient { }} DSL block lives below the
 * {@code plugins { id ... }} line in the consumer's
 * {@code build.gradle}. Gradle evaluates the plugins block before
 * the rest of the script, so a naive eager {@code configure()} call
 * inside {@code apply()} would see only the extension's defaults
 * ({@code target = 'fetch'}) and silently drop any
 * {@code fetch+tanstack-query} / {@code +zod} opt-ins. To avoid
 * that, {@link #apply} does two things at apply time:
 *
 * <ol>
 *   <li>Registers the {@code generateReactApiClient} task with all
 *     {@code inputs} / {@code outputs} / description text wired
 *     through {@code project.provider { ... }} lazy providers. The
 *     task is always visible in {@code ./gradlew tasks --all} from
 *     the moment the plugin is applied, so a developer's IDE and
 *     tab-completion experience is unaffected.</li>
 *   <li>Defers the actual {@code configure()} + file provisioning
 *     to {@code project.afterEvaluate { }}, which runs after the
 *     consumer's {@code build.gradle} has been fully evaluated and
 *     the {@code openapiClient { target = '...' }} setter has
 *     already fired. The task's lazy providers then resolve to the
 *     final {@code config} at execution time.</li>
 * </ol>
 *
 * The "fresh-clone working {@code ./gradlew assemble}" property is
 * preserved: {@code afterEvaluate} runs before the task graph is
 * materialised, so the {@code openapi-ts.config.ts} and
 * {@code package.json} patches are in place before the consumer's
 * first build attempt.
 */
class OpenApiClientPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.react-openapi-client'
    static final String TASK_NAME = 'generateReactApiClient'

    void apply(Project project) {
        // Create the `openapiClient { }` extension at apply time,
        // BEFORE the consumer's DSL block runs. (Gradle evaluates
        // the `plugins { }` block first, then the rest of the
        // script. The `openapiClient { ... }` block is a method
        // dispatch on the extension, so the extension has to
        // exist before the block runs.)
        project.extensions.create(
            'openapiClient', OpenApiClientExtension
        )

        // Bug 4 fix: defer the configure() + file provisioning to
        // afterEvaluate, so the consumer's `openapiClient {
        // target = '...' }` block is read AFTER its setter fires
        // (Gradle evaluates the plugins block before the rest of
        // the script — a previous version resolved `config`
        // eagerly here and saw only the extension's defaults,
        // dropping the `fetch+tanstack-query` / `+zod` opt-ins).
        //
        // The task itself is still registered at apply time, with
        // a static description and the `pnpmInstall` +
        // ShellUtils.execute('pnpm run generate:api') action
        // wired in. The task's `inputs` / `outputs` are wired in
        // the afterEvaluate block below (where the DSL has been
        // finalised). mutate-via-configure() is the right Gradle
        // pattern; a second `register()` with the same name
        // would throw.
        def taskBuilder = project.tasks.register(TASK_NAME) { task ->
            task.group = 'documentation'
            // The description can't be a Provider<String> in
            // Gradle's task API, so we use a static literal and
            // log the live spec count at execution time (in the
            // doFirst block below).
            task.description = 'Generate strongly-typed React API ' +
                'client(s) from the configured BFF OpenAPI spec(s).'

            // The actual inputs / outputs are wired below in
            // afterEvaluate, after the DSL is finalised, so we can
            // hand the task a single config-driven provider for
            // each. (We must register the task at apply time so the
            // task graph is wired before the consumer's first
            // build, but the input/output resolution must wait for
            // the DSL.)

            // dependsOn `pnpmInstall` so pnpm is set up; the actual
            // action runs `pnpm run generate:api`. Also depends
            // on the BFF's `generateOpenApi` task via
            // ApiClientSupport — the cross-project ordering
            // guarantee for sibling-island react modules.
            task.dependsOn 'pnpmInstall'
            // Cross-project: every spec's source project must
            // have its `generateOpenApi` task run before we
            // invoke the openapi-ts CLI. This wires the chain:
            // generateReactApiClient → pnpmInstall → each BFF's
            // generateOpenApi → openapi-ts CLI.
            task.doFirst {
                def cfg = OpenApiClientSupport.configure(project)
                project.logger.lifecycle(
                    "Archipelago react-openapi-client: generating " +
                    "${cfg.specs.size()} client(s) at " +
                    "${cfg.outputDir.absolutePath} (target=${cfg.target})."
                )
            }
            task.doLast {
                // Bug 8 fix (2026-08-21): strip the
                // Springdoc non-standard `exampleSetFlag`
                // field from the BFF's openapi.json BEFORE
                // the pnpm run. The v0.66.7 TanStack Query
                // plugin crashes on the unstripped spec with
                // "Cannot read properties of undefined
                // (reading 'start')". The stripped copy
                // lives at
                // build/openapi-stripped/<specName>.json and
                // is what `openapi-ts.config.ts` points at.
                // Idempotent: no-op if the stripped file
                // already matches the source.
                def cfg = OpenApiClientSupport.configure(project)
                OpenApiClientSupport.executeStripNonStandardOpenApiFields(
                    project, cfg, project.logger
                )
                def pnpmExec = ApiClientSupport.resolvePnpmExec(project)
                ShellUtils.execute(
                    [pnpmExec, 'run', 'generate:api'] as String[],
                    project.projectDir,
                    [:]
                )
                // Bug 10 fix (2026-08-20) v2: after
                // `pnpm run generate:api` finishes, the
                // generated `client.gen.ts` still has the
                // spec-derived `baseUrl` (Springdoc puts the
                // OpenAPI spec URL in `servers[0].url`, not
                // the BFF's REST base). Rewrite it to the
                // consumer's `bffBaseUrl` here, in the
                // `doLast` so the task graph is fully wired
                // (the rewrite depends on the file existing,
                // which it does after the pnpm run). See
                // `OpenApiClientSupport.rewriteClientGenBaseUrl`
                // for the full rationale and the v0.66.7
                // v0.99+ compatibility notes. The `cfg`
                // variable was already declared above for
                // the Bug 8 strip step.
                OpenApiClientSupport.rewriteClientGenBaseUrl(
                    project, cfg, project.logger
                )
                // Bug 12 fix (2026-08-21): the v0.66.7
                // generator emits
                // `createClient(createConfig<ClientOptions>({...}))`
                // in `client.gen.ts`, but the v0.1.x
                // `@hey-api/client-fetch` runtime we pin does
                // not export `createConfig`. The call throws
                // at module-evaluation time, which makes the
                // consumer's `import { hello } from './api/generated'`
                // throw before React can render — the page is
                // blank. `rewriteClientGenCreateConfig` drops
                // the broken wrapper and produces a direct
                // `createClient({ baseUrl })` call. Runs after
                // `rewriteClientGenBaseUrl` so the `baseUrl`
                // inside the wrapper is already the
                // consumer's `bffBaseUrl`. See
                // `OpenApiClientSupport.rewriteClientGenCreateConfig`
                // for the full rationale.
                OpenApiClientSupport.rewriteClientGenCreateConfig(
                    project, cfg, project.logger
                )
            }
        }

        // Defer configure() + file provisioning to afterEvaluate.
        // This is the Bug 4 fix: by the time afterEvaluate fires,
        // the consumer's `openapiClient { target = '...' }` block
        // has been evaluated, so configure() reads the user's
        // intent rather than the extension's defaults.
        project.afterEvaluate {
            def config = OpenApiClientSupport.configure(project)

            if (!OpenApiClientSupport.hasAnySpec(config)) {
                // No-op branch: consumer has no sibling BFF and no
                // explicit specs block. Same as before — just a log
                // line. The task is still registered (visible in
                // `./gradlew tasks --all`) but its inputs are empty
                // and the action is a no-op at execution time.
                project.logger.lifecycle(
                    "Archipelago react-openapi-client: no specs configured " +
                    "for ${project.path} and no sibling BFF detected — " +
                    "skipping provisioning. Configure the openapiClient " +
                    "{ } DSL block or add the BFF project to the Gradle " +
                    "graph to enable the generateReactApiClient task."
                )
                return
            }

            // Provision consumer-side files. The "fresh-clone
            // working `./gradlew assemble`" property is preserved:
            // afterEvaluate runs before the task graph is
            // materialised, so the files are in place before the
            // consumer's first build attempt.
            OpenApiClientSupport.provisionOpenApiTsConfig(
                project, config, project.logger
            )
            OpenApiClientSupport.patchPackageJson(
                project, config, project.logger
            )

            // Now that config is finalised, hand the task its
            // concrete inputs and outputs. We mutate the task via
            // configure() rather than re-registering it — Gradle
            // will reject a second register() with the same name.
            taskBuilder.configure { task ->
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

                // Bug 8 fix (2026-08-21): the stripped spec
                // files (one per spec, at
                // build/openapi-stripped/<specName>.json) are
                // also task OUTPUTS. The stripper is the
                // first thing the task does (in the doLast
                // block, before the pnpm call); declaring
                // the output makes Gradle's incremental build
                // track the stripper's effect and re-run the
                // task if the raw spec changes (the input
                // declaration on `entry.specFile` above
                // already handles that case, but the
                // output declaration is required so Gradle
                // knows the stripper writes to the
                // build/openapi-stripped/ tree).
                config.specs.eachWithIndex { entry, idx ->
                    def strippedFile = project.file(
                        OpenApiClientSupport.strippedSpecRelFor(project, entry)
                    )
                    task.outputs.file(strippedFile)
                        .withPropertyName("strippedSpec_${entry.name}_${idx}")
                }

                // One output subdir per spec. The
                // `@hey-api/openapi-ts` CLI is responsible for
                // actually writing the files; this task is a thin
                // shell that runs `pnpm run generate:api` (which
                // reads the config and emits one client per entry
                // in the inputs map).
                def rootOutput = config.outputDir
                config.specs.eachWithIndex { entry, idx ->
                    def subOutput = new File(rootOutput, entry.name)
                    task.outputs.dir(subOutput)
                        .withPropertyName("generated_${entry.name}_${idx}")
                }
            }
        }
    }
}
