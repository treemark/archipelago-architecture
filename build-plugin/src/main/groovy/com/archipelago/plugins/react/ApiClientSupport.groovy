package com.archipelago.plugins.react

import com.github.gradle.node.NodeExtension
import com.github.gradle.node.variant.VariantComputer
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity

/**
 * Shared wiring for Archipelago react modules that consume a sibling island's
 * BFF OpenAPI spec. Used by both `ReactLibPlugin` and `ReactContainerPlugin` to:
 *
 *   1. Discover the BFF project by name convention (`<island>-react-{lib,ui}`
 *      pairs with `<island>-spring` — the BFF).
 *   2. Register a real `generateApiClient` task that takes the BFF's
 *      `build/openapi/openapi.json` as a Gradle input and shells out to
 *      `pnpm run generate:api` as the action. The task `dependsOn` the
 *      BFF's `generateOpenApi` task, so Gradle guarantees the spec is
 *      current before any TypeScript client code is generated.
 *   3. Idempotently maintain the module's `.gitignore` so the generated
 *      `src/api/generated/*.ts` files stay out of git (a `.gitkeep` keeps
 *      the directory tracked).
 *
 * The helpers are no-ops (with a warning) when the BFF project is absent
 * — e.g., an island that has a `react-ui` but no `spring-service`. This
 * means a react module in such an island applies cleanly, and the existing
 * `src/api/generated/` (if any) is left alone.
 */
class ApiClientSupport {

    private static final String GITIGNORE_MARKER = '# Generated OpenAPI client'
    // Note: 'openapi/openapi.json' is RELATIVE to the BFF's buildDir. Gradle's
    // project.buildDir is already the build/ dir (e.g. atoll-spring-service/build/),
    // so the rel path must NOT start with 'build/'. A previous version used
    // 'build/openapi/openapi.json' which produced the doubled
    // 'atoll-spring-service/build/build/openapi/openapi.json' and broke the
    // `generateApiClient` task's input-file check. The bug was latent
    // because the pnpm-workspace issue (dev-log/pnpm-workspace-react-package-issue.md)
    // always blocked execution upstream of `generateApiClient`. Fixed in the
    // 2026-07-30 session that resolved the pnpm-workspace issue.
    private static final String DEFAULT_SPEC_REL_PATH = 'openapi/openapi.json'

    /**
     * Returns the convention-derived BFF project name for a given react
     * project. `<island>-react-lib` and `<island>-react-container` both
     * pair with `<island>-spring-service` (the BFF module — note the
     * `-service` suffix; the module type in
     * `documentation/architecture/patterns.md` is `spring-service`).
     * Returns null if the project name does not match the react-lib or
     * react-container convention.
     */
    static String deriveBffProjectName(Project project) {
        def name = project.name
        if (name.endsWith('-react-lib')) {
            return name.replaceAll('-react-lib$', '-spring-service')
        }
        if (name.endsWith('-react-container') || name.endsWith('-react-ui')) {
            return name.replaceAll('-react-(container|ui)$', '-spring-service')
        }
        return null
    }

    /**
     * Returns the absolute path to the BFF's OpenAPI JSON spec, or null if
     * the BFF project is not in the Gradle project graph. The spec path
     * matches the `outputDir` + `outputFileName` configured by
     * `SpringServicePlugin.configureOpenApiGeneration` (i.e.,
     * `${buildDir}/openapi/openapi.json`).
     */
    static File deriveBffSpecFile(Project project) {
        // The BFF's full project path is `<parent-path>:spring-service`.
        // `project.parent.path` returns the full path from root
        // (e.g. `:atoll` for `atoll/atoll-react-ui`, or
        // `:examples:pagination` for `examples/pagination/react-ui`),
        // with a leading colon. The previous implementation tried
        // to derive the BFF name from the consumer's project name
        // (via `deriveBffProjectName`) and only walked one parent
        // level (`project.parent.name`). Both assumptions broke
        // for nested example layouts like
        // `examples/pagination/react-ui`, where the consumer's
        // project name is just `react-ui` (the island prefix
        // comes from the Gradle project path, not the name) and
        // where the BFF lives two levels deep. Surfaced by the
        // pagination testbed pickup session; see
        // dev-log/react-openapi-client-pickup.md.
        def parentPath = project.parent?.path
        if (parentPath == null) return null
        def bffPath = "${parentPath}:spring-service"
        def bff = project.rootProject.findProject(bffPath)
        if (bff == null) return null
        return new File(bff.buildDir, DEFAULT_SPEC_REL_PATH)
    }

