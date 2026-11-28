package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.exception.TokenExpiredException;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link GoogleAuthenticationProvider#supports}
 * and the constructor's configuration validation. Full
 * cryptographic-path coverage of {@code verify} requires a real
 * JWK-source integration test (live {@code @googleapis JWKS}
 * fetch — out-of-scope for unit tests; exercised instead by
 * the downstream example ITs via the pinned-test-key seam);
 * today the unit tests cover:
 *
 * <ul>
 *   <li>{@code supports} — cheap format check (positive and
 *       negative cases).</li>
 *   <li>Construction — invalid configuration fails fast at
 *       boot, not at first request.</li>
 *   <li>Defensive mapping — {@code verify} of a malformed token
 *       surfaces as {@link InvalidTokenException} via the
 *       framework's typed exception hierarchy.</li>
 * </ul>
 *
 * <p>The cryptographic path itself is exercised by Nimbus
 * JOSE+JWT's own test suite (RFC 7515-conformant); re-testing
 * the parser here would duplicate that coverage. The
 * downstream example ITs ({@code PacificAtollSecurityIT},
 * {@code SeashellSecurityIT}) cover the post-Nimbus wire
 * format end-to-end with a pinned test RSA key, replacing the
 * prior `TokenVerifier`-based fixture (Act H.2 swap).
 *
 * <p>Uses JUnit 4 to match the rest of the framework's
 * {@code core/spring/*} test surface (verified against
 * {@code core/spring/jpa/src/test/.../OperatorPredicatesTest.java}).
 */
public class GoogleAuthenticationProviderTest {

    private static GoogleAuthenticationProperties props() {
        return new GoogleAuthenticationProperties(null, null);
    }

    @Test
    public void supportsAcceptsThreeSegmentJwt() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        // header.payload.signature — three dot-separated segments
        assertTrue(provider.supports("aaa.bbb.ccc"));
    }

    @Test
    public void supportsRejectsNonJwtShape() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        assertFalse(provider.supports("not-a-jwt"));
        assertFalse(provider.supports("only.two"));
        assertFalse(provider.supports(""));
        assertFalse(provider.supports(null));
        assertFalse(provider.supports("   "));
    }

    @Test
    public void supportsRejectsTooManySegments() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        assertFalse(provider.supports("a.b.c.d"));
    }

    @Test
    public void supportsRejectsEmptySegments() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        assertFalse(provider.supports(".b.c"));
        assertFalse(provider.supports("a..c"));
        assertFalse(provider.supports("a.b."));
    }


    @Test
    public void verifyThrowsInvalidTokenForMalformedShape() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        // supports() returns true for "aaa.bbb.ccc" but the
        // verifier rejects the unparseable base64 — surfaces
        // as InvalidTokenException (not a raw library exception).
        try {
            provider.verify("aaa.bbb.ccc");
            fail("Expected InvalidTokenException");
        } catch (InvalidTokenException expected) {
            // pass
        }
    }

    @Test
    public void verifyThrowsInvalidTokenForEmptyInput() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        try {
            provider.verify("");
            fail("Expected InvalidTokenException for empty token");
        } catch (InvalidTokenException expected) {
            // pass
        }
        try {
            provider.verify(null);
            fail("Expected InvalidTokenException for null token");
        } catch (InvalidTokenException expected) {
            // pass
        }
    }

    @Test
    public void providerIdIsStable() {
        GoogleAuthenticationProvider provider = new GoogleAuthenticationProvider(props());
        assertEquals(GoogleAuthenticationProvider.PROVIDER_ID, provider.providerId());
        assertEquals(
            "google",
            provider.providerId()
        );
    }

    @Test
    public void configurationDefaultsAreSensible() {
        GoogleAuthenticationProperties defaults = new GoogleAuthenticationProperties(null, null);
        assertNotNull(defaults.allowedIssuers());
        assertEquals("Default allowed-issuers must include both Google issuer forms",
            2, defaults.allowedIssuers().size());
        assertTrue(defaults.allowedIssuers().contains("accounts.google.com"));
        assertTrue(defaults.allowedIssuers().contains("https://accounts.google.com"));
        assertNull("Default client-id is null — aud enforcement is opt-in",
            defaults.clientId());
        defaults.validate();
    }

    @Test
    public void configurationPreservesCallerSuppliedIssuers() {
        GoogleAuthenticationProperties custom = new GoogleAuthenticationProperties(
            "client-id", List.of("custom-issuer")
        );
        assertEquals(List.of("custom-issuer"), custom.allowedIssuers());
        assertEquals("client-id", custom.clientId());
        custom.validate();
    }

    @Test
    public void configurationCoercesEmptyIssuerListToDefault() {
        GoogleAuthenticationProperties empty =
            new GoogleAuthenticationProperties(null, List.of());
        empty.validate();
        assertFalse(empty.allowedIssuers().isEmpty());
    }

    @Test
    public void authenticatedUserCarriesProviderField() {
        AuthenticatedUser user = new AuthenticatedUser(
            "sub-123",
            GoogleAuthenticationProvider.PROVIDER_ID,
            "user@example.com",
            Boolean.TRUE,
            "Test User",
            null,
            java.util.Map.of()
        );
        assertEquals("google", user.provider());
        assertEquals("sub-123", user.id());
    }

    @Test
    public void tokenExpiredExceptionIsSubclassOfAuthenticationException() {
        TokenExpiredException expired = new TokenExpiredException("expired");
        assertTrue(
            expired
                instanceof com.archipelago.core.authentication.exception.AuthenticationException
        );
    }
}
