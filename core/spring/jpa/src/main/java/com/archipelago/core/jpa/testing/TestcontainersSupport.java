package com.archipelago.core.jpa.testing;

import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Composed annotation for JPA integration tests against a real database
 * (via Testcontainers).
 *
 * <p>The lib is intentionally vendor-neutral — it does not declare a
 * specific {@code PostgreSQLContainer} or {@code MySQLContainer}. The
 * consuming test picks the vendor container and the JDBC driver; this
 * annotation bundles the JUnit 5 + Spring Boot + Spring Testcontainers
 * wiring that every such test needs.
 *
 * <p>Usage (Postgres example):
 *
 * <pre>{@code
 * @SpringBootTest
 * @TestcontainersSupport
 * class BeachRepositoryIT {
 *
 *     @Container
 *     @ServiceConnection
 *     static PostgreSQLContainer<?> postgres =
 *         new PostgreSQLContainer<>("postgres:16-alpine");
 *
 *     // ... tests ...
 * }
 * }</pre>
 *
 * <p>The {@code @AutoConfigureTestDatabase(replace = NONE)} is critical
 * — without it, Spring Boot would replace the Testcontainers-provided
 * DataSource with an in-memory H2 instance, defeating the whole
 * "same DB in tests as in production" goal.
 *
 * <p>For services that want a base class instead of an annotation
 * (e.g. for shared fixture setup), use {@link AbstractTestcontainersIT}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
public @interface TestcontainersSupport {
}