    /**
     * Registers a real `generateApiClient` task on `project` that takes
     * the BFF's `openapi.json` as a Gradle input, declares the generated
     * TypeScript client directory as its output, declares an explicit
     * `dependsOn` on the BFF's `generateOpenApi` task (closing the
     * cross-project ordering requirement from
     * `atoll-open-questions.md` Q3), and runs `pnpm run generate:api` as
     * its action.
     *
     * If `bffSpecFile` is null (no sibling BFF project), the task is
     * registered as a no-op that logs a warning. This keeps the convention
     * plugin usable in islands that don't have a BFF (e.g., a frontend-only
     * island that consumes a remote BFF).
     */
    static void registerGenerateApiClientTask(
        Project project, File bffSpecFile, File generatedOutputDir
    ) {
        project.tasks.register('generateApiClient') { task ->
            task.group       = 'documentation'
            task.description = bffSpecFile != null
                ? "Generate TypeScript client from BFF OpenAPI spec at ${bffSpecFile.path}."
                : 'Generate TypeScript client from BFF OpenAPI spec (no BFF detected; no-op).'

            if (bffSpecFile == null) {
                task.doLast {
                    project.logger.warn(
                        "generateApiClient: no BFF project found for ${project.path} " +
                        "(looked for ${deriveBffProjectName(project)}); " +
                        "skipping API client generation. " +
                        "If this react module intentionally has no BFF, " +
                        "delete the existing src/api/generated/ directory."
                    )
                }
                return
            }

            // Inputs / outputs for incremental correctness. The spec is
            // regenerated only when the BFF's openapi.json changes; the
            // generated TypeScript is the declared output.
            task.inputs.file(bffSpecFile)
                 .withPropertyName('bffOpenApiSpec')
                 .withPathSensitivity(PathSensitivity.NONE)
            task.outputs.dir(generatedOutputDir)
                 .withPropertyName('generatedApiClient')

            // Cross-project Gradle dependency — this is the heart of the
            // BFF→UI contract capture. The `generateOpenApi` task is
            // registered by `archipelago.spring-service-openapi` (see
            // SpringOpenApiPlugin). Earlier dev-log sessions called this
            // task `generateOpenApiDocs`; the rename happened in the
            // Sessions 17-19 series tracked in
            // dev-log/openapi-static-gen-session-17-pickup.md. The BFF
            // path follows the same convention as deriveBffSpecFile:
            // <parent-path>:spring-service.
            def parentPath = project.parent?.path
            def bff = parentPath == null ? null :
                project.rootProject.findProject(
                    "${parentPath}:spring-service"
                )
            task.dependsOn bff.tasks.named('generateOpenApi')

            // Wire to pnpmInstall so a fresh clone (no node_modules) still
            // runs `pnpm run generate:api` successfully — `pnpm run` needs
            // the node_modules tree to exist for openapi-typescript to be
            // available on PATH.
            task.dependsOn 'pnpmInstall'

            task.doLast {
                def pnpmExec = resolvePnpmExec(project)
                project.exec {
                    workingDir = project.projectDir
                    commandLine pnpmExec, 'run', 'generate:api'
                }
            }
        }
    }

    /**
     * Idempotently ensures the project's `src/api/generated/` directory
     * exists, contains a `.gitkeep` so git tracks the directory, and the
     * project's `.gitignore` ignores everything else inside it. Safe to
     * call on every plugin apply — duplicate invocations are no-ops.
     *
     * Behaviour:
     *   - If `generatedOutputDir` does not exist, create it.
     *   - If `<generatedOutputDir>/.gitkeep` does not exist, create it
     *     (empty file).
     *   - If `<project>/.gitignore` does not exist, create it.
     *   - If `<project>/.gitignore` does not contain the marker comment
     *     `# Generated OpenAPI client`, append the three-line block.
     *   - Otherwise do nothing — the developer's manual edits to the
     *     `.gitignore` are preserved.
     */
    static void ensureApiClientGitignore(Project project, File generatedOutputDir) {
        // 1. Ensure the generated dir + .gitkeep exist.
        if (!generatedOutputDir.exists()) {
            generatedOutputDir.mkdirs()
        }
        def gitkeep = new File(generatedOutputDir, '.gitkeep')
        if (!gitkeep.exists()) {
            gitkeep.text = ''
        }

        // 2. Ensure .gitignore exists, then append the addendum
        //    idempotently. We never rewrite the file — only append when
        //    the marker comment is missing.
        def gitignore = new File(project.projectDir, '.gitignore')
        if (!gitignore.exists()) {
            gitignore.text = ''
        }
        def existing = gitignore.text
        if (!existing.contains(GITIGNORE_MARKER)) {
            def suffix = existing.endsWith('\n') || existing.isEmpty() ? '' : '\n'
            gitignore.append(
                suffix + GITIGNORE_MARKER + '\n' +
                "${generatedOutputDir.name}/*.ts\n" +
                "!${generatedOutputDir.name}/.gitkeep\n"
            )
        }
    }

    /**
     * Resolves the absolute path to the pnpm executable provisioned by
     * `com.github.node-gradle.node`. Mirrors the equivalent helper in
     * `ScaffoldIslandPlugin.resolvePnpmExec` (inlined here so the react
     * plugins don't take a runtime dependency on the scaffolder). Falls
     * back to `'pnpm'` on PATH if the variant computer can't be reached
     * (e.g., when the node plugin hasn't finished provisioning yet).
     */
    static String resolvePnpmExec(Project project) {
        try {
            def nodeExt = NodeExtension.get(project)
            def vc = new VariantComputer()
            def pnpmDirProvider = vc.computePnpmDir(nodeExt)
            def pnpmBinDirProvider = vc.computePnpmBinDir(pnpmDirProvider)
            def pnpmBinDir = pnpmBinDirProvider.get().asFile
            def pnpmExecProvider = vc.computePnpmExec(nodeExt, pnpmDirProvider)
            def pnpmExec = pnpmExecProvider.get()
            def execFile = new File(pnpmExec)
            if (execFile.isAbsolute()) {
                if (!execFile.absolutePath.contains('/bin/')) {
                    execFile = new File(pnpmBinDir, 'pnpm')
                }
            } else {
                execFile = new File(pnpmBinDir, pnpmExec)
            }
            return execFile.absolutePath
        } catch (Throwable t) {
            project.logger.warn(
                "ApiClientSupport: could not resolve provisioned pnpm path " +
                "(${t.class.simpleName}: ${t.message}); falling back to 'pnpm' on PATH."
            )
            return 'pnpm'
        }
    }
}
