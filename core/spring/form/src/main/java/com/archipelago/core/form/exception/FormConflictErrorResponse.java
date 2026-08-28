package com.archipelago.core.form.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

/**
 * The wire envelope for a {@code 409 Conflict} response from
 * a form endpoint. Returned by the {@code FormExceptionHandler}
 * when the BFF's JPA layer raises an
 * {@link org.springframework.orm.ObjectOptimisticLockingFailureException}
 * (or the underlying Hibernate
 * {@link org.hibernate.StaleObjectStateException}) — i.e. when
 * the form's {@code version} no longer matches the row's
 * {@code @Version} column.
 *
 * <p>The {@link #currentVersion()} field is intentionally
 * nullable and is {@code null} in the current design: by the
 * time the exception is caught, the transaction is rolled back
 * and the row's current version isn't available without a
 * second read inside a new transaction. A future session
 * could add a "force overwrite" path that reads the current
 * version inside a {@code REQUIRES_NEW} transaction; the wire
 * contract leaves room for that without a breaking change.
 *
 * <p>Wire shape:
 * <pre>{@code
 * {
 *   "error": "form_conflict",
 *   "message": "This row was changed by another user. Please reload and try again.",
 *   "timestamp": "2026-08-28T13:14:00Z",
 *   "currentVersion": null
 * }
 * }</pre>
 *
 * <p>The React side interprets {@code currentVersion: null}
 * as "the conflict is unresolvable without a reload" — the
 * form library opens a conflict dialog with a "Reload"
 * button that re-fetches the prefill. If a future session
 * populates {@code currentVersion} for the "force
 * overwrite" path, the React side can branch on
 * non-null to enable the force button.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FormConflictErrorResponse(
        String error,
        String message,
        String timestamp,
        UUID currentVersion) {

    public static FormConflictErrorResponse of(String message) {
        return new FormConflictErrorResponse(
            "form_conflict",
            message,
            Instant.now().toString(),
            null);
    }

    public static FormConflictErrorResponse of(String message, UUID currentVersion) {
        return new FormConflictErrorResponse(
            "form_conflict",
            message,
            Instant.now().toString(),
            currentVersion);
    }
}
