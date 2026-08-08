package com.archipelago.plugins.spring;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * {@link DefaultListableBeanFactory} subclass used by the static
 * OpenAPI spec generator (see {@code archipelago.spring-service-openapi}).
 * It returns a no-op {@link Proxy}-backed bean for any
 * {@code getBean(Class<T>)} lookup that:
 *
 * <ol>
 *   <li>is not satisfied by Spring's normal bean registry (the
 *       autoconfig layer has had a chance to register its beans
 *       — anything it wanted to register is already there), AND</li>
 *   <li>the requested type is an interface (we don't fake
 *       class-typed beans; see
 *       {@code dev-log/openapi-static-gen-poc-pickup.md} Q1), AND</li>
 *   <li>the requested type's package prefix is NOT on the
 *       real-bean whitelist (a deny-by-default for stubbing;
 *       see {@code dev-log/openapi-static-gen-poc-pickup.md}
 *       Q3' for the resolved design).</li>
 * </ol>
 *
 * <p>The whitelist is the set of "must be real" package prefixes.
 * Anything on the whitelist that cannot be resolved is
 * re-thrown as a {@link NoSuchBeanDefinitionException} so the
 * autoconfig layer surfaces a real error (e.g. "I expected
 * mvcConversionService to be registered and it isn't" rather
 * than "I silently stubbed it and the OpenAPI spec is missing
 * the @RequestMapping scan output").
 *
 * <p>The proxy's invocation handler returns
 * {@link #defaultFor(Class)} for every method's return type —
 * see that method for the per-type semantics. The
 * {@link StubbingDataSource} proxy is the special case for
 * {@link DataSource} so that Hibernate's
 * {@code DataSource.getConnection()} probe sees
 * {@code isValid() == false} and skips validation.
 */
public class StubbingListableBeanFactory extends DefaultListableBeanFactory {

    /** Default real-bean whitelist. See class Javadoc. */
    public static final List<String> DEFAULT_REAL_BEAN_PREFIXES = List.of(
        // Spring web (servlet, mvc, reactive, cors, http)
        "org.springframework.web.",
        "org.springframework.web.servlet.",
        "org.springframework.web.cors.",
        "org.springframework.boot.autoconfigure.web.",
        "org.springframework.boot.web.",
        "org.springframework.http.",
        "org.springframework.http.converter.",
        // Springdoc + swagger-core
        "org.springdoc.",
        "io.swagger.v3.",
        // Jackson
        "com.fasterxml.jackson."
    );

    private final List<String> realBeanPrefixes;

    /**
     * Creates a new factory with the default real-bean whitelist
     * ({@link #DEFAULT_REAL_BEAN_PREFIXES}).
     */
    public StubbingListableBeanFactory() {
        this(DEFAULT_REAL_BEAN_PREFIXES);
    }

    /**
     * Creates a new factory with a custom real-bean whitelist.
     * Each prefix is a package prefix; a type's package is checked
     * with {@code String.startsWith(prefix)}.
     *
     * <p>The caller is expected to include the defaults
     * ({@link #DEFAULT_REAL_BEAN_PREFIXES}) if it wants them;
     * this constructor does not merge.
     */
    public StubbingListableBeanFactory(List<String> realBeanPrefixes) {
        super();
        this.realBeanPrefixes = realBeanPrefixes == null
            ? Collections.emptyList()
            : List.copyOf(realBeanPrefixes);
    }

    // ---------------------------------------------------------------------
    // getBean(Class<T>) — the primary entry point
    // ---------------------------------------------------------------------

    @Override
    public <T> T getBean(Class<T> requiredType) throws BeansException {
        try {
            return super.getBean(requiredType);
        } catch (NoSuchBeanDefinitionException e) {
            return stubOrRethrow(requiredType, e);
        }
    }

    @Override
    public <T> T getBean(Class<T> requiredType, Object... args) throws BeansException {
        try {
            return super.getBean(requiredType, args);
        } catch (NoSuchBeanDefinitionException e) {
            return stubOrRethrow(requiredType, e);
        }
    }

    /**
     * Decide whether to stub the requested type or re-throw the
     * {@link NoSuchBeanDefinitionException}. Returns the stub proxy
     * if the type passes the whitelist + interface checks; re-throws
     * otherwise.
     */
    @SuppressWarnings("unchecked")
    private <T> T stubOrRethrow(Class<T> requiredType, NoSuchBeanDefinitionException original) {
        // Special case: DataSource always returns a StubbingDataSource
        // (regardless of whitelist) so Hibernate's startup validation
        // can probe it and get isValid()==false. This must come
        // BEFORE the whitelist check, because javax.sql.DataSource's
        // package (javax.sql) isn't on the whitelist but we want
        // the stub to fire.
        if (DataSource.class.isAssignableFrom(requiredType)) {
            return (T) StubbingDataSource.create();
        }

        // Real-bean territory: do NOT stub, re-throw.
        if (matchesRealBeanPrefix(requiredType)) {
            throw original;
        }

        // Interfaces only in phase 1. Classes re-throw so consumers
        // get a clear "no real bean + not stubbable" error rather
        // than a silently-stubbed class proxy that may not match
        // the real type's class invariants.
        if (!requiredType.isInterface()) {
            throw original;
        }

        return (T) stubProxy(requiredType);
    }

    /**
     * Returns true if the requested type's package is on the
     * real-bean whitelist. JDK types (package {@code java.*} or
     * {@code javax.*}) are NOT considered real-bean territory by
     * default — they fall through to the interface-stub path.
     */
    private boolean matchesRealBeanPrefix(Class<?> type) {
        Package pkg = type.getPackage();
        if (pkg == null) {
            return false;
        }
        String pkgName = pkg.getName();
        for (String prefix : realBeanPrefixes) {
            if (pkgName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------
    // Proxy creation
    // ---------------------------------------------------------------------

    /**
     * Returns a JDK dynamic proxy for the given interface type
     * whose every method returns {@link #defaultFor(Class)}.
     */
    private static <T> T stubProxy(Class<T> interfaceType) {
        InvocationHandler handler = new StubbingInvocationHandler();
        Object proxy = Proxy.newProxyInstance(
            StubbingListableBeanFactory.class.getClassLoader(),
            new Class<?>[]{interfaceType},
            handler);
        return interfaceType.cast(proxy);
    }

    /**
     * Picks a sensible "default" value for the given return type,
     * so that the proxy's methods don't crash when invoked. The
     * rules:
     *
     * <ul>
     *   <li>{@code void} → {@code null} (ignored by caller)</li>
     *   <li>primitives → {@code 0}, {@code 0L}, {@code 0.0},
     *       {@code false}, {@code '\0'}</li>
     *   <li>{@link Optional} → {@link Optional#empty()}</li>
     *   <li>{@link Collection}, {@link Iterable}, {@link List} →
     *       {@link Collections#emptyList()}</li>
     *   <li>{@link Set} → {@link Collections#emptySet()}</li>
     *   <li>{@link Map} → {@link Collections#emptyMap()}</li>
     *   <li>{@link Stream} → {@link Stream#empty()}</li>
     *   <li>{@link CompletableFuture} → completed-future with
     *       {@code null} (the value is never observed because
     *       Springdoc doesn't invoke these methods)</li>
     *   <li>Reactor {@code Mono} / {@code Flux} — only available
     *       when reactor-core is on the classpath; detected via
     *       {@code Class.forName}. Returns {@code Mono.empty()} /
     *       {@code Flux.empty()}. If reactor-core is absent, falls
     *       back to {@code null} (and the method's caller
     *       — Springdoc — will not be using reactor types
     *       anyway).</li>
     *   <li>any other interface → a nested proxy of that interface
     *       (recursive stubbing)</li>
     *   <li>any other class (e.g. {@link String}, boxed primitives)
     *       → {@code null}</li>
     * </ul>
     */
    static Object defaultFor(Class<?> returnType) {
        if (returnType == void.class || returnType == Void.class) {
            return null;
        }
        if (returnType.isPrimitive()) {
            if (returnType == boolean.class) return Boolean.FALSE;
            if (returnType == byte.class)    return (byte) 0;
            if (returnType == short.class)   return (short) 0;
            if (returnType == int.class)     return 0;
            if (returnType == long.class)    return 0L;
            if (returnType == float.class)   return 0.0f;
            if (returnType == double.class)  return 0.0d;
            if (returnType == char.class)    return '\0';
        }
        if (returnType == Optional.class) {
            return Optional.empty();
        }
        if (returnType == List.class
            || returnType == Collection.class
            || returnType == Iterable.class) {
            return Collections.emptyList();
        }
        if (returnType == Set.class) {
            return Collections.emptySet();
        }
        if (returnType == Map.class) {
            return Collections.emptyMap();
        }
        if (returnType == Stream.class) {
            return Stream.empty();
        }
        if (returnType == CompletableFuture.class) {
            return CompletableFuture.completedFuture(null);
        }
        // Reactor types — only when reactor-core is on the classpath.
        if (tryReactive("reactor.core.publisher.Mono", returnType)) {
            return invokeStaticFactory("reactor.core.publisher.Mono", "empty");
        }
        if (tryReactive("reactor.core.publisher.Flux", returnType)) {
            return invokeStaticFactory("reactor.core.publisher.Flux", "empty");
        }
        // Nested proxy: any other interface gets a recursive stub.
        if (returnType.isInterface()) {
            return stubProxy(returnType);
        }
        // Concrete class (e.g. String, Integer) — return null.
        // Springdoc never invokes these methods, so null is safe.
        return null;
    }

    /**
     * True if the given return type is the named reactor class.
     * Uses {@code Class.forName} so this code stays compilable
     * without a hard reactor-core compile-time dependency.
     */
    private static boolean tryReactive(String fqcn, Class<?> returnType) {
        try {
            Class<?> reactive = Class.forName(fqcn);
            return reactive.isAssignableFrom(returnType);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Reflectively invokes the no-arg static factory method
     * (e.g. {@code Mono.empty()}) for the named reactor class.
     * Returns {@code null} if anything goes wrong — the caller
     * is Springdoc, which doesn't actually invoke these methods
     * during spec generation.
     */
    private static Object invokeStaticFactory(String fqcn, String methodName) {
        try {
            Class<?> klass = Class.forName(fqcn);
            Method m = klass.getMethod(methodName);
            return m.invoke(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /**
     * Invocation handler that returns {@link #defaultFor(Class)}
     * for every method's return type. Object methods
     * ({@code toString}, {@code hashCode}, {@code equals}) get
     * sensible default implementations.
     */
    private static final class StubbingInvocationHandler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("toString".equals(name)) {
                return "StubbingProxy<" + method.getDeclaringClass().getName() + ">";
            }
            if ("hashCode".equals(name)) {
                return System.identityHashCode(proxy);
            }
            if ("equals".equals(name)) {
                return proxy == (args == null ? null : args[0]);
            }
            return defaultFor(method.getReturnType());
        }
    }

    // ---------------------------------------------------------------------
    // Diagnostics
    // ---------------------------------------------------------------------

    /** Returns the package prefixes considered "real-bean territory". */
    public List<String> getRealBeanPrefixes() {
        return realBeanPrefixes;
    }

    @Override
    public String toString() {
        return "StubbingListableBeanFactory{realBeanPrefixes="
            + Arrays.toString(realBeanPrefixes.toArray()) + "}";
    }
}
