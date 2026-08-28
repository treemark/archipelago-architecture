package com.archipelago.core.form.web;

import com.archipelago.core.form.exception.FieldError;
import com.archipelago.core.form.exception.FormConflictErrorResponse;
import com.archipelago.core.form.exception.FormErrorResponse;
import com.archipelago.core.form.exception.FormValidationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.hibernate.StaleObjectStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.List;

/**
 * Framework-wide {@code @RestControllerAdvice} that maps the
 * five exception types the form BFFs throw to the two error
 * envelopes the React side expects.
 *
 * <h2>Mappings</h2>
 *
 * <table>
 *   <tr><th>Exception</th><th>Status</th><th>Envelope</th></tr>
 *   <tr>
 *     <td>{@link MethodArgumentNotValidException}</td>
 *     <td>400</td>
 *     <td>{@link FormErrorResponse} (one
 *         {@link FieldError} per Spring field error)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link ConstraintViolationException}</td>
 *     <td>400</td>
 *     <td>{@link FormErrorResponse} (one
 *         {@link FieldError} per
 *         {@link ConstraintViolation})</td>
 *   </tr>
 *   <tr>
 *     <td>{@link FormValidationException}</td>
 *     <td>400</td>
 *     <td>{@link FormErrorResponse} (the
 *         {@link FieldError} list the service
 *         tier built)</td>
 *   </tr>
 *   <tr>
 *     <td>{@link ObjectOptimisticLockingFailureException}</td>
 *     <td>409</td>
 *     <td>{@link FormConflictErrorResponse} (with
 *         {@code currentVersion: null})</td>
 *   </tr>
 *   <tr>
 *     <td>{@link StaleObjectStateException}</td>
 *     <td>409</td>
 *     <td>{@link FormConflictErrorResponse} (the
 *         Hibernate-core counterpart of
 *         {@link ObjectOptimisticLockingFailureException};
 *         mapped separately as a safety net in
 *         case the exception escapes Spring's
 *         translation)</td>
 *   </tr>
 * </table>
 *
 * <h2>Why a single handler, not one per exception type</h2>
 *
 * <p>Every mapping in this class produces the same
 * wire-shape family ({@code error: "form_validation"} or
 * {@code error: "form_conflict"} + {@code message} +
 * {@code timestamp} + the type-specific payload). Splitting
 * them into multiple handlers would scatter the wire
 * contract across files and make a future "add a new
 * envelope type" change touch every handler. One handler,
 * five {@code @ExceptionHandler} methods, one wire
 * contract.
 *
 * <h2>Why this lives in the framework, not the example</h2>
 *
 * <p>The pagination lib keeps its exception handler in the
 * example (see
 * {@code examples/pagination/.../web/PaginationExceptionHandler.java})
 * so the lib stays HTTP-agnostic. The form lib is HTTP-aware
 * from the start: the wire-shape family is part of the
 * framework contract, every consumer is expected to use the
 * same envelopes, and shipping the handler in the lib
 * (auto-discovered by Spring Boot's component scan) means
 * the envelope is uniform across every form BFF in the
 * archipelago.
 */
@RestControllerAdvice
public class FormExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(FormExceptionHandler.class);

    /**
     * The message returned with every 409. The text is
     * intentionally generic — the React side renders it
     * verbatim in a conflict dialog with a "Reload"
     * button. Per-locale wording is the React side's
     * job (translate by the {@code form_conflict} code
     * or by the 409 status).
     */
    private static final String CONFLICT_MESSAGE =
        "This row was changed by another user. Please reload and try again.";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<FormErrorResponse> handleBindingErrors(
            MethodArgumentNotValidException ex) {
        List<FieldError> fieldErrors = new ArrayList<>();
        BindingResult result = ex.getBindingResult();
        result.getFieldErrors().forEach(sfe ->
            fieldErrors.add(new FieldError(
                sfe.getField(),
                translateCode(sfe.getCode()),
                sfe.getDefaultMessage())));
        log.debug("Form binding failed: {} field error(s)", fieldErrors.size());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(FormErrorResponse.of("Form validation failed", fieldErrors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<FormErrorResponse> handleConstraintViolations(
            ConstraintViolationException ex) {
        List<FieldError> fieldErrors = new ArrayList<>();
        for (ConstraintViolation<?> cv : ex.getConstraintViolations()) {
            fieldErrors.add(new FieldError(
                lastPathNode(cv.getPropertyPath().toString()),
                translateCode(cv.getConstraintDescriptor()
                    .getAnnotation()
                    .annotationType()
                    .getSimpleName()),
                cv.getMessage()));
        }
        log.debug("Form constraint violations: {} error(s)", fieldErrors.size());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(FormErrorResponse.of("Form validation failed", fieldErrors));
    }


    @ExceptionHandler(FormValidationException.class)
    public ResponseEntity<FormErrorResponse> handleFormValidation(
            FormValidationException ex) {
        log.debug("Form domain validation failed: {} error(s)",
            ex.getFieldErrors().size());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(FormErrorResponse.of(
                ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<FormConflictErrorResponse> handleOptimisticLock(
            ObjectOptimisticLockingFailureException ex) {
        log.warn("Optimistic locking failure on form submit", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(FormConflictErrorResponse.of(CONFLICT_MESSAGE));
    }

    @ExceptionHandler(StaleObjectStateException.class)
    public ResponseEntity<FormConflictErrorResponse> handleStaleObject(
            StaleObjectStateException ex) {
        // The Hibernate-core counterpart of
        // ObjectOptimisticLockingFailureException. Spring's
        // JpaTransactionManager normally translates this
        // before it reaches the @ExceptionHandler, but we
        // map it explicitly as a safety net — the form
        // work is the first place the framework has a
        // write path that hits the @Version check, and
        // we want the 409 envelope to be the answer
        // regardless of which layer raises the
        // exception.
        log.warn("Stale object state on form submit", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(FormConflictErrorResponse.of(CONFLICT_MESSAGE));
    }

    /**
     * Map a constraint annotation's simple class name (or
     * Spring's {@code code} string) to the framework's
     * validation-code taxonomy. Unknown codes land in
     * {@code CUSTOM}, which the React side renders with
     * the message verbatim (the BFF owns the wording for
     * custom rules).
     */
    private static String translateCode(String annotationName) {
        if (annotationName == null) {
            return "CUSTOM";
        }
        return switch (annotationName) {
            case "NotBlank", "NotNull", "NotEmpty" -> "REQUIRED";
            case "Size" -> "TOO_SHORT";
            case "Min", "Max", "DecimalMin", "DecimalMax" -> "OUT_OF_RANGE";
            case "Pattern", "Email" -> "INVALID_FORMAT";
            case "Past", "Future", "PastOrPresent", "FutureOrPresent" -> "INVALID_FORMAT";
            case "AssertTrue", "AssertFalse" -> "INVALID_FORMAT";
            default -> "CUSTOM";
        };
    }

    /**
     * Extract the field name from a JSR-380 property
     * path. JSR-380 paths look like
     * {@code "createForm.species"} for nested
     * validation; the form DTO is flat in the
     * framework's contract, so the path is either
     * {@code "fieldName"} or
     * {@code "methodArg.fieldName"}. We take the last
     * node either way.
     */
    private static String lastPathNode(String path) {
        int idx = path.lastIndexOf('.');
        return idx < 0 ? path : path.substring(idx + 1);
    }
}

