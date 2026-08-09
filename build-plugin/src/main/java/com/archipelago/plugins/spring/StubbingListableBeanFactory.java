package com.archipelago.plugins.spring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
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
 * {@link DefaultListableBeanFactory} subclass used by the static
 * OpenAPI spec generator and the IDE-boot sanity test (see
 * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 7).
 *
 * <p>Two layers of defense:
 *
 * <ol>
 *   <li><b>Eviction pass</b> (the primary defense). Before any
 *       singleton is instantiated, an internal
 *       {@link EvictingPostProcessor} walks the registry and
 *       {@link BeanDefinitionRegistry#removeBeanDefinition(String)
 *       removes} the bean definitions of all known external-service
 *       autoconfig classes (Hikari, Flyway, Hibernate JPA, our
 *       framework's own {@code JpaConfiguration}, etc.) and the
 *       well-known external-service-implementation classes
 *       (Hikari's connection pool, Flyway's migrator, etc.). The
 *       Spring Boot autoconfig classes register themselves as
 *       beans during the autoconfig-import phase, then have their
 *       {@code @Bean} methods invoked during
 *       {@code finishBeanFactoryInitialization}. If the eviction
 *       pass removes the autoconfig class's bean definition first,
 *       the autoconfig class is never instantiated and no
 *       {@code @Bean} methods run. The result: no
 *       {@code HikariDataSource} is created, no
 *       {@code FlywayInitializer} opens a JDBC connection, no
 *       {@code EntityManagerFactory} wires the JPA auditing
 *       handler. The autoconfig-import phase still runs (so the
 *       {@code @Conditional} annotations are evaluated and
 *       Springdoc + Spring MVC autoconfig fires normally); only
 *       the external-service beans are removed.</li>
 *   <li><b>Stubbing branch</b> (defense in depth). The
 *       {@code getBean(Class<T>)} override returns a no-op proxy for
 *       any unresolvable interface-type lookup. This catches the
 *       edge cases: an autoconfig class we didn't anticipate, a
 *       {@code registerSingleton(...)} call that bypassed the
 *       registry, or a {@code @ConditionalOnMissingBean}-driven
 *       lookup that fires after the eviction pass.</li>
 * </ol>
 *
 * <p>Eviction is keyed by class-name prefix. The list is small
 * and auditable; if a future Spring Boot version adds a new
 * external-service autoconfig, the next IDE-boot session will
 * fail with a clear stack trace and the prefix is added to the
 * list. This is the same auditability story as the existing
 * real-bean whitelist.
 */
public class StubbingListableBeanFactory extends DefaultListableBeanFactory {

    private static final Logger log = LoggerFactory.getLogger(StubbingListableBeanFactory.class);

    /**
     * Default set of class-name prefixes whose bean definitions
     * should be evicted by the {@link EvictingPostProcessor}.
     * These are the Spring Boot autoconfig classes that produce
     * external-service beans (DataSource, Flyway, JPA, etc.) and
     * the framework's own JPA autoconfig.
     */
    public static final List<String> DEFAULT_EVICT_BEAN_PREFIXES = List.of(
        "org.springframework.boot.autoconfigure.flyway.",
        "org.springframework.boot.autoconfigure.jdbc.",
        "org.springframework.boot.autoconfigure.orm.jpa.",
        "org.springframework.boot.autoconfigure.data.jpa.",
        "com.archipelago.core.jpa.config.JpaConfiguration",
        "com.zaxxer.hikari.",
        "org.flywaydb.core.",
        "org.apache.tomcat.jdbc."
    );

    /** Default real-bean whitelist. */
    public static final List<String> DEFAULT_REAL_BEAN_PREFIXES = List.of(
        "org.springframework.web.",
        "org.springframework.web.servlet.",
        "org.springframework.web.cors.",
        "org.springframework.boot.autoconfigure.web.",
        "org.springframework.boot.web.",
        "org.springframework.http.",
        "org.springframework.http.converter.",
        "org.springdoc.",
        "io.swagger.v3.",
        "com.fasterxml.jackson."
    );

    private final List<String> realBeanPrefixes;
    private final List<String> evictBeanPrefixes;

    public StubbingListableBeanFactory() {
        this(DEFAULT_REAL_BEAN_PREFIXES, DEFAULT_EVICT_BEAN_PREFIXES);
    }

    public StubbingListableBeanFactory(List<String> realBeanPrefixes,
                                     List<String> evictBeanPrefixes) {
        super();
        this.realBeanPrefixes = realBeanPrefixes == null
            ? Collections.emptyList()
            : List.copyOf(realBeanPrefixes);
        this.evictBeanPrefixes = evictBeanPrefixes == null
            ? Collections.emptyList()
            : List.copyOf(evictBeanPrefixes);

        // Register the evicting post-processor as a static bean on
        // ourselves. The ApplicationContext's
        // PostProcessorRegistrationDelegate iterates all bean factories
        // in the hierarchy looking for BeanDefinitionRegistryPostProcessor
        // beans; this one is found and fired during
        // AbstractApplicationContext.invokeBeanFactoryPostProcessors —
        // BEFORE any singleton is instantiated.
        RootBeanDefinition def = new RootBeanDefinition(EvictingPostProcessor.class);
        def.setRole(BeanDefinition.ROLE_INFRASTRUCTURE);
        def.getConstructorArgumentValues().addIndexedArgumentValue(0, evictBeanPrefixes);
        ((BeanDefinitionRegistry) this).registerBeanDefinition(
            "stubbingEvictingPostProcessor", def);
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

    @SuppressWarnings("unchecked")
    private <T> T stubOrRethrow(Class<T> requiredType, NoSuchBeanDefinitionException original) {
        if (DataSource.class.isAssignableFrom(requiredType)) {
            return (T) StubbingDataSource.create();
        }
        if (matchesRealBeanPrefix(requiredType)) {
            throw original;
        }
        if (!requiredType.isInterface()) {
            throw original;
        }
        return (T) stubProxy(requiredType);
    }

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

    private static <T> T stubProxy(Class<T> interfaceType) {
        InvocationHandler handler = new StubbingInvocationHandler();
        Object proxy = Proxy.newProxyInstance(
            StubbingListableBeanFactory.class.getClassLoader(),
            new Class<?>[]{interfaceType},
            handler);
        return interfaceType.cast(proxy);
    }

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
        if (tryReactive("reactor.core.publisher.Mono", returnType)) {
            return invokeStaticFactory("reactor.core.publisher.Mono", "empty");
        }
        if (tryReactive("reactor.core.publisher.Flux", returnType)) {
            return invokeStaticFactory("reactor.core.publisher.Flux", "empty");
        }
        if (returnType.isInterface()) {
            return stubProxy(returnType);
        }
        return null;
    }

    private static boolean tryReactive(String fqcn, Class<?> returnType) {
        try {
            Class<?> reactive = Class.forName(fqcn);
            return reactive.isAssignableFrom(returnType);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static Object invokeStaticFactory(String fqcn, String methodName) {
        try {
            Class<?> klass = Class.forName(fqcn);
            Method m = klass.getMethod(methodName);
            return m.invoke(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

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
    // Eviction — BeanDefinitionRegistryPostProcessor
    // ---------------------------------------------------------------------

    public static final class EvictingPostProcessor
            implements BeanDefinitionRegistryPostProcessor {

        private final List<String> evictBeanPrefixes;

        public EvictingPostProcessor(List<String> evictBeanPrefixes) {
            this.evictBeanPrefixes = evictBeanPrefixes == null
                ? Collections.emptyList()
                : List.copyOf(evictBeanPrefixes);
        }

        @Override
        public void postProcessBeanDefinitionRegistry(
                BeanDefinitionRegistry registry) {
            String[] names = registry.getBeanDefinitionNames();
            for (String name : names) {
                if (shouldEvict(registry, name)) {
                    log.info("StubbingListableBeanFactory: evicting bean "
                        + "'{}' (autoconfig / external-service class)", name);
                    registry.removeBeanDefinition(name);
                }
            }
        }

        @Override
        public void postProcessBeanFactory(
                org.springframework.beans.factory.config.ConfigurableListableBeanFactory beanFactory) {
            // No-op; the work happens in the registry phase.
        }

        private boolean shouldEvict(BeanDefinitionRegistry registry, String name) {
            BeanDefinition def;
            try {
                def = registry.getBeanDefinition(name);
            } catch (NoSuchBeanDefinitionException ignored) {
                return false;
            }
            String className = def.getBeanClassName();
            if (className == null) {
                return false;
            }
            for (String prefix : evictBeanPrefixes) {
                if (className.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // Diagnostics
    // ---------------------------------------------------------------------

    public List<String> getRealBeanPrefixes() {
        return realBeanPrefixes;
    }

    public List<String> getEvictBeanPrefixes() {
        return evictBeanPrefixes;
    }

    @Override
    public String toString() {
        return "StubbingListableBeanFactory{realBeanPrefixes="
            + Arrays.toString(realBeanPrefixes.toArray())
            + ", evictBeanPrefixes="
            + Arrays.toString(evictBeanPrefixes.toArray()) + "}";
    }
}
