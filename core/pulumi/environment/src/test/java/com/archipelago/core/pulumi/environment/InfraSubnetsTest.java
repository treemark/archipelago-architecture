package com.archipelago.core.pulumi.environment;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class InfraSubnetsTest {

    @Test
    public void carvesOneSubnetPerAzFromTheLastBlock() {
        List<String> subnets = InfraSubnets.carve("10.42.0.0/16", 2);
        assertEquals(List.of("10.42.255.0/25", "10.42.255.128/25"), subnets);
    }

    @Test
    public void roundsAzCountUpToPowerOfTwo() {
        List<String> subnets = InfraSubnets.carve("10.42.0.0/16", 3);
        assertEquals(3, subnets.size());
        assertEquals("10.42.255.0/26", subnets.get(0));
        assertEquals("10.42.255.64/26", subnets.get(1));
        assertEquals("10.42.255.128/26", subnets.get(2));
    }

    @Test
    public void singleAzUsesTheWholeBlock() {
        assertEquals(List.of("10.42.255.0/24"), InfraSubnets.carve("10.42.0.0/16", 1));
    }

    @Test
    public void rejectsVpcTooSmallForAnInfraBlock() {
        try {
            InfraSubnets.carve("10.42.0.0/25", 2);
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("too small"));
        }
    }

    @Test
    public void rejectsAzCountBelowOne() {
        try {
            InfraSubnets.carve("10.42.0.0/16", 0);
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("azCount"));
        }
    }
}
