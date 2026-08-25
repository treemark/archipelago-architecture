package com.archipelago.core.jpa.specification;

import com.archipelago.core.pagination.exception.PaginationValidationException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;

/**
 * The single source of truth for "what does {@code Operator.X} mean
 * on a JPA path." Centralising the mapping here (rather than
 * spreading it across every consumer's resolver) means a new
 * {@code Operator} is a framework-only change — no consumer
 * touches this class's callers.
 *
 * <p><b>Case-insensitivity default for {@code String} columns.</b>
 * The framework's contract is that {@code EQUALS} and
 * {@code CONTAINS} on a {@code String} column are case-insensitive
 * (matching MUI's defaults). Both sides of the comparison are
 * wrapped in {@code cb.lower(...)} so the underlying database sees
 * a deterministic, dialect-portable predicate. Numeric and date
 * operators are exact by definition; enum operators are exact.
 *
 * <p><b>Like-wildcard escaping.</b> {@code LIKE} treats {@code %}
 * and {@code _} as wildcards. User input that legitimately
 * contains these characters (e.g. a search for {@code 50%} on a
 * product-description column) would otherwise match too much.
 * {@link #escapeLikeWildcards(String)} escapes them before
 * binding. Numeric and equality predicates don't need it.
 *
 * <p><b>Session B: operator set grew to thirteen.</b> Added
 * {@link #startsWith} / {@link #endsWith} / {@link #doesNotContain}
 * (string LIKE variants, case-insensitive + wildcard-escaped),
 * {@link #isAnyOf} (string IN over a comma-separated list,
 * case-insensitive), and {@link #greaterThanOrEqualTo} /
 * {@link #lessThanOrEqualTo} (comparable type-checked inclusive
 * ordering). The class is the framework's single source of truth
 * for all thirteen {@link com.archipelago.core.pagination.model.Operator}
 * members.
 *
 * <p>This class is intentionally non-instantiable. All methods
 * are static and pure (no Spring beans, no JPA {@code Root}
 * dependency); they take the {@link CriteriaBuilder} they need to
 * produce the {@link Predicate}.
 */
public final class OperatorPredicates {

    private OperatorPredicates() {
    }

