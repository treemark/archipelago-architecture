package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A single option in a server-supplied value list. The
 * framework's wire shape for an option: {@code {label, value}}.
 * The same pair is the projection the React side receives
 * regardless of whether the values come from a Java enum, a DB
 * lookup table, or any other bounded source — the front end
 * never sees where the list originated.
 *
 * <h2>Argument order — easy to get wrong</h2>
 *
 * <p>The record's positional constructor is
 * {@code (String label, T value)}: {@code label} first,
 * {@code value} second. The framework's React renderer
 * ({@code <SelectField>}) treats {@code label} as the menu
 * item text and {@code value} as the form-submitted payload,
 * so the natural mapping for an enum-backed list is
 * {@code new NamedValue<>("Small", Size.SMALL.name())} —
 * display {@code "Small"}, submit {@code "SMALL"}.
 *
 * <p>The reverse mapping
 * ({@code new NamedValue<>(Size.SMALL.name(), "Small")}) puts
 * the enum constant in the dropdown and the human string in
 * the submit payload; the BFF then rejects the submit because
 * the {@code Size} enum only accepts {@code "SMALL"} /
 * {@code "MEDIUM"} / {@code "LARGE"}. See the
 * {@code pagination-edit-row-form-dialog.md} dev-log entry
 * "NamedValue argument-order fix" for the runtime failure
 * this comment is here to prevent.
 *
 * <p>The {@code value} field is opaque to the framework. For an
 * enum-backed list it is the enum constant's {@code name()}
 * (e.g. {@code "SMALL"}); for a reference-backed list it is
 * the entity's primary key (e.g. a {@code UUID} stringified
 * to its canonical form). The {@code label} is what the UI
 * shows.
 *
 * <h2>Ordering hint</h2>
 *
 * <p>The {@code value} is what the {@link Constraints}
 * validates and what the BFF persists; it is the
 * load-bearing half of the option. Putting it second (after
 * {@code label}) is intentional — it mirrors the
 * end-user-facing label-first mental model the framework
 * asks consumers to adopt.
 *
 * @param label the human-readable label the UI renders.
 * @param value the value submitted with the form. Opaque.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record  NamedValue<T>(String label, T value) {
}
