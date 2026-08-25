package com.archipelago.core.jpa.specification;

import com.archipelago.core.pagination.exception.PaginationValidationException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.junit.Test;

import java.time.LocalDate;
import java.util.Collection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OperatorPredicates}. Pure JVM (no Spring, no
 * Hibernate Session, no database). The goal is to assert operator
 * semantics — case-insensitivity, LIKE-wildcard escape, type
 * compatibility, IN-list parsing — without booting Hibernate.
 */
public class OperatorPredicatesTest {

    private final CriteriaBuilder cb = mock(CriteriaBuilder.class);
    private final Predicate predicate = mock(Predicate.class);

    // -----------------------------------------------------------------
    // escapeLikeWildcards — package-private helper.
    // -----------------------------------------------------------------

    @Test
    public void escapeLikeWildcards_escapesPercentAndUnderscoreAndBackslash() {
        assertEquals("a\\%b\\_c\\\\d",
            OperatorPredicates.escapeLikeWildcards("a%b_c\\d"));
    }

    @Test
    public void escapeLikeWildcards_passesThroughSafeCharacters() {
        assertEquals("plain text", OperatorPredicates.escapeLikeWildcards("plain text"));
    }

    // -----------------------------------------------------------------
    // contains — case-insensitive + LIKE-wildcard escape.
    // -----------------------------------------------------------------

