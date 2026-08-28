package com.archipelago.core.jpa.mapper;

import com.archipelago.core.jpa.specification.ColumnResolver;
import com.archipelago.core.pagination.exception.PaginationValidationException;
import com.archipelago.core.pagination.model.FilterCriteria;
import com.archipelago.core.pagination.model.PaginationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;

/**
 * JPA-aware adapter for {@link PaginationResponse}.
 *
 * <p>Replaces the "one-liner in the caller" footnote that previously
 * lived in {@code core/spring/pagination/README.md}:
 *
 * <pre>{@code
 * // Old:
 * Page<SeaShellRow> page = seaShellRepository.findPage(pageable);
 * return new PaginationResponse<>(page.getContent(), page.getTotalElements());
 *
 * // New:
 * return JpaPaginationMapper.toResponse(seaShellRepository.findPage(pageable));
 * }</pre>
 *
 * <p>Centralising the adapter in the JPA lib (rather than in the
 * pagination lib) keeps {@code core:spring:pagination}
 * JPA-agnostic — the pagination lib never imports
 * {@code org.springframework.data.domain.Page}.
 *
 * <p>The {@code Pageable} → {@code PaginationRequest} direction is
 * intentionally NOT mirrored here. {@code PaginationMapper.toPageable}
 * (in the pagination lib) already does the conversion the other way
 * without needing any JPA types; the JPA side just consumes the
 * resulting {@code Pageable} as-is.
 */
public final class JpaPaginationMapper {

    private JpaPaginationMapper() {
        // Utility class — no instances.
    }

    /**
     * Adapt a Spring Data {@link Page} to a framework
     * {@link PaginationResponse}.
     *
     * @param page the page returned by a Spring Data repository call
     * @return a {@link PaginationResponse} whose {@code items} are
     *         {@code page.getContent()} and whose {@code totalCount}
     *         is {@code page.getTotalElements()}
     * @throws NullPointerException if {@code page} is null
     */
    public static <T> PaginationResponse<T> toResponse(Page<T> page) {
        if (page == null) {
            throw new NullPointerException("page must not be null");
        }
        // PaginationResponse is a @Data class with no all-args constructor
        // (Lombok's @Data does not generate one when the fields are
        // non-final). Use the no-args ctor + setters.
        PaginationResponse<T> response = new PaginationResponse<>();
        response.setItems(page.getContent());
        response.setTotalCount(page.getTotalElements());
        return response;
    }

    /**
     * Build a JPA {@link Specification} from a list of wire-level
     * {@link FilterCriteria} and a per-projection
     * {@link ColumnResolver}. The returned specification, when
     * applied to a query, produces a {@code WHERE} clause that
     * AND-composes every criteria in the list (multi-filter is
     * out of scope per
     * {@code dev-log/pagination-end-to-end-plan.md} line 478;
     * MUI Community supports single-filter, so consumers only
     * ever send one element today).
     *
     * <p>An empty or null {@code criteria} list returns
     * {@code Specification.where(null)}, which Spring Data treats
     * as "no spec" — the resulting query has no {@code WHERE}
     * clause.
     *
     * <p>Unknown column names are detected up front (via
     * {@link ColumnResolver#supports(String)}) and throw
     * {@link PaginationValidationException} with a clear message,
     * rather than the less-actionable
     * "could not resolve property" error Hibernate would emit
     * later.
     *
     * <p><b>Session C: thin delegate.</b> This single-argument
     * overload is preserved for back-compat with the
     * Session A/B call sites; it delegates to the four-argument
     * overload with {@code searchText = null}. New callers should
     * use the four-argument overload directly so the type-ahead
     * search clause is composed in the same place as the
     * per-criterion predicates.
     *
     * @param criteria  the wire-level filter list (may be null or empty)
     * @param resolver  the per-projection resolver; must not be null
     * @param unused    the entity class, retained on the signature
     *                  for symmetry with future overloads that may
     *                  need it; the {@code Specification} is
     *                  untyped from the caller's perspective
     * @return a {@code Specification<T>} that composes every criteria
     * @throws PaginationValidationException if a criteria's column
     *         is not supported by the resolver
     */
    public static <T> Specification<T> toSpecification(
            List<FilterCriteria> criteria,
            ColumnResolver<T> resolver,
            Class<T> unused) {
        return toSpecification(criteria, null, resolver, unused);
    }

