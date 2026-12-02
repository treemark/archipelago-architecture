package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@code MeResponse.from(AuthenticatedUser)} + the
 * Jackson-serialized JSON shape (cross-tier contract documented in
 * the {@link MeResponse} Javadoc).
 */
public class MeResponseTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    public void fromMinimalUserEmitsCleanJson() throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(
            "sub-1", "google", null, null, null, null, null
        );

        MeResponse response = MeResponse.from(user);

        assertEquals("sub-1", response.id());
        assertEquals("google", response.provider());
        assertNull(response.email());
        assertNull(response.emailVerified());
        assertNull(response.displayName());
        assertNull(response.pictureUrl());
        assertNull("Empty attributes must coerce to null",
            response.attributes());

        String json = OBJECT_MAPPER.writeValueAsString(response);
        assertEquals("{\"id\":\"sub-1\",\"provider\":\"google\"}", json);
    }

    @Test
    public void fromFullUserPreservesEveryField() {
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("locale", "en-US");
        attrs.put("hd", "example.com");

        AuthenticatedUser user = new AuthenticatedUser(
            "sub-2", "google", "alice@example.com",
            Boolean.TRUE, "Alice Example",
            "https://example.com/avatar.png", attrs
        );

        MeResponse response = MeResponse.from(user);

        assertEquals("sub-2", response.id());
        assertEquals("alice@example.com", response.email());
        assertEquals(Boolean.TRUE, response.emailVerified());
        assertEquals("Alice Example", response.displayName());
        assertEquals("https://example.com/avatar.png", response.pictureUrl());
        assertEquals(2, response.attributes().size());
        assertEquals("en-US", response.attributes().get("locale"));
    }

    @Test
    public void emptyAttributesMapBecomesJsonOmission() throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(
            "sub-3", "google", "bob@example.com", null, null, null, Map.of()
        );

        MeResponse response = MeResponse.from(user);

        assertNull("Empty attributes map must be coerced to null",
            response.attributes());

        String json = OBJECT_MAPPER.writeValueAsString(response);
        assertFalse(
            "JSON must not include \"attributes\" when empty",
            json.contains("attributes")
        );
    }

    /**
     * Tri-state: TRUE = verified, FALSE = no, NULL = IdP did not
     * assert. NULL preserved through the wire so SPA renders
     * "not asserted" differently from "no".
     */
    @Test
    public void emailVerifiedTriStatePreservedOverWire() throws Exception {
        MeResponse verified = MeResponse.from(new AuthenticatedUser(
            "sub-4-t", "google", null, Boolean.TRUE, null, null, null
        ));
        assertEquals(Boolean.TRUE, verified.emailVerified());
        assertTrue(OBJECT_MAPPER.writeValueAsString(verified)
            .contains("\"emailVerified\":true"));

        MeResponse unverified = MeResponse.from(new AuthenticatedUser(
            "sub-4-f", "google", null, Boolean.FALSE, null, null, null
        ));
        assertEquals(Boolean.FALSE, unverified.emailVerified());
        assertTrue(OBJECT_MAPPER.writeValueAsString(unverified)
            .contains("\"emailVerified\":false"));

        MeResponse unknown = MeResponse.from(new AuthenticatedUser(
            "sub-4-n", "google", null, null, null, null, null
        ));
        assertNull(unknown.emailVerified());
        assertFalse(OBJECT_MAPPER.writeValueAsString(unknown)
            .contains("emailVerified"));
    }

    /**
     * Cross-tier field-name contract: emitted keys must match the
     * React-typed AuthenticatedUser interface in
     * core/react/authentication/src/types.ts. Authorization
     * keys (roles / authorities / permissions) must NOT be present
     * — auth lib owns identity, future RBAC module owns the rest.
     */
    @Test
    public void fieldNamesMatchReactAuthInterfaceNoAuthzKeys() throws Exception {
        AuthenticatedUser user = new AuthenticatedUser(
            "sub-5", "google", "carol@example.com",
            Boolean.TRUE, "Carol Example",
            "https://example.com/c.png", Map.of("locale", "en")
        );
        String json = OBJECT_MAPPER.writeValueAsString(
            MeResponse.from(user));

        @SuppressWarnings("unchecked")
        Map<String, Object> parsed = OBJECT_MAPPER.readValue(json, Map.class);

        assertTrue(parsed.containsKey("id"));
        assertTrue(parsed.containsKey("provider"));
        assertTrue(parsed.containsKey("email"));
        assertTrue(parsed.containsKey("emailVerified"));
        assertTrue(parsed.containsKey("displayName"));
        assertTrue(parsed.containsKey("pictureUrl"));
        assertTrue(parsed.containsKey("attributes"));

        assertFalse(parsed.containsKey("roles"));
        assertFalse(parsed.containsKey("authorities"));
        assertFalse(parsed.containsKey("permissions"));
    }
}