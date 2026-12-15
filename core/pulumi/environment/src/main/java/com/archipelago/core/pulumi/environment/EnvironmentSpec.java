package com.archipelago.core.pulumi.environment;

import com.pulumi.Config;

import java.util.Objects;

/**
 * The environment's whole public surface, resolved from `Pulumi.<env>.yaml`
 * (D13, §4.10). A record — data, not code — so the settings file stays the
 * only environment shape. Provider-neutral: an AWS/GCP/Azure factory consumes
 * the same fields. The field → config-key map lives in the plan §4.10 / §7.3.
 *
 * <p>The environment is atoll-agnostic: it names no atoll, island or stack
 * (D46/D49). Per-atoll concerns — subnets, delegated sub-zones, certificates,
 * roles — belong to the atoll stack, which reads this environment's exports.
 */
public record EnvironmentSpec(
        String env,
        String region,
        String vpcCidr,
        int azCount,
        int natCount,
        String domain,
        String hostedZoneName)
{
    public EnvironmentSpec {
        env = Objects.requireNonNull(env, "env");
        region = Objects.requireNonNull(region, "region");
        vpcCidr = Objects.requireNonNull(vpcCidr, "vpcCidr");
        domain = Objects.requireNonNull(domain, "domain");
        hostedZoneName = Objects.requireNonNull(hostedZoneName, "hostedZoneName");
        if (azCount < 1) {
            throw new IllegalArgumentException("azCount must be >= 1");
        }
        if (natCount < 1) {
            throw new IllegalArgumentException("natCount must be >= 1");
        }
    }

    /** The SSM root this environment owns: `/archipelago/<env>` (§6.2). */
    public String ssmRoot() {
        return "/archipelago/" + env;
    }

    /**
     * Resolves the spec from Pulumi config (§4.10, §7.3). {@code env} and
     * {@code region} are runtime facts from the bean (D30); everything else is
     * read from the structured `network` object and the `domain` /
     * `hostedZoneName` scalars.
     */
    public static EnvironmentSpec fromConfig(Config config, String env, String region) {
        NetworkConfig network = config.requireObject("network", NetworkConfig.class);
        String domain = config.require("domain");
        String hostedZoneName = config.require("hostedZoneName");

        return builder()
                .env(env)
                .region(region)
                .vpcCidr(network.vpcCidr)
                .azCount(network.azCount == null ? 2 : network.azCount)
                .natCount(network.natCount == null ? 1 : network.natCount)
                .domain(domain)
                .hostedZoneName(hostedZoneName)
                .build();
    }

    /** Structured `network.*` config (Jackson-deserialized by the SDK). */
    public static final class NetworkConfig {
        public String vpcCidr;
        public Integer azCount;
        public Integer natCount;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable builder for hand-written specs and tests. */
    public static final class Builder {
        private String env = "dev";
        private String region = "us-east-2";
        private String vpcCidr;
        private int azCount = 2;
        private int natCount = 1;
        private String domain;
        private String hostedZoneName;

        public Builder env(String v) { this.env = v; return this; }
        public Builder region(String v) { this.region = v; return this; }
        public Builder vpcCidr(String v) { this.vpcCidr = v; return this; }
        public Builder azCount(int v) { this.azCount = v; return this; }
        public Builder natCount(int v) { this.natCount = v; return this; }
        public Builder domain(String v) { this.domain = v; return this; }
        public Builder hostedZoneName(String v) { this.hostedZoneName = v; return this; }

        public EnvironmentSpec build() {
            return new EnvironmentSpec(env, region, vpcCidr, azCount, natCount, domain, hostedZoneName);
        }
    }
}
