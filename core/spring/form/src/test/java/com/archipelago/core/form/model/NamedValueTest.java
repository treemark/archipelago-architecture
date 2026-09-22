package com.archipelago.core.form.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Unit tests for {@link NamedValue}. The record's positional
 * constructor is {@code (String label, T value)}: {@code label}
 * first, {@code value} second. The framework's React renderer
 * ({@code <SelectField>}) treats {@code label} as the menu item
 * text and {@code value} as the form-submitted payload, so a
 * reversed constructor call silently swaps "what the user
 * sees" and "what the form submits" — and the BFF then rejects
 * the submit because the underlying enum only accepts its
 * constant names. See
 * {@code dev-log/pagination/pagination-edit-row-form-dialog.md}
 * "NamedValue argument-order fix" for the runtime failure these
 * tests pin down.
 *
 * <p>Tests are pure-Jackson round-trips — no Spring context
 * required.
 */
public class NamedValueTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void labelIsFirstArgument_valueIsSecond() throws Exception {
        NamedValue<String> option = new NamedValue<>("Small", "SMALL");

        JsonNode node = mapper.valueToTree(option);

        // Wire shape: {label, value} in that order. The
        // React NamedValue type uses an alphabetical
        // {value, label, order?} order; Jackson writes the
        // record's component order, which is label-first.
        // Both sides agree on the field names; the order
        // in the JSON string is irrelevant for the
        // openapi-fetch deserialiser.
        assertEquals("Small", node.get("label").asText());
        assertEquals("SMALL", node.get("value").asText());
    }

    @Test
    public void labelAndValueAreDistinctSoAReversedCallIsObservable() throws Exception {
        // The whole point of this test: when the labels and
        // values happen to be the same string (or are
        // trivially interchanged), a bug goes unnoticed.
        // Distinct strings exercise the asymmetry.
        NamedValue<String> option = new NamedValue<>("Human", "MACHINE");
        JsonNode node = mapper.valueToTree(option);
        assertEquals("Human",   node.get("label").asText());
        assertEquals("MACHINE", node.get("value").asText());
    }

    @Test
    public void genericValueTypePreservedThroughSerialisation() throws Exception {
        // The framework's wire envelope for a ServerValueList
        // is `{kind, values: NamedValue[]}`. The generic
        // value type must round-trip as the same shape Jackson
        // would have produced for the inner record.
        ValueSource.ServerValueList source = new ValueSource.ServerValueList(
            "list",
            java.util.List.of(new NamedValue<>("Small", "SMALL")));
        JsonNode node = mapper.valueToTree(source);
        assertEquals("list", node.get("kind").asText());
        JsonNode firstValue = node.get("values").get(0);
        assertEquals("Small", firstValue.get("label").asText());
        assertEquals("SMALL", firstValue.get("value").asText());
    }
}