    @Test
    public void contains_buildsLowercasedLikeWithBothWildcards() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.lower(path)).thenReturn(path);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);

        Predicate result = OperatorPredicates.contains(cb, path, "Tan");
        assertSame(predicate, result);
        org.mockito.ArgumentCaptor<String> pattern = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(cb).like(any(Expression.class), pattern.capture());
        assertEquals("%tan%", pattern.getValue());
    }

    @Test
    public void contains_escapesUserInputPercent() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.lower(path)).thenReturn(path);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);

        OperatorPredicates.contains(cb, path, "50%");
        org.mockito.ArgumentCaptor<String> pattern = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(cb).like(any(Expression.class), pattern.capture());
        assertEquals("%50\\%%", pattern.getValue());
    }

    @Test(expected = PaginationValidationException.class)
    public void contains_throwsOnNullValue() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        OperatorPredicates.contains(cb, path, null);
    }

    // -----------------------------------------------------------------
    // startsWith — prefix, not contains.
    // -----------------------------------------------------------------

    @Test
    public void startsWith_buildsLowercasedLikeWithTrailingWildcardOnly() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.lower(path)).thenReturn(path);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);

        OperatorPredicates.startsWith(cb, path, "Species");
        org.mockito.ArgumentCaptor<String> pattern = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(cb).like(any(Expression.class), pattern.capture());
        assertEquals("species%", pattern.getValue());
    }

    @Test(expected = PaginationValidationException.class)
    public void startsWith_throwsOnNullValue() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        OperatorPredicates.startsWith(cb, path, null);
    }

    // -----------------------------------------------------------------
    // endsWith — suffix, not contains.
    // -----------------------------------------------------------------

    @Test
    public void endsWith_buildsLowercasedLikeWithLeadingWildcardOnly() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.lower(path)).thenReturn(path);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);

        OperatorPredicates.endsWith(cb, path, "Tan");
        org.mockito.ArgumentCaptor<String> pattern = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(cb).like(any(Expression.class), pattern.capture());
        assertEquals("%tan", pattern.getValue());
    }

    @Test(expected = PaginationValidationException.class)
    public void endsWith_throwsOnNullValue() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        OperatorPredicates.endsWith(cb, path, null);
    }

    // -----------------------------------------------------------------
    // doesNotContain — negation of contains.
    // -----------------------------------------------------------------

    @Test
    public void doesNotContain_wrapsContainsInCbNot() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        @SuppressWarnings("unchecked")
        Expression<String> lowered = mock(Expression.class);
        when(cb.lower(path)).thenReturn(lowered);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);
        when(cb.not(predicate)).thenReturn(predicate);

        Predicate result = OperatorPredicates.doesNotContain(cb, path, "Tan");
        assertSame(predicate, result);
        org.mockito.Mockito.verify(cb).not(predicate);
    }

    @Test(expected = PaginationValidationException.class)
    public void doesNotContain_throwsOnNullValue() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        OperatorPredicates.doesNotContain(cb, path, null);
    }

    // -----------------------------------------------------------------
    // isAnyOf — case-insensitive IN over a comma-separated list.
    // -----------------------------------------------------------------

    @Test
    public void isAnyOf_parsesTrimsAndLowercasesEachEntry() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        @SuppressWarnings("unchecked")
        Expression<String> lowered = mock(Expression.class);
        when(cb.lower(path)).thenReturn(lowered);
        when(lowered.in(any(Collection.class))).thenReturn(predicate);

        OperatorPredicates.isAnyOf(cb, path, "Red, BLUE, tan");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Collection<String>> values =
            org.mockito.ArgumentCaptor.forClass(Collection.class);
        org.mockito.Mockito.verify(lowered).in(values.capture());
        assertEquals(java.util.Arrays.asList("red", "blue", "tan"), values.getValue());
    }

    @Test
    public void isAnyOf_dropsEmptyEntries() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        @SuppressWarnings("unchecked")
        Expression<String> lowered = mock(Expression.class);
        when(cb.lower(path)).thenReturn(lowered);
        when(lowered.in(any(Collection.class))).thenReturn(predicate);

        OperatorPredicates.isAnyOf(cb, path, "red,,blue,");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Collection<String>> values =
            org.mockito.ArgumentCaptor.forClass(Collection.class);
        org.mockito.Mockito.verify(lowered).in(values.capture());
        assertEquals(java.util.Arrays.asList("red", "blue"), values.getValue());
    }

    @Test(expected = PaginationValidationException.class)
    public void isAnyOf_throwsOnNullValue() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        OperatorPredicates.isAnyOf(cb, path, null);
    }

    @Test
    public void isAnyOf_throwsOnAllEmptyEntries() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        try {
            OperatorPredicates.isAnyOf(cb, path, ", , ,");
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            assertNotNull(expected.getMessage());
            assertTrue("message should mention 'at least one non-empty entry'",
                expected.getMessage().contains("at least one non-empty entry"));
        }
    }

    // -----------------------------------------------------------------
    // greaterThan / lessThan — type-checking (Session A baseline).
    // -----------------------------------------------------------------

    @Test
    public void greaterThan_buildsPredicateForCompatibleTypes() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        when(cb.greaterThan(any(Expression.class), any(Comparable.class))).thenReturn(predicate);

        LocalDate value = LocalDate.of(2026, 1, 1);
        Predicate result = OperatorPredicates.greaterThan(cb, path, value);
        assertSame(predicate, result);
    }

    @Test
    public void greaterThan_rejectsTypeMismatch() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        try {
            OperatorPredicates.greaterThan(cb, path, "2026-01-01");
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            assertTrue(expected.getMessage().contains("GREATER_THAN"));
            assertTrue(expected.getMessage().contains("not compatible"));
        }
    }

    @Test
    public void lessThan_buildsPredicateForCompatibleTypes() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        when(cb.lessThan(any(Expression.class), any(Comparable.class))).thenReturn(predicate);

        LocalDate value = LocalDate.of(2026, 12, 31);
        Predicate result = OperatorPredicates.lessThan(cb, path, value);
        assertSame(predicate, result);
    }

    // -----------------------------------------------------------------
    // greaterThanOrEqualTo / lessThanOrEqualTo — Session B additions.
    // -----------------------------------------------------------------

    @Test
    public void greaterThanOrEqualTo_buildsPredicateForCompatibleTypes() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        when(cb.greaterThanOrEqualTo(any(Expression.class), any(Comparable.class))).thenReturn(predicate);

        LocalDate value = LocalDate.of(2026, 1, 1);
        Predicate result = OperatorPredicates.greaterThanOrEqualTo(cb, path, value);
        assertSame(predicate, result);
    }

    @Test
    public void greaterThanOrEqualTo_rejectsTypeMismatch() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        try {
            OperatorPredicates.greaterThanOrEqualTo(cb, path, "2026-01-01");
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            assertTrue(expected.getMessage().contains("GREATER_THAN_OR_EQUAL"));
        }
    }

    @Test
    public void lessThanOrEqualTo_buildsPredicateForCompatibleTypes() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        when(cb.lessThanOrEqualTo(any(Expression.class), any(Comparable.class))).thenReturn(predicate);

        LocalDate value = LocalDate.of(2026, 12, 31);
        Predicate result = OperatorPredicates.lessThanOrEqualTo(cb, path, value);
        assertSame(predicate, result);
    }

    @Test
    public void lessThanOrEqualTo_rejectsTypeMismatch() {
        @SuppressWarnings("unchecked")
        Expression<LocalDate> path = mock(Expression.class);
        doReturn((Class) LocalDate.class).when(path).getJavaType();
        try {
            OperatorPredicates.lessThanOrEqualTo(cb, path, "2026-01-01");
            fail("expected PaginationValidationException");
        } catch (PaginationValidationException expected) {
            assertTrue(expected.getMessage().contains("LESS_THAN_OR_EQUAL"));
        }
    }

    // -----------------------------------------------------------------
    // isNull / isNotNull — passthrough to the builder.
    // -----------------------------------------------------------------

    @Test
    public void isNull_passesThroughToCb() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.isNull(path)).thenReturn(predicate);
        assertSame(predicate, OperatorPredicates.isNull(cb, path));
    }

    @Test
    public void isNotNull_passesThroughToCb() {
        @SuppressWarnings("unchecked")
        Expression<String> path = mock(Expression.class);
        when(cb.isNotNull(path)).thenReturn(predicate);
        assertSame(predicate, OperatorPredicates.isNotNull(cb, path));
    }
}
