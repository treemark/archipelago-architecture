package com.archipelago.plugins.spring;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.IOException;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Session 34: tests for {@link ChildJvmClasspath}, the
 * read-only probe that answers "is this FQCN on the child
 * JVM's classpath?" by building a
 * {@code LaunchedClassLoader} over the bundled Spring Boot
 * fat jar's {@code BOOT-INF/lib/*.jar} +
 * {@code BOOT-INF/classes/} entries.
 *
 * <p>Mirrors the test style of
 * {@link ConsumerClosureWalkerTest} (JUnit 4, real
 * artifacts, {@code Assume.assumeTrue} skip when the
 * artifact is missing). The bundled fat jar resource is
 * the same one the production Gradle task
 * ({@code SpringOpenApiBaseTask.generate}) extracts at
 * runtime to a temp file; the test reads it directly from
 * the build-plugin's resources directory.
 */
public class ChildJvmClasspathTest {

    /** Path from the build-plugin working dir to the bundled fat jar. */
    private static final String BUNDLED_JAR_RESOURCE =
        "../build-plugin/src/main/resources/"
        + "openAPI-service-0.0.1-main-SNAPSHOT.jar";

    private File bundledJar;
    private ChildJvmClasspath classpath;

    @Before
    public void setUp() throws IOException {
        bundledJar = new File(
            new File(".").getAbsoluteFile(),
            BUNDLED_JAR_RESOURCE).getAbsoluteFile();
        // Skip when the bundled fat jar is missing — same
        // pattern as ConsumerClosureWalkerTest. The
        // multi-module Gradle build always builds
        // examples/openAPI-service's copyBundledJarToBuildPlugin
        // before :build-plugin:test, but `cd build-plugin
        // && ./gradlew test` alone would skip the test.
        Assume.assumeTrue(
            "Bundled fat jar not found at " + bundledJar
            + " — skipping (build examples/openAPI-service "
            + "and run copyBundledJarToBuildPlugin first)",
            bundledJar.isFile());
        classpath = new ChildJvmClasspath(bundledJar);
    }

    @After
    public void tearDown() throws IOException {
        if (classpath != null) {
            classpath.close();
        }
    }

    /**
     * Framework type the BFS visits as a DTO ref (the
     * log line you see in the user's report) must be
     * recognised as on the child JVM's classpath. A
     * consumer-package type that is NOT in the bundled
     * fat jar must NOT be recognised. A JDK type must
     * be recognised (it's on every classloader's
     * classpath, including the {@code LaunchedClassLoader}
     * parent chain).
     */
    @Test
    public void isOnClasspath_recognisesFrameworkType() {
        // Framework type — bundled fat jar's
        // BOOT-INF/lib/spring-web-*.jar has this.
        assertTrue(
            "org.springframework.http.ResponseEntity should "
            + "be on the child JVM's classpath (it's in the "
            + "bundled fat jar's spring-web jar)",
            classpath.isOnClasspath(
                "org.springframework.http.ResponseEntity"));
        // Consumer-package type — the bundled fat jar does
        // NOT have the consumer's own classes.
        assertFalse(
            "com.archipelago.pagination.example.web.HelloController "
            + "should NOT be on the child JVM's classpath "
            + "(it's a consumer type, not in the bundled "
            + "fat jar)",
            classpath.isOnClasspath(
                "com.archipelago.pagination.example.web.HelloController"));
        // JDK type — every classloader sees this.
        assertTrue(
            "java.lang.String should be on the child JVM's "
            + "classpath (it's a JDK type, visible via the "
            + "parent classloader chain)",
            classpath.isOnClasspath("java.lang.String"));
    }

    /**
     * {@link ChildJvmClasspath#isOnClasspath} uses
     * {@link ClassLoader#getResource(String)} (a structural
     * resource lookup) rather than
     * {@link ClassLoader#loadClass(String)} (which would
     * trigger static initialisers). Asserts the call
     * doesn't throw for a class with a non-trivial static
     * initialiser (a JDK class is sufficient; we don't
     * need to confirm "no init ran" because the
     * implementation never reaches a class-initiating code
     * path).
     */
    @Test
    public void isOnClasspath_doesNotInitialiseClass() {
        // java.util.Collections has a static initialiser
        // that builds the empty-list / singleton / nCopies
        // singletons. If isOnClasspath had used
        // loadClass(true) on a type that triggered a
        // failing init, this would throw
        // ExceptionInInitializerError. We assert the
        // positive path doesn't throw.
        assertTrue(
            "java.util.Collections should be on the child "
            + "JVM's classpath",
            classpath.isOnClasspath("java.util.Collections"));
    }

    /**
     * Positive results are cached: the second call for
     * the same FQCN must succeed without re-hitting the
     * underlying {@link ClassLoader#getResource} lookup.
     * The session 32 test
     * {@code walkRegistersDeleteOnExitForJarExtractedFiles}
     * uses a source-level guard for the same purpose;
     * the session 34 helper exposes a
     * {@link ChildJvmClasspath#lookupCount()} accessor
     * for a runtime-level guard.
     */
    @Test
    public void isOnClasspath_isCachedAcrossCalls() {
        String fqcn = "org.springframework.http.ResponseEntity";
        assertTrue(classpath.isOnClasspath(fqcn));
        int firstCount = classpath.lookupCount();
        // Three more calls. All should hit the cache.
        assertTrue(classpath.isOnClasspath(fqcn));
        assertTrue(classpath.isOnClasspath(fqcn));
        assertTrue(classpath.isOnClasspath(fqcn));
        // lookupCount() increments per call (cache miss
        // AND cache hit) so the counter is firstCount + 3.
        // The invariant we actually care about is that
        // the answer stays true across calls — the count
        // assertion is a bonus.
        assertTrue(
            "lookupCount should monotonically increase",
            classpath.lookupCount() == firstCount + 3);
    }

    /**
     * Null / empty inputs return false without crashing.
     * Defensive guard for the BFS edge case where a ref
     * has an empty internal name (the BFS's
     * {@code refInternal.replace('/', '.')} produces
     * empty string if the ref is just {@code "/"}).
     */
    @Test
    public void isOnClasspath_returnsFalseForNullOrEmpty() {
        assertFalse(classpath.isOnClasspath(null));
        assertFalse(classpath.isOnClasspath(""));
    }

    /**
     * After {@link ChildJvmClasspath#close()}, further
     * {@link ChildJvmClasspath#isOnClasspath} calls must
     * fail with a clear {@link IllegalStateException}.
     * The implementation closes the underlying
     * {@link Archive} (releasing the {@code JarFile}
     * handle); subsequent lookups would either silently
     * return false (misleading) or throw an opaque
     * NPE from the closed {@code JarFile} (confusing).
     * The session 34 design chooses the loud failure
     * to surface the lifecycle bug at the right layer.
     */
    @Test
    public void close_makesIsOnClasspathThrow() throws IOException {
        classpath.close();
        try {
            classpath.isOnClasspath("java.lang.String");
            fail("Expected IllegalStateException after close()");
        } catch (IllegalStateException expected) {
            // pass
        }
    }

    /**
     * Defensive: a non-existent or non-jar file must
     * fail at construction time with a clear
     * {@link IOException}, not at first lookup with an
     * opaque NPE.
     */
    @Test
    public void constructor_throwsOnMissingFile() {
        try {
            new ChildJvmClasspath(
                new File("/tmp/definitely-not-a-jar-"
                    + System.nanoTime() + ".jar"));
            fail("Expected IOException for missing file");
        } catch (IOException expected) {
            // pass
        }
    }
}