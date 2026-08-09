package com.archipelago.plugins.spring

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Gradle task that produces the OpenAPI spec without forking the
 * consumer's Spring Boot application. Registered by
 * {@code archipelago.spring-service-openapi}; consumers do not
 * apply this class directly.
 *
 * <p>How it works: forks a child JVM whose classpath is the
 * consumer's {@code runtimeClasspath} plus the build-plugin jar
 * (so {@link SpringOpenApiMain} is on the classpath). The child
 * JVM boots a {@link StubbingWebApplicationContext} with the
 * consumer's full {@code @SpringBootApplication} registered, then
 * calls {@code OpenAPIService.build()} to produce the spec. No
 * servlet container, no DB, no Redis, no Kafka.
 *
 * <p>Inputs:
 * <ul>
 *   <li>{@link #getRuntimeClasspath} — the consumer's classpath to
 *       scan. Pulled from {@code configurations.runtimeClasspath}
 *       by the plugin wrapper. Declared as a Gradle
 *       {@code @InputFiles} so changes to any jar on the classpath
 *       invalidate the task's incremental output.</li>
 *   <li>{@link #getMainClass} — the consumer's
 *       {@code @SpringBootApplication} FQCN. Required.</li>
 *   <li>{@link #getRealBeanPrefixes} — additional package
 *       prefixes to add to the stubbing factory's real-bean
 *       whitelist. Optional. Conventionally the consumer's own
 *       group (e.g. {@code com.archipelago.pagination.example}).</li>
 * </ul>
 *
 * <p>Outputs:
 * <ul>
 *   <li>{@code build/openapi/openapi.json}</li>
 *   <li>{@code build/openapi/openapi.yaml}</li>
 * </ul>
 *
 * <p>Property shape note (Gradle 8 strict validation): we expose
 * the {@link DirectoryProperty} and {@link ConfigurableFileCollection}
 * via getter-only methods and initialize them in the constructor,
 * rather than via field-initializers. Field-initializers create
 * implicit setters that Gradle 8 refuses on the
 * {@code DirectoryProperty} / {@code ConfigurableFileCollection}
 * mutable types ("Property of type X is writable" — see
 * https://docs.gradle.org/8.14/userguide/validation_problems.html#mutable_type_with_setter).
 */
class SpringOpenApiTask extends DefaultTask {

    @InputFiles
    final ConfigurableFileCollection runtimeClasspath

    @Input
    final Property<String> mainClass

    @Input
    @Optional
    final ListProperty<String> realBeanPrefixes

    /**
     * Selects the {@code ApplicationContext} subclass the child
     * JVM uses to boot the consumer. {@code stubbing} (default)
     * installs the {@code StubbingListableBeanFactory} so
     * unresolvable external-service beans are no-op proxies.
     * {@code real} uses a plain
     * {@code AnnotationConfigWebApplicationContext} — the control
     * arm of the diagnostic experiment in
     * {@code dev-log/openapi-static-gen-poc-pickup.md} Session 5.
     */
    @Input
    @Optional
    final Property<String> beanFactory

    @OutputDirectory
    final DirectoryProperty outputDir

    SpringOpenApiTask() {
        group = 'documentation'
        description = 'Generates the OpenAPI spec by scanning the runtime classpath. ' +
            'Does NOT boot the Spring Boot application, so it does not require a database ' +
            'or any other external service to be running.'

        // Initialize the property holders inside the constructor.
        // The {@code @InputFiles} / {@code @OutputDirectory} / {@code @Input}
        // annotations on the fields above make Gradle pick up the
        // property holders by name; mutating them in-place (e.g.
        // runtimeClasspath.setFrom(...)) is the supported pattern.
        this.runtimeClasspath   = project.files()
        this.mainClass          = project.objects.property(String.class)
        this.realBeanPrefixes   = project.objects.listProperty(String.class)
        this.beanFactory        = project.objects.property(String.class)
        this.outputDir          = project.objects.directoryProperty()
    }

    @TaskAction
    void generate() {
        if (runtimeClasspath.isEmpty()) {
            throw new IllegalStateException(
                "SpringOpenApiTask requires a non-empty runtimeClasspath. " +
                "The plugin wrapper should have set this to the project's " +
                "runtimeClasspath configuration; if you see this error, the " +
                "plugin wiring is broken.")
        }
        if (!mainClass.isPresent() || mainClass.get().trim().isEmpty()) {
            throw new IllegalStateException(
                "SpringOpenApiTask requires a mainClass (the consumer's " +
                "@SpringBootApplication FQCN). Set it via the staticOpenApi { } " +
                "DSL or by directly configuring the task's mainClass property.")
        }

        // The child JVM needs:
        //   1. The consumer's own compiled classes — so
        //      Class.forName(--main-class) succeeds (Gradle's
        //      `runtimeClasspath` configuration does NOT include
        //      the project's own output; we add the main
        //      source-set's runtimeClasspath explicitly).
        //   2. The consumer's dependencies — so Springdoc can find
        //      the @RestController / @Schema classes to scan.
        //   3. The build-plugin's own jar — so SpringOpenApiMain
        //      is on the classpath.
        // Capture the consumer's @SpringBootApplication FQCN into a
        // local variable BEFORE the `javaexec { }` closure. Inside the
        // closure, `mainClass` would resolve to the JavaExecSpec's
        // own mainClass (the child JVM entry point), not the task's
        // field, because the closure delegate is the spec. Hoisting
        // to a local sidesteps the name collision entirely.
        String consumerMainClass = mainClass.get()

        // Same hoisting pattern for beanFactory: a `beanFactory`
        // reference inside the `javaexec { }` closure would
        // resolve to... nothing on the spec, but reading the
        // Property through a local is consistent and avoids the
        // temptation of a bare-name reference that might shadow
        // a future spec field. Default is 'stubbing' (matches
        // the child JVM's default in SpringOpenApiMain.Args).
        String consumerBeanFactory = beanFactory.isPresent()
            ? beanFactory.get()
            : 'stubbing'

        // Project's own compiled main source set. This is the
        // `main` source-set's runtimeClasspath (which IS the project's
        // own classes + main-scope dependencies, not the `runtimeClasspath`
        // configuration which only has dependency jars). Required
        // because `Class.forName(consumerMainClass)` would otherwise
        // throw ClassNotFoundException for the consumer's own classes.
        FileCollection projectOwnClasses = project
            .sourceSets.named('main').get().runtimeClasspath

        FileCollection childClasspath = projectOwnClasses
            .plus(runtimeClasspath)
            .plus(getBuildPluginClasspath())


        project.javaexec {
            // The fork inherits Gradle's JVM args by default; we leave
            // them alone so any -Xmx etc. the developer set still apply.
            //
            // Note: we MUST use `delegate.mainClass = ...` (not the
            // bare `mainClass = ...` Groovy would let us write) because
            // the task itself has a `Property<String> mainClass` field
            // (the consumer's @SpringBootApplication FQCN). Without the
            // explicit `delegate.` prefix, Groovy resolves the
            // assignment to the task's `final` field and the
            // compile fails with "cannot modify final field mainClass
            // outside of constructor".
            classpath = childClasspath
            delegate.mainClass = 'com.archipelago.plugins.spring.SpringOpenApiMain'
            standardOutput = System.out
            errorOutput = System.err

            // Pass the consumer's @SpringBootApplication FQCN through
            // to the child JVM. Use the hoisted local — see comment
            // above on why `mainClass` inside this closure would
            // resolve to the spec, not the task.
            args '--main-class', consumerMainClass

            if (realBeanPrefixes.isPresent() && !realBeanPrefixes.get().isEmpty()) {
                args '--real-bean-prefixes', realBeanPrefixes.get().join(',')
            }

            // Bean-factory mode. The hoisted local defaults to
            // 'stubbing' (matches the child JVM's own default, so
            // existing consumers see no behavioural change). Pass
            // it unconditionally so the child JVM can validate the
            // value against its enum, surfacing typos as a
            // IllegalArgumentException at task time rather than
            // a silently-incorrect mode.
            args '--bean-factory', consumerBeanFactory

            args '--output-dir', outputDir.get().asFile.absolutePath
        }
    }


    /**
     * Returns a single-file collection pointing at the build-plugin's
     * own jar. This is the jar that contains
     * {@link SpringOpenApiMain}, so it must be on the child JVM's
     * classpath.
     */
    private FileCollection getBuildPluginClasspath() {
        // The build-plugin is loaded by Gradle's plugin classloader. The
        // jar URL is in the protection domain of any of its loaded
        // classes. We use a class we know is in the build-plugin (this
        // task's own class), extract its location, and add the file://
        // URL as a classpath entry.
        URL location = SpringOpenApiTask.class.protectionDomain.codeSource.location
        if (location == null || !'file'.equals(location.protocol)) {
            throw new IllegalStateException(
                "Cannot determine build-plugin jar location for the SpringOpenApi " +
                "child JVM classpath. ProtectionDomain was: " + location)
        }
        return project.files(new File(location.toURI()))
    }
}
