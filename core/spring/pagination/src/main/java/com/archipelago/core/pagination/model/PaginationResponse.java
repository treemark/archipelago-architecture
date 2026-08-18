package com.archipelago.core.pagination.model;

import lombok.Data;

import java.util.List;

/**
 * Generic envelope returned by every paginated endpoint in the Archipelago
 * framework. Pairs with {@link PaginationRequest} as the wire contract for
 * offset/sort server-paginated APIs.
 *
 * <p>The shape is intentionally minimal:
 * <ul>
 *   <li>{@code items} — the rows for the requested page.</li>
 *   <li>{@code totalCount} — the total number of matching rows across all pages,
 *       so the UI can render correct pager controls without a second round-trip.</li>
 * </ul>
 *
 * <p>This module is JPA-agnostic (see module README) — it does not depend on
 * {@code org.springframework.data.domain.Page}. Callers (e.g. the example's
 * controller) adapt JPA {@code Page<T>} into this envelope via
 * {@link com.archipelago.core.pagination.mapper.PaginationMapper#toResponse(List, long)}.
 *
 * @param <T> the row type. Often a flat DTO/projection (e.g. a JPQL {@code SELECT new}
 *            result) rather than the underlying JPA entity.
 */
@Data
public class PaginationResponse<T> {
    List<T> items;
    long start;
    long totalCount;
}
