package com.archipelago.core.jpa.specification;

import com.archipelago.core.pagination.model.FilterCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Per-projection resolver for {@link FilterCriteria}. The framework
 * calls {@link #toPredicate(Root, CriteriaBuilder, FilterCriteria)}
 * to translate a wire-level filter into a JPA {@code Predicate},
 * and {@link #supports(String)} to fail loudly on unknown column
 * names before the JPA query executes.
 *
 * <p><b>The "per-projection" unit is the point.</b> Two pagination
 * endpoints that target the same JPA entity but expose different
 * {@code SELECT new} projections (and therefore different
 * filterable column sets) get their own
 * {@code ColumnResolver} implementations. The framework owns the
 * operator semantics ({@link OperatorPredicates}); the resolver
 * owns the column → JPA path mapping, including traversal of
 * joins (e.g. a flat "beach" column on the projection maps to
 * {@code root.join("beach").get("name")}).
 *
 * <p><b>Session C: framework-owned virtual columns.</b> The
 * framework's pagination contract supports "virtual" columns that
 * are not single JPA paths — the canonical example is the
 * type-ahead {@code searchText} field, which fans out across the
 * projection's string columns via an OR-composed JPA
 * {@code Specification}. The framework's
 * {@code JpaPaginationMapper.toSpecification(criteria, searchText,
 * resolver, entityClass)} overload composes the per-criterion
 * {@code Specification} with the {@code searchText} OR-`Specification`
 * via {@code Specification.and(...)}. Resolvers never implement
 * {@code searchText} directly; the framework's
 * {@code ColumnResolver.supports("searchText")} should return
 * {@code true} for early unknown-column detection in case future
 * virtual columns are added, but the resolver's
 * {@link #toPredicate(Root, CriteriaBuilder, FilterCriteria)} method
 * must throw a clear error if called with {@code column == "searchText"}
 * — the request should use the top-level {@code searchText} field,
 * not a {@code FilterCriteria}.
 *
 * <p>Resolvers are typically instantiated once per request by
 * the controller, but they're cheap to construct (no Spring
 * dependencies). Future sessions can introduce a
 * {@code @Component}-style wiring if a resolver grows
 * Spring-injected collaborators.
 */
public interface ColumnResolver<T> {

    /**
     * Translate a single {@link FilterCriteria} into a JPA
     * {@link Predicate}. The {@code root} is the {@code FROM}
     * alias of the data query (or the count query, when the
     * framework composes the same specification into both).
     *
     * <p>Implementations should call into
     * {@link OperatorPredicates} for the operator semantics
     * rather than re-implementing them locally. The framework
     * is the single source of truth for "what does
     * {@code CONTAINS} mean on a {@code String}."
     *
     * <p><b>Session C: {@code searchText} is framework-owned.</b>
     * This method must not be called with
     * {@code criteria.getColumn() == "searchText"}; the
     * framework's
     * {@code JpaPaginationMapper.toSpecification(criteria,
     * searchText, resolver, entityClass)} overload routes
     * {@code searchText} to
     * {@link #toSearchTextPredicate(Root, CriteriaBuilder, String)}
     * before the criteria loop runs. If a future caller does
     * invoke this method with {@code column == "searchText"} (a
     * misuse), implementations should throw
     * {@code PaginationValidationException} with a clear
     * "use the searchText request field" message. The default
     * implementation in this interface does exactly that.
     *
     * @throws com.archipelago.core.pagination.exception.PaginationValidationException
     *         if the {@link FilterCriteria#getColumn()} is not
     *         recognised by this resolver, or if the value
     *         cannot be coerced to the column's Java type.
     */
    Predicate toPredicate(Root<T> root, CriteriaBuilder cb, FilterCriteria criteria);

    /**
     * Returns {@code true} if this resolver knows how to handle
     * a filter on the given column name. The framework calls
     * this before {@link #toPredicate(Root, CriteriaBuilder, FilterCriteria)}
     * so an unknown column fails with a clear
     * {@code PaginationValidationException} rather than a
     * less-actionable JPA "could not resolve property" error
     * from Hibernate.
     *
     * <p><b>Session C: include {@code "searchText"} in the
     * supported set</b> so the framework's unknown-column guard
     * still catches typos like {@code "saerchText"}. The
     * framework's
     * {@code JpaPaginationMapper.toSpecification(...)} overload
     * does <b>not</b> call {@code toPredicate("searchText",
     * ...)} — it routes {@code searchText} to
     * {@link #toSearchTextPredicate(Root, CriteriaBuilder, String)}
     * instead. The {@code supports} check is purely a typo
     * guard; a {@code FilterCriteria} with
     * {@code column == "searchText"} still fails with a clear
     * "use the searchText request field" error from
     * {@link #toPredicate(Root, CriteriaBuilder, FilterCriteria)}'s
     * default implementation.
     */
    boolean supports(String columnName);

    /**
     * Build the OR-composed {@link Predicate} for the
     * framework's type-ahead {@code searchText} field
     * (Session C). The framework calls this once per
     * request, with the trimmed {@code searchText} value,
     * and AND-composes the result with the
     * {@code filterCriteria}-derived {@code Specification}.
     *
     * <p>Implementations should fan out across the
     * projection's string columns — typically
     * {@code species} / {@code color} / {@code beach} in
     * the pagination example — and delegate each per-column
     * predicate to {@link OperatorPredicates#contains(CriteriaBuilder,
     * Expression, String)} so the case-insensitivity and
     * LIKE-wildcard escape conventions stay in one place.
     * The framework treats a null or blank {@code searchText}
     * as "no searchText clause" and never calls this method
     * with such a value.
     *
     * <p><b>Why a separate method instead of a
     * {@code FilterCriteria} entry?</b> {@code searchText}
     * has no single JPA path, no per-column operator, and
     * no natural place in the {@code FilterCriteria} wire
     * shape. A virtual-column method on the resolver is the
     * cleanest extension: the resolver owns which columns
     * participate in the search; the framework owns the
     * AND-composition with the per-criterion predicates.
     *
     * <p>Implementations are not required to handle
     * every column type — a projection with no string
     * columns (e.g. a numeric-only report) can return
     * a "no-op" predicate (e.g. {@code cb.conjunction()})
     * or throw if {@code searchText} is genuinely
     * unsupported on that projection.
     */
    Predicate toSearchTextPredicate(Root<T> root, CriteriaBuilder cb, String searchText);
}
