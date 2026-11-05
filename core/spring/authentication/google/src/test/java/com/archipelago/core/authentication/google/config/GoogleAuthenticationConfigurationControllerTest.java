package com.archipelago.core.authentication.google.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GoogleAuthenticationConfigurationController}
 * and {@link GoogleAuthenticationConfigurationResponse}. Plain
 * JUnit 5 — no Spring context required because the controller
 * is a POJO with constructor injection; the auto-configuration's
 * only job is binding the {@code @Value} from
 * {@code application.yml}, which is exercised end-to-end at the
 * consumer BFFs' integration tests (each consumer's
 * {@code *SecurityIT} covers the framework-lifted
 * controller in its own allow-list projection — pac-atoll's
 * {@code PacificAtollSecurityIT} anonymous-returns-200 case
 * is the canonical example, mirrored by seashell's under
 * the new {@code /api/auth/google/config} path).
 *
 * <p>Migrated from
 * {@code core.spring.atoll.config.AtollConfigControllerTest}
 * in Session I of
 * {@code dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md}.
 * Test count and assertions are byte-for-byte identical to
 * the original; only the package + class references changed.
 */
class GoogleAuthenticationConfigurationControllerTest {

    private static final String TEST_CLIENT_ID =
        "test-client-id.apps.googleusercontent.com";

    @Test
    void unboundEmitsGoogleClientIdNull() {
        // Empty-string default (matches the @Value annotation's
        // `:""` resolution when the property is missing).
        GoogleAuthenticationConfigurationController controller =
            new GoogleAuthenticationConfigurationController("");

        GoogleAuthenticationConfigurationResponse response =
            controller.config();

        assertNotNull(response, "Response should always be a non-null record");
        assertNull(response.googleClientId(),
            "Empty @Value string should coerce to null in the response record");
    }

    @Test
    void boundEmitsGoogleClientIdLiteral() {
        GoogleAuthenticationConfigurationController controller =
            new GoogleAuthenticationConfigurationController(TEST_CLIENT_ID);

        GoogleAuthenticationConfigurationResponse response =
            controller.config();

        assertEquals(TEST_CLIENT_ID, response.googleClientId());
    }

    @Test
    void explicitNullInputEmitsGoogleClientIdNull() {
        // Belt-and-braces: a consumer wiring the property to
        // a null string explicitly should also get null out.
        GoogleAuthenticationConfigurationController controller =
            new GoogleAuthenticationConfigurationController(null);

        assertNull(controller.config().googleClientId());
    }

    @Test
    void jsonSerializationAbsentRendersJsonNull() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        GoogleAuthenticationConfigurationResponse response =
            new GoogleAuthenticationConfigurationResponse(null);

        String json = mapper.writeValueAsString(response);

        assertTrue(json.contains("\"googleClientId\":null"),
            "JSON should explicitly emit null for unset client id, "
                + "got: " + json);
    }

    @Test
    void jsonRoundTripPreservesLiteral() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        GoogleAuthenticationConfigurationResponse source =
            new GoogleAuthenticationConfigurationResponse(TEST_CLIENT_ID);

        String serialised = mapper.writeValueAsString(source);
        GoogleAuthenticationConfigurationResponse parsed =
            mapper.readValue(
                serialised,
                GoogleAuthenticationConfigurationResponse.class);

        assertEquals(TEST_CLIENT_ID, parsed.googleClientId());
        assertTrue(serialised.contains(
                "\"googleClientId\":\"" + TEST_CLIENT_ID + "\""),
            "JSON should serialise the literal as a string field, "
                + "got: " + serialised);
    }
}