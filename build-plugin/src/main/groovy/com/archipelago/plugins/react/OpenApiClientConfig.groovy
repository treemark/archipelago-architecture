package com.archipelago.plugins.react

/**
 * Immutable DTO carrying the resolved values from the
 * {@code openapiClient { }} DSL plus the derived dev-dependency
 * list.
 *
 * Populated by {@link OpenApiClientSupport#configure} and consumed by
 * the {@code generateReactApiClient} task and the file provisioner
 * helpers in {@link OpenApiClientSupport}.
 *
 * The {@link #specs} list is always non-empty after
 * {@link OpenApiClientSupport#configure} returns: a consumer with
 * no explicit specs and no sibling BFF project produces a no-op
 * result (no task, no provisioners run); a consumer with at least
 * one spec produces one task with N inputs + N outputs.
 */
class OpenApiClientConfig {
    /** Resolved per-spec entries. One entry per BFF consumed. */
    final List<OpenApiClientExtension.SpecEntry> specs
    /** Resolved output directory root (each spec lands in its own subdir). */
    final File outputDir
    /** Resolved generator target (one of {@link OpenApiClientSupport#VALID_TARGETS}). */
    final String target
    /** Resolved default BFF base URL (per-spec overrides win). */
    final String bffBaseUrl
    /** The {@code @hey-api/*} devDependencies the consumer needs for {@link #target}. */
    final List<String> devDependencies

    OpenApiClientConfig(Map args) {
        this.specs = (args.specs as List<OpenApiClientExtension.SpecEntry>) ?: []
        this.outputDir = args.outputDir as File
        this.target = args.target as String
        this.bffBaseUrl = args.bffBaseUrl as String
        this.devDependencies = (args.devDependencies as List<String>) ?: []
    }
}
