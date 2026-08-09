package com.archipelago.plugins.spring;

import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * {@link AnnotationConfigWebApplicationContext} subclass used by
 * the static OpenAPI spec generation child JVM. Replaces the
 * default {@link DefaultListableBeanFactory} with a
 * {@link StubbingListableBeanFactory} so that any
 * {@code getBean(Class<T>)} lookup for an unresolvable interface
 * type returns a no-op proxy (see
 * {@link StubbingListableBeanFactory} for the policy).
 *
 * <p>Why this exists: Springdoc 2.x's {@code OpenAPIService.build()}
 * needs the consumer's full Spring Boot autoconfig layer to be live
 * (so {@code mvcConversionService},
 * {@code RequestMappingHandlerMapping}, etc. are registered as
 * real beans), but it also walks the entire bean factory for
 * {@code @RestController}s, {@code @Service}s, and their injected
 * dependencies. Bringing up the consumer's full
 * {@code @SpringBootApplication} would normally try to connect to
 * Postgres, Redis, Kafka, etc. — all of which the build environment
 * doesn't have. The stubbing bean factory short-circuits those
 * lookups so the OpenAPI scan completes cleanly.
 *
 * <p>Usage from the child JVM (see {@code SpringOpenApiMain}):
 * <pre>{@code
 * StubbingWebApplicationContext ctx = new StubbingWebApplicationContext(
 *     Arrays.asList("com.archipelago.pagination.example")
 * );
 * ctx.register(Class.forName(mainClass).asSubclass(Configuration.class));
 * ctx.refresh();
 * }</pre>
 */
public class StubbingWebApplicationContext extends AnnotationConfigWebApplicationContext {

    private final List<String> realBeanPrefixes;

    /**
     * Creates a new context with the default
     * {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES}.
     */
    public StubbingWebApplicationContext() {
        this(null);
    }

    /**
     * Creates a new context with an augmented real-bean whitelist.
     *
     * @param additionalRealBeanPrefixes extra package prefixes to
     *     treat as "real-bean territory" (must be real, never
     *     stubbed). Merged with
     *     {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES}.
     *     Pass {@code null} or an empty list to use the defaults
     *     as-is.
     */
    public StubbingWebApplicationContext(List<String> additionalRealBeanPrefixes) {
        List<String> merged = new ArrayList<>(
            StubbingListableBeanFactory.DEFAULT_REAL_BEAN_PREFIXES);
        if (additionalRealBeanPrefixes != null
            && !additionalRealBeanPrefixes.isEmpty()) {
            merged.addAll(additionalRealBeanPrefixes);
        }
        this.realBeanPrefixes = Collections.unmodifiableList(merged);
    }

    @Override
    protected DefaultListableBeanFactory createBeanFactory() {
        // The parent bean factory (if any) is the bootstrap-singleton
        // factory Spring sets up before our subclassed context is
        // wired. We pass it through to the super-super constructor
        // (DefaultListableBeanFactory(BeanFactory parent)) so that
        // any parent beans remain visible to `getBean` lookups.
        // The factory's defaults (both real-bean and evict
        // prefixes) are sufficient for the static-spec child JVM;
        // the consumer's own group is added via the real-bean
        // whitelist by the SpringOpenApiPlugin's wiring.
        return new StubbingListableBeanFactory(
            realBeanPrefixes,
            StubbingListableBeanFactory.DEFAULT_EVICT_BEAN_PREFIXES);
    }

    /** Returns the effective real-bean whitelist. */
    public List<String> getRealBeanPrefixes() {
        return realBeanPrefixes;
    }

    @Override
    public String toString() {
        return "StubbingWebApplicationContext{realBeanPrefixes="
            + Arrays.toString(realBeanPrefixes.toArray()) + "}";
    }
}
