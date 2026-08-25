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
        if (resolver == null) {
            throw new NullPointerException("resolver must not be null");
        }
        if (criteria == null || criteria.isEmpty()) {
            return Specification.where(null);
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
        return result;
    }
}
