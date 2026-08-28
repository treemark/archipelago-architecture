package com.archipelago.core.form.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * The wire envelope for a {@code 400 Bad Request} response
 * from a form endpoint. Returned by the
 * {@code FormExceptionHandler} when validation fails.
 *
 * <p>The shape is shared across every form endpoint in the
 * archipelago — the framework's "every BFF speaks the same
 * error JSON" rule, extended to forms. The pagination lib's
 * error envelope ({@code {error, message, timestamp}} — see
 * {@code examples/pagination/.../web/PaginationExceptionHandler.java})
 * is a strict subset; the form envelope adds the
 * {@code fieldErrors} array.
 *
 * <p>Field visibility:
 * <ul>
 *   <li>{@link #error()} is always present — a stable
 *       discriminator the React side can switch on.</li>
 *   <li>{@link #message()} is always present — a
 *       human-readable English summary.</li>
 *   <li>{@link #timestamp()} is always present.</li>
 *   <li>{@link #fieldErrors()} is omitted on the wire when
 *       the list is empty (Jackson's
 *       {@code @JsonInclude(NON_EMPTY)} on a {@code List} field
 *       drops empty collections). The
 *       {@code MethodArgumentNotValidException} path always
 *       populates it; the {@code FormValidationException} path
 *       populates it explicitly. The handler never returns
 *       a 400 with an empty {@code fieldErrors} — a 400 with
 *       no field context is a server bug and surfaces as a
 *       500 instead.</li>
 * </ul>
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record FormErrorResponse(
        String error,
        String message,
        String timestamp,
        List<FieldError> fieldErrors) {

    public static FormErrorResponse of(String message, List<FieldError> fieldErrors) {
        return new FormErrorResponse(
            "form_validation",
            message,
            Instant.now().toString(),
            fieldErrors);
    }
}
