package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.security.AuthPrincipalAuthentication;
import com.archipelago.core.authentication.security.AuthenticationEntryPoint;
import com.archipelago.core.authentication.security.AuthenticationFilter;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.archipelago.core.authentication.spi.AuthenticationProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Integration test for the framework's {@link AuthenticationFilter}
 * wire-up. Lives in the {@code :google} module (rather than the
 * framework's auth aggregator) because it needs a concrete
 * {@link AuthenticationProvider} to exercise the SPI — and a
 * fake provider is the right scope for "this module verifies the
 * filter integrates with the SPI" without coupling the
 * aggregator's tests to a specific provider.
 *
 * <p>Verifies the three key behaviors:
 *
 * <ul>
 *   <li><b>No Authorization header</b> — filter passes through
 *       to the next chain element; SecurityContextHolder is not
 *       populated.</li>
 *   <li><b>Valid Bearer token</b> — filter delegates to the
 *       matching provider, populates SecurityContextHolder with
 *       an {@link AuthPrincipalAuthentication}, then clears it
 *       at the end of the request.</li>
 *   <li><b>Invalid Bearer token</b> — filter catches the typed
 *       exception, sets the request attribute that the entry
 *       point reads, and delegates to the entry point for the
 *       {@code 401} response.</li>
 * </ul>
 */
public class AuthenticationFilterIntegrationTest {

    private AuthenticationFilter filter;

    @Before
    public void setUp() {
        filter = new AuthenticationFilter(
            List.of(new FakeProvider()),
            new AuthenticationEntryPoint(new ObjectMapper())
        );
        SecurityContextHolder.clearContext();
    }

    @Test
    public void requestWithoutAuthorizationHeaderPassesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> downstreamPath = new AtomicReference<>();
        FilterChain downstream = (req, res) -> downstreamPath.set("reached");

        filter.doFilter(request, response, downstream);

        assertEquals("Filter must pass through when no Authorization header is present",
            "reached", downstreamPath.get());
        assertNull("SecurityContextHolder must remain empty when no auth was attempted",
            SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    public void validBearerTokenPopulatesSecurityContext() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        request.addHeader("Authorization", "Bearer valid-token.xyz");
        MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<Authentication> seenInDownstream = new AtomicReference<>();
        FilterChain downstream = (req, res) -> {
            seenInDownstream.set(SecurityContextHolder.getContext().getAuthentication());
        };

        filter.doFilter(request, response, downstream);

        assertNotNull("SecurityContextHolder must be populated when the filter verifies a token",
            seenInDownstream.get());
        assertTrue(seenInDownstream.get() instanceof AuthPrincipalAuthentication);
        AuthPrincipalAuthentication token = (AuthPrincipalAuthentication) seenInDownstream.get();
        assertEquals("sub-fake-1", token.getPrincipal().id());
        assertEquals("google", token.getPrincipal().provider());
    }

    @Test
    public void securityContextIsClearedAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        request.addHeader("Authorization", "Bearer valid-token.xyz");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNull("SecurityContextHolder must be cleared at end of request",
            SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    public void invalidTokenRoutesToEntryPoint() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        request.addHeader("Authorization", "Bearer bad-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> downstreamReached = new AtomicReference<>();
        FilterChain downstream = (req, res) -> downstreamReached.set("yes");

        filter.doFilter(request, response, downstream);

        assertNull("Downstream must not run when token validation fails",
            downstreamReached.get());
        assertEquals("Entry point must write a 401 status", 401, response.getStatus());
        assertNotNull("Entry point must write a response body", response.getContentAsString());
        assertTrue("Response body must contain the framework's error constant",
            response.getContentAsString().contains("unauthenticated"));
        assertTrue("Response body must include the reason code",
            response.getContentAsString().contains("token_invalid"));
    }

    @Test
    public void malformedAuthorizationHeaderIsIgnored() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");
        MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> downstreamPath = new AtomicReference<>();
        FilterChain downstream = (req, res) -> downstreamPath.set("reached");

        filter.doFilter(request, response, downstream);

        assertEquals("Non-Bearer Authorization headers must be ignored (not rejected)",
            "reached", downstreamPath.get());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    public void emptyBearerTokenIsTreatedAsMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/billing/invoices");
        request.addHeader("Authorization", "Bearer    ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> downstreamPath = new AtomicReference<>();
        FilterChain downstream = (req, res) -> downstreamPath.set("reached");

        filter.doFilter(request, response, downstream);

        assertEquals("Whitespace-only Bearer tokens must be treated as missing",
            "reached", downstreamPath.get());
    }

    /**
     * Test fake for the SPI. Reports {@code true} for any
     * non-empty token starting with {@code "valid-"} and
     * containing a dot; {@code false} otherwise. Throws
     * {@link InvalidTokenException} on {@code "bad-token"}.
     */
    private static final class FakeProvider implements AuthenticationProvider {
        @Override
        public String providerId() {
            return "google";
        }

        @Override
        public boolean supports(String token) {
            return token != null && token.startsWith("valid-") && token.contains(".");
        }

        @Override
        public AuthenticatedUser verify(String token) {
            if ("bad-token".equals(token)) {
                throw new InvalidTokenException("Bad token (test fake)");
            }
            return new AuthenticatedUser(
                "sub-fake-1",
                "google",
                "fake@example.com",
                Boolean.TRUE,
                "Fake User",
                null,
                Map.of()
            );
        }
    }
}
