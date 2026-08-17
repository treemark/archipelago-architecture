package com.archielago.openAPI;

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




}
