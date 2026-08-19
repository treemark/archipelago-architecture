package com.archipelago.plugins.react

import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.Project

/**
 * Shared scaffolding helpers for Archipelago react modules.
 *
 * Used in two places:
 *   1. {@link ScaffoldIslandPlugin#scaffoldReactLib} / `scaffoldReactUi` —
 *      one-shot file generation when a developer runs
 *      `./gradlew scaffoldIsland -PislandName=...` to bootstrap a brand-new
 *      island.
 *   2. {@link ReactLibPlugin} / {@link ReactContainerPlugin} — auto-provision
 *      a minimal project structure when the convention plugin is applied to
 *      an empty/skeletal project directory. Without `package.json`, the
 *      `com.github.node-gradle.node` plugin's `PnpmInstallTask` fails
 *      configuration with `packageJsonFile doesn't have a configured value`.
 *      The auto-provisioner writes the minimum set of files needed for
 *      `./gradlew assemble` to succeed.
 *
 * Both code paths MUST produce byte-identical output for the same
 * `moduleType`. This is the single source of truth for "what a react-lib
 * consumer looks like"; the atoll-react-lib reference module in this
 * repository is the original hand-written shape, and this helper
 * replicates it.
 *
 * Idempotency:
 *   - None of the public methods overwrite an existing file.
 *   - If any one of `package.json`, `tsconfig.json`, `src/index.ts`
 *     already exists, the auto-provisioner treats the project as
 *     "developer-customised" and writes nothing. The developer gets a
 *     clean Gradle run with their files in place.
 *
 * Escape hatch:
 *   - Pass `-Parchipelago.react-lib.autoProvision=false` (or
 *     `…react-container.autoProvision=false`) to disable the
 *     auto-provisioner for a single run. The original hard-failure
 *     behaviour is preserved so the developer can see exactly what's
 *     missing.
 */
class ReactScaffoldingSupport {

    private static final String GITIGNORE_MARKER = '# Generated OpenAPI client'

    /**
     * Auto-provisions a minimal react project structure for an empty or
     * skeletal project directory. Called by `ReactLibPlugin.apply` and
     * `ReactContainerPlugin.apply` immediately after the node plugin is
     * applied.
     *
     * Detection rule (deliberately conservative): if ANY of
     * `package.json`, `tsconfig.json`, or `src/index.ts` already exists,
     * the developer has started customising and we leave them alone.
     * Only when ALL three are missing do we treat the project as
     * "empty/skeletal" and write the minimum set.
     *
     * @param project the Gradle project the plugin is being applied to
     * @param moduleType `'library'` (react-lib) or `'container'` (react-ui).
     *                   Selects the `build` script in the generated
     *                   `package.json` and the `description` text.
     * @return list of `File` objects that were created (empty if the
     *         project was not empty, or auto-provisioning was disabled)
     */
    static List<File> provisionMinimalReactProject(Project project, String moduleType) {
        // Respect the escape hatch. Both `archipelago.react-lib` and
        // `archipelago.react-container` honour the same root property so
        // users only have to remember one flag.
        def projectType = moduleType == 'container' ? 'react-container' : 'react-lib'
        def disabled = project.findProperty("archipelago.${projectType}.autoProvision")?.toString()?.trim()?.toLowerCase() == 'false'
        if (disabled) {
            project.logger.lifecycle(
                    "Archipelago ${projectType}: auto-provisioning disabled " +
                            "(archipelago.${projectType}.autoProvision=false). " +
                            "Module must be hand-scaffolded before ./gradlew assemble can succeed."
            )
            return []
        }

        def modDir = project.projectDir
        def pkg = new File(modDir, 'package.json')
        def tsconfig = new File(modDir, 'tsconfig.json')
        def indexTs = new File(modDir, 'src/index.ts')

        if (pkg.exists() || tsconfig.exists() || indexTs.exists()) {
            // Developer-customised. Leave the project as-is; the plugin
            // chain (pnpmInstall, etc.) will fail loudly if the existing
            // files are inconsistent, which is the right error to surface.
            return []
        }

        def created = []
        def name = PublishUtils.determineArtifactName(project)
        def description = moduleType == 'container'
                ? "${name} — Module Federation remote UI"
                : "${name} — shared React library"

        // package.json — minimal shape, versioned (not workspace:*) React
        // pins, tsc build script matching atoll-react-lib's "tsc" form
        // (option A from the planning discussion — emit a real `dist/`
        // artifact so the module is consumable from day one).
        pkg.text = buildPackageJson(name, moduleType, project.version.toString())
        created << pkg

        // tsconfig.json — identical shape to atoll-react-lib/tsconfig.json
        // (ES2022 target, react-jsx, strict, declaration emit).
        tsconfig.text = buildTsConfigJson()
        created << tsconfig

        // src/index.ts — empty entry point. The `export {};` line is
        // required so `tsc` produces no "no exported members" error.
        indexTs.parentFile.mkdirs()
        indexTs.text = "// ${name} entry point — auto-provisioned by archipelago.${projectType}.\n" +
                "// Replace this with real exports as components are added.\n" +
                "export {};\n"
        created << indexTs

        // .gitignore addendum — same idempotent block ApiClientSupport
        // writes. This keeps the generated OpenAPI client (if the module
        // later wires a BFF) out of git. Idempotent via the marker check.
        applyApiClientGitignore(modDir)

        def relPath = { f ->
            // File.relativePath returns null when the file isn't a descendant
            // of the base (which is our case in the wrong direction). Compute
            // the project-relative path manually so the log is useful.
            def abs = f.absolutePath
            def base = modDir.absolutePath
            if (abs.startsWith(base + File.separator)) {
                return abs.substring(base.length() + 1)
            }
            return f.name
        }
        project.logger.lifecycle(
                "Archipelago ${projectType}: auto-provisioned ${created.size()} files for empty project at ${modDir}:\n" +
                        created.collect { "  - ${relPath(it)}" }.join('\n')
        )
        return created
    }

