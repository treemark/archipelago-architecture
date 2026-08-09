package com.archipelago.pagination.example.stubbing;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;

/**
 * Proxy {@link Connection} used by the static OpenAPI spec generator
 * (see {@code archipelago.spring-service-openapi}). Hibernate's
 * startup validation calls {@link Connection#isValid(int)} to decide
 * whether to skip a schema check; this proxy returns {@code false}
 * so Hibernate moves on without trying to talk to a real database.
 *
 * <p>Working methods:
 * <ul>
 *   <li>{@link Connection#close()} — no-op, idempotent.</li>
 *   <li>{@link Connection#isClosed()} — returns {@code true} (we
 *       present as already-closed so callers don't try to use us).</li>
 *   <li>{@link Connection#isValid(int)} — returns {@code false}.</li>
 * </ul>
 *
 * <p>Every other method throws {@link UnsupportedOperationException}.
 * Springdoc only reads method signatures and annotations from
 * the context it walks; it never invokes these methods, so the
 * thrown exceptions are unreachable in practice.
 */
public final class StubbingConnection {

    private StubbingConnection() {
        // factory class
    }

    /**
     * Returns a fresh {@link Connection} proxy with the semantics
     * described in the class Javadoc.
     */
    public static Connection create() {
        InvocationHandler handler = new StubbingHandler();
        return (Connection) Proxy.newProxyInstance(
            StubbingConnection.class.getClassLoader(),
            new Class<?>[]{Connection.class},
            handler);
    }

    private static final class StubbingHandler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            switch (name) {
                case "close":
                    // no-op; idempotent
                    return null;
                case "isClosed":
                    return Boolean.TRUE;
                case "isValid":
                    // Hibernate's startup probe — return false so it skips.
                    return Boolean.FALSE;
                case "toString":
                    return "StubbingConnection";
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                default:
                    throw new UnsupportedOperationException(
                        "StubbingConnection." + name + " is not implemented "
                        + "for static OpenAPI spec generation. The proxy is "
                        + "only safe to use as a placeholder for bean-wiring "
                        + "lookups; methods are never actually invoked by "
                        + "the static spec generator.");
            }
        }
    }
}
