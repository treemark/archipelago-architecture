package com.archipelago.plugins.pulumi.cloud

import org.gradle.api.Project

/**
 * Per-provider adapter (D11/§4.2). Everything provider-specific lives behind
 * this interface so the extension, the bean and the task names stay
 * provider-neutral: no `aws` token leaks into `PulumiStackExtension`,
 * `PulumiGradleBean`, or the task names.
 *
 * <p>`config()` / `secrets()` (the runtime config SPI) arrive with M7 — they are
 * deliberately absent here rather than declared as placeholder {@code Object}s.
 */
interface CloudProvider {

    /** {@code aws} / {@code gcp} / {@code azure}. */
    String id()

    /** Config applied to the stack before each update, e.g. `['aws:region': 'us-east-2']`. */
    Map<String, String> stackConfig(Project project)

    /**
     * State URL for {@code environment} (D33), or {@code null} to keep whatever
     * backend {@code pulumi login} established.
     */
    String stateBackend(Project project, String environment)

    /** Secrets-provider URL for {@code environment} (D32), or {@code null} for the backend's own default. */
    String secretsProvider(Project project, String environment)

    /** Provisioner for the two URLs above (D36); `pulumiBootstrapState` calls it. */
    StateBackendProvider stateBackendProvider()

    /**
     * Environment variables the Pulumi CLI and the stack program need to reach the
     * same account/region the plugin resolved (D30) — profile/region only, never
     * credentials.
     */
    Map<String, String> cliEnv(Project project)

    /** Registry prefix, e.g. `<account>.dkr.ecr.<region>.amazonaws.com`. */
    String containerRegistry(Project project)

    /** Full image reference for a repository name and tag. */
    String imageRef(Project project, String repo, String tag)

    /** Pulumi provider plugin name, e.g. `aws`. */
    String pluginName()

    /** Pinned provider plugin version (D12). */
    String pluginVersion()

    /**
     * Provider addenda for {@code PulumiGradleBean.cloudConfig()} (D13): the
     * account id / region / profile a program may forward to its provider.
     * Additive to the SPI in §4.2 — it keeps the *plugin* provider-neutral, which
     * is why the bean can be built without an `instanceof` check.
     */
    Map<String, String> beanConfig(Project project)
}
