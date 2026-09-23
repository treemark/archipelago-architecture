package com.archipelago.seashell.example;

import com.archipelago.core.jpa.mockdata.MockDataService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Standalone paginated-table example. Demonstrates the framework's
 * {@code core:spring:pagination} contract end-to-end against a real
 * Postgres database (production-shaped, not H2).
 *
 * <p>Per the team's "same DB in tests and examples as we would in
 * production" direction, the example is configured for PostgreSQL —
 * see {@code application.yml} for the production profile.
 *
 * <p>Data seeding lives in {@link MockDataSeeder} (a separate
 * {@code @Component} with {@code @Profile("!test")}) so the
 * integration tests can opt out of the production seed path without
 * taking the whole {@code @SpringBootApplication} class out of
 * service. {@code @Profile} on a method of an existing bean has no
 * effect — it only conditionally registers a {@code @Bean} method.
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.archipelago.core", "com.archipelago.seashell.example"})
public class SeashellIslandExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(SeashellIslandExampleApplication.class, args);
    }

    @Autowired
    MockDataService mockDataService;

    @PersistenceContext()
    EntityManager em;

    @Autowired
    TransactionTemplate txTemplate;
}
