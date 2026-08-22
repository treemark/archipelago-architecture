package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity

/**
 * Plugin for React modules (libraries and containers) that consume
 * one or more sibling islands' BFF OpenAPI specs and want a
 * strongly-typed Fetch client (+ optional TanStack Query hooks)
 * generated into {@code src/api/generated/<specName>/}.
 *
 * Built on top of a JVM-side {@code openapi-typescript} v7 compatible
 * types generator (see
 * {@code com.archipelago.plugins.react.typescript.generator}). The
 * plugin:
 *
 *   1. Idempotently patches the consumer's {@code package.json} to
 *      declare the runtime dependencies required by the
 *      {@code mode} (see {@link TypescriptClientExtension#mode}).
 *      The Hey API devDeps are removed if present.
 *   2. Registers a {@code generateTsClient} task with one input
 *      file per spec (the BFF's {@code openapi.json}) and one
 *      output subdir per spec. The task body invokes the JVM-side
 *      generator; no Node process is started, no
 *      {@code generate:api} script is needed.
 *
 * **Opt-in.** This plugin is NOT auto-applied by
 * {@code ReactLibPlugin} or {@code ReactContainerPlugin}.
 * Consumers add it explicitly:
 * <pre>
 * plugins {
 *     id 'archipelago.react-container'  // or 'archipelago.react-lib'
 *     id 'archipelago.react-typescript-client'
 * }
 *
 * tsClient {
 *     mode       = 'types+fetch-client+react-query'
 *     bffBaseUrl = 'http://localhost:8080'
 * }
 * </pre>
 *
 * When no specs are resolvable (consumer has no sibling BFF and no
 * explicit {@code specs { }} block), the plugin is a no-op: no
 * {@code package.json} patches are applied, and no
 * {@code generateTsClient} task is registered.
 */
class TypescriptClientPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.react-typescript-client'

    @Override
    void apply(Project project) {
        def ext = project.extensions.create('tsClient',
            TypescriptClientExtension)

        // Register the task eagerly so the developer sees it in
        // `./gradlew tasks --all` immediately after applying the
        // plugin. The actual spec resolution + file provisioning
        // happens in afterEvaluate (see below) so the consumer's
        // build.gradle has finished writing to the DSL block.
        def taskProvider = project.tasks.register('generateTsClient') {
            group = 'build'
            description =
                'Generates the OpenAPI-typescript-compatible .d.ts ' +
                'files into src/api/generated/<specName>/. ' +
                'Runs as part of the standard React build chain.'
        }

        project.afterEvaluate {
            def support = new TypescriptClientSupport()
            def cfg = support.configure(project, ext)
            if (cfg.specs.isEmpty()) {
                project.logger.info(
                    "archipelago.react-typescript-client: no specs " +
                    "resolvable; task is a no-op")
                return
            }

            // Patch package.json idempotently.
            TypescriptClientSupport.patchPackageJson(project, cfg)

            // Wire inputs + outputs + doLast body.
            taskProvider.configure {
                // One input per spec, one output per spec.
                cfg.specs.each { specEntry ->
                    inputs.file(specEntry.specFile)
                        .withPathSensitivity(PathSensitivity.RELATIVE)
                    outputs.dir(new File(cfg.outputDir, specEntry.name))
                }
                doLast {
                    cfg.specs.each { specEntry ->
                        def outFile = new File(
                            new File(cfg.outputDir, specEntry.name),
                            specEntry.name + '.d.ts')
                        new OpenApiTypescriptGenerator()
                            .generate(specEntry.specFile, outFile)
                    }
                }
            }
        }
    }
}
