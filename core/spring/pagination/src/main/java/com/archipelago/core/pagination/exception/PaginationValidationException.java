package com.archipelago.core.pagination.exception;

/**
 * Thrown when a {@link com.archipelago.core.pagination.model.PaginationRequest}
 * carries invalid pagination parameters (negative {@code start}, non-positive
 * {@code pageSize}, etc.).
 *
 * <p>Treated as a runtime contract violation by callers — the mapper refuses
 * to produce a {@link org.springframework.data.domain.Pageable} from an
 * invalid request so the error surfaces at the boundary (typically a Spring
 * MVC {@code @ControllerAdvice} or a {@code @PostMapping} handler) rather
 * than being masked by an empty page result.
 */
public class PaginationValidationException extends RuntimeException {

    public PaginationValidationException(String message) {
        super(message);
    }
}
