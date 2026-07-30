package com.archipelago.plugins.publish.github

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import com.archipelago.plugins.publish.PublishUtils

/**
 * Publishes a Node/React library to GitHub Packages' npm registry.
 *
 * Registers four tasks:
 *   - `configureNpmAuth`  — writes a project-local `.npmrc` (and a `.pnpmrc`
 *     if the pnpm CLI is in use) with the GitHub token substituted in.
 *   - `updatePackageJsonForPublish` — rewrites the `name`/`version` and any
 *     `@<scope>/*` `file:`-prefixed dependencies in `package.json` for publish,
 *     capturing the previous values for restore.
 *   - `restoreRelativePaths` — reverses the dependency rewrite after publish
 *     so the developer's working tree is clean.
 *   - `publish` — the actual publish task: depends on `assemble`,
 *     `configureNpmAuth`, `updatePackageJsonForPublish`, and is
 *     `finalizedBy restoreRelativePaths`. Runs `pnpm publish` against the
 *     configured registry.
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
        project.tasks.register('configureNpmAuth') { task ->
            task.group = 'publish'
            task.description = "Write .npmrc and .pnpmrc with ${scope} registry + GITHUB_TOKEN auth."

            task.doLast {
                def token = resolveToken(project)
                if (!token) {
                    throw new GradleException(
                        "GITHUB_TOKEN not found ('github_token' Gradle property or " +
                        "GITHUB_TOKEN env var). Required for `./gradlew publish`."
                    )
                }

                def npmrcTemplate = project.resources.text.fromClasspath(
                    'npmrc.template'
                ).asString()
                def pnpmrcTemplate = project.resources.text.fromClasspath(
                    'pnpmrc.template'
                ).asString()

                def npmrcContent = substitute(npmrcTemplate, [
                    'archipelago.publish.github-packages.npm.registry'     : registry,
                    'archipelago.publish.github-packages.npm.registry.host': host,
                    'archipelago.publish.github-packages.npm.scope'        : scope,
                ]).replace('${GITHUB_TOKEN}', token)

                def pnpmrcContent = substitute(pnpmrcTemplate, [
                    'archipelago.publish.github-packages.npm.registry': registry,
                ]).replace('${GITHUB_TOKEN}', token)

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
                def newVersion = PublishUtils.determineVersionNumber(project, true)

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
                def newVersion = PublishUtils.determineVersion(project)
                project.logger.lifecycle(
                    "Publishing ${scope}/${artifactName}@${newVersion} to ${registry}"
                )
                project.exec {
                    workingDir = project.projectDir
                    commandLine cli, 'publish', '--registry', registry, '--no-git-tag-version'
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
}
