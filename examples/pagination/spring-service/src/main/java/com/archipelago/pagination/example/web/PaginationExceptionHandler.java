package com.archipelago.pagination.example.web;

import com.archipelago.core.pagination.exception.PaginationValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

/**
 * Maps {@link PaginationValidationException} (thrown by
 * {@code core/spring/pagination}'s {@code PaginationMapper.toPageable}
 * on invalid {@code start} / {@code pageSize}) to an HTTP 400 response.
 *
 * <p>Without this handler, the exception propagates up Spring Boot's
 * default error path and is reported as a 500 — which is the wrong
 * status for a client-side validation failure. The handler is scoped
 * to this example rather than living in {@code core/spring/pagination}
 * because that module is deliberately JPA-agnostic <em>and</em>
 * HTTP-agnostic: the framework's pagination contract is a pure data
 * shape, and the Web-layer translation of an invalid request to a 400
 * is a consumer concern.
 *
 * <p>A future session will introduce a universal error-handling
 * strategy (covering all framework exceptions, not just pagination);
 * this handler will then be folded into that strategy. For now, the
 * minimum surface area needed to make the controller IT's
 * "invalid pageSize returns 400" assertion pass.
 */
@Slf4j
@RestControllerAdvice
public class PaginationExceptionHandler {

    @ExceptionHandler(PaginationValidationException.class)
    public ResponseEntity<Map<String, Object>> handlePaginationValidation(PaginationValidationException ex) {
        log.error(ex.getMessage(),ex);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
            "error", "pagination_validation",
            "message", ex.getMessage(),
            "timestamp", Instant.now().toString()
        ));
    }
}