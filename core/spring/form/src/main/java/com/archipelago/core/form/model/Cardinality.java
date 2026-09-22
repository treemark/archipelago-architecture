package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * How many values a {@link FormFieldDefinition} carries. Uniform
 * across all eight {@link DataTypes} — the field is always present
 * on the wire and always one of these two values, so the
 * framework can document and the consumer can rely on a single
 * shape.
 *
 * <p>Wire: {@code "single"} (default if absent) or
 * {@code "multiple"}. The {@link JsonValue @JsonValue} method
 * forces Jackson to serialise the constant names in lowercase;
 * the {@link JsonCreator @JsonCreator} factory accepts the
 * documented lowercase form and the {@code SINGLE}/{@code MULTIPLE}
 * legacy form case-insensitively, so any client whose SDK was
 * generated against the pre-{@code @JsonValue} code continues to
 * round-trip on deserialisation.
 */
public enum Cardinality {

    /** The field carries a single value (today's default for every
     *  framework-rendered field). */
    SINGLE,

    /** The field carries a set of values. The wire shape is a JSON
     *  array for free / server-list value sources, or a JSON array
     *  of reference objects for the endpoint value source. Renderers
     *  must offer a multi-select UI. */
    MULTIPLE;

    /**
     * The on-wire string. Lowercase per the class Javadoc and
     * per the {@code core/react/form} registry's
     * {@code Cardinality} type (which registers renderers under
     * {@code "single"} / {@code "multiple"}). Without this
     * override Jackson emits the enum constant name verbatim
     * ({@code "SINGLE"} / {@code "MULTIPLE"}), which the React
     * registry does not recognise — see
     * {@code dev-log/pagination/pagination-edit-row-form-dialog.md}
     * "Cardinality wire-format fix" for the runtime failure this
     * method addresses.
     */
    @JsonValue
    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The deserialiser entry point. Accepts both the documented
     * lowercase form and any-case variant for compatibility with
     * SDKs that were generated against the pre-{@code @JsonValue}
     * wire format (uppercase enum constant names). {@code null}
     * defaults to {@link #SINGLE}, matching
     * {@link FormFieldDefinition}'s compact constructor.
     *
     * @throws IllegalArgumentException if the wire value is neither
     *         {@code "single"} nor {@code "multiple"} (case-insensitive).
     */
    @JsonCreator
    public static Cardinality fromWire(String wire) {
        if (wire == null) {
            return SINGLE;
        }
        switch (wire.toLowerCase(Locale.ROOT)) {
            case "single":
                return SINGLE;
            case "multiple":
                return MULTIPLE;
            default:
                throw new IllegalArgumentException(
                    "Unknown Cardinality wire value: " + wire);
        }
    }
}
