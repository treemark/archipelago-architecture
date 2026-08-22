package com.archipelago.openAPI;

import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

/**
 * Servlet-capable {@link GenericWebApplicationContext} subclass
 * that installs a {@link StubbingListableBeanFactory} in the
 * super constructor. Used by
 * {@code StubbingOpenApiApplication} (the IDE-boot sanity test
 * for the static OpenAPI spec generator; see
 * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 6) to
 * boot a real Spring Boot service on 8080 with no DB / Redis /
 * Kafka running.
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
 *
 * <p>Without the constructor-body calls, the implicit
 * no-arg {@code GenericWebApplicationContext()} super
 * constructor builds a default {@code DefaultListableBeanFactory}
 * and registers no {@code ConfigurationClassPostProcessor}, so
 * {@code @ComponentScan} never runs, Spring Boot's
 * {@code WebServerApplicationContext} is never asked to start
 * a servlet container, and {@code main(...)} returns with no
 * non-daemon threads — the JVM exits within ~1s. Session 12
 * (see {@code dev-log/openapi-hello-base-approach.md}) fixed
 * exactly that.
 *
 * <p>The {@code MockServletContext} binding is the second
 * piece of the boot puzzle: a plain
 * {@code GenericWebApplicationContext} ships without a
 * {@code ServletContext}, so Spring MVC's
 * {@code WebMvcConfigurationSupport.resourceHandlerMapping}
 * factory method asserts and throws "No ServletContext set"
 * during {@code ctx.refresh()}. The
 * {@code org.springframework:spring-test} {@code runtimeOnly}
 * dep in this module's {@code build.gradle} brings
 * {@code MockServletContext} onto the classpath; we never
 * start a real servlet container — the mock is just enough to
 * satisfy the MVC autoconfig's contract. (Same workaround the
 * build-plugin's static-spec child JVM uses; see
 * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 2,
 * blocker #4.)
 *
 * <p>The local {@link StubbingListableBeanFactory} in this
 * module is a no-op placeholder (per the Session 12 "leave as
 * is" decision: the openAPI-service has no JPA / Hikari /
 * Flyway / Redis / Kafka on its classpath, so the
 * {@code createBean(...)} chokepoint has nothing to suppress).
 * The no-arg factory constructor is the right call here.
 */
public class StubbingServletWebApplicationContext
        extends GenericWebApplicationContext {

    public StubbingServletWebApplicationContext() {
        // Pass the no-arg stubbing factory to the super
        // constructor. The local factory is a placeholder
        // pass-through DefaultListableBeanFactory; the
        // chokepoint / whitelist machinery lives in the
        // pagination example's copy and the build-plugin's
        // copy, neither of which this example needs.
        super(new StubbingListableBeanFactory());
        // Register the annotation-config post-processors
        // (ConfigurationClassPostProcessor, AutowiredAnnotationBeanPostProcessor,
        // etc.) so @ComponentScan, @Configuration, @Autowired,
        // etc. all work. This is the same call
        // AnnotationConfigServletWebApplicationContext makes
        // in production.
        AnnotationConfigUtils.registerAnnotationConfigProcessors(this);
        // Bind a no-op ServletContext so Spring MVC's
        // WebMvcConfigurationSupport.resourceHandlerMapping
        // factory method (which asserts getServletContext() !=
        // null) doesn't fail. MockServletContext comes from
        // spring-test, which the build.gradle's runtimeOnly
        // dep puts on this module's runtime classpath.
        // MockServletContext is sufficient for the IDE-boot
        // sanity test: we never start a real servlet container
        // and the MVC autoconfig only reads from this contract.
        setServletContext(new MockServletContext());
    }
}
