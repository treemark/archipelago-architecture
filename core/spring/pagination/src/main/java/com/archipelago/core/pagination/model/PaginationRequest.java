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
 *
 * <p><b>Session C: type-ahead search.</b> {@code searchText} is a
 * framework-level, top-level field that the BFF's JPA layer fans out
 * across the projection's string columns (typically
 * {@code species}/{@code color}/{@code beach} in the pagination
 * example) via an OR-composed JPA {@code Specification}. It is
 * deliberately NOT a {@link FilterCriteria} entry: there is no
 * per-column JPA path for it, and forcing it into
 * {@code FilterCriteria} would require inventing a no-op operator.
 * A non-null, non-blank value is AND-composed with the
 * {@code filterCriteria} list in
 * {@code com.archipelago.core.jpa.mapper.JpaPaginationMapper.toSpecification(...)};
 * a null or blank value is treated as "no searchText clause."
 * See {@code dev-log/pagination-filter-spec-session-c.md} for the
 * full design and the AND/OR composition rules.
 */
@Data
public class PaginationRequest {
    List<SortBy> sortBy;
    List<FilterCriteria> filterCriteria;
    String searchText;
    long start;
    int pageSize;
}
