package com.archipelago.plugins.react.typescript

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
 *   2. Registers a {@code generateTsClient} task that writes
 *      the per-tag class-per-tag SDK layout (Session 3b++,
 *      see {@code dev-log/pagination-class-per-tag-sdk.md})
 *      into each {@code <outputDir>/<specName>/}:
 *      <ul>
 *        <li>{@code <outputDir>/<specName>/default.d.ts} — the
 *            {@code paths} / {@code components} / {@code operations}
 *            type surface (the {@code openapi-typescript} v7 shape)</li>
 *        <li>{@code <outputDir>/<specName>/types.gen.ts} —
 *            shared domain types referenced by more than one
 *            per-tag service file</li>
 *        <li>{@code <outputDir>/<specName>/index.ts} — top-level
 *            barrel re-exporting the per-tag services barrel</li>
 *        <li>{@code <outputDir>/<specName>/services/<tag>.gen.ts} —
 *            one per unique OpenAPI {@code tags[0]} value,
 *            containing the {@code *Service} class plus its
 *            per-operation {@code *Init} / {@code *Response}
 *            type aliases</li>
 *        <li>{@code <outputDir>/<specName>/services/index.ts} —
 *            per-tag services barrel re-exporting each
 *            generated class file</li>
 *      </ul>
 *      The {@code createClient} instance is consumer code
 *      (the example ships {@code src/api/client.ts}); the
 *      service classes import {@code Client} from
 *      {@code openapi-fetch} and are constructed with the
 *      client.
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
 * {@code package.json} patches are applied, no
 * {@code generateTsClient} task is registered, and no
 * {@code .gitignore} addendum is written.
 *
 * <p><b>{@code .gitignore} maintenance.</b> The plugin idempotently
 * patches the project's {@code .gitignore} (when one exists) to
 * ignore the generated SDK tree while preserving a
 * {@code .gitkeep} placeholder so the directory remains tracked.
 * The patch is a single block keyed by a sentinel comment; re-runs
 * detect the sentinel and no-op. A pre-existing rule for the same
 * output dir (manually maintained) is preserved — the sentinel is
 * appended after it on the next run.
 *
 * <p><b>{@code clean} and {@code cleanTsClient}.</b> The plugin
 * registers a {@code cleanTsClient} task that wipes
 * {@code src/api/generated/} and re-creates the
 * {@code .gitkeep} placeholder. It also ensures a {@code clean}
 * task exists on the consumer project (the conventional name the
 * root {@code ./gradlew clean} aggregator picks up): if
 * {@code BasePlugin} is already on the project, the existing
 * {@code clean} is reused and made to depend on
 * {@code cleanTsClient}; if no {@code clean} task exists (the
 * typical case — {@code archipelago.react-container} registers its
 * own {@code assemble} without transitively applying {@code base}),
 * the plugin registers its own {@code clean} task that mirrors
 * the conventional {@code BasePlugin.clean} behaviour (depends on
 * {@code cleanTsClient} AND deletes {@code project.buildDir} on
 * {@code doLast}). The plugin does NOT apply {@code base} itself
 * — doing so would collide with {@code react-container}'s
 * pre-existing {@code assemble} task registration.
 */
class TypescriptClientPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.react-typescript-client'

    /** Per-spec output filename for the types-only file. */
    static final String TYPES_FILE = 'default.d.ts'
    /** Per-spec output filename for the shared domain types. */
    static final String TYPES_GEN_FILE = 'types.gen.ts'
    /** Per-spec output filename for the top-level barrel. */
    static final String BARREL_FILE = 'index.ts'
    /** Per-spec output subdirectory for per-tag service files. */
    static final String SERVICES_SUBDIR = 'services'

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

        // We register a `cleanTsClient` task that wipes the
        // generated output dir and re-creates the .gitkeep
        // placeholder. We also ensure a `clean` task exists on
        // the project (the conventional name the root
        // `./gradlew clean` aggregator picks up):
        //
        //   - If the consumer's plugin chain has applied
        //     `BasePlugin` (rare for the typical
        //     `archipelago.react-*` consumer since
        //     `archipelago.react-container` registers its own
        //     `assemble` and does NOT transitively apply
        //     `base`), `clean` is found via `findByName()` and
        //     we wire `clean.dependsOn 'cleanTsClient'`.
        //
        //   - If `clean` does NOT exist (the typical
        //     `react-container` / `react-lib` consumer),
        //     `archipelago.react-typescript-client` registers
        //     its own `clean` task that mirrors the
        //     conventional `BasePlugin.clean` behaviour:
        //     `clean.dependsOn 'cleanTsClient'` +
        //     `clean.doLast { project.delete(project.buildDir) }`.
        //
        // We cannot apply `base` ourselves because the
        // `assemble` task it registers would collide with
        // `archipelago.react-container`'s pre-existing
        // `assemble` registration (verified empirically:
        // `LifecycleBasePlugin` throws "Cannot add task
        // 'assemble' as a task with that name already
        // exists.").
        def cleanTsClientProvider = project.tasks.register('cleanTsClient') {
            group = 'build'
            description =
                'Deletes the generated src/api/generated/<specName>/ ' +
                'tree and re-creates the .gitkeep placeholder so the ' +
                'directory remains tracked by git.'
        }
        def existingClean = project.tasks.findByName('clean')
        def cleanTask = existingClean ?: project.tasks.register('clean') {
            group = 'build'
            description =
                'Deletes the project build directory AND the ' +
                'generated src/api/generated/<specName>/ tree ' +
                '(re-creating the .gitkeep placeholder so the ' +
                'directory remains tracked by git).'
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

            // Patch .gitignore idempotently so the generated
            // SDK tree is ignored by default while the .gitkeep
            // placeholder remains tracked. See B1 idempotency
            // rules on TypescriptClientSupport.ensureGitignore.
            TypescriptClientSupport.ensureGitignore(project, cfg.outputDir)

            // Wire `clean.dependsOn 'cleanTsClient'` so
            // `./gradlew clean` (and the root `./gradlew clean`
            // aggregator) wipes the generated SDK. Two cases:
            //
            //   1. The plugin registered `clean` itself (the
            //      typical `react-container` / `react-lib`
            //      consumer — `BasePlugin` is NOT applied). We
            //      wire the `cleanTsClient` dependency AND add a
            //      `doLast` to delete `project.buildDir` (the
            //      conventional `BasePlugin.clean` behaviour
            //      we mirror so `./gradlew clean` cleans both
            //      the Java build output AND the generated
            //      SDK in one pass).
            //
            //   2. `BasePlugin` already registered `clean` (a
            //      hypothetical case where the consumer's
            //      plugin chain pulls in `base` before this
            //      plugin runs). We just add the dependency;
            //      `BasePlugin.clean` already deletes
            //      `project.buildDir`.
            if (existingClean == null) {
                cleanTask.configure {
                    dependsOn 'cleanTsClient'
                    doLast {
                        if (project.buildDir.exists()) {
                            project.delete(project.buildDir)
                        }
                    }
                }
            } else {
                cleanTask.configure { dependsOn 'cleanTsClient' }
            }
            // `cleanTsClient` body: project.delete respects
            // the `--dry-run` and `--quiet` flags Gradle's
            // clean already enforces; using it integrates with
            // the stock clean log output. The actual wipe +
            // placeholder re-creation lives in
            // TypescriptClientSupport.wipeOutputDir (a static
            // helper) so tests can exercise the semantics
            // directly without invoking Task.execute() (which
            // is not part of the public API in recent Gradle
            // versions).
            cleanTsClientProvider.configure {
                doLast {
                    TypescriptClientSupport.wipeOutputDir(cfg.outputDir)
                }
            }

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
                    outputs.file(new File(specDir, TYPES_GEN_FILE))
                    outputs.file(new File(specDir, BARREL_FILE))
                    outputs.dir(new File(specDir, SERVICES_SUBDIR))
                }
                // Order: ensure each spec's upstream Gradle producer
                // has run before this task resolves its input file.
                // The producer is declared explicitly per spec
                // entry (`producerProject` + `producerTaskName`); specs
                // without those fields are static files (e.g. an
                // external partner's manually-authored OpenAPI YAML)
                // and get no `dependsOn` edge. See
                // dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md
                // for the rationale and migration notes.
                cfg.specs.each { specEntry ->
                    if (specEntry.producerProject == null
                            || specEntry.producerTaskName == null) {
                        // External / manually-authored file — no
                        // Gradle edge. The `inputs.file` wiring
                        // above already captures it for UP-TO-DATE
                        // checks.
                        return
                    }
                    def producer = project.rootProject.findProject(
                        specEntry.producerProject)
                    if (producer == null) {
                        project.logger.warn(
                            "archipelago.react-typescript-client: " +
                            "spec '${specEntry.name}' declares " +
                            "producerProject " +
                            "'${specEntry.producerProject}' but the " +
                            "project is not in the build. Treating " +
                            "as a static spec (no dependsOn).")
                        return
                    }
                    def genTask = producer.tasks.findByName(
                        specEntry.producerTaskName)
                    if (genTask == null) {
                        project.logger.info(
                            "archipelago.react-typescript-client: " +
                            "spec '${specEntry.name}' " +
                            "producerProject '${producer.path}' has " +
                            "no task '${specEntry.producerTaskName}'. " +
                            "generateTsClient will run only if the " +
                            "spec file already exists at " +
                            "'${specEntry.specFile}'.")
                        return
                    }
                    dependsOn genTask
                }
                doLast {
                    def generator = new OpenApiTypescriptGenerator()
                    cfg.specs.each { specEntry ->
                        def specDir = new File(cfg.outputDir, specEntry.name)
                        // generateTree writes default.d.ts,
                        // types.gen.ts, services/<tag>.gen.ts (one
                        // per unique tag), services/index.ts, and
                        // the top-level index.ts. Existing files
                        // in the specDir are not pruned; a stale
                        // tag file from a removed operation would
                        // still be on disk. The dev workflow is to
                        // wipe src/api/generated between spec
                        // changes, and CI does the same.
                        generator.generateTree(specEntry.specFile, specDir)
                    }
                }
            }
        }
    }
}
