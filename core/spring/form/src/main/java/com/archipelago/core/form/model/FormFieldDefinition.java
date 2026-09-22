package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Per-field metadata for one input on a form. Returned inside
 * the {@link FormDefinition#getFields()} map and consumed by
 * the {@code core/react/form} library's renderer registry to
 * decide which MUI primitive to render.
 *
 * <h2>The four orthogonal axes</h2>
 *
 * <p>A field is described by four independent choices; no
 * choice implies another:
 *
 * <ol>
 *   <li><b>{@code dataType}</b> — the wire shape of the value
 *       (what JSON type the field carries). One of the strings
 *       in {@link DataTypes}, or a consumer-defined string
 *       the BFF's validator understands. Framework-validated
 *       strings: {@code "string"}, {@code "number"},
 *       {@code "integer"}, {@code "boolean"}, {@code "date"},
 *       {@code "time"}, {@code "datetime"},
 *       {@code "reference"}.</li>
 *   <li><b>{@code valueSource}</b> — where the valid values
 *       come from. A {@link ValueSource}; see its Javadoc for
 *       the four shapes. The framework ships default renderers
 *       for the most common
 *       {@code (dataType, valueSource)} combinations; the
 *       React library's renderer registry covers the rest.</li>
 *   <li><b>{@code cardinality}</b> — how many values the
 *       field carries. {@link Cardinality#SINGLE} (default) or
 *       {@link Cardinality#MULTIPLE}. Uniform across all eight
 *       {@link DataTypes}; see {@link Cardinality} for the
 *       rationale.</li>
 *   <li><b>{@code ui}</b> — opaque consumer-defined hints
 *       passed through to the renderer. The framework never
 *       reads this map; it exists so consumers can
 *       differentiate two renderers that share the same
 *       {@code (dataType, valueSource, cardinality)} tuple
 *       (e.g. radio vs. select for a three-option enum, or
 *       chip-group vs. checkbox-list for a multi-select
 *       enum). The convention is one entry per renderer
 *       discriminator key (e.g. {@code {"control":
 *       "radio"}} for the radio-vs-select case).</li>
 * </ol>
 *
 * <h2>Extensibility</h2>
 *
 * <p>The framework does not own the set of valid field
 * shapes — it owns the set of value sources (the four
 * {@link ValueSource} subtypes) and the set of cardinality
 * values (the two {@link Cardinality} members), and it
 * ships default renderers for the six common
 * {@code (dataType, valueSource)} combinations. A consumer
 * that needs a field shape the defaults do not cover — a
 * rich-text editor, a currency picker, a JSON blob, an
 * image upload, a dependent dropdown — does not modify the
 * framework; it registers a renderer in the React library's
 * registry keyed on
 * {@code (dataType, valueSource.kind, ui["control"])} and
 * writes the same {@code dataType} / {@code valueSource} /
 * {@code cardinality} / {@code ui} values in its
 * {@link FormDefinition}.
 *
 * <h2>Validation</h2>
 *
 * <p>Server-side validation is the single source of truth
 * (see {@code core/spring/form/README.md} "Validation"). The
 * {@code constraints} record carries the framework's
 * type-appropriate subset; the server enforces them via
 * Jakarta Bean Validation on the form DTO. The metadata is
 * documentation for the UI.
 *
 * <h2>Wire shape</h2>
 *
 * <p>The wire format drops null properties (Jackson default).
 * A {@code TEXT} field's metadata is just
 * {@code {"dataType": "string", "valueSource": {"kind":
 * "free"}, "cardinality": "single", "required": true,
 * "label": "Species"}}. An {@code ENUM} field carries
 * {@code "valueSource": {"kind": "fixed", "values":
 * [{value, label, order}, ...]}}. A {@code TYPE_AHEAD}
 * field carries
 * {@code "valueSource": {"kind": "endpoint", ...}}. A
 * consumer's custom field carries whatever
 * {@code (dataType, valueSource, cardinality, ui)}
 * combination the consumer's renderer expects.
 *
 * @param dataType the wire shape of the field. See
 *                 {@link DataTypes} for the framework's
 *                 recognised values.
 * @param valueSource where the field's valid values come
 *                    from. See {@link ValueSource} for the
 *                    four framework-owned shapes.
 * @param cardinality how many values the field carries.
 *                   See {@link Cardinality}. Uniform across
 *                   all {@code dataType} values.
 * @param required whether the field is required. Drives
 *                 the UI's required-asterisk rendering;
 *                 the server enforces the rule via Jakarta
 *                 Bean Validation.
 * @param label optional human-readable label. When
 *             {@code null}, the library falls back to a
 *             title-cased version of the field's name.
 * @param placeholder optional placeholder text for empty
 *                    inputs.
 * @param constraints type-appropriate validation
 *                   constraints. The framework's
 *                   type-appropriate subset applies
 *                   server-side; null fields are dropped
 *                   from the wire.
 * @param ui opaque consumer-defined hints passed to the
 *           renderer. The framework never reads this map.
 *           When {@code null} or empty, the renderer
 *           applies its own defaults.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FormFieldDefinition(

        String dataType,

        ValueSource valueSource,

        Cardinality cardinality,

        boolean required,

        String label,

        String placeholder,

        Constraints constraints,

        Map<String, Object> ui) {

    /**
     * Compact constructor: defaults {@code cardinality} to
     * {@link Cardinality#SINGLE} when the caller passes
     * {@code null} (so a BFF that writes the common case
     * does not have to spell out the singleton cardinality
     * for every field).
     */
    public FormFieldDefinition {
        if (cardinality == null) {
            cardinality = Cardinality.SINGLE;
        }
    }
}
