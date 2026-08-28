package com.archipelago.core.form.exception;

/**
 * One entry in the form-validation error envelope. Returned
 * inside {@link FormErrorResponse#getFieldErrors()} when the
 * BFF rejects a submission because one or more fields
 * failed validation.
 *
 * <p>The React library translates a list of {@code FieldError}
 * into RHF's {@code formState.errors} record (keyed by
 * {@link #field()}). The {@link #code()} drives the
 * framework-defined taxonomy; {@link #message()} is the
 * server-rendered English fallback for non-i18n consumers
 * and for {@code CUSTOM} codes.
 *
 * @param field the form DTO's JSON property name. Must match
 *              the field's name in the {@code FormDefinition}
 *              (and therefore the RHF state) for the React
 *              library to route the error to the right input.
 * @param code the framework-defined error code. One of the
 *             values documented in {@code core/spring/form/README.md}
 *             "Validation codes" ({@code REQUIRED},
 *             {@code INVALID_FORMAT}, {@code OUT_OF_RANGE},
 *             {@code TOO_SHORT}, {@code TOO_LONG},
 *             {@code DUPLICATE}, {@code NOT_FOUND},
 *             {@code CONFLICT}, {@code CUSTOM}). The
 *             taxonomy is intentionally small; anything that
 *             doesn't fit lands in {@code CUSTOM} with a
 *             consumer-defined message.
 * @param message the human-readable English message. The
 *                React library renders this when present;
 *                i18n-aware consumers can replace it with
 *                a translated string keyed on {@code code}
 *                + {@code field}.
 */
public record FieldError(String field, String code, String message) {
}
