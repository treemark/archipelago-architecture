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
 */
public final class DataTypes {

    /** Free text or constrained string. Wire: JSON string. */
    public static final String STRING = "string";

    /** Numeric input (integer or fractional). Wire: JSON number. */
    public static final String NUMBER = "number";

    /** Boolean toggle. Wire: JSON boolean. */
    public static final String BOOLEAN = "boolean";

    /** ISO-8601 date (no time component). Wire: JSON string {@code YYYY-MM-DD}. */
    public static final String DATE = "date";

    /** A reference to an entity the consumer's BFF resolves server-side.
     *  Wire: a JSON object whose shape the consumer defines (typically
     *  {@code {id, name}}); the value submitted with the form is the
     *  reference's primary key. */
    public static final String REFERENCE = "reference";

    private DataTypes() {
    }
}