    /**
     * Case-insensitive equality on a {@code String} path.
     * The path is wrapped in {@code cb.lower(...)}; the value is
     * lower-cased in Java before binding so the database never
     * sees mixed case.
     */
    public static Predicate equals(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("EQUALS value must not be null");
        }
        return cb.equal(cb.lower(path), value.toLowerCase());
    }

    /**
     * Case-insensitive {@code LIKE '%value%'} on a {@code String}
     * path. {@code %} and {@code _} in the user's value are
     * escaped to literal characters so they don't act as
     * wildcards.
     */
    public static Predicate contains(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("CONTAINS value must not be null");
        }
        return cb.like(cb.lower(path), "%" + escapeLikeWildcards(value.toLowerCase()) + "%");
    }

    /**
     * Case-insensitive {@code LIKE 'value%'} on a {@code String}
     * path. {@code %} and {@code _} in the user's value are
     * escaped; the leading {@code %} wildcard is omitted (a
     * prefix match, not a contains).
     */
    public static Predicate startsWith(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("STARTS_WITH value must not be null");
        }
        return cb.like(cb.lower(path), escapeLikeWildcards(value.toLowerCase()) + "%");
    }

    /**
     * Case-insensitive {@code LIKE '%value'} on a {@code String}
     * path. {@code %} and {@code _} in the user's value are
     * escaped; the trailing {@code %} wildcard is omitted.
     */
    public static Predicate endsWith(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("ENDS_WITH value must not be null");
        }
        return cb.like(cb.lower(path), "%" + escapeLikeWildcards(value.toLowerCase()));
    }

    /**
     * Case-insensitive {@code NOT LIKE '%value%'} on a {@code String}
     * path. Implemented as the negation of {@link #contains} so
     * the case-insensitivity + LIKE-escape rules stay in one place.
     */
    public static Predicate doesNotContain(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("DOES_NOT_CONTAIN value must not be null");
        }
        return cb.not(contains(cb, path, value));
    }

    /**
     * Case-insensitive {@code IN (...)} on a {@code String} path.
     * The input is a comma-separated list; whitespace around each
     * entry is trimmed and empty entries are dropped. The
     * resulting predicate is
     * {@code LOWER(path) IN (lowerList)}, so a consumer can write
     * the same string the user would type in any of: comma
     * separators, mixed case.
     *
     * <p>Non-string columns (numeric, date, enum) need a parallel
     * helper; adding {@code IS_ANY_OF} on enum columns is a
     * deferred follow-up (see {@code dev-log/pagination-filter-spec-session-b.md},
     * "Add {@code IS_ANY_OF} on enum columns").
     */
    public static Predicate isAnyOf(
            CriteriaBuilder cb, Expression<String> path, String values) {
        if (values == null) {
            throw new PaginationValidationException("IS_ANY_OF value must not be null");
        }
        String[] parts = values.split(",");
        java.util.List<String> lowerList = new java.util.ArrayList<>(parts.length);
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                lowerList.add(trimmed.toLowerCase());
            }
        }
        if (lowerList.isEmpty()) {
            throw new PaginationValidationException(
                "IS_ANY_OF value must contain at least one non-empty entry");
        }
        return cb.lower(path).in(lowerList);
    }

    /**
     * Strict greater-than on a {@code Comparable} path. The value
     * type must match the path's runtime type (e.g. {@code LocalDate}
     * for a date column, {@code Integer} for an int column). A
     * type mismatch throws {@link PaginationValidationException}
     * with a clear message — silent fallback to string comparison
     * would produce wrong results on dates and enums.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Predicate greaterThan(
            CriteriaBuilder cb, Expression<? extends Comparable> path, Comparable value) {
        if (value == null) {
            throw new PaginationValidationException("GREATER_THAN value must not be null");
        }
        assertComparableTypeMatches(path, value, "GREATER_THAN");
        return cb.greaterThan(path, value);
    }

    /**
     * Strict less-than on a {@code Comparable} path. See
     * {@link #greaterThan} for the type-matching rule.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Predicate lessThan(
            CriteriaBuilder cb, Expression<? extends Comparable> path, Comparable value) {
        if (value == null) {
            throw new PaginationValidationException("LESS_THAN value must not be null");
        }
        assertComparableTypeMatches(path, value, "LESS_THAN");
        return cb.lessThan(path, value);
    }

    /**
     * Inclusive greater-than-or-equal on a {@code Comparable}
     * path. Type-checks the value against the path's Java type
     * the same way {@link #greaterThan} does — a {@code String}
     * value compared against a {@code LocalDate} path is a 400
     * here too.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Predicate greaterThanOrEqualTo(
            CriteriaBuilder cb, Expression<? extends Comparable> path, Comparable value) {
        if (value == null) {
            throw new PaginationValidationException("GREATER_THAN_OR_EQUAL value must not be null");
        }
        assertComparableTypeMatches(path, value, "GREATER_THAN_OR_EQUAL");
        return cb.greaterThanOrEqualTo(path, value);
    }

    /**
     * Inclusive less-than-or-equal on a {@code Comparable}
     * path. See {@link #greaterThanOrEqualTo} for the
     * type-matching rule.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Predicate lessThanOrEqualTo(
            CriteriaBuilder cb, Expression<? extends Comparable> path, Comparable value) {
        if (value == null) {
            throw new PaginationValidationException("LESS_THAN_OR_EQUAL value must not be null");
        }
        assertComparableTypeMatches(path, value, "LESS_THAN_OR_EQUAL");
        return cb.lessThanOrEqualTo(path, value);
    }

    /**
     * Case-insensitive inequality on a {@code String} path.
     * Implemented as the negation of {@link #equals} so the
     * case-insensitivity rule stays in one place.
     */
    public static Predicate notEquals(
            CriteriaBuilder cb, Expression<String> path, String value) {
        if (value == null) {
            throw new PaginationValidationException("NOT_EQUALS value must not be null");
        }
        return cb.not(equals(cb, path, value));
    }

    /**
     * SQL {@code IS NULL}. The value is ignored.
     */
    public static Predicate isNull(
            CriteriaBuilder cb, Expression<?> path) {
        return cb.isNull(path);
    }

    /**
     * SQL {@code IS NOT NULL}. The value is ignored.
     */
    public static Predicate isNotNull(
            CriteriaBuilder cb, Expression<?> path) {
        return cb.isNotNull(path);
    }

    /**
     * Escape {@code %} and {@code _} in user input before it
     * reaches a {@code LIKE} predicate. The escape character is
     * the default {@code \}; Postgres accepts this without
     * configuration, and the JPA {@link CriteriaBuilder} does
     * not expose a per-predicate escape character in its
     * {@code like} overloads.
     *
     * <p>Package-private because it is a LIKE-specific helper,
     * not a general-purpose string utility. Tests in the same
     * package use it to assert the framework's escape behaviour
     * directly.
     */
    static String escapeLikeWildcards(String value) {
        return value
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
    }

    /**
     * Verify the value's runtime type is compatible with the
     * path's runtime type for ordering comparisons. JPA's
     * {@code greaterThan} / {@code lessThan} are type-erased;
     * a {@code String} value compared against a {@code LocalDate}
     * path would compile and produce a runtime type error from
     * the JDBC driver, which is far less helpful than a
     * 400 with a clear message.
     */
    private static void assertComparableTypeMatches(
            Expression<? extends Comparable> path, Comparable value, String operator) {
        Class<?> pathType = path.getJavaType();
        Class<?> valueType = value.getClass();
        if (!pathType.isAssignableFrom(valueType)
                && !valueType.isAssignableFrom(pathType)) {
            throw new PaginationValidationException(
                operator + " value type " + valueType.getName()
                + " is not compatible with column type " + pathType.getName());
        }
    }
}
