package com.archipelago.core.pulumi.environment;

import com.pulumi.core.Output;

import java.util.List;

/**
 * The network half of the environment's exports (§5.7): the shared VPC, the AZs
 * it spans, the public route table (0.0.0.0/0 → IGW) and the NAT gateways the
 * atoll's private subnets route through. {@code vpcCidr}, {@code availabilityZones}
 * and {@code reservedCidrs} are plain (known at plan time); the rest are Pulumi
 * outputs so downstream {@code StackReference}s keep their dependency edges.
 * Nothing here is keyed by atoll — the atoll carves its own subnets inside
 * {@code vpcId} and routes to {@code natGatewayIds}.
 */
public record NetworkOutputs(
        Output<String> vpcId,
        String vpcCidr,                          // echo of the VPC block, for the atoll's slice check
        List<String> availabilityZones,          // plain: known at plan time
        Output<String> publicRouteTableId,       // 0.0.0.0/0 → IGW; the atoll associates public subnets to it
        Output<List<String>> natGatewayIds,      // one per natCount, AZ-aligned; the atoll routes private subnets to these
        List<String> reservedCidrs)              // the environment's own infra subnets; atolls must avoid them
{
}
