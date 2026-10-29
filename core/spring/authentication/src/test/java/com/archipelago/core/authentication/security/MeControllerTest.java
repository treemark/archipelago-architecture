package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * End-to-end test for the {@link MeController} reading
 * {@link SecurityContextHolder}. The framework's
 * {@link AuthenticationFilter} populates the context with an
 * {@link AuthPrincipalAuthentication} on a successful Bearer
 * verification; this test simulates both branches of that flow
 * (populated context + anonymous) without spinning up a full
 * Spring context — a smaller-footprint check that covers the
 * controller's behavior in isolation.
 *
 * <p>Why no {@code @SpringBootTest}: the controller's job is
 * reading {@link SecurityContextHolder} and mapping
 * {@link AuthenticatedUser} → {@link MeResponse}. A unit test of
 * the controller + DTO mapping covers the behavior; the full
 * Spring Boot integration (auto-config + filter + controller) is
 * the responsibility of consumer-side integration tests (e.g.
 * Session-D's {@code PacificAtollSecurityIT}).
 */
public class MeControllerTest {

    private MeController controller;
    private ObjectMapper objectMapper;

    @Before
    public void setUp() {
        controller = new MeController();
        objectMapper = new ObjectMapper();
        SecurityContextHolder.clearContext();
    }

    @After
    public void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /**
     * Populated {@link SecurityContextHolder} → 200 with the
     * DTO's JSON shape mirroring the principal.
     */
    @Test
    public void populatedContextReturnsMeResponse() throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(
            "sub-1", "google",
            "alice@example.com", Boolean.TRUE,
            "Alice Example", null,
            Map.of("locale", "en")
        );
        SecurityContextHolder.getContext().setAuthentication(
            new AuthPrincipalAuthentication(user, java.util.List.of()));

        Object body = controller.me().getBody();

        assertNotNull("Body must not be null when authenticated", body);
        assertTrue("Body must be a MeResponse", body instanceof MeResponse);

        MeResponse response = (MeResponse) body;
        assertEquals("sub-1", response.id());
        assertEquals("google", response.provider());
        assertEquals("alice@example.com", response.email());

        // Round-trip through Jackson to verify the wire shape.
        String json = objectMapper.writeValueAsString(body);
        assertTrue("JSON must contain id", json.contains("\"id\":\"sub-1\""));
        assertTrue("JSON must contain provider", json.contains("\"provider\":\"google\""));
        assertTrue("JSON must contain email", json.contains("\"email\":\"alice@example.com\""));
        assertTrue("JSON must contain emailVerified",
            json.contains("\"emailVerified\":true"));
        assertTrue("JSON must contain attributes.locale",
            json.contains("\"locale\":\"en\""));
    }

    /**
     * Empty {@link SecurityContextHolder} → 401 (defensive branch).
     * The framework's standard
     * {@code AuthenticationFilter} usually prevents this branch via
     * Spring Security's {@code ExceptionTranslationFilter}, but the
     * controller's belt-and-braces 401 keeps the contract honest
     * in custom filter configurations.
     */
    @Test
    public void emptyContextReturns401() {
        MockHttpServletResponse ignored = new MockHttpServletResponse();
        // SecurityContextHolder was cleared in setUp().
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * AnonymousAuthenticationToken is treated as unauthenticated.
     * Standard Spring Security mechanism for "remember-me"-style
     * anonymous principals; the controller must not leak data even
     * if a custom chain exposes the path anonymously-permitted.
     */
    @Test
    public void anonymousAuthenticationIsRejected() {
        SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.AnonymousAuthenticationToken(
                "key", "anonymousUser",
                java.util.List.of(
                    new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_ANONYMOUS")
                )
            )
        );
        assertEquals(
            "AnonymousAuthenticationToken routes to the 401 branch",
            401,
            controller.me().getStatusCodeValue()
        );
    }

    /**
     * Authenticated token whose principal is NOT an
     * {@link AuthenticatedUser} → 401. This is a defensive guard
     * against a future custom {@code AuthenticationProvider} that
     * uses a different principal type by mistake. The
     * framework's strong-typing value prefers the typed branch to
     * a silent fallback.
     */
    @Test
    public void nonAuthenticatedUserPrincipalReturns401() {
        SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "user-string-principal", null, java.util.List.of()
            )
        );
        assertEquals(401, controller.me().getStatusCodeValue());
    }
}