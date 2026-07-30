package com.archipelago.plugins.publish.github

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Publishes a Node/React library to GitHub Packages' npm registry.
 *
 * Registers four tasks:
 *   - `configureNpmAuth`  — writes a project-local `.npmrc` (and a `.pnpmrc`
 *     if the pnpm CLI is in use) with the scope → registry mapping. Auth
 *     itself is NOT written here; pnpm 11+ deliberately ignores auth lines
 *     in a project-level `.npmrc` for security (they would be committed
 *     alongside the source). Auth must live in the user-level `~/.npmrc`.
 *     The token check is therefore moved out of this task and into the
 *     `publish` task's `doLast` (see below).
 *   - `updatePackageJsonForPublish` — rewrites the `name`/`version` and any
 *     `@<scope>/*` `file:`-prefixed dependencies in `package.json` for publish,
 *     capturing the previous values for restore.
 *   - `restoreRelativePaths` — reverses the dependency rewrite after publish
 *     so the developer's working tree is clean.
 *   - `publish` — the actual publish task: depends on `assemble`,
 *     `configureNpmAuth`, `updatePackageJsonForPublish`, and is
 *     `finalizedBy restoreRelativePaths`. Runs `pnpm publish` against the
 *     configured registry. Token check is deferred to here (not to apply
 *     time) so `./gradlew publishToMavenLocal`-style flows without a
 *     token still work.
 *
 * Configuration is property-driven (no hardcoded URLs in the plugin source):
 *   - `archipelago.publish.github-packages.npm.registry`       REQUIRED. e.g. `https://npm.pkg.github.com`
 *   - `archipelago.publish.github-packages.npm.registry.host` REQUIRED. e.g. `npm.pkg.github.com`
 *       (the host portion used for the `//host/:_authToken=...` line)
 *   - `archipelago.publish.github-packages.npm.scope`         REQUIRED. e.g. `@archipelago`
 *   - `archipelago.publish.github-packages.npm.cli`           OPTIONAL. pnpm | npm | yarn
 *       (default: pnpm)
 *
 * Consumers set these in their own `gradle.properties`; this repo's
 * `gradle.properties` provides them for the archipelago-architecture project.
 *
 * Snapshot vs release (deliberate asymmetry with Maven):
 *  - npm has no native snapshot semantics. We bake the timestamp into the
 *    version string itself (`X.Y.Z-<branch>-SNAPSHOT.<ts>`) so each publish
 *    of the same branch is a *unique* version. Downstream consumers that
 *    use `*` or `^` ranges in their `package.json` will resolve to the
 *    latest timestamp on install (this is how we simulate snapshots).
 *  - Consumers that pin a literal snapshot version (e.g. `0.0.1-main-SNAPSHOT.1700000000000`)
 *    will not pick up subsequent publishes. This is the same trade-off npm
 *    users accept for `git`-style versions in the wild.
 *  - For releases, `githubref=refs/tags/vX.Y.Z` flips the derivation to
 *    `X.Y.Z` (no branch, no timestamp, no -SNAPSHOT) via
 *    {@link PublishUtils#determineReleaseVersion}.
 *  - This asymmetry with {@code MavenGithubPackagesPublishPlugin} is
 *    intentional: Maven's native `-SNAPSHOT` + `<uniqueVersion>` does the
 *    per-publish uniqueness on the server side, so the displayed version
 *    string stays stable. npm needs the timestamp in the string itself.
 *
 * `validatePublish` (on by default) — the `publish` task's `doLast` runs
 * {@link MavenGithubPackagesPublishPlugin#validatePublish} to confirm the
 * resolved version is consistent with the snapshot/release state. Catches
 * the "I bumped package.json version to 1.0.0 locally and ran publish"
 * foot-gun before any network call. Set
 * `-Parchipelago.publish.validatePublish=false` to skip.
 *
 * Usage in a Node module's build.gradle:
 *   plugins {
 *       id 'archipelago.publish-github-packages-npm'
 *   }
 *
 * Each module applies AT MOST ONE publish plugin — Java or Node, not both.
 */
class NpmGithubPackagesPublishPlugin implements Plugin<Project> {

    static final String PLUGIN_ID          = 'archipelago.publish-github-packages-npm'
    static final String PROP_REGISTRY      = 'archipelago.publish.github-packages.npm.registry'
    static final String PROP_REGISTRY_HOST = 'archipelago.publish.github-packages.npm.registry.host'
    static final String PROP_SCOPE         = 'archipelago.publish.github-packages.npm.scope'
    static final String PROP_CLI           = 'archipelago.publish.github-packages.npm.cli'
    static final String DEFAULT_CLI        = 'pnpm'

    static final String PREV_PATHS_KEY     = 'previousRelativePaths'

    @Override
    void apply(Project project) {
        def registry  = requireProp(project, PROP_REGISTRY)
        def host      = requireProp(project, PROP_REGISTRY_HOST)
        def scope     = requireProp(project, PROP_SCOPE)
        def cli       = project.findProperty(PROP_CLI)?.toString() ?: DEFAULT_CLI

        def artifactName = PublishUtils.determineArtifactName(project)

        // ── configureNpmAuth ────────────────────────────────────────────
        // Despite the task name, this task no longer writes any auth.
        // pnpm 11+ deliberately ignores auth lines in a project-level
        // .npmrc for security (the file is committed alongside the
        // source, so a malicious registry could harvest a real token
        // from it). Auth must live in the user-level ~/.npmrc. The
        // task name is preserved so existing task dependency wiring
        // (publish.dependsOn configureNpmAuth) doesn't break.
        project.tasks.register('configureNpmAuth') { task ->
            task.group = 'publish'
            task.description = "Write .npmrc and .pnpmrc with ${scope} registry mapping. " +
                "Auth is expected in the user-level ~/.npmrc."

            task.doLast {
                // Read templates from the plugin's classpath via the
                // classloader. The `project.resources.text.fromClasspath(...)`
                // call (the documented Gradle API) doesn't resolve the
                // varargs signature at runtime in this environment, so we
                // use a direct classloader read. Templates live at
                // build-plugin/src/main/resources/{npmrc,pnpmrc}.template
                // and are packaged at the jar root.
                def npmrcTemplate = readClasspathResource('npmrc.template')
                def pnpmrcTemplate = readClasspathResource('pnpmrc.template')

                def npmrcContent = substitute(npmrcTemplate, [
                    'archipelago.publish.github-packages.npm.registry'     : registry,
                    'archipelago.publish.github-packages.npm.registry.host': host,
                    'archipelago.publish.github-packages.npm.scope'        : scope,
                ])

                def pnpmrcContent = substitute(pnpmrcTemplate, [
                    'archipelago.publish.github-packages.npm.registry': registry,
                ])

                def npmrcFile = project.file("${project.projectDir}/.npmrc")
                if (!npmrcFile.exists() || npmrcFile.text != npmrcContent) {
                    npmrcFile.text = npmrcContent
                    project.logger.lifecycle("Wrote .npmrc to ${npmrcFile.absolutePath}")
                }

                if (cli == 'pnpm' || cli == 'npm') {
                    def pnpmrcFile = project.file("${project.projectDir}/.pnpmrc")
                    if (!pnpmrcFile.exists() || pnpmrcFile.text != pnpmrcContent) {
                        pnpmrcFile.text = pnpmrcContent
                        project.logger.lifecycle("Wrote .pnpmrc to ${pnpmrcFile.absolutePath}")
                    }
                }
            }
        }

        // ── updatePackageJsonForPublish ────────────────────────────────
        project.tasks.register('updatePackageJsonForPublish') { task ->
            task.group = 'publish'
            task.description = "Rewrite package.json name/version/dependencies for publish."

            task.dependsOn 'configureNpmAuth'
            task.doLast {
                // npm path: per-publish unique snapshot version with literal
                // timestamp in the string (X.Y.Z-<branch>-SNAPSHOT.<ts>). See
                // PublishUtils + the class doc for the rationale; Maven uses
                // a stable version string and the maven-publish plugin's
                // <uniqueVersion> for the same effect, but npm has no
                // equivalent, so the timestamp lives in the string itself.
                def newVersion = PublishUtils.determineUniqueSnapshotVersion(project)

                def packageJsonFile = project.file("${project.projectDir}/package.json")
                if (!packageJsonFile.exists()) {
                    throw new GradleException(
                        "updatePackageJsonForPublish: package.json not found at ${packageJsonFile}"
                    )
                }

                def packageJson = new groovy.json.JsonSlurper().parseText(packageJsonFile.text)
                if (packageJson.containsKey('name')) {
                    packageJson['name'] = "${scope}/${artifactName}"
                }
                if (packageJson.containsKey('version')) {
                    packageJson['version'] = newVersion
                }

                def previousRelativePaths = [:] as Map<String, String>
                if (project.ext.has(PREV_PATHS_KEY)) {
                    previousRelativePaths = project.ext.get(PREV_PATHS_KEY) as Map
                } else {
                    project.ext.set(PREV_PATHS_KEY, previousRelativePaths)
                }

                if (packageJson.containsKey('dependencies')) {
                    def deps = packageJson['dependencies'] as Map
                    deps.each { key, value ->
                        def k = key.toString()
                        def v = value.toString()
                        // Rewrite @<scope>/* deps that are file: refs to the
                        // current publish version, mirroring the prior art.
                        if (k.startsWith(scope) && v.startsWith('file:')) {
                            project.logger.info("Rewriting ${k}: ${v} -> ${newVersion}")
                            previousRelativePaths[k] = v
                            deps[k] = newVersion
                        }
                    }
                }

                packageJsonFile.text = new groovy.json.JsonBuilder(packageJson).toPrettyString()
                project.logger.lifecycle(
                    "package.json updated for publish: name=${scope}/${artifactName}, " +
                    "version=${newVersion}, ${previousRelativePaths.size()} dependency(ies) rewritten."
                )
            }
        }

        // ── restoreRelativePaths ───────────────────────────────────────
        project.tasks.register('restoreRelativePaths') { task ->
            task.group = 'publish'
            task.description = "Restore file: dependency paths in package.json after publish."

            task.doLast {
                if (!project.ext.has(PREV_PATHS_KEY)) return
                def previousRelativePaths = project.ext.get(PREV_PATHS_KEY) as Map
                if (previousRelativePaths.isEmpty()) return

                def packageJsonFile = project.file("${project.projectDir}/package.json")
                if (!packageJsonFile.exists()) return
                def packageJson = new groovy.json.JsonSlurper().parseText(packageJsonFile.text)

                if (packageJson.containsKey('dependencies')) {
                    def deps = packageJson['dependencies'] as Map
                    previousRelativePaths.each { k, v ->
                        if (deps.containsKey(k)) {
                            deps[k] = v
                        }
                    }
                }
                packageJsonFile.text = new groovy.json.JsonBuilder(packageJson).toPrettyString()
                project.logger.lifecycle("package.json dependencies restored to file: paths.")
                project.ext.set(PREV_PATHS_KEY, [:])
            }
        }

        // ── publish ────────────────────────────────────────────────────
        project.tasks.register('publish') { task ->
            task.group = 'publish'
            task.description = "Publish ${scope}/${artifactName} to ${registry} via ${cli}."
            task.dependsOn 'assemble', 'configureNpmAuth', 'updatePackageJsonForPublish'
            task.finalizedBy 'restoreRelativePaths'

            task.doLast {
                // MUST use the same version derivation as
                // updatePackageJsonForPublish, otherwise the log message and
                // the version actually written to package.json will diverge.
                // Both call determineUniqueSnapshotVersion for the npm path.
                def newVersion = PublishUtils.determineUniqueSnapshotVersion(project)
                // validatePublish: confirms the resolved version is consistent
                // with the snapshot/release state. Same check the Maven
                // publish plugin runs, shared via the static helper.
                MavenGithubPackagesPublishPlugin.validatePublish(
                    project, "${scope}/${artifactName}", newVersion
                )
                project.logger.lifecycle(
                    "Publishing ${scope}/${artifactName}@${newVersion} to ${registry}"
                )
                // Use ShellUtils.execute (not project.exec, which is deprecated).
                // The .npmrc no longer carries the auth token (pnpm 11+
                // refuses to honor project-level auth); pnpm reads auth
                // from the user-level ~/.npmrc. We still pass GITHUB_TOKEN
                // as an env var in case a child process spawned by pnpm
                // honours it (e.g. for pnpm pack, or a future custom
                // publish hook). Defense-in-depth; pnpm itself will look
                // at ~/.npmrc.
                def publishToken = resolveToken(project)
                // Resolve pnpm to the absolute path of the provisioned
                // binary. The same `pnpmBuild` task in ReactLibPlugin
                // does this via ApiClientSupport.resolvePnpmExec. If we
                // pass the bare string `pnpm` here, the ProcessBuilder
                // can't find it on PATH (the gradle daemon's PATH
                // doesn't include the node-gradle-provisioned pnpm
                // directory). The `pnpm.exec.path` workaround in
                // gradle.properties addresses a related symptom in
                // other gradle invocations.
                def pnpmExec = resolvePnpmExec(project)
                try {
                    // pnpm 11 doesn't accept `--no-git-tag-version`
                    // (that was an npm flag). To control the published
                    // tag, use `--tag <name>` or omit to publish with
                    // the default 'latest' tag. For snapshot publishes
                    // we just publish; downstream consumers use the
                    // `^0.0.1-main-SNAPSHOT` range which resolves to
                    // the latest timestamped npm version, so the npm
                    // `dist-tags.latest` is essentially unused for us.
                    ShellUtils.execute(
                        [pnpmExec, 'publish', '--registry', registry, '--no-git-checks'] as String[],
                        project.projectDir,
                        publishToken ? ['GITHUB_TOKEN': publishToken] as Map<String, String> : [:]
                    )
                } catch (RuntimeException e) {
                    throw new GradleException("pnpm publish failed: ${e.message}", e)
                }
            }
        }
    }

    /**
     * Reads a required Gradle property or throws. No default — the plugin is
     * a framework; consumers set their own values.
     */
    static String requireProp(Project project, String name) {
        def v = project.findProperty(name)?.toString()
        if (!v) {
            throw new GradleException(
                "Required property '${name}' is not set. Add it to gradle.properties. " +
                "This plugin is part of the archipelago build framework and does not " +
                "hardcode registry URLs or npm scopes."
            )
        }
        return v
    }

    /**
     * Resolves the GitHub token from the standard chain. Returns null if missing.
     */
    static String resolveToken(Project project) {
        if (project.hasProperty('github_token')) {
            def t = project.property('github_token')?.toString()
            if (t) return t
        }
        return System.getenv('GITHUB_TOKEN')
    }

    /**
     * Replaces `${propName}` placeholders in `template` with values from `props`.
     * Simple substitution; no escaping. Properties without a value are left
     * as-is (caller should have validated them via requireProp first).
     */
    static String substitute(String template, Map<String, String> props) {
        def out = template
        props.each { k, v ->
            out = out.replace('${' + k + '}', v)
        }
        return out
    }

    /**
     * Reads a classpath resource as a UTF-8 string via the plugin's
     * classloader. Templates (`npmrc.template`, `pnpmrc.template`) live
     * at `build-plugin/src/main/resources/` and are packaged at the jar
     * root. This helper exists because
     * `project.resources.text.fromClasspath(...)` did not resolve the
     * varargs signature at runtime in this environment; reading the
     * resource via the classloader is the more portable path.
     */
    static String readClasspathResource(String path) {
        def url = NpmGithubPackagesPublishPlugin.classLoader.getResource(path)
        if (url == null) {
            throw new GradleException(
                "Classpath resource not found: ${path}. " +
                "The publish plugin requires npmrc.template and pnpmrc.template " +
                "in build-plugin/src/main/resources/."
            )
        }
        return url.text
    }

    /**
     * Resolves the absolute path to the pnpm binary provisioned by the
     * `com.github.node-gradle.node` plugin. Mirrors
     * {@code ApiClientSupport.resolvePnpmExec}; duplicated here so the
     * publish plugin doesn't take a runtime dependency on the react
     * plugin module. Falls back to the bare `pnpm` on PATH if the
     * NodeExtension isn't available (e.g., the node plugin wasn't
     * applied).
     */
    static String resolvePnpmExec(Project project) {
        try {
            def nodeExt = com.github.gradle.node.NodeExtension.get(project)
            def vc = new com.github.gradle.node.variant.VariantComputer()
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
                "NpmGithubPackagesPublishPlugin: could not resolve provisioned pnpm " +
                "path (${t.class.simpleName}: ${t.message}); falling back to 'pnpm' on PATH."
            )
            return 'pnpm'
        }
    }
}
