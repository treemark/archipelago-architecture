package com.archipelago.core.pulumi.environment;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class DnsLabelTest {

    @Test
    public void sanitizesBranchAndOperatorNames() {
        assertEquals("feature-login", DnsLabel.sanitize("feature/login"));
        assertEquals("my-branch-rc", DnsLabel.sanitize("My Branch/RC"));
        assertEquals("abc-123", DnsLabel.sanitize("AbC_123"));
        assertEquals("v2", DnsLabel.sanitize("v2"));
        assertEquals("123abc", DnsLabel.sanitize("123abc"));
        assertEquals("", DnsLabel.sanitize("___"));
        assertEquals("", DnsLabel.sanitize(null));
    }

    @Test
    public void requireValidEnforcesBounds() {
        assertEquals("feature-login", DnsLabel.requireValid("feature/login"));
        assertEquals(63, DnsLabel.requireValid(repeat('a', 63)).length());

        try {
            DnsLabel.requireValid("___");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("no DNS-safe form"));
        }
        try {
            DnsLabel.requireValid(repeat('a', 64));
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("at most 63"));
        }
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }
}
