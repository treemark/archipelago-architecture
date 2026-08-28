package com.archipelago.core.form.model;

import java.util.List;

/**
 * The wire envelope returned by the per-resource type-ahead
 * endpoint (e.g. {@code GET /api/beach/type-ahead?query=...}).
 *
 * <p>Intentionally non-paginated: a type-ahead is open-ended
 * (the user can keep typing and the match set keeps growing);
 * paginating it adds complexity for no UX win. The library
 * caps the visible result count with the {@code pageSize} query
 * parameter and lets the user scroll through the matches
 * without a separate "load more" gesture.
 *
 * <p>Generic on the option type so the same envelope carries
 * beach options, order-customer options, product options, etc.
 * Each consumer's controller projects its entity to the right
 * shape (typically {@code { id, name }}) before returning.
 *
 * @param <T> the option type. Usually a record with at minimum
 *            an {@code id} and a {@code name} (or whatever the
 *            form metadata's {@code typeAhead.labelField}
 *            declares).
 * @param items the matching options, in the order the BFF
 *              chose to return them (typically alphabetical or
 *              by a relevance score). Empty list is a valid
 *              response — the library renders "no matches."
 */
public record TypeAheadResponse<T>(List<T> items) {
}
