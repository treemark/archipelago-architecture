package com.archipelago.plugins.pulumi.cloud

import org.gradle.api.Project

/**
 * Provisions the per-environment state backend (D33/D36). Split from
 * {@link CloudProvider} because creating cloud resources is a different job from
 * describing them: the runner only ever *reads* two URLs, while
 * `pulumiBootstrapState` creates.
 *
 * <p>Everything is idempotent — {@link #inspect} never writes, {@link #provision}
 * treats "already exists" as success, and nothing is ever deleted: state loss is
 * worse than a leftover bucket, and a KMS key has a 7-day pending-deletion
 * window (D36).
 */
interface StateBackendProvider {

    /** State URL for this environment, e.g. `s3://archipelago-pulumi-state-<acct>-<env>?region=<region>` (D33). */
    String stateBackend(Project project, String environment)

    /** Secrets-provider URL for this environment, e.g. `awskms://alias/archipelago/pulumi-state-<env>?region=<region>` (D32). */
    String secretsProvider(Project project, String environment)

    /** Read-only probe of the bucket and the encryption key. */
    BackendStatus inspect(Project project, String environment)

    /**
     * D37: the secrets-provider block this backend recorded for a stack
     * (`secretsprovider` + `encryptedkey`, or a legacy `encryptionsalt`).
     *
     * <p>The stack settings file that holds it is generated per machine *and per
     * account* and is therefore never committed; a fresh clone gets it back from
     * here, because the CLI refuses to run without one ("passphrase must be set").
     *
     * @param stateBackend the URL the runner is using, which may be an override
     * @return empty when the stack does not exist yet or nothing usable is stored
     */
    Map<String, String> stackSecretsSettings(Project project, String stateBackend,
                                             String projectName, String stackName)

    /**
     * Creates whatever {@link #inspect} reported missing and repairs drift on the
     * parts it owns (versioning, public-access-block, default encryption).
     *
     * @return human-readable steps actually performed, for the task log
     */
    List<String> provision(Project project, String environment)
}
