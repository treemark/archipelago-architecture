package com.archipelago.core.form.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A single option in a fixed / server-supplied value list. The
 * framework's wire shape for an option: {@code {value, label,
 * order?}}. The same triple is the projection the React side
 * receives regardless of whether the values come from a Java
 * enum, a DB lookup table, or any other bounded source — the
 * front end never sees where the list originated.
 *
 * <p>The {@code value} field is opaque to the framework. For an
 * enum-backed list it is the enum constant's {@code name()}
 * (e.g. {@code "SMALL"}); for a reference-backed list it is
 * the entity's primary key (e.g. a {@code UUID} stringified
 * to its canonical form). The {@code label} is what the UI
 * shows. {@code order} is the display order; ties break
 * arbitrarily.
 *
 * @param value the value submitted with the form. Opaque.
 * @param label the human-readable label the UI renders.
 * @param order display order (lower first). Nullable; when
 *              {@code null} the list order in the parent
 *              record is the display order.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NamedValue(String value, String label, Integer order) {
}
