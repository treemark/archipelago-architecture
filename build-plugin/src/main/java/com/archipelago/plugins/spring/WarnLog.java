package com.archipelago.plugins.spring;

/**
 * Tiny logging shim used by the openapi-static-gen Java helpers
 * ({@link ConsumerClasspathScanner}, {@link ConsumerClosureWalker})
 * to emit WARN messages without taking a hard dependency on
 * SLF4J or Gradle's {@code org.gradle.api.logging.Logger}.
 *
 * <p>The Groovy task wraps its own Gradle logger
 * ({@code org.gradle.api.logging.Logger}) in this interface at
 * the call site; consumers that want to test the Java helpers
 * in isolation can pass a lambda.
 *
 * <p>Inspired by the same minimal-coupling pattern as
 * {@code com.archipelago.plugins.react.ApiClientSupport} —
 * the framework's Java support classes expose a few
 * {@code Consumer<String>}-style hooks rather than dragging
 * SLF4J in as a build-plugin dependency.
 */
@FunctionalInterface
public interface WarnLog {
    /**
     * Emit a WARN-level message. The {@code args} are the
     * positional parameters referenced by the {@code "{}"}
     * placeholders in {@code format} (SLF4J convention; the
     * call site formats them before forwarding to the
     * underlying logger).
     */
    void warn(String format, Object... args);
}
