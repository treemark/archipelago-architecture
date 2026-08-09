package com.archipelago.pagination.example.stubbing;

import org.mockito.Mockito;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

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
 * {@link DefaultListableBeanFactory} subclass that enforces a
 * <b>positive-list</b> bean-instantiation policy. The
 * <b>chokepoint</b> is the {@code createBean(String,
 * RootBeanDefinition, Object[])} override — every bean Spring is
 * about to instantiate flows through it (the autoconfig layer's
 * {@code @Bean} methods, the consumer's {@code @Component}s, the
 * framework's own infrastructure beans, all of them). The
 * factory resolves the bean's target class, checks the
 * real-bean whitelist, and either:
 *
 * <ul>
 *   <li>delegates to {@code super.createBean(...)} for a real
 *       instantiation (when the target class's package is on
 *       the whitelist), OR</li>
 *   <li>returns a stub (when it isn't) — a JDK dynamic proxy
 *       for interface types, a Mockito mock for concrete
 *       classes.</li>
 * </ul>
 *
 * <p>The whitelist is the single source of truth for "must be
 * real." Its default entries are Spring web / Springdoc /
 * Jackson, with the consumer's own group added at boot time
 * via the {@link StubbingServletWebApplicationContext}
 * constructor argument. Everything else — the autoconfig
 * layer's external-service beans, the framework's JPA auditing
 * handler, the consumer's own DataSource / Redis / Kafka
 * integrations — is stubbed.
 *
 * <p><b>Why the chokepoint, not the lookup:</b> Spring's
 * {@code getBean(...)} overrides only fire for
 * <i>unresolvable</i> lookups. The autoconfig layer doesn't
 * produce unresolvable lookups — it registers real
 * {@code RootBeanDefinition}s for its {@code @Bean} methods,
 * and Spring instantiates them normally during
 * {@code preInstantiateSingletons()}. Enforcing the whitelist
 * at {@code createBean(...)} time catches the autoconfig
 * layer's {@code HikariDataSource} / {@code FlywayInitializer}
 * / {@code EntityManagerFactory} beans <i>before</i> they try
 * to talk to real services. The whitelist is the policy; the
 * factory is the mechanism.
 *
 * <p><b>Defense in depth:</b> the factory also overrides
 * {@code getBean(Class<T>)} to stub any unresolvable
 * interface-typed lookup, and a {@code DataSource.class}
 * special case in {@link #stubOrRethrow} ensures Hibernate's
 * startup probe always gets a {@link StubbingDataSource}
 * regardless of whitelist membership. These are safety nets
 * for code paths that bypass {@code createBean(...)} (manual
 * {@code getBean(...)} calls in tests, etc.).
 *
 * <p><b>Concrete-class stubbing:</b> JDK
 * {@code Proxy.newProxyInstance(...)} only works for
 * interfaces. {@code HikariDataSource} is a concrete class, so
 * the factory uses {@code Mockito.mock(Class)} for those.
 * Mockito-inline (or Mockito 5+, which uses the inline
 * mock-maker by default) is required on the runtime
 * classpath.
 */
public class StubbingListableBeanFactory extends DefaultListableBeanFactory {

    private static final Logger log = LoggerFactory.getLogger(StubbingListableBeanFactory.class);

    /**
     * Default real-bean whitelist. A type's package is checked
     * with {@code String.startsWith(prefix)}; matches are
     * "real-bean territory" — the factory delegates to
     * {@code super.createBean(...)} / {@code super.getBean(...)}
     * and the autoconfig layer surfaces real errors for
     * unresolvable lookups rather than silently-stubbed
     * proxies.
     */
    public static final List<String> DEFAULT_REAL_BEAN_PREFIXES = List.of(
        // Spring core framework (BeanFactory, CoreContainer, etc.)
        "org.springframework.beans.",
        "org.springframework.context.",
        "org.springframework.core.",
        "org.springframework.aop.",
        "org.springframework.dao.",
        // Spring data access abstractions (transaction, cache, ORM,
        // JPA, scheduling, validation, expression, scripting, JNDI)
        "org.springframework.cache.",
        "org.springframework.transaction.",
        "org.springframework.orm.",
        "org.springframework.scheduling.",
        "org.springframework.validation.",
        "org.springframework.expression.",
        "org.springframework.scripting.",
        "org.springframework.jndi.",
        // Spring web (servlet, mvc, reactive, cors, http)
        "org.springframework.web.",
        "org.springframework.web.servlet.",
        "org.springframework.web.cors.",
        "org.springframework.boot.autoconfigure.web.",
        "org.springframework.boot.web.",
        "org.springframework.http.",
        "org.springframework.http.converter.",
        // Spring Boot autoconfig layer (the @Configuration / @AutoConfiguration
        // classes themselves). The autoconfig class is registered as a bean by
        // ConfigurationClassPostProcessor and is used as the factory bean for
        // its own @Bean methods; we need the autoconfig class to be a REAL
        // bean (so its @Bean method invocations return real instances, which
        // the chokepoint then stubs at createBean(...) time based on the
        // return type's package). Stubbing the autoconfig class wholesale
        // breaks the @Bean method resolution because Mockito mocks return
        // null for all methods, including the @Bean factory methods, and
        // Spring's BeanFactoryPostProcessor infrastructure can't find the
        // @Bean method's real return type.
        "org.springframework.boot.autoconfigure.",
        "org.springframework.boot.context.",
        // Springdoc + swagger-core
        "org.springdoc.",
        "io.swagger.v3.",
        // Jackson
        "com.fasterxml.jackson.",
        // Session 11: exact-package additions from the hello example's
        // empirical package list. Per the user's directive, these are
        // the *printed* package names verbatim (with trailing dot) —
        // not collapsed wildcards. A wildcard like
        // "org.springframework.data." would let through
        // "org.springframework.data.jpa.*" autoconfig classes that
        // need to be stubbed (their @Bean method return values
        // are stubbed by the chokepoint; the autoconfig classes
        // themselves are already covered by
        // "org.springframework.boot.autoconfigure." above). Each
        // entry below matches exactly the leaf packages the printer
        // surfaced in the hello example's ApplicationContext —
        // verified by the Session 10 diagnostic run.
        "jakarta.servlet.",
        "com.sun.jmx.mbeanserver.",
        "org.springframework.util.",
        "org.springframework.jmx.export.annotation.",
        "org.springframework.data.geo.",
        "org.springframework.data.web.",
        "org.springframework.boot.admin.",
        "org.springframework.boot.availability.",
        "org.springframework.boot.http.client.",
        "org.springframework.boot.jackson.",
        "org.springframework.boot.sql.init.dependency.",
        "org.springframework.boot.ssl.",
        "org.springframework.boot.task.",
        "org.springframework.boot.type.classreading.",
        "org.springframework.boot.validation.beanvalidation."
    );

    /**
     * Package prefixes for autoconfig-layer / external-service
     * classes whose stubbing we want to surface in the log at
     * INFO level (for diagnostic visibility — matches the
     * Session 7 eviction log shape). Not an enforcement
     * mechanism; the whitelist does the enforcement.
     */
    private static final List<String> AUTOCONFIG_LAYER_PREFIXES = List.of(
        "org.springframework.boot.autoconfigure.flyway.",
        "org.springframework.boot.autoconfigure.jdbc.",
        "org.springframework.boot.autoconfigure.orm.jpa.",
        "org.springframework.boot.autoconfigure.data.jpa.",
        "com.archipelago.core.jpa.config.JpaConfiguration",
        "com.zaxxer.hikari.",
        "org.flywaydb.core.",
        "org.apache.tomcat.jdbc."
    );

    private final List<String> realBeanPrefixes;

    /**
     * Creates a new factory with the default real-bean whitelist.
     */
    public StubbingListableBeanFactory() {
        this(DEFAULT_REAL_BEAN_PREFIXES);
    }

    /**
     * Creates a new factory with a custom real-bean prefix list.
     * Each prefix is a package prefix (or exact class name); a
     * type's package is checked with
     * {@code String.startsWith(prefix)}.
     *
     * <p>The caller is expected to include the defaults
     * ({@link #DEFAULT_REAL_BEAN_PREFIXES}) if it wants them;
     * this constructor does not merge. Pass {@code null} or an
     * empty list to skip the defaults.
     */
    public StubbingListableBeanFactory(List<String> realBeanPrefixes) {
        super();
        this.realBeanPrefixes = realBeanPrefixes == null
            ? Collections.emptyList()
            : List.copyOf(realBeanPrefixes);
    }

    // ---------------------------------------------------------------------
    // createBean(String, RootBeanDefinition, Object[]) — the chokepoint
    // ---------------------------------------------------------------------

    /**
     * The enforcement point. Every bean Spring is about to
     * instantiate — autoconfig {@code @Bean} methods,
     * {@code @Component}s, framework infrastructure — flows
     * through here. The factory checks the bean's target class
     * against the real-bean whitelist and either delegates to
     * {@code super.createBean(...)} or returns a stub.
     */
    @Override
    protected Object createBean(String beanName, RootBeanDefinition mbd, Object[] args)
            throws BeanCreationException {
        Class<?> targetClass = resolveTargetClass(mbd, beanName);
        if (targetClass != null
            && !matchesRealBeanPrefix(targetClass)
            && !isFrameworkPostProcessor(targetClass)) {
            log.info("stubbing: {} {}",beanName,targetClass);
            return stubOrCreate(beanName, targetClass);
        }

        log.info("creating: {} {}",beanName,targetClass);
        return super.createBean(beanName, mbd, args);
    }

    /**
     * Resolves the target class for a {@link RootBeanDefinition}.
     * Handles the cases that matter for autoconfig {@code @Bean}
     * methods and {@code @Component} scans:
     *
     * <ul>
     *   <li>Direct {@code beanClass} set on the
     *       {@link RootBeanDefinition} (the {@code @Component}
     *       path).</li>
     *   <li>Factory-method style: {@code factoryBeanName} +
     *       {@code factoryMethodName} (the autoconfig
     *       {@code @Bean} method path). We resolve the factory
     *       bean's class, find the named method, and return
     *       its declared return type.</li>
     * </ul>
     *
     * <p>Returns {@code null} if the target class is
     * unresolvable; the caller delegates to
     * {@code super.createBean(...)} in that case and lets
     * Spring's normal path produce a useful error.
     */
    private Class<?> resolveTargetClass(RootBeanDefinition mbd, String beanName) {
        // Direct beanClass — the @Component / @Service / @RestController
        // / @Repository / @Configuration path. We use hasBeanClass() to
        // avoid the IllegalStateException that getBeanClass() throws
        // when the bean definition is registered factory-method style
        // (e.g. Spring's own internalConfigurationAnnotationProcessor,
        // which is a RootBeanDefinition with no beanClass set because
        // Spring defers class resolution to instantiation time).
        if (mbd.hasBeanClass()) {
            try {
                return mbd.getBeanClass();
            } catch (IllegalStateException ignored) {
                // Defensive: hasBeanClass() said true, but getBeanClass()
                // still threw. Treat as unresolvable.
                return null;
            }
        }
        // factory-method style — the autoconfig @Bean path. Walk the
        // factory bean class hierarchy to find the method's return type.
        // This branch is purely a best-effort optimization for the
        // autoconfig layer's @Bean methods; if anything is unresolvable
        // (factory bean not yet registered, method not found, generic
        // return type erased to Object), we return null and let
        // super.createBean(...) handle the bean.
        String factoryBeanName = mbd.getFactoryBeanName();
        String factoryMethodName = mbd.getFactoryMethodName();
        if (factoryBeanName != null && factoryMethodName != null) {
            try {
                Class<?> factoryBeanClass = getType(factoryBeanName);
                if (factoryBeanClass == null) {
                    return null;
                }
                // Look for a method on the factory bean class (and its
                // superclasses / interfaces) matching the name.
                Method method = findFactoryMethod(factoryBeanClass, factoryMethodName);
                if (method == null) {
                    return null;
                }
                Class<?> returnType = method.getReturnType();
                // If the return type is Object (a generic T that was
                // erased at compile time), we can't determine the
                // concrete class via reflection alone. Return null so
                // the caller delegates to super.createBean(...) and
                // Spring's normal path produces a useful error.
                if (returnType == Object.class) {
                    return null;
                }
                return returnType;
            } catch (Exception e) {
                if (log.isDebugEnabled()) {
                    log.debug("Could not resolve target class for factory method '"
                        + factoryBeanName + "#" + factoryMethodName
                        + "': " + e.getMessage());
                }
                return null;
            }
        }
        // No direct beanClass and no factory-method style — the bean is
        // registered in some other way (e.g. Spring's internal
        // post-processor bean definitions registered by
        // AnnotationConfigUtils.registerAnnotationConfigProcessors).
        // We don't know the target class; defer to super.createBean(...).
        return null;
    }

    /**
     * Walks the factory bean class and its superclasses /
     * interfaces, looking for a no-arg (or matching-args) method
     * with the given name. Returns the first match, or
     * {@code null}.
     */
    private static Method findFactoryMethod(Class<?> factoryBeanClass, String methodName) {
        for (Class<?> klass = factoryBeanClass; klass != null && klass != Object.class;
                klass = klass.getSuperclass()) {
            try {
                for (Method m : klass.getDeclaredMethods()) {
                    if (m.getName().equals(methodName) && m.getParameterCount() == 0) {
                        return m;
                    }
                }
            } catch (SecurityException ignored) {
                // skip
            }
            for (Class<?> iface : klass.getInterfaces()) {
                Method m = findFactoryMethod(iface, methodName);
                if (m != null) {
                    return m;
                }
            }
        }
        return null;
    }

    /**
     * Returns true if the given class is a Spring framework
     * post-processor (or its autoconfig-layer counterpart). We
     * let these through unstubbed because they need to run for
     * {@code @ComponentScan}, {@code @Bean} parsing, and the
     * autoconfig layer's metadata introspection to work. The
     * whitelist already covers the framework's own
     * post-processors (they're in {@code org.springframework.*}).
     * The autoconfig layer doesn't typically register
     * post-processors directly, so this guard is mostly a
     * safety net.
     */
    private static boolean isFrameworkPostProcessor(Class<?> klass) {
        return BeanPostProcessor.class.isAssignableFrom(klass)
            || BeanFactoryPostProcessor.class.isAssignableFrom(klass);
    }

    /**
     * Returns the stub for the given target class. JDK proxy
     * for interfaces, Mockito mock for concrete classes. Logs
     * at INFO level for autoconfig-layer classes (for
     * diagnostic visibility) and at DEBUG level for everything
     * else.
     */
    @SuppressWarnings("unchecked")
    private <T> T stubOrCreate(String beanName, Class<T> targetClass) {
        if (isAutoconfigLayerClass(targetClass)) {
            log.info("StubbingListableBeanFactory: stubbing bean '"
                + beanName + "' (" + targetClass.getName()
                + " — not on real-bean whitelist; autoconfig / external-service class)");
        } else if (log.isDebugEnabled()) {
            log.debug("StubbingListableBeanFactory: stubbing bean '"
                + beanName + "' (" + targetClass.getName() + ")");
        }
        if (targetClass.isInterface()) {
            return stubProxy(targetClass);
        }
        // Concrete class — Mockito mock. The default RETURNS_DEFAULTS
        // answer returns null / 0 / false / empty collections for
        // unstubbed methods, which is the same semantic as the
        // existing defaultFor(...) for JDK proxies.
        return (T) Mockito.mock(targetClass);
    }

    private static boolean isAutoconfigLayerClass(Class<?> klass) {
        Package pkg = klass.getPackage();
        if (pkg == null) {
            return false;
        }
        String pkgName = pkg.getName();
        for (String prefix : AUTOCONFIG_LAYER_PREFIXES) {
            if (pkgName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------
    // getBean(Class<T>) — defense in depth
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

        // Interfaces only. Classes re-throw so consumers get a
        // clear "no real bean + not stubbable" error rather than
        // a silently-stubbed class proxy that may not match the
        // real type's class invariants.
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
    // Proxy creation (interface-typed stubs)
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
     *       {@code null}</li>
     *   <li>Reactor {@code Mono} / {@code Flux} — only available
     *       when reactor-core is on the classpath; detected via
     *       {@code Class.forName}. Returns {@code Mono.empty()} /
     *       {@code Flux.empty()}. If reactor-core is absent, falls
     *       back to {@code null}.</li>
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
     * Returns {@code null} if anything goes wrong.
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
