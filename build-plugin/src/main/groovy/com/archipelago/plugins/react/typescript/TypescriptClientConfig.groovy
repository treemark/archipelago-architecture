package com.archipelago.plugins.react.typescript

/**
 * Immutable DTO carrying the resolved values from the
 * {@code tsClient { }} DSL plus the derived runtime-dependency
 * list. Populated by {@link TypescriptClientSupport#configure} and
 * consumed by the {@code generateTsClient} task wiring and the
 * file provisioners.
 */
class TypescriptClientConfig {
    /** Resolved per-spec entries. One entry per BFF consumed. */
    final List<TypescriptClientExtension.SpecEntry> specs
    /** Resolved output directory root (each spec lands in its own subdir). */
    final File outputDir
    /** Resolved mode (one of {@link TypescriptClientSupport#VALID_MODES}). */
    final String mode
    /** Resolved default BFF base URL (per-spec overrides win). */
    final String bffBaseUrl
    /** Runtime npm dependencies the consumer needs for {@link #mode}. */
    final List<String> runtimeDependencies

    TypescriptClientConfig(Map args) {
        this.specs = (args.specs as List<TypescriptClientExtension.SpecEntry>) ?: []
        this.outputDir = args.outputDir as File
        this.mode = args.mode as String
        this.bffBaseUrl = args.bffBaseUrl as String
        this.runtimeDependencies = (args.runtimeDependencies as List<String>) ?: []
    }
}
