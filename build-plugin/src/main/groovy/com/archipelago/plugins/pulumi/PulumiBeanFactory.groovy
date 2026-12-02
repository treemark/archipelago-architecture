package com.archipelago.plugins.pulumi

import org.gradle.api.GradleException

/**
 * Reflective bridge to `com.archipelago.core.pulumi` (D31).
 *
 * <p>`build-plugin` is an independent composite build, so it cannot depend on a
 * project of the build that includes it. Instead of depending on a published
 * artifact (which forced a `publishToMavenLocal` step before any build), the
 * plugin links to the bean **by name**, resolving the class inside the program's
 * own classloader.
 *
 * <p>Consequence: the names and signatures below <em>are</em> the contract. Keep
 * `PulumiGradleBean.of(String x5, Map x4)` and `PulumiProject.setBean(...)`
 * additive, and land a change in the same commit as the plugin edit.
 */
final class PulumiBeanFactory {

    static final String BEAN_CLASS = 'com.archipelago.core.pulumi.PulumiGradleBean'
    static final String PROJECT_CLASS = 'com.archipelago.core.pulumi.PulumiProject'

    private PulumiBeanFactory() {
    }

    /** Builds the bean inside {@code loader} — the same loader the program will see. */
    static Object createBean(ClassLoader loader, Map<String, Object> facts) {
        Class<?> beanType = load(loader, BEAN_CLASS)
        def factory = beanType.getMethod('of', String, String, String, String, String,
                Map, Map, Map, Map)
        return factory.invoke(null,
                facts.cloud, facts.stack, facts.environment, facts.gitBranch, facts.gitSha,
                facts.containerImages, facts.artifactDirs, facts.params, facts.cloudConfig)
    }

    /** Instantiates the program and injects the bean; returns the program instance. */
    static Object createProgram(ClassLoader loader, String className, Object bean) {
        Class<?> programType = load(loader, className)
        Class<?> beanType = load(loader, BEAN_CLASS)
        Object program
        try {
            // D15: Class.newInstance() is deprecated and mis-handles checked
            // exceptions on Java 21.
            program = programType.getDeclaredConstructor().newInstance()
        } catch (NoSuchMethodException ignored) {
            throw new GradleException(
                    "${className} needs a public no-arg constructor: pulumi-stack instantiates the stack " +
                            "program reflectively, then injects the bean.")
        }
        try {
            programType.getMethod('setBean', beanType).invoke(program, bean)
        } catch (NoSuchMethodException ignored) {
            throw new GradleException(
                    "${className} must implement ${PROJECT_CLASS} (its setBean method is how the build " +
                            "facts arrive). Add `implements PulumiProject` and extend the dependency on " +
                            "':core:pulumi'.")
        }
        return program
    }

    private static Class<?> load(ClassLoader loader, String name) {
        try {
            return loader.loadClass(name)
        } catch (ClassNotFoundException e) {
            throw new GradleException(
                    "Cannot load ${name} from the stack module's runtime classpath. Check `pulumi.className` " +
                            "and that the module declares `implementation project(':core:pulumi')`.", e)
        }
    }
}
