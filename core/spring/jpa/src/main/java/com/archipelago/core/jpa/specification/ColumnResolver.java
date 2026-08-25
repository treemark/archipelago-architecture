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
 * <p><b>Virtual columns are first-class.</b> A column name that
 * doesn't correspond to a single JPA path (e.g. a type-ahead
 * "searchText" that fans out across multiple paths) is just
 * another {@code switch} case in the resolver. The resolver
 * returns a {@link Predicate} (possibly an OR over several
 * paths), and the framework composes it with the data and
 * count queries. No raw SQL is involved.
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
     */
    boolean supports(String columnName);
}
