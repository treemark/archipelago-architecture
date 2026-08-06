package com.archipelago.core.jpa.testing;

/**
 * Base class alternative to the {@link TestcontainersSupport}
 * annotation, for tests that need shared fixture setup.
 *
 * <p>Most integration tests should use the annotation form:
 *
 * <pre>{@code
 * @TestcontainersSupport
 * class MyEntityIT { ... }
 * }</pre>
 *
 * <p>Reach for this base class when a test needs shared setup that
 * applies to multiple test classes (e.g. a Testcontainers container
 * that's expensive to start once per class). The class is empty by
 * design — subclass it and add the shared {@code @Container}
 * fields.
 *
 * <p>Note: this class does <b>not</b> carry the
 * {@link TestcontainersSupport} meta-annotation. Subclasses that
 * need the auto-config (Testcontainers, Spring Boot, no test-DB
 * replacement) should add {@code @TestcontainersSupport} to their
 * own class declaration alongside {@code extends
 * AbstractTestcontainersIT}.
 */
public abstract class AbstractTestcontainersIT {
    // Intentionally empty. See javadoc.
}
