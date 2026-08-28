package com.archipelago.core.form.exception;

import java.util.List;

/**
 * Thrown by the BFF's service tier when a form submission
 * fails validation. The framework's
 * {@code FormExceptionHandler} maps this exception to a
 * {@code 400 Bad Request} response with a
 * {@link FormErrorResponse} body.
 *
 * <p>Carrying the {@link FieldError} list on the exception
 * (rather than letting Spring's
 * {@code MethodArgumentNotValidException} propagate up)
 * gives the BFF's service tier an explicit way to surface
 * domain-rule violations that the Jakarta Bean Validation
 * annotations can't express. The standard flow for a CRUD
 * endpoint is:
 *
 * <ol>
 *   <li>Spring binds the request body via
 *       {@code @Valid @RequestBody} and runs the Jakarta
 *       annotations ({@code @NotBlank}, {@code @Size}, etc.).
 *       A binding failure becomes
 *       {@code MethodArgumentNotValidException}; the
 *       {@code FormExceptionHandler} maps that to a
 *       {@code FormErrorResponse} with one {@link FieldError}
 *       per binding error. The handler picks the
 *       {@code code} based on the annotation type
 *       ({@code @NotBlank} → {@code REQUIRED},
 *       {@code @Size} → {@code TOO_SHORT} or {@code TOO_LONG},
 *       etc.).</li>
 *   <li>If Jakarta validation passes but a domain rule
 *       (e.g. "a shell's species must be unique within its
 *       beach") fires, the service throws
 *       {@link FormValidationException} directly with a
 *       hand-built {@code FieldError} list. Same envelope,
 *       same 400 status.</li>
 * </ol>
 *
 * <p>The live-validate endpoint
 * ({@code POST /api/<resource>/validate}) uses the
 * same exception type, but the BFF's
 * {@code FormExceptionHandler} does not need a special path —
 * the live intent header just changes which Jakarta groups
 * fire (see {@code core/spring/form/README.md} "Live vs.
 * submit intent"). The wire response is the same
 * {@code 400 + FormErrorResponse} envelope either way.
 */
public class FormValidationException extends RuntimeException {

    private final List<FieldError> fieldErrors;

    public FormValidationException(List<FieldError> fieldErrors) {
        super(fieldErrors.isEmpty()
            ? "Form validation failed"
            : "Form validation failed: " + fieldErrors.get(0).field()
                + " (" + fieldErrors.get(0).code() + ")");
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public List<FieldError> getFieldErrors() {
        return fieldErrors;
    }
}
