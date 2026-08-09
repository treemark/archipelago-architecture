package com.archpelago.example.hello.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Smoke-test REST controller for the standalone paginated-table
 * example. Exists primarily so the static OpenAPI spec generator
 * (see {@code archipelago.spring-service-openapi} and
 * {@code dev-log/openapi-static-gen-poc-pickup.md}) produces a
 * non-empty {@code paths} block. The real
 * {@code SeaShellController} is a separate follow-up session.
 */
@RestController
@RequestMapping("/api/hello")
@Tag(name = "hello", description = "Smoke-test endpoints for the example BFF")
public class HelloController {

    @GetMapping
    @Operation(summary = "Returns a greeting identifying the service")
    public HelloResponse hello() {
        return new HelloResponse(
            "Hello from the pagination example BFF",
            "examples-pagination-spring-service");
    }

    /** Wire shape of {@link HelloController#hello()}. */
    public record HelloResponse(String message, String service) {
    }
}
