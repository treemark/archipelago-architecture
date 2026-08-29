package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * Per-field metadata for one input on a form. Returned inside
 * the {@link FormDefinition#getFields()} map and consumed by the
 * {@code core/react/form} library's {@code <FormField>}
 * dispatcher to decide which MUI primitive to render.
 *
 * <p>The record is intentionally wide — it carries every
 * per-field constraint the framework supports, with each
 * constraint nullable when not applicable to the field's
 * {@link FormFieldType}. The wire format is JSON; Jackson's
 * default behaviour (drop nulls) keeps the on-the-wire shape
 * minimal — a {@code TEXT} field's metadata is just
 * {@code {"type": "TEXT", "required": true}}, no
 * {@code null} clutter.
 *
 * <p>Constraints on the optional fields:
 * <ul>
 *   <li>{@code maxLength} applies only to {@code TEXT}.</li>
 *   <li>{@code min}, {@code max}, {@code integer} apply only
 *       to {@code NUMBER}.</li>
 *   <li>{@code enumValues} applies only to {@code ENUM} and
 *       must be non-empty when present.</li>
 *   <li>{@code typeAhead} applies only to {@code TYPE_AHEAD}
 *       and must be non-null when the type is
 *       {@code TYPE_AHEAD}.</li>
 *   <li>{@code customType} is the framework's extension
 *       point for consumer-defined field types beyond the
 *       six standard ones. See {@link CustomTypeConfig} for
 *       the contract.</li>
 * </ul>
 *
 * <p>Server-side validation is the single source of truth for
 * constraint enforcement (see {@code core/spring/form/README.md}
 * "Validation"). The metadata's constraints are documentation
 * for the UI — the library uses them to render appropriate
 * input affordances (a number input on a keyboard, a max-length
 * counter on a text field) but never to enforce a rule.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FormFieldDefinition(

        /**
         * The discriminator that drives the React library's
         * MUI-primitive selection. See {@link FormFieldType}
         * for the per-type semantics.
         */
        FormFieldType type,

        /**
         * Whether the field is required. Drives the UI's
         * required-asterisk rendering; the server enforces
         * the rule via Jakarta Bean Validation
         * ({@code @NotBlank} / {@code @NotNull} on the form
         * DTO).
         */
        boolean required,

        /**
         * Optional human-readable label. When {@code null},
         * the library falls back to a title-cased version of
         * the field's name.
         */
        String label,

        /**
         * Optional placeholder text for empty inputs.
         */
        String placeholder,

        /**
         * Maximum string length. Applies to {@code TEXT}.
         */
        Integer maxLength,

        /**
         * Minimum numeric value (inclusive). Applies to
         * {@code NUMBER}.
         */
        Double min,

        /**
         * Maximum numeric value (inclusive). Applies to
         * {@code NUMBER}.
         */
        Double max,

        /**
         * Whether numeric input must be an integer (no
         * fractional component). Applies to {@code NUMBER}.
         */
        Boolean integer,

        /**
         * The available options. Applies to {@code ENUM}.
         * Each entry's {@code value} is the wire-level
         * representation (typically the enum name); each
         * entry's {@code label} is the human-readable
         * display. {@code order} is an optional sort key
         * for the UI dropdown.
         */
        List<EnumOption> enumValues,

        /**
         * The type-ahead endpoint configuration. Applies to
         * {@code TYPE_AHEAD}. See {@link TypeAheadConfig}.
         */
        TypeAheadConfig typeAhead,

        /**
         * Optional consumer-defined field type. The
         * framework's six standard types cover the common
         * cases; a consumer that needs a {@code RICH_TEXT}
         * editor, a {@code CURRENCY} input, a {@code JSON}
         * blob, or anything else not in the standard set
         * sets {@code type} to the closest standard match
         * (typically {@code TEXT}) and populates
         * {@code customType} with a discriminator + config
         * payload. The React library's {@code <FormField>}
         * dispatcher checks {@code customType != null}
         * first; if present, the {@code kind} string
         * selects a custom renderer; if absent, the
         * dispatcher falls through to the standard
         * {@code type}-based selection. See
         * {@link CustomTypeConfig} for the wire shape.
         */
        CustomTypeConfig customType
) {

    /**
     * One option in an {@code ENUM} field's dropdown.
     *
     * @param value the wire-level value (the form DTO's
     *              JSON property will carry this exact
     *              string).
     * @param label the human-readable label rendered in
     *              the dropdown.
     * @param order optional sort key. When non-null, the
     *              library sorts the dropdown by this value
     *              ascending; when null, the BFF's order is
     *              preserved.
     */
    public record EnumOption(String value, String label, Integer order) {
    }

    /**
     * Configuration for a {@code TYPE_AHEAD} field's server
     * fetch.
     *
     * @param endpoint the URL (relative to the BFF) the
     *                 library fetches. e.g.
     *                 {@code "/api/beach/type-ahead"}.
     * @param valueField the property name on each option
     *                   that holds the value submitted with
     *                   the form (typically {@code "id"}).
     * @param labelField the property name on each option
     *                   that holds the display label
     *                   (typically {@code "name"}).
     * @param minQueryLength the minimum query length before
     *                       the library fires a fetch. A
     *                       value of {@code 0} means "fetch
     *                       on focus with an empty query"
     *                       (rarely useful; usually 2 or 3).
     * @param debounceMs the debounce window for keystrokes,
     *                   in milliseconds. The library
     *                   coalesces rapid changes into a
     *                   single fetch after this delay.
     */
    public record TypeAheadConfig(
            String endpoint,
            String valueField,
            String labelField,
            int minQueryLength,
            int debounceMs) {
    }

    /**
     * Consumer-defined field-type extension point. Lets a
     * BFF declare a field shape the framework's six standard
     * types don't cover, without modifying the framework.
     *
     * <p>Wire shape:
     * <pre>{@code
     * {
     *   "kind": "RICH_TEXT",
     *   "config": { "toolbar": ["bold", "italic"], "maxChars": 5000 }
     * }
     * }</pre>
     *
     * <p>On the BFF side, the consumer writes a
     * {@code FormDefinition} that sets
     * {@code type = FormFieldType.TEXT} and populates
     * {@code customType} with a {@code CustomTypeConfig}.
     * The framework's wire format drops the {@code TEXT}
     * type's standard constraints when a custom type is in
     * use (the consumer's renderer ignores them).
     *
     * <p>On the React side, the {@code <FormField>}
     * dispatcher inspects {@code customType.kind} first
     * and looks up a registered custom renderer. A
     * renderer registry on the consumer side is the
     * natural fit (e.g. a {@code Map<string, CustomRenderer>}
     * passed to the {@code <Form>} component as a prop).
     * An unknown {@code kind} falls through to the standard
     * {@code TEXT} renderer with a console warning, so a
     * new custom type added server-side but not yet
     * registered client-side still renders <em>something</em>
     * rather than crashing the form.
     *
     * <p>The {@code config} payload is intentionally an
     * untyped {@code Map<String, Object>}. The framework
     * does not constrain what a custom renderer needs;
     * the consumer defines the payload shape in their
     * renderer. Jackson serialises the map as a JSON
     * object on the wire.
     *
     * @param kind consumer-defined discriminator string.
     *             Convention is {@code SCREAMING_SNAKE_CASE}
     *             to match the framework's
     *             {@link FormFieldType} names
     *             ({@code "RICH_TEXT"}, {@code "CURRENCY"},
     *             {@code "JSON_BLOB"}, ...). The framework
     *             does not enforce a naming convention;
     *             matching {@code FormFieldType} is just a
     *             style choice.
     * @param config consumer-defined configuration payload.
     *               Serialised to / deserialised from JSON.
     *               May be empty but not {@code null} when
     *               {@code customType} is present.
     */
    public record CustomTypeConfig(String kind, Map<String, Object> config) {
    }
}
