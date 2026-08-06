package com.archipelago.pagination.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Standalone paginated-table example. Demonstrates the framework's
 * {@code core:spring:pagination} contract end-to-end against a real
 * Postgres database (production-shaped, not H2).
 *
 * <p>Per the team's "same DB in tests and examples as we would in
 * production" direction, the example is configured for PostgreSQL —
 * see {@code application.yml} for the production profile and
 * {@code application-test.yml} for the Testcontainers-based test profile.
 */
@SpringBootApplication
public class ExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExampleApplication.class, args);
    }
}
