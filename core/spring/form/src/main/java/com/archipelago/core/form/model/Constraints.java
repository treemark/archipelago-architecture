package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Per-field validation constraints the framework knows about.
 * Every field is nullable; the framework's server-side
 * validator applies the constraint that matches the field's
 * {@link DataTypes} and ignores the rest. The wire format
 * drops nulls (Jackson default), so a {@code NUMBER} field's
 * constraints serialise as just the relevant subset.
 *
 * <p>Constraint applicability:
 * <ul>
 *   <li>{@code maxLength} — {@code string} only.</li>
 *   <li>{@code min}, {@code max}, {@code integer} — {@code number}
 *       only. The {@code integer} flag is redundant for a field
 *       whose {@code dataType} is the framework's
 *       {@link DataTypes#INTEGER} constant (the type carries the
 *       meaning) and is only meaningful on a {@code number} field
 *       that the consumer wants constrained to whole-number
 *       values.</li>
 *   <li>{@code pattern} — {@code string} only (regex).</li>
 * </ul>
 *
 * <p>Server-side validation is the single source of truth (see
 * {@code core/spring/form/README.md} "Validation"). Constraints
 * are documentation for the UI: the library uses them to
 * render input affordances (a number keyboard, a max-length
 * counter, a regex hint) but never enforces them.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Constraints(
        Integer maxLength,
        Double min,
        Double max,
        Boolean integer,
        String pattern) {
}
