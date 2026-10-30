package com.archipelago.core.atoll.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link AtollConfigController} and
 * {@link AtollConfigResponse}. Plain JUnit 5 — no Spring
 * context required because the controller is a POJO with
 * constructor injection; the auto-configuration's only job
 * is binding the {@code @Value} from
 * {@code application.yml}, which is exercised end-to-end at
 * the pac-atoll BFF's `bootRun` step (Session D's
 * `PacificAtollSecurityIT` already covers the filter chain
 * in this consumer's projection).
 */
class AtollConfigControllerTest {

    private static final String TEST_CLIENT_ID =
        "test-client-id.apps.googleusercontent.com";

    @Test
    void unboundEmitsGoogleClientIdNull() {
        // Empty-string default (matches the @Value annotation's
        // `:""` resolution when the property is missing).
        AtollConfigController controller = new AtollConfigController("");

        AtollConfigResponse response = controller.config();

        assertNotNull(response, "Response should always be a non-null record");
        assertNull(response.googleClientId(),
            "Empty @Value string should coerce to null in the response record");
    }

    @Test
    void boundEmitsGoogleClientIdLiteral() {
        AtollConfigController controller =
            new AtollConfigController(TEST_CLIENT_ID);

        AtollConfigResponse response = controller.config();

        assertEquals(TEST_CLIENT_ID, response.googleClientId());
    }

    @Test
    void explicitNullInputEmitsGoogleClientIdNull() {
        // Belt-and-braces: a consumer wiring the property to
        // a null string explicitly should also get null out.
        AtollConfigController controller = new AtollConfigController(null);

        assertNull(controller.config().googleClientId());
    }

    @Test
    void jsonSerializationAbsentRendersJsonNull() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        AtollConfigResponse response = new AtollConfigResponse(null);

        String json = mapper.writeValueAsString(response);

        assertTrue(json.contains("\"googleClientId\":null"),
            "JSON should explicitly emit null for unset client id, "
                + "got: " + json);
    }

    @Test
    void jsonRoundTripPreservesLiteral() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        AtollConfigResponse source = new AtollConfigResponse(TEST_CLIENT_ID);

        String serialised = mapper.writeValueAsString(source);
        AtollConfigResponse parsed =
            mapper.readValue(serialised, AtollConfigResponse.class);

        assertEquals(TEST_CLIENT_ID, parsed.googleClientId());
        assertTrue(serialised.contains(
                "\"googleClientId\":\"" + TEST_CLIENT_ID + "\""),
            "JSON should serialise the literal as a string field, "
                + "got: " + serialised);
    }
}
