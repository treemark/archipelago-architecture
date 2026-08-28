package com.archipelago.core.form.model;

/**
 * The set of input shapes the framework's form contract supports.
 * The wire schema's per-field {@code type} discriminator; the
 * {@code core/react/form} library's {@code <FormField>} dispatches
 * on this value to pick the right MUI primitive.
 *
 * <p>Adding a member here is a framework-only change: every
 * consumer's existing forms continue to compile; new forms opt
 * in to the new type by referencing the new member in their
 * {@code FormDefinition}. The OpenAPI generator emits the new
 * value as a JSON Schema {@code enum} member; the React library
 * gains a new branch in its dispatcher.
 *
 * <p>The names match the wire schema's JSON values verbatim
 * (uppercase SCREAMING_SNAKE_CASE) so the generator's output
 * round-trips without translation.
 */
public enum FormFieldType {

    /**
     * Single-line free text. Wire: JSON string. Library:
     * MUI {@code <TextField>}. Optional constraints:
     * {@code maxLength}.
     */
    TEXT,

    /**
     * Numeric input. Wire: JSON number. Library: MUI
     * {@code <TextField type="number">}. Optional constraints:
     * {@code min}, {@code max}, {@code integer}.
     */
    NUMBER,

    /**
     * ISO-8601 date (no time component). Wire: JSON string in
     * {@code YYYY-MM-DD} form. Library: MUI
     * {@code <TextField type="date">}. No additional
     * constraints.
     */
    DATE,

    /**
     * Boolean toggle. Wire: JSON boolean. Library: MUI
     * {@code <Switch>} or {@code <Checkbox>}. No additional
     * constraints.
     */
    BOOLEAN,

    /**
     * Single-select from a server-supplied option list. Wire:
     * JSON string matching one of the {@code enumValues[*].value}
     * entries. Library: MUI {@code <Select>} with one
     * {@code <MenuItem>} per option. Required constraint:
     * {@code enumValues} (non-empty).
     */
    ENUM,

    /**
     * Type-ahead autocomplete against a server-supplied
     * endpoint. Wire: nested object {@code { id, name }} (or
     * whatever the type-ahead's {@code valueField} /
     * {@code labelField} specify). Library: MUI
     * {@code <Autocomplete>} with a debounced server fetch.
     * Required constraint: {@code typeAhead} (non-null).
     */
    TYPE_AHEAD
}
