package com.archipelago.pagination.example.shell;

import com.archipelago.core.jpa.specification.ColumnResolver;
import com.archipelago.core.jpa.specification.OperatorPredicates;
import com.archipelago.core.pagination.exception.PaginationValidationException;
import com.archipelago.core.pagination.model.FilterCriteria;
import com.archipelago.core.pagination.model.Operator;
import com.archipelago.pagination.example.domain.Beach;
import com.archipelago.pagination.example.domain.SeaShell;
import com.archipelago.pagination.example.domain.Size;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import java.time.LocalDate;
import java.util.Set;

/**
 * Per-projection {@link ColumnResolver} for the
 * {@link ShellRow} projection exposed by
 * {@code POST /api/seashell/page}. The framework's
 * {@code JpaPaginationMapper.toSpecification(...)} calls into
 * this resolver to translate wire-level
 * {@link FilterCriteria} into JPA {@link Predicate}s.
 *
 * <p>Each case in the {@code switch} maps a projection column
 * name to a JPA path and delegates the operator semantics to
 * {@link OperatorPredicates}. The framework owns the operator
 * semantics (case-insensitivity, LIKE-wildcard escaping, type
 * matching for comparisons); this class owns the projection
 * knowledge — which columns exist, how to traverse joins, how
 * to coerce string values to typed columns.
 *
 * <p>The {@code beach} case is the interesting one: the
 * {@link ShellRow} projection flattens the {@code beach.name}
 * string onto a top-level {@code beach} field, but the JPA
 * query has to traverse the {@code @ManyToOne} association.
 * The helper {@link #joinedBeachName(Root)} is a no-op the
 * second time it's called within the same query — JPA's
 * {@code Specification} composition reuses joins by
 * association name.
 *
 * <p>Session A shipped five real columns and the seven
 * string operators. Session B grows the operator set:
 * the three string-LIKE variants
 * ({@code STARTS_WITH}, {@code ENDS_WITH},
 * {@code DOES_NOT_CONTAIN}), the {@code IS_ANY_OF}
 * case-insensitive IN, and the two inclusive ordering
 * operators ({@code GREATER_THAN_OR_EQUAL},
 * {@code LESS_THAN_OR_EQUAL}). Each new operator is
 * dispatched to the matching
 * {@link OperatorPredicates} helper; this class never
 * reimplements operator semantics. The "searchText"
 * virtual column is a Session C deliverable; until
 * then, an unknown column fails loudly with a
 * {@code PaginationValidationException} per
 * {@link com.archipelago.core.jpa.mapper.JpaPaginationMapper}'s
 * pre-flight {@code supports} check. {@code IS_ANY_OF}
 * on the {@code size} enum column is explicitly rejected
 * for Session B; a parallel
 * {@code applyEnumSet} helper is the documented
 * follow-up (see
 * {@code dev-log/pagination-filter-spec-session-b.md},
 * "Add {@code IS_ANY_OF} on enum columns").
 */
public class ShellRowColumnResolver implements ColumnResolver<SeaShell> {

    /** Projection column names this resolver knows how to filter on. */
    private static final Set<String> SUPPORTED = Set.of(
        "beach", "species", "color", "size", "discoveredOn"
    );

    @Override
    public boolean supports(String columnName) {
        return columnName != null && SUPPORTED.contains(columnName);
    }

    @Override
    public Predicate toPredicate(
            Root<SeaShell> root, CriteriaBuilder cb, FilterCriteria criteria) {
        String column = criteria.getColumn();
        Operator operator = criteria.getOperator();
        String value = criteria.getValue();
        return switch (column) {
            case "beach"       -> applyString(cb, joinedBeachName(root), operator, value);
            case "species"     -> applyString(cb, root.get("species"), operator, value);
            case "color"       -> applyString(cb, root.get("color"), operator, value);
            case "size"        -> applyEnum(cb, root.get("size"), operator, value);
            case "discoveredOn" -> applyDate(cb, root.<LocalDate>get("discoveredOn"), operator, value);
            default -> throw new PaginationValidationException(
                "Unknown filter column: '" + column + "'");
        };
    }

    /** Traverse the SeaShell → Beach association to the joined name string. */
    private Expression<String> joinedBeachName(Root<SeaShell> root) {
        Join<SeaShell, Beach> beachJoin = root.join("beach", JoinType.INNER);
        return beachJoin.get("name");
    }

