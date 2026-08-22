package com.archipelago.plugins.react

import org.gradle.api.Project

/**
 * BFF-spec resolution helper for Archipelago react modules that consume
 * a sibling island's BFF OpenAPI spec. Used by both the legacy
 * `archipelago.react-openapi-client` plugin (`OpenApiClientSupport`)
 * and the JVM-side `archipelago.react-typescript-client` plugin
 * (`TypescriptClientSupport`) to discover the BFF by name convention.
 *
 * Historically this class also registered a `generateApiClient` Gradle
 * task that shelled out to `pnpm run generate:api` and idempotently
 * maintained the consumer's `.gitignore` for the generated output
 * directory. Both were removed in the 2026-08-22 cleanup session
 * (see `dev-log/2026-08-22-delete-legacy-apiclientsupport.md`) when
 * the JVM-side Velocity generator became the canonical path —
 * the new generator does not need a pnpm round-trip and does not
 * require a `.gitignore` addendum (its output is gitignored by
 * the consumer's existing `dist/`, `lib/`, or framework-level
 * rules). Only the BFF-discovery helpers remain.
 */
class ApiClientSupport {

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
        // `project.parent.path` returns the path of the parent project
        // (e.g., `:examples:pagination` for a `react-ui` subproject).
        // This path-based resolution is correct for both atoll-style
        // (`atoll-react-ui` is a direct child of the `:atoll` island
        // project) and nested-example-style (`react-ui` is a child of
        // `:examples:pagination`).
        def parentPath = project.parent?.path
        if (parentPath == null) {
            return null
        }
        def bff = project.rootProject.findProject(
            "${parentPath}:spring-service"
        )
        if (bff == null) {
            return null
        }
        // Note: 'openapi/openapi.json' is RELATIVE to the BFF's buildDir.
        // Gradle's project.buildDir is already the build/ dir
        // (e.g. atoll-spring-service/build/), so the rel path must NOT
        // start with 'build/'. A previous version used
        // 'build/openapi/openapi.json' which produced the doubled
        // 'atoll-spring-service/build/build/openapi/openapi.json' and
        // broke downstream input-file checks. See
        // dev-log/2026-07-30-pnpm-workspace-resolution.md (Bug 1) for
        // the history.
        return new File(bff.buildDir, 'openapi/openapi.json')
    }
}
