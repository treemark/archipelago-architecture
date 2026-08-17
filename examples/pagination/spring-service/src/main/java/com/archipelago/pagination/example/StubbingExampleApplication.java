package com.archipelago.pagination.example;

import com.archipelago.pagination.example.stubbing.StubbingServletWebApplicationContext;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.List;

/**
 * Sanity-test boot of the pagination example with the
 * {@code StubbingListableBeanFactory} installed in place of
 * the default {@code DefaultListableBeanFactory}.
 *
 * <p>This is the IDE-boot arm of the diagnostic experiment in
 * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 6.
 * Run this {@code main(...)} directly (e.g. from the IDE with
 * the run-config targeting this class) and the resulting
 * Spring Boot service should boot cleanly even with no
 * Postgres / Redis / Kafka running — the stubbing factory
 * short-circuits the autoconfig layer's external-service
 * lookups, the {@code StubbingDataSource} returns a
 * {@code Connection} proxy whose {@code isValid()} returns
 * {@code false}, and Flyway / Hibernate skip their connection
 * probes.
 *
 * <p>The consumer's own group
 * ({@code com.archipelago.pagination.example.}) is added to
 * the stubbing factory's real-bean whitelist via the
 * {@code StubbingServletWebApplicationContext} constructor
 * argument so the example's
 * {@code @RestController} / {@code @Service} classes resolve
 * to real beans, not stubs. Without that, the
 * {@code HelloController} would be a JDK proxy and Spring MVC
 * wouldn't pick up its {@code @RequestMapping} annotations
 * (Spring's handler mapper inspects the actual bean class,
 * not the proxy interface).
 *
 * <p>This class is a sibling of {@link ExampleApplication};
 * the two differ only in the {@code main(...)} body. The
 * component scan picks up the same beans either way
 * ({@code HelloController}, {@code Beach}, {@code SeaShell},
 * the {@code *Repository} interfaces, etc.).
 */
//@SpringBootApplication
public class StubbingExampleApplication {

    public static void main(String[] args) {
        // Install the stubbing context. The real-bean whitelist
        // includes the consumer's own package so the
        // HelloController (and any future @Service classes) are
        // real beans, not stub proxies. The consumer's own
        // group is "com.archipelago.pagination.example.".
        //
        // We use SpringApplicationBuilder.contextFactory(...)
        // to install the StubbingServletWebApplicationContext.
        // The factory's return type is widened to
        // ConfigurableApplicationContext (the
        // SpringApplicationBuilder generic signature is
        // Supplier<? extends ConfigurableApplicationContext>);
        // without the explicit return-type widening, Java's
        // type inference can't resolve the method reference
        // because GenericWebApplicationContext's superclass
        // chain doesn't unify with the expected wildcard
        // capture. The static helper method avoids the
        // lambda-vs-generics issue.
        new SpringApplicationBuilder(StubbingExampleApplication.class)
            .contextFactory(StubbingExampleApplication::createStubbingContext)
            .run(args);
    }

    /**
     * Factory for the stubbing-context subclass. Returns
     * {@link ConfigurableApplicationContext} (the
     * {@code SpringApplicationBuilder} upper bound) so
     * generics unify cleanly. The actual runtime type is
     * {@link StubbingServletWebApplicationContext} which
     * installs the {@code StubbingListableBeanFactory} via
     * its super-constructor call. Takes a
     * {@code WebApplicationType} argument (the
     * {@code contextFactory} hook's signature) and ignores
     * it — we always want the servlet context.
     */
    private static ConfigurableApplicationContext createStubbingContext(
            org.springframework.boot.WebApplicationType webApplicationType) {
        // Single-arg constructor (Session 8): the stubbing factory
        // now uses a positive-list-only defense (no eviction pass),
        // so the second `evictBeanPrefixes` argument is gone. The
        // consumer's own group is added to the real-bean whitelist
        // so HelloController (and any future @Service classes)
        // resolve to real beans, not stub proxies.
        return new StubbingServletWebApplicationContext(
            List.of("com.archipelago.pagination.example."));
    }
}
