package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.ApiClientSupport
import com.archipelago.plugins.react.typescript.generator.OpenApiTypescriptGenerator
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity

/**
 * Plugin for React modules (libraries and containers) that consume
 * one or more sibling islands' BFF OpenAPI specs and want a
 * strongly-typed Fetch client generated into
 * {@code src/api/generated/<specName>/}.
 *
 * Built on top of a JVM-side {@code openapi-typescript} v7
 * compatible types generator plus a thin
 * {@code openapi-fetch} SDK function layer (see
 * {@code com.archipelago.plugins.react.typescript.generator}).
 * The plugin:
 *
 *   1. Idempotently patches the consumer's {@code package.json}
 *      to declare the runtime dependencies required by the
 *      {@code mode} (see {@link TypescriptClientExtension#mode}).
 *      The Hey API devDeps are removed if present.
 *   2. Registers a {@code generateTsClient} task with one input
 *      file per spec (the BFF's {@code openapi.json}) and three
 *      output files per spec:
 *      <ul>
 *        <li>{@code <outputDir>/<specName>/default.d.ts} — the
 *            {@code paths} / {@code components} / {@code operations}
 *            type surface (the {@code openapi-typescript} v7 shape)</li>
 *        <li>{@code <outputDir>/<specName>/sdk.gen.ts} —
 *            per-operation {@code openapi-fetch} SDK functions
 *            (one exported const per operation, with the
 *            {@code Content-Type} header wired for body methods)</li>
 *        <li>{@code <outputDir>/<specName>/index.ts} — barrel
 *            re-export of {@code default} + {@code sdk.gen}</li>
 *      </ul>
 *      The {@code createClient} instance is consumer code
 *      (the example ships {@code src/api/client.ts}); the SDK
 *      functions import from {@code './client'}.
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
 *     mode = 'types+fetch-client+react-query'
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

    /** Per-spec output filename for the types-only file. */
    static final String TYPES_FILE = 'default.d.ts'
    /** Per-spec output filename for the openapi-fetch SDK functions. */
    static final String SDK_FILE = 'sdk.gen.ts'
    /** Per-spec output filename for the barrel re-export. */
    static final String BARREL_FILE = 'index.ts'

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
                'Generates the openapi-typescript-compatible .d.ts ' +
                'plus the per-operation openapi-fetch SDK layer ' +
                'into src/api/generated/<specName>/. ' +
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
                // One input per spec, three outputs per spec. Each
                // output is declared explicitly so Gradle's
                // UP-TO-DATE check is precise (a change to the
                // SDK template alone re-runs the SDK render but
                // not the types render).
                cfg.specs.each { specEntry ->
                    inputs.file(specEntry.specFile)
                        .withPathSensitivity(PathSensitivity.RELATIVE)
                    def specDir = new File(cfg.outputDir, specEntry.name)
                    outputs.file(new File(specDir, TYPES_FILE))
                    outputs.file(new File(specDir, SDK_FILE))
                    outputs.file(new File(specDir, BARREL_FILE))
                }
                // Order: ensure each spec's producer (the BFF's
                // generateOpenApi task) has run before this task
                // resolves its input file. Mirrors the existing
                // bootJar.dependsOn 'generateOpenApi' wiring in
                // archipelago.spring-service-openapi. Only wired
                // for the convention-derived 'default' spec
                // (synthesised by ApiClientSupport.deriveBffSpecFile)
                // so explicitly-supplied specs { spec('...') }
                // entries stay free for the consumer to order
                // themselves. Tolerates a BFF that did NOT apply
                // archipelago.spring-service-openapi (no
                // generateOpenApi task) by logging + skipping — the
                // input file is then the consumer's responsibility.
                cfg.specs.each { specEntry ->
                    def autoSpec = ApiClientSupport.deriveBffSpecFile(project)
                    if (autoSpec == null || autoSpec != specEntry.specFile) {
                        return
                    }
                    def bff = project.rootProject.findProject(
                        "${project.parent.path}:spring-service")
                    if (bff == null) {
                        return
                    }
                    def genTask = bff.tasks.findByName('generateOpenApi')
                    if (genTask == null) {
                        project.logger.info(
                            "archipelago.react-typescript-client: " +
                            "BFF '${bff.path}' has no generateOpenApi " +
                            "task; generateTsClient will run only if the " +
                            "spec file already exists at '${specEntry.specFile}'.")
                        return
                    }
                    dependsOn genTask
                }
                doLast {
                    def generator = new OpenApiTypescriptGenerator()
                    cfg.specs.each { specEntry ->
                        def specDir = new File(cfg.outputDir, specEntry.name)
                        specDir.mkdirs()
                        def model = generator.parseModel(specEntry.specFile)
                        new File(specDir, TYPES_FILE).text =
                            generator.renderWithHeader(
                                OpenApiTypescriptGenerator.TYPES_TEMPLATE, model)
                        new File(specDir, SDK_FILE).text =
                            generator.renderWithHeader(
                                OpenApiTypescriptGenerator.SDK_TEMPLATE, model)
                        new File(specDir, BARREL_FILE).text =
                            generator.renderWithHeader(
                                OpenApiTypescriptGenerator.BARREL_TEMPLATE, model)
                    }
                }
            }
        }
    }
}
