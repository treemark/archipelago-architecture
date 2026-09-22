package com.archipelago.core.form.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link Cardinality}. The
 * {@link Cardinality#wire()} / {@link Cardinality#fromWire(String)}
 * pair is the wire-format contract that ties
 * {@code core/spring/form}'s enum constants to the
 * {@code core/react/form} registry's lowercase
 * {@code Cardinality} type and the default-registry keys
 * ({@code "single"} / {@code "multiple"}). Without the
 * {@code @JsonValue} override Jackson emits
 * {@code "SINGLE"} / {@code "MULTIPLE"} verbatim and every
 * registry lookup misses — see
 * {@code dev-log/pagination/pagination-edit-row-form-dialog.md}
 * "Cardinality wire-format fix" for the runtime failure this
 * test pins down.
 *
 * <p>The {@code fromWire_isCaseInsensitive} test defends against
 * a regression of the case-insensitive deserialiser path; a
 * client whose SDK was generated against the pre-{@code @JsonValue}
 * wire format (uppercase enum constant names) would still
 * round-trip via {@code fromWire("SINGLE")} returning
 * {@link Cardinality#SINGLE}.
 */
public class CardinalityTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void single_serialisesAsLowercaseSingle() throws Exception {
        JsonNode node = mapper.valueToTree(Cardinality.SINGLE);
        assertEquals("Cardinality.SINGLE must serialise as the string \"single\"",
            "single", node.asText());
    }

    @Test
    public void multiple_serialisesAsLowercaseMultiple() throws Exception {
        JsonNode node = mapper.valueToTree(Cardinality.MULTIPLE);
        assertEquals("Cardinality.MULTIPLE must serialise as the string \"multiple\"",
            "multiple", node.asText());
    }

    @Test
    public void single_roundTripsThroughDocument() throws Exception {
        // Build a wrapper JSON document whose field is a
        // Cardinality; this exercises both the @JsonValue
        // serialiser and the @JsonCreator deserialiser through
        // the full Jackson pipeline (the path the BFF's
        // GET /api/seashell/form/meta uses at runtime).
        String json = "{\"cardinality\":\"single\"}";
        Wrapper fromLowercase = mapper.readValue(json, Wrapper.class);
        assertSame(Cardinality.SINGLE, fromLowercase.cardinality);

        // Reverse: serialise a SINGLE back out and confirm
        // the wire form is lowercase (not "SINGLE").
        Wrapper wrapper = new Wrapper();
        wrapper.cardinality = Cardinality.SINGLE;
        JsonNode written = mapper.valueToTree(wrapper);
        assertEquals("single", written.get("cardinality").asText());
    }

    @Test
    public void fromWire_isCaseInsensitive() {
        // Legacy SDK / hand-rolled client compatibility:
        // the pre-@JsonValue wire form was uppercase.
        assertSame(Cardinality.SINGLE, Cardinality.fromWire("SINGLE"));
        assertSame(Cardinality.SINGLE, Cardinality.fromWire("Single"));
        assertSame(Cardinality.SINGLE, Cardinality.fromWire("single"));

        assertSame(Cardinality.MULTIPLE, Cardinality.fromWire("MULTIPLE"));
        assertSame(Cardinality.MULTIPLE, Cardinality.fromWire("Multiple"));
        assertSame(Cardinality.MULTIPLE, Cardinality.fromWire("multiple"));
    }

    @Test
    public void fromWire_nullDefaultsToSingle() {
        // The BFF's FormFieldDefinition compact constructor
        // defaults a null cardinality to SINGLE; fromWire
        // shares that contract so a null field in a manually-
        // constructed wrapper also lands on SINGLE.
        assertSame(Cardinality.SINGLE, Cardinality.fromWire(null));
    }

    @Test
    public void fromWire_rejectsUnknownValue() {
        try {
            Cardinality.fromWire("triple");
            fail("fromWire must reject values other than single/multiple");
        } catch (IllegalArgumentException expected) {
            // The error message must surface the offending
            // wire value to make field-level debugging easy
            // at a FormExceptionHandler 400 boundary.
            if (!expected.getMessage().contains("triple")) {
                fail("Error message must include the offending wire value; was: "
                    + expected.getMessage());
            }
        }
    }

    /** Plain wrapper for the round-trip test. */
    static class Wrapper {
        public Cardinality cardinality;
    }
}