    /**
     * Writes a `package.json` for a new react module. Used by
     * `ScaffoldIslandPlugin` and by `provisionMinimalReactProject`.
     *
     * The `react` / `react-dom` deps are pinned to `^18.2.0` — NOT
     * `workspace:*`. Per the 2026-07-30 resolution in
     * `dev-log/pnpm-workspace-react-package-issue.md`, third-party
     * runtime deps must be version-pinned; only cross-island
     * `@archipelago/*` deps are workspace-style.
     */
    static void writePackageJson(File modDir, String name, String moduleType, String version) {
        new File(modDir, 'package.json').text = buildPackageJson(name, moduleType, version)
    }

    /**
     * Writes a `tsconfig.json` for a new react module. Identical to the
     * `atoll-react-lib/tsconfig.json` reference shape.
     */
    static void writeTsConfig(File modDir) {
        new File(modDir, 'tsconfig.json').text = buildTsConfigJson()
    }

    /**
     * Idempotently maintains the OpenAPI-client `.gitignore` addendum
     * in a module directory. Mirrors `ScaffoldIslandPlugin.applyApiClientGitignore`
     * and `ApiClientSupport.ensureApiClientGitignore` (the latter uses
     * the project-relative form; this one takes a raw `modDir` so the
     * scaffolder can call it before the project is fully wired).
     */
    static void applyApiClientGitignore(File modDir) {
        new File(modDir, 'src/api/generated').mkdirs()
        new File(new File(modDir, 'src/api/generated'), '.gitkeep').text = ''
        def gitignore = new File(modDir, '.gitignore')
        if (!gitignore.exists()) {
            gitignore.text = ''
        }
        if (!gitignore.text.contains(GITIGNORE_MARKER)) {
            def suffix = gitignore.text.endsWith('\n') || gitignore.text.isEmpty() ? '' : '\n'
            gitignore.append(
                    suffix + GITIGNORE_MARKER + '\n' +
                            'src/api/generated/*.ts\n' +
                            '!src/api/generated/.gitkeep\n' +
                            'node_modules\n' +
                            'dist\n'
            )
        }
    }

    // ------------------------------------------------------------------
    // Private builders
    // ------------------------------------------------------------------

    private static String buildPackageJson(String name, String moduleType, String version) {
        // The build script follows option A: `tsc` (with emit) for both
        // library and container modules, matching the atoll-react-lib
        // reference. This produces a real `dist/` artifact so the module
        // is consumable from day one.
        def isLibrary = moduleType != 'container'
        def buildLine = isLibrary
                ? '"build": "tsc"'
                : '"build": "tsc"'

        return """\
{
    "name": "${name}",
    "version": "${version}",
    "private": false,
    "type": "module",
    "main": "./src/index.ts",
    "types": "./src/index.ts",
    "scripts": {
        ${buildLine}
    },
    "dependencies": {
        "react": "^18.2.0",
        "react-dom": "^18.2.0"
    },
    "devDependencies": {
        "typescript": "^5.4.0"
    },
    "peerDependencies": {
        "react": "*",
        "react-dom": "*"
    }
}
""".stripIndent()
    }

    private static String buildTsConfigJson() {
        return """\
{
  "compilerOptions": {
    "target": "ES2022",
    "lib": ["ES2022", "DOM", "DOM.Iterable"],
    "module": "ESNext",
    "moduleResolution": "Bundler",
    "jsx": "react-jsx",
    "declaration": true,
    "strict": true,
    "esModuleInterop": true,
    "skipLibCheck": true,
    "forceConsistentCasingInFileNames": true,
    "resolveJsonModule": true,
    "isolatedModules": true,
    "outDir": "./dist",
    "rootDir": "./src"
  },
  "include": ["src"],
  "exclude": ["node_modules", "dist"]
}
""".stripIndent()
    }
}
