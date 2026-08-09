package com.archipelago.pagination.example.stubbing;

import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.web.context.support.GenericWebApplicationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Servlet-capable {@link GenericWebApplicationContext} subclass
 * that installs a {@link StubbingListableBeanFactory} in the
 * super constructor. Used by
 * {@code StubbingExampleApplication} (the IDE-boot sanity test
 * for the static OpenAPI spec generator; see
 * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 6) to
 * boot a real Spring Boot service with no DB / Redis / Kafka
 * running.
 *
 * <p>This is a verbatim local copy of the build-plugin's
 * (now-deleted) {@code StubbingServletWebApplicationContext},
 * retained here so the example is self-contained: the IDE-boot
 * experiment doesn't need any cross-project plumbing.
 *
 * <p>The supertype is {@link GenericWebApplicationContext} (not
 * Spring Boot's
 * {@code AnnotationConfigServletWebApplicationContext}) because
 * the latter marks {@code createBeanFactory} as {@code final}.
 * {@code GenericWebApplicationContext} doesn't expose
 * {@code createBeanFactory} at all — it takes the bean factory
 * as a constructor argument, which is the override point this
 * class uses. To preserve the annotation-config behaviour
 * Spring Boot's class adds (registering the
 * {@code ConfigurationClassPostProcessor} so
 * {@code @Component}-annotated classes are discovered), this
 * class calls
 * {@link AnnotationConfigUtils#registerAnnotationConfigProcessors}
 * in its constructor — the same call Spring Boot's class makes.
 */
public class StubbingServletWebApplicationContext
        extends GenericWebApplicationContext {

    private final List<String> realBeanPrefixes;

    /**
     * Creates a new context with the default
     * {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES}.
     */
    public StubbingServletWebApplicationContext() {
        this(List.of());
    }


    /**
     * Creates a new context with an explicit list of
     * additional real-bean prefixes (merged with
     * {@link StubbingListableBeanFactory#DEFAULT_REAL_BEAN_PREFIXES}).
     */
    public StubbingServletWebApplicationContext(
            List<String> additionalRealBeanPrefixes) {
        // Pass the stubbing factory to the super constructor.
        // The factory constructor takes the real-bean whitelist
        // (merged with the consumer's own group here) — the
        // positive list is the source of truth for "must be
        // real." Everything else (DataSource, Redis, Kafka, etc.)
        // is stubbed by the factory's getBean(Class<T>) override.
        super(new StubbingListableBeanFactory(
            mergeWithDefaults(additionalRealBeanPrefixes)));
        this.realBeanPrefixes = mergeWithDefaults(additionalRealBeanPrefixes);
        AnnotationConfigUtils.registerAnnotationConfigProcessors(this);
    }

    private static List<String> mergeWithDefaults(
            List<String> additionalRealBeanPrefixes) {
        List<String> merged = new ArrayList<>(
            StubbingListableBeanFactory.DEFAULT_REAL_BEAN_PREFIXES);
        if (additionalRealBeanPrefixes != null
            && !additionalRealBeanPrefixes.isEmpty()) {
            merged.addAll(additionalRealBeanPrefixes);
        }
        return Collections.unmodifiableList(merged);
    }

    /** Returns the effective real-bean whitelist. */
    public List<String> getRealBeanPrefixes() {
        return realBeanPrefixes;
    }

    @Override
    public String toString() {
        return "StubbingServletWebApplicationContext{realBeanPrefixes="
            + Arrays.toString(realBeanPrefixes.toArray()) + "}";
    }
}
