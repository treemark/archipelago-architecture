package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.ApiClientSupport
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import org.gradle.api.Project

/** Shared wiring for archipelago.react-typescript-client. */
class TypescriptClientSupport {

    static final List<String> VALID_MODES = [
        'types',
        'types+fetch-client',
        'types+fetch-client+react-query',
    ]

    static final String DEFAULT_BFF_BASE_URL = 'http://localhost:8080'
    static final String OPENAPI_FETCH_VERSION = '^0.13.0'
    static final String OPENAPI_REACT_QUERY_VERSION = '^0.5.0'
    static final String TANSTACK_REACT_QUERY_VERSION = '^5.59.0'


    TypescriptClientConfig configure(Project project,
                                     TypescriptClientExtension ext) {
        if (ext.specs.isEmpty()) {
            def autoSpec = ApiClientSupport.deriveBffSpecFile(project)
            if (autoSpec != null && autoSpec.exists()) {
                def entry = new TypescriptClientExtension.SpecEntry(
                    name: 'default', specFile: autoSpec, bffBaseUrl: null)
                ext.specs << entry
                project.logger.info(
                    "archipelago.react-typescript-client: synthesised " +
                    "'default' spec from sibling BFF at ${autoSpec.path}")
            }
        }
        def mode = ext.mode ?: 'types+fetch-client+react-query'
        if (!VALID_MODES.contains(mode)) {
            throw new IllegalArgumentException(
                "archipelago.react-typescript-client: invalid mode " +
                "'${mode}'. Valid: ${VALID_MODES}")
        }
        if (ext.outputDir == null) {
            ext.outputDir = new File(project.projectDir,
                'src/api/generated')
        }
        if (ext.bffBaseUrl == null) {
            ext.bffBaseUrl = DEFAULT_BFF_BASE_URL
        }
        ext.specs.each { entry ->
            if (entry.bffBaseUrl == null) {
                entry.bffBaseUrl = ext.bffBaseUrl
            }
        }
        def runtimeDeps = ['openapi-fetch: ' + OPENAPI_FETCH_VERSION]
        if (mode == 'types+fetch-client+react-query') {
            runtimeDeps << 'openapi-react-query: ' + OPENAPI_REACT_QUERY_VERSION
            runtimeDeps << '@tanstack/react-query: ' + TANSTACK_REACT_QUERY_VERSION
        }
        return new TypescriptClientConfig(
            specs: ext.specs,
            outputDir: ext.outputDir,
            mode: mode,
            bffBaseUrl: ext.bffBaseUrl,
            runtimeDependencies: runtimeDeps,
        )
    }

    private static final String PACKAGE_JSON_REL = 'package.json'
    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(SerializationFeature.INDENT_OUTPUT)

    static void patchPackageJson(Project project,
                                 TypescriptClientConfig config) {
        if (config.specs.isEmpty()) return
        def pkgFile = new File(project.projectDir, PACKAGE_JSON_REL)
        if (!pkgFile.exists()) {
            throw new IllegalStateException(
                "archipelago.react-typescript-client: ${pkgFile.path} " +
                "not found. The plugin expects a Vite + pnpm-style " +
                "consumer with a package.json at the project root.")
        }
        def pkg = JSON.readValue(pkgFile, Map)
        def deps = (pkg.dependencies as Map<String, String>) ?: [:]
        def changed = false
        config.runtimeDependencies.each { entry ->
            def parts = entry.split(':', 2)
            def name = parts[0].trim()
            def version = parts[1].trim()
            if (deps[name] != version) {
                deps[name] = version
                changed = true
            }
        }
        def devDeps = (pkg.devDependencies as Map<String, String>) ?: [:]
        ['@hey-api/openapi-ts', '@hey-api/client-fetch',
         '@hey-api/tanstack-query'].each { heyDep ->
            if (devDeps.containsKey(heyDep)) {
                devDeps.remove(heyDep)
                changed = true
            }
        }
        if (!changed) return
        pkg.dependencies = deps
        pkg.devDependencies = devDeps
        pkgFile.text = JSON.writeValueAsString(pkg) + '\n'
        project.logger.lifecycle(
            "archipelago.react-typescript-client: patched " +
            "${pkgFile.name} with runtime dependencies " +
            "${config.runtimeDependencies}")
    }
}