    /**
     * Build a JPA {@link Specification} from a list of wire-level
     * {@link FilterCriteria}, an optional type-ahead
     * {@code searchText}, and a per-projection
     * {@link ColumnResolver}.
     *
     * <p><b>Composition rule (Session C).</b> The returned
     * {@code Specification} is the AND-composition of two
     * parts:
     * <ol>
     *   <li>Every {@code criteria} in the list, AND-composed
     *       together (multi-filter is out of scope per the plan;
     *       MUI Community supports single-filter, so consumers
     *       only ever send one element today). Same as the
     *       three-argument overload.</li>
     *   <li>The {@code searchText} clause: a single
     *       {@code Specification} whose {@code toPredicate(...)}
     *       returns {@code cb.or(...)} over the projection's
     *       string columns (e.g. {@code species} / {@code color} /
     *       {@code beach} in the pagination example), each
     *       wrapped in a case-insensitive {@code LIKE '%value%'}.
     *       See
     *       {@code examples/pagination/spring-service/.../ShellRowColumnResolver#applySearchText(...)}
     *       for the concrete fan-out.</li>
     * </ol>
     * A null or blank {@code searchText} is treated as
     * "no searchText clause" — the resulting query is identical
     * to the three-argument overload's output.
     *
     * <p>Both the per-criterion and the {@code searchText}
     * {@code Specification}s compose into the data query and the
     * count query (Spring Data's
     * {@code JpaSpecificationExecutor} does this automatically),
     * so {@code totalCount} always reflects both filters.
     *
     * @param criteria    the wire-level filter list (may be null or empty)
     * @param searchText  the type-ahead search string; null or
     *                    blank means "no searchText clause"
     * @param resolver    the per-projection resolver; must not be null
     * @param unused      the entity class, retained on the signature
     *                    for symmetry with future overloads that may
     *                    need it; the {@code Specification} is
     *                    untyped from the caller's perspective
     * @return a {@code Specification<T>} that composes every
     *         criteria AND the {@code searchText} clause
     * @throws PaginationValidationException if a criteria's column
     *         is not supported by the resolver
     */
    public static <T> Specification<T> toSpecification(
            List<FilterCriteria> criteria,
            String searchText,
            ColumnResolver<T> resolver,
            Class<T> unused) {
        if (resolver == null) {
            throw new NullPointerException("resolver must not be null");
        }
        if (criteria == null || criteria.isEmpty()) {
            criteria = java.util.Collections.emptyList();
        }
        for (FilterCriteria c : criteria) {
            if (c == null) {
                throw new PaginationValidationException("filterCriteria entries must not be null");
            }
            if (c.getColumn() == null || c.getColumn().isBlank()) {
                throw new PaginationValidationException(
                    "filterCriteria.column must not be blank");
            }
            if (!resolver.supports(c.getColumn())) {
                throw new PaginationValidationException(
                    "Unknown filter column: '" + c.getColumn()
                    + "'. Supported columns for this projection: "
                    + "<see the projection's ColumnResolver>");
            }
        }
        Specification<T> result = Specification.where(null);
        for (FilterCriteria c : criteria) {
            result = result.and((root, query, cb) ->
                resolver.toPredicate(root, cb, c));
        }
        if (searchText != null && !searchText.isBlank()) {
            final String trimmed = searchText.trim();
            result = result.and((root, query, cb) ->
                resolver.toSearchTextPredicate(root, cb, trimmed));
        }
        return result;
    }
}
