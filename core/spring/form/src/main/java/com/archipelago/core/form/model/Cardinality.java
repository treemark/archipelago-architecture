package com.archipelago.core.form.model;

/**
 * How many values a {@link FormFieldDefinition} carries. Uniform
 * across all eight {@link DataTypes} — the field is always present
 * on the wire and always one of these two values, so the
 * framework can document and the consumer can rely on a single
 * shape.
 *
 * <p>Wire: {@code "single"} (default if absent) or
 * {@code "multiple"}.
 */
public enum Cardinality {

    /** The field carries a single value (today's default for every
     *  framework-rendered field). */
    SINGLE,

    /** The field carries a set of values. The wire shape is a JSON
     *  array for free / fixed / server-list value sources, or a
     *  JSON array of reference objects for the endpoint value
     *  source. Renderers must offer a multi-select UI. */
    MULTIPLE
}
