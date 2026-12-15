package com.archipelago.core.pulumi.environment;

import com.pulumi.core.Output;

/**
 * Everything an environment stack exports (§5.1.1, §5.7.3). Atoll and island
 * stacks hold a `StackReference` to this and re-export the values they need
 * (D22); they never construct one. No export is keyed by atoll — the
 * environment serves many atolls but knows none of them (D46/D49).
 */
public record EnvironmentOutputs(
        NetworkOutputs network,
        Output<String> taskRoleArn,             // the single per-environment runtime role (D48)
        Output<String> clusterName,
        Output<String> kmsConfigKeyArn,
        Output<String> kmsSecretsKeyArn,
        Output<String> hostedZoneId,            // apex zone, looked up by name (create=false, D38)
        String hostedZoneName,
        String ssmRoot)
{
}
