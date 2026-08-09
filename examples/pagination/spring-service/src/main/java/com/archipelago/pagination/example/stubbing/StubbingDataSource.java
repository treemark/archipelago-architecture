package com.archipelago.pagination.example.stubbing;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Logger;

/**
 * Proxy {@link DataSource} used by the static OpenAPI spec generator
 * (see {@code archipelago.spring-service-openapi}). Hibernate (or
 * any other consumer that asks for a {@code DataSource}) gets this
 * proxy; every {@link DataSource#getConnection()} call returns a
 * {@link StubbingConnection} whose {@code isValid(int)} returns
 * {@code false}. That is enough for Hibernate to skip its startup
 * validation and move on without touching a real database.
 *
 * <p>Working methods:
 * <ul>
 *   <li>{@link DataSource#getConnection()} — returns a fresh
 *       {@link StubbingConnection}.</li>
 *   <li>{@link DataSource#getConnection(String, String)} — returns
 *       a fresh {@link StubbingConnection} (credentials are ignored).</li>
 *   <li>{@link DataSource#getLoginTimeout()} — returns {@code 0}.</li>
 *   <li>{@link DataSource#setLoginTimeout(int)} — no-op.</li>
 *   <li>{@link DataSource#getLogWriter()} — returns {@code null}.</li>
 *   <li>{@link DataSource#setLogWriter(java.io.PrintWriter)} — no-op.</li>
 *   <li>{@link DataSource#isWrapperFor(Class)} — returns {@code true}
 *       only when asked about {@link DataSource} itself (we are
 *       a {@code DataSource}, after all).</li>
 *   <li>{@link DataSource#unwrap(Class)} — returns {@code this}.</li>
 *   <li>{@link DataSource#getParentLogger()} — returns
 *       {@link Logger#getGlobal()} (some JDBC code paths demand
 *       a non-null logger).</li>
 * </ul>
 *
 * <p>Every other method throws {@link SQLException} via
 * {@link UnsupportedOperationException} for clarity. Springdoc
 * does not invoke any of these methods during spec generation,
 * so the proxy's stub behavior is unreachable in practice.
 */
public final class StubbingDataSource {

    private StubbingDataSource() {
        // factory class
    }

    /**
     * Returns a fresh {@link DataSource} proxy with the semantics
     * described in the class Javadoc.
     */
    public static DataSource create() {
        InvocationHandler handler = new StubbingHandler();
        return (DataSource) Proxy.newProxyInstance(
            StubbingDataSource.class.getClassLoader(),
            new Class<?>[]{DataSource.class},
            handler);
    }

    private static final class StubbingHandler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            switch (name) {
                case "getConnection":
                    return StubbingConnection.create();
                case "getLoginTimeout":
                    return 0;
                case "setLoginTimeout":
                    return null;
                case "getLogWriter":
                    return null;
                case "setLogWriter":
                    return null;
                case "isWrapperFor":
                    return args != null && args.length == 1
                        && args[0] == DataSource.class;
                case "unwrap":
                    // Safe per the isWrapperFor contract above.
                    return proxy;
                case "getParentLogger":
                    return Logger.getGlobal();
                case "toString":
                    return "StubbingDataSource";
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                default:
                    throw new UnsupportedOperationException(
                        "StubbingDataSource." + name + " is not implemented "
                        + "for static OpenAPI spec generation. The proxy is "
                        + "only safe to use as a placeholder for bean-wiring "
                        + "lookups; methods are never actually invoked by "
                        + "the static spec generator.");
            }
        }
    }
}
