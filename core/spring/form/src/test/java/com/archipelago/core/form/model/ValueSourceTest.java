package com.archipelago.core.form.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link ValueSource}. No Spring context is
 * needed — these are pure-Jackson round-trip tests that
 * assert the {@code @JsonTypeInfo} + {@code @JsonSubTypes}
 * configuration on the sealed interface produces the four
 * expected discriminated-union wire shapes.
 *
 * <p>The wire discriminator contract is the load-bearing
 * piece of the OpenAPI ↔ SDK round-trip: Springdoc's
 * reflective schema extractor needs to see a
 * {@code "kind"} field on every serialised
 * {@code ValueSource} so the generated TypeScript SDK
 * (in {@code examples/pagination/react-ui/src/api/
 * generated/default/types.gen.ts}) renders
 * {@code ValueSource} as a discriminated union rather
 * than an empty {@code Record<string, never>}.
 */
public class ValueSourceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void freeValue_serialisesWithKindFree() throws Exception {
        // The compact constructor pins the discriminator to
        // the record's declared kind; the @JsonTypeInfo
        // configuration on the sealed interface tells
        // Jackson to write the kind as a top-level "kind"
        // property on the wire (visible = true).
        ValueSource.FreeValue value = new ValueSource.FreeValue("free");

        JsonNode node = mapper.valueToTree(value);

        assertEquals("free", node.get("kind").asText());
        assertNotNull("FreeValue must produce a JSON object", node.isObject() ? node : null);
    }

    @Test
    public void fixedValueList_serialisesWithKindFixedAndValues() throws Exception {
        List<NamedValue> values = List.of(
            new NamedValue("SMALL",  "Small",  10),
            new NamedValue("MEDIUM", "Medium", 20),
            new NamedValue("LARGE",  "Large",  30));
        ValueSource.FixedValueList value = new ValueSource.FixedValueList("fixed", values);

        JsonNode node = mapper.valueToTree(value);

        assertEquals("fixed", node.get("kind").asText());
        assertTrue("FixedValueList.values must round-trip as a JSON array",
            node.get("values").isArray());
        assertEquals(3, node.get("values").size());
        assertEquals("SMALL", node.get("values").get(0).get("value").asText());
        assertEquals("Small",  node.get("values").get(0).get("label").asText());
        assertEquals(10,       node.get("values").get(0).get("order").asInt());
    }

    @Test
    public void serverValueList_serialisesWithKindList() throws Exception {
        List<NamedValue> values = List.of(
            new NamedValue("X", "X label", null));
        ValueSource.ServerValueList value = new ValueSource.ServerValueList("list", values);

        JsonNode node = mapper.valueToTree(value);

        assertEquals("list", node.get("kind").asText());
        assertTrue(node.get("values").isArray());
        assertEquals(1, node.get("values").size());
    }

    @Test
    public void endpointValue_serialisesWithKindEndpointAndAllFields() throws Exception {
        ValueSource.EndpointValue value = new ValueSource.EndpointValue(
            "endpoint",
            "/api/seashell/form/type-ahead",
            "id", "name", 2, 250);

        JsonNode node = mapper.valueToTree(value);

        assertEquals("endpoint", node.get("kind").asText());
        assertEquals("/api/seashell/form/type-ahead", node.get("endpoint").asText());
        assertEquals("id",   node.get("valueField").asText());
        assertEquals("name", node.get("labelField").asText());
        assertEquals(2,      node.get("minQueryLength").asInt());
        assertEquals(250,    node.get("debounceMs").asInt());
    }

    @Test
    public void freeValue_compactConstructorRejectsWrongKind() {
        try {
            new ValueSource.FreeValue("not-free");
            fail("Compact constructor must reject a kind that is not \"free\"");
        } catch (IllegalArgumentException expected) {
            assertTrue("Error message must mention the bad kind value",
                expected.getMessage().contains("not-free"));
        }
    }

    @Test
    public void fixedValueList_compactConstructorRejectsEmptyValues() {
        try {
            new ValueSource.FixedValueList("fixed", List.of());
            fail("Compact constructor must reject an empty values list");
        } catch (IllegalArgumentException expected) {
            assertTrue("Error message must mention the empty-values rule",
                expected.getMessage().contains("non-empty"));
        }
    }

    @Test
    public void endpointValue_compactConstructorRejectsWrongKind() {
        try {
            new ValueSource.EndpointValue("not-endpoint", "/x", "id", "name", 1, 1);
            fail("Compact constructor must reject a kind that is not \"endpoint\"");
        } catch (IllegalArgumentException expected) {
            assertTrue("Error message must mention the bad kind value",
                expected.getMessage().contains("not-endpoint"));
        }
    }
}
