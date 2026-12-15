package com.archipelago.core.pulumi.environment;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class CidrTest {

    @Test
    public void parsesAndNormalizesHostBits() {
        Cidr cidr = Cidr.parse("10.42.1.7/20");
        assertEquals("10.42.0.0/20", cidr.toString());
        assertEquals(20, cidr.prefixLength());
    }

    @Test
    public void computesBroadcastAndCount() {
        Cidr cidr = Cidr.parse("10.42.0.0/20");
        assertEquals(0x0A2A0000L, cidr.networkAddress());
        assertEquals(0x0A2A0FFFL, cidr.broadcastAddress());
        assertEquals(4096L, cidr.addressCount());
        assertEquals(0x0A2A0000L, Cidr.parse("10.42.0.0/32").broadcastAddress());
    }

    @Test
    public void containsAndOverlaps() {
        Cidr vpc = Cidr.parse("10.42.0.0/16");
        Cidr slice = Cidr.parse("10.42.16.0/20");
        Cidr outside = Cidr.parse("10.43.0.0/20");
        assertTrue(vpc.contains(slice));
        assertTrue(vpc.contains(vpc));
        assertFalse(vpc.contains(outside));
        assertTrue(vpc.overlaps(slice));
        assertFalse(slice.overlaps(outside));
    }

    @Test
    public void rejectsMalformedInput() {
        try { Cidr.parse(null); fail(); } catch (IllegalArgumentException expected) { }
        try { Cidr.parse("10.42.0.0"); fail(); } catch (IllegalArgumentException expected) { }
        try { Cidr.parse("10.42.0.0/33"); fail(); } catch (IllegalArgumentException expected) { }
        try { Cidr.parse("10.42.0.256/24"); fail(); } catch (IllegalArgumentException expected) { }
        try { Cidr.parse("not-an-ip/24"); fail(); } catch (IllegalArgumentException expected) { }
    }
}
