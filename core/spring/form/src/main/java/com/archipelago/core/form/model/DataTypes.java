package com.archipelago.core.form.model;

/**
 * The framework's known {@code dataType} values. The
 * {@code dataType} field on {@link FormFieldDefinition} is a
 * {@code String} on the wire — see the field's Javadoc for why
 * — and this class is the only authoritative list of values
 * the framework's own code (validators, default renderers,
 * OpenAPI metadata) recognises. Consumers may use any other
 * string provided the server-side validator they register
 * understands it; the OpenAPI SDK will type the field as
 * {@code string} and lose exhaustiveness in the generated
 * client.
 *
 * <p>The values match the wire schema's JSON keys verbatim
 * (lowercase) so the generator's output round-trips without
 * translation. Lowercase is the convention JSON Schema uses
 * for built-in types ({@code string}, {@code number},
 * {@code boolean}, {@code integer}, {@code array},
 * {@code object}) and is the convention the framework
 * inherits.
 *
 * <h2>Time and date-time without timezone</h2>
 *
 * <p>The {@link #TIME} and {@link #DATETIME} wire values
 * mirror the HTML native pickers ({@code <input type="time">}
 * and {@code <input type="datetime-local">}), which carry
 * no timezone information. The framework's default renderer
 * round-trips the local clock value as-is. Consumers that
 * need timezone semantics (e.g. an appointment at "3pm US
 * Eastern") should model the field as
 * {@code dataType: "string"} with a {@code pattern} constraint
 * that encodes the wire format and register their own
 * renderer — the open-dataType design accommodates this
 * without a framework change.
 */
public final class DataTypes {

    /** Free text or constrained string. Wire: JSON string. */
    public static final String STRING = "string";

    /** Numeric input (integer or fractional). Wire: JSON number. */
    public static final String NUMBER = "number";

    /** Integer input. Wire: JSON integer (whole number).
     *  Distinct from {@link #NUMBER}: renders with a whole-number
     *  step and parses via integer-only coercion. See
     *  {@code Constraints.integer} for the use of the integer flag
     *  on a {@code number} field. */
    public static final String INTEGER = "integer";

    /** Boolean toggle. Wire: JSON boolean. */
    public static final String BOOLEAN = "boolean";

    /** ISO-8601 date (no time component). Wire: JSON string {@code YYYY-MM-DD}. */
    public static final String DATE = "date";

    /** Time of day, no date, no timezone. Wire: JSON string
     *  {@code HH:MM} or {@code HH:MM:SS} (the native picker's
     *  emitted format). See class Javadoc for the timezone caveat. */
    public static final String TIME = "time";

    /** Date plus time of day, no timezone. Wire: JSON string
     *  {@code YYYY-MM-DDTHH:MM} or {@code YYYY-MM-DDTHH:MM:SS}
     *  (the native picker's emitted format). See class Javadoc
     *  for the timezone caveat. */
    public static final String DATETIME = "datetime";

    /** A reference to an entity the consumer's BFF resolves server-side.
     *  Wire: a JSON object whose shape the consumer defines (typically
     *  {@code {id, name}}); the value submitted with the form is the
     *  reference's primary key. */
    public static final String REFERENCE = "reference";

    private DataTypes() {
    }
}
