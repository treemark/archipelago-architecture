package com.archipelago.core.pulumi.environment;

import com.pulumi.Context;

/**
 * The environment-level contract (§4.10). A provider implements this by
 * provisioning the VPC, subnets, cluster, keys, sub-zones, certificates and
 * task roles described by an {@link EnvironmentSpec} and returning their
 * exports. Provider-neutral: the interface names no cloud type.
 */
public interface Environment {

    EnvironmentOutputs provision(Context ctx, EnvironmentSpec spec);
}
