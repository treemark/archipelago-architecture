package com.archipelago.core.pagination.model;

import lombok.Data;

import java.util.List;

/**
 * The wire shape of a paginated request.
 *
 * <p>The original skeleton in this directory also carried a
 * {@code List<FilterBy> filterBy} field plus a stray
 * {@code import javax.swing.text.DocumentFilter;} line — both pre-existing
 * bugs that made the file non-compilable. Filtering is a separate concern
 * (column-specific predicates with operators) and is deliberately deferred
 * to a follow-up session; the {@code filterBy} field has been removed for
 * now. Re-introduce it together with a real {@code FilterBy} model class
 * (and a {@code FilterMapper} analogous to {@code PaginationMapper}) when
 * a concrete use case arrives.
 */
@Data
public class PaginationRequest {
    List<SortBy> sortBy;
    List<FilterCriteria> filterCriteria;
    long start;
    int pageSize;
}
