package com.archpelago.example.hello;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/**
 * Standalone paginated-table example. Demonstrates the framework's
 * {@code core:spring:pagination} contract end-to-end against a real
 * Postgres database (production-shaped, not H2).
 *
 * <p>Per the team's "same DB in tests and examples as we would in
 * production" direction, the example is configured for PostgreSQL —
 * see {@code application.yml} for the production profile and
 * {@code application-test.yml} for the Testcontainers-based test profile.
 */
@SpringBootApplication
public class HelloApplication {

    public static void main(String[] args) {
        ApplicationContext context = SpringApplication.run(HelloApplication.class, args);
        printBeanPackages(context);
    }

    /**
     * Diagnostic printer for the static-spec whitelist experiment
     * (see {@code dev-log/openapi-static-gen-poc-pickup.md} Session 10).
     * Walks every bean in the refreshed context and prints
     * {@code <bean-name> -> <class-fqn> -> <package>}, then the
     * deduplicated sorted set of unique packages. The hello example
     * is the minimum surface that can produce an OpenAPI spec
     * (Spring web + Springdoc + Jackson + a single
     * {@code @RestController}), so this list is the floor of "what
     * must be real" for the stubbing factory's whitelist.
     */
    private static void printBeanPackages(ApplicationContext context) {
        String[] names = context.getBeanDefinitionNames();
        Arrays.sort(names);
        Set<String> packages = new TreeSet<>();
        for (String name : names) {
            Object bean = context.getBean(name);
            Class<?> type = bean.getClass();
            String pkg = type.getPackage() == null ? "<default>" : type.getPackage().getName();
            packages.add(pkg);
            System.out.println(name + " -> " + type.getName() + " -> " + pkg);
        }
        System.out.println("---");
        System.out.println("unique packages (" + packages.size() + "):");
        for (String pkg : packages) {
            System.out.println("  " + pkg);
        }
    }
}
