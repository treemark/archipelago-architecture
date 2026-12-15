package com.archipelago.core.pulumi.environment;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class EnvironmentSpecTest {

    @Test
    public void derivesSsmRoot() {
        EnvironmentSpec spec = EnvironmentSpec.builder()
                .env("dev").region("us-east-2").vpcCidr("10.42.0.0/16")
                .domain("archipelago-architecture.com").hostedZoneName("archipelago-architecture.com.")
                .build();
        assertEquals("/archipelago/dev", spec.ssmRoot());
    }

    @Test
    public void rejectsInvalidInput() {
        try {
            new EnvironmentSpec(null, "us-east-2", "10.42.0.0/16", 2, 1, "d", "z");
            fail();
        } catch (NullPointerException expected) {
        }
        try {
            EnvironmentSpec.builder().env("dev").vpcCidr("10.42.0.0/16")
                    .domain("d").hostedZoneName("z").azCount(0).build();
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            EnvironmentSpec.builder().env("dev").vpcCidr("10.42.0.0/16")
                    .domain("d").hostedZoneName("z").natCount(0).build();
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            new SecretStoreSpec(null, "a", "b", "c");
            fail();
        } catch (NullPointerException expected) {
        }
    }
}