    /**
     * Apply a string-typed operator to a String path. Dispatches
     * the framework's string-capable operators; throws
     * {@link PaginationValidationException} for the ordering
     * operators that don't apply to String (Session A baseline)
     * and for the substring-style operators on non-string
     * columns (handled by the per-type helpers).
     */
    private Predicate applyString(
            CriteriaBuilder cb, Expression<String> path, Operator op, String value) {
        return switch (op) {
            case EQUALS          -> OperatorPredicates.equals(cb, path, value);
            case NOT_EQUALS      -> OperatorPredicates.notEquals(cb, path, value);
            case CONTAINS        -> OperatorPredicates.contains(cb, path, value);
            case STARTS_WITH     -> OperatorPredicates.startsWith(cb, path, value);
            case ENDS_WITH       -> OperatorPredicates.endsWith(cb, path, value);
            case DOES_NOT_CONTAIN -> OperatorPredicates.doesNotContain(cb, path, value);
            case IS_ANY_OF       -> OperatorPredicates.isAnyOf(cb, path, value);
            case IS_NULL         -> OperatorPredicates.isNull(cb, path);
            case IS_NOT_NULL     -> OperatorPredicates.isNotNull(cb, path);
            case GREATER_THAN, LESS_THAN,
                 GREATER_THAN_OR_EQUAL, LESS_THAN_OR_EQUAL -> throw new PaginationValidationException(
                op + " is not supported on String columns");
        };
    }

    /**
     * Apply a comparable-typed operator to a path with a
     * specific Java type. {@link LocalDate} is the only
     * {@code Comparable} the example ships; future sessions
     * that add numeric columns will need a parallel
     * {@code applyNumber} helper.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Predicate applyDate(
            CriteriaBuilder cb, Path<LocalDate> path, Operator op, String value) {
        if (op == Operator.IS_NULL)    return OperatorPredicates.isNull(cb, path);
        if (op == Operator.IS_NOT_NULL) return OperatorPredicates.isNotNull(cb, path);
        if (value == null) {
            throw new PaginationValidationException(op + " value must not be null");
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(value);
        } catch (java.time.format.DateTimeParseException e) {
            throw new PaginationValidationException(
                "discoveredOn value '" + value + "' is not a valid ISO-8601 date (YYYY-MM-DD)");
        }
        return switch (op) {
            case EQUALS       -> cb.equal(path, parsed);
            case NOT_EQUALS   -> cb.notEqual(path, parsed);
            case GREATER_THAN -> OperatorPredicates.greaterThan(
                cb, (Expression) path, (Comparable) parsed);
            case LESS_THAN    -> OperatorPredicates.lessThan(
                cb, (Expression) path, (Comparable) parsed);
            case GREATER_THAN_OR_EQUAL -> OperatorPredicates.greaterThanOrEqualTo(
                cb, (Expression) path, (Comparable) parsed);
            case LESS_THAN_OR_EQUAL    -> OperatorPredicates.lessThanOrEqualTo(
                cb, (Expression) path, (Comparable) parsed);
            case CONTAINS, STARTS_WITH, ENDS_WITH,
                 DOES_NOT_CONTAIN, IS_ANY_OF -> throw new PaginationValidationException(
                op + " is not supported on date columns");
            // IS_NULL and IS_NOT_NULL are handled by the early
            // returns above; the default is unreachable but
            // required for switch-expression exhaustiveness.
            case IS_NULL, IS_NOT_NULL -> throw new PaginationValidationException(
                "unreachable: handled by early return");
        };
    }

    /**
     * Apply an operator to the {@link Size} enum column. The
     * value is parsed via {@link Size#valueOf(String)}; a typo
     * becomes a 400 rather than a 500 because we catch
     * {@link IllegalArgumentException} and rethrow as
     * {@link PaginationValidationException}.
     *
     * <p>Only equality-style operators are supported. Ordering
     * comparisons are technically possible (the enum implements
     * a {@code displayOrder} int) but the example's {@code Size}
     * enum doesn't expose that as a natural ordering — sort by
     * {@code sizeDisplayOrder} on the entity is the supported
     * path for ordering queries.
     */
    private Predicate applyEnum(
            CriteriaBuilder cb, Path<Size> path, Operator op, String value) {
        if (op == Operator.IS_NULL)    return OperatorPredicates.isNull(cb, path);
        if (op == Operator.IS_NOT_NULL) return OperatorPredicates.isNotNull(cb, path);
        if (value == null) {
            throw new PaginationValidationException(op + " value must not be null");
        }
        Size parsed;
        try {
            parsed = Size.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new PaginationValidationException(
                "size value '" + value + "' is not a valid Size (expected one of "
                + java.util.Arrays.toString(Size.values()) + ")");
        }
        return switch (op) {
            case EQUALS     -> cb.equal(path, parsed);
            case NOT_EQUALS -> cb.notEqual(path, parsed);
            case CONTAINS, STARTS_WITH, ENDS_WITH,
                 DOES_NOT_CONTAIN, IS_ANY_OF, GREATER_THAN, LESS_THAN,
                 GREATER_THAN_OR_EQUAL, LESS_THAN_OR_EQUAL -> throw new PaginationValidationException(
                op + " is not supported on Size columns");
            // IS_NULL and IS_NOT_NULL are handled by the early
            // returns above; the default is unreachable but
            // required for switch-expression exhaustiveness.
            case IS_NULL, IS_NOT_NULL -> throw new PaginationValidationException(
                "unreachable: handled by early return");
        };
    }
}
