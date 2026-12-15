package com.archipelago.core.pulumi.environment;

import java.util.Objects;

/**
 * The secrets-store shape the environment owns (§5.7.3): the two runtime KMS
 * aliases (config + secrets), the SSM root, and the single environment-wide
 * policy that grants the environment's one task role `ssm:GetParameters*` +
 * `secretsmanager:GetSecretValue` on `/archipelago/<env>/*` (§6.5). There is
 * one role per environment, not one per owner (D48).
 *
 * <p>{@code envPolicyTemplate} is a JSON policy document with `{env}`,
 * `{account}` and `{region}` placeholders; the provider renders it (the
 * account id and region are runtime facts the spec never holds, D30).
 */
public record SecretStoreSpec(
        String ssmRoot,
        String configKeyAlias,
        String secretsKeyAlias,
        String envPolicyTemplate)
{
    public SecretStoreSpec {
        Objects.requireNonNull(ssmRoot, "ssmRoot");
        Objects.requireNonNull(configKeyAlias, "configKeyAlias");
        Objects.requireNonNull(secretsKeyAlias, "secretsKeyAlias");
        Objects.requireNonNull(envPolicyTemplate, "envPolicyTemplate");
    }
}
