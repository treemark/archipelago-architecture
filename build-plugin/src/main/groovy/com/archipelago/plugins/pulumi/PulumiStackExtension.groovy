package com.archipelago.plugins.pulumi

/**
 * The `pulumi { ... }` extension (D11): Pulumi-shaped, never AWS-shaped. Every
 * provider-specific value lives behind
 * {@link com.archipelago.plugins.pulumi.cloud.CloudProvider}, and `-Pstack` /
 * `-Penv` overrides are applied by {@link PulumiStackPlugin}.
 */
class PulumiStackExtension {

    /** FQCN of the {@code com.archipelago.core.pulumi.PulumiProject} implementation. */
    String className

    /** Pulumi project name; defaults to the Gradle project name. */
    String projectName

    /** Stack name; `-Pstack` wins. */
    String stack = 'dev'

    /** {@code aws} (implemented) | {@code gcp} | {@code azure} (planned, throw). */
    String cloud = 'aws'

    /**
     * Optional self-managed backend URL. Unset ⇒ whatever `pulumi login`
     * established (MP6); the URL is never committed because it embeds the
     * account id (D30).
     */
    String stateBackend

    /** Optional environment label; `-Penv` wins; unset ⇒ `dev` (D33: one backend per env). */
    String environment

    /**
     * D36: let `pulumiUp`/`pulumiPreview` create the missing state bucket + key
     * inline instead of failing and pointing at `pulumiBootstrapState`.
     * Default false — provisioning is an explicit, reviewable step.
     * Override with `-Parchipelago.pulumi.autoProvision=true`.
     */
    boolean autoProvision = false

    /**
     * Gradle paths whose container image is a `pulumiUp` prerequisite (D8).
     * {@code null} ⇒ every project applying `archipelago.docker-image`.
     */
    List<String> images

    /** Gradle paths whose `dist-spa/` must be assembled before `pulumiUp`. */
    List<String> artifactDirs = []

    /** Reserved; empty in v1 (D13). */
    Map<String, String> params = [:]
}
