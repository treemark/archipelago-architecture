package com.archipelago.core.pulumi.environment;

import java.util.ArrayList;
import java.util.List;

/**
 * Carves the environment's reserved infra subnets (§5.7.2). The environment
 * keeps one public subnet per AZ to host the NAT gateways it owns; they are
 * carved from the last /24 of the VPC so the atoll-facing slice space starts
 * clean at the front of the block. Throws before any cloud call when the VPC
 * is too small or the AZ count cannot be carved.
 */
public final class InfraSubnets {

    private InfraSubnets() {
    }

    /**
     * Returns {@code azCount} infra subnet CIDRs, one per AZ, carved from the
     * last /24 of {@code vpcCidr} (e.g. {@code 10.42.0.0/16} yields
     * {@code 10.42.255.0/25}, {@code 10.42.255.128/25} at {@code azCount == 2}).
     */
    public static List<String> carve(String vpcCidr, int azCount) {
        Cidr vpc = Cidr.parse(vpcCidr);
        if (azCount < 1) {
            throw new IllegalArgumentException("azCount must be >= 1");
        }
        if (vpc.prefixLength() > 24) {
            throw new IllegalArgumentException("vpcCidr " + vpcCidr + " is too small to reserve an infra /24");
        }
        int subnetBits = ceilLog2(azCount);
        int subnetPrefix = 24 + subnetBits;
        if (subnetPrefix > 32) {
            throw new IllegalArgumentException("azCount " + azCount + " needs " + subnetBits
                    + " bits for infra subnets, i.e. /" + subnetPrefix + " (beyond /32)");
        }
        Cidr infraBlock = vpc.subnet(24, (1 << (24 - vpc.prefixLength())) - 1);
        List<String> result = new ArrayList<>();
        for (int j = 0; j < azCount; j++) {
            result.add(infraBlock.subnet(subnetPrefix, j).toString());
        }
        return result;
    }

    private static int ceilLog2(int n) {
        int bits = 0;
        int capacity = 1;
        while (capacity < n) {
            capacity <<= 1;
            bits++;
        }
        return bits;
    }
}
