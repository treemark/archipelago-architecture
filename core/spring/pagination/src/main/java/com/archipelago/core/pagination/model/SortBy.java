package com.archipelago.core.pagination.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One entry in a {@link PaginationRequest}'s sort specification. The
 * mapper uses Lombok-generated accessors to read {@code columnName} and
 * {@code ascending}.
 *
 * <p>{@code @Data} generates getters, setters, {@code toString},
 * {@code equals}/{@code hashCode}. {@code @AllArgsConstructor} and
 * {@code @NoArgsConstructor} complete the Lombok trifecta so callers can
 * build instances with {@code new SortBy("col", true)} or via setters.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SortBy {
    String columnName;
    boolean ascending;
}
