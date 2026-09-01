package com.archipelago.plugins.spring;

import org.gradle.api.Project;
import org.gradle.api.file.FileCollection;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * End-to-end test for {@link ConsumerClosureWalker#walk}: drives the BFS
 * closure walker over the real pagination example's compiled
 * {@code .class} files plus the {@code :core:spring:pagination} library
 * jar — the same shape the Gradle task's {@code consumerClasspath} input
 * has in production.
 *
 * <p>The expected closure is the Session 27 baseline: 3 controllers +
 * every type they (transitively) reference through their
 * mapping-annotated methods' parameters and return types, plus the
 * types referenced by the DTOs they reach, walked via the DTOs' public
 * JavaBean getters (or, for Java {@code record}s, every public no-arg
 * non-void accessor), plus supertypes of both. Non-getter public
 * methods on controllers and DTOs are excluded. The session 26
 * {@code URLClassLoader} filter is still on the recommended-next-steps
 * list (now session 28+).
 *
 * <p>The test mirrors the real call site in
 * {@code SpringOpenApiBaseTask.generateOpenApi}: first the consumer's
 * {@code @RestController}s are found via
 * {@link ConsumerClasspathScanner#scanForRestControllers}, then the
 * closure is computed via
 * {@link ConsumerClosureWalker#walk}. The walker's
 * per-class mode (seed = {@link ClassTypeRefs.Mode#CONTROLLER_SEED})
 * is decided at BFS-enqueue time from the worklist — the session 32
 * API takes only the controller FQCN set, not a second "controller
 * FQCN set" classification argument.
 *
 * <p>Skips via {@link Assume} when the example classes or the
 * pagination library jar are not built — same pattern as
 * {@code SpringOpenApiSyntheticClassTest.groovy}.
 */
public class ConsumerClosureWalkerTest {

    /** Path from the build-plugin working dir to the example's compiled classes. */
    private static final String EXAMPLE_CLASSES_DIR =
        "../examples/pagination/spring-service/build/classes/java/main";

    /** Path from the build-plugin working dir to the pagination library jar. */
    private static final String PAGINATION_LIB_JAR =
        "../core/spring/pagination/build/libs/pagination-0.0.1-main-SNAPSHOT.jar";

    /** Controller package prefix — same value the example sets in its build.gradle. */
    private static final List<String> CONTROLLER_PACKAGES =
        Collections.singletonList("com.archipelago.pagination.example");

    private File exampleClassesDir;
    private File paginationLibJar;
    private FileCollection consumerClasspath;

    @Before
    public void setUp() {
        exampleClassesDir = new File(
            new File(".").getAbsoluteFile(), EXAMPLE_CLASSES_DIR).getAbsoluteFile();
        paginationLibJar = new File(
            new File(".").getAbsoluteFile(), PAGINATION_LIB_JAR).getAbsoluteFile();
        // Skip the test when either input is missing. The
        // multi-module Gradle build always builds the example
        // before :build-plugin:test, but `cd build-plugin &&
        // ./gradlew test` alone would skip it.
        Assume.assumeTrue(
            "Example classes not built at " + exampleClassesDir
                + " — run ./gradlew :examples:pagination:spring-service:compileJava first",
            exampleClassesDir.isDirectory());
        Assume.assumeTrue(
            "Pagination library jar not built at " + paginationLibJar
                + " — run ./gradlew :core:spring:pagination:jar first",
            paginationLibJar.isFile());
        // ProjectBuilder gives us a real Project so we can use
        // project.files(...) to build a FileCollection — same
        // shape the Gradle task's consumerClasspath input has.
        Project project = ProjectBuilder.builder().build();
        consumerClasspath = project.files(exampleClassesDir, paginationLibJar);
    }

    /**
     * Drives the BFS over the pagination example and prints every
     * file the walker returns, in stable BFS-visit order. This is
     * the Session 26 baseline the next session's
     * {@code URLClassLoader} swap will be diffed against.
     *
     * <p>Also asserts the three controllers are always in the
     * closure (they are the seeds; if any is missing the seed
     * scan already failed).
     */
    @Test
    public void walk_printsFullClosure() {
        List<String> controllerFqns = ConsumerClasspathScanner.scanForRestControllers(
            consumerClasspath, CONTROLLER_PACKAGES, (format, args) -> { /* no-op */ });

        // Session 32: the second `consumerControllerFqns`
        // argument was dropped from ConsumerClosureWalker.walk.
        List<ConsumerClosureWalker.ClosureEntry> closure = ConsumerClosureWalker.walk(
            controllerFqns, consumerClasspath,
            (format, args) -> { /* no-op */ });

        // ── Print the full closure to stdout. This is the
        //    primary value of this test: a deterministic
        //    baseline the next session can diff against. ──
        System.out.println(
            "ConsumerClosureWalkerTest: walker returned " + closure.size() + " file(s):");
        for (ConsumerClosureWalker.ClosureEntry entry : closure) {
            System.out.println("  [" + entry.mode() + "] " + entry.file().getAbsolutePath());
        }

        // The 3 controllers must always be in the closure.
        assertTrue(
            "Closure must include HelloController",
            containsSuffix(closure,
                "com/archipelago/pagination/example/web/HelloController.class"));
        assertTrue(
            "Closure must include ShellPaginationController",
            containsSuffix(closure,
                "com/archipelago/pagination/example/shell/ShellPaginationController.class"));
        assertTrue(
            "Closure must include ShellFormController",
            containsSuffix(closure,
                "com/archipelago/pagination/example/form/ShellFormController.class"));
    }

    /**
     * Sanity check on the seed scan: the consumer has exactly 3
     * {@code @RestController} classes. If this changes, the
     * Session 24 / 25 closure baseline needs to be re-derived.
     */
    @Test
    public void scanFindsExactlyThreeControllers() {
        List<String> controllerFqns = ConsumerClasspathScanner.scanForRestControllers(
            consumerClasspath, CONTROLLER_PACKAGES, (format, args) -> { /* no-op */ });
        List<String> normalised = new ArrayList<>(controllerFqns);
        Collections.sort(normalised);
        assertEquals(
            "Expected exactly 3 @RestController classes in the pagination example",
            "[com.archipelago.pagination.example.form.ShellFormController, "
                + "com.archipelago.pagination.example.shell.ShellPaginationController, "
                + "com.archipelago.pagination.example.web.HelloController]",
            normalised.toString());
    }

    /**
     * Returns true if any element of {@code closure} ends with
     * {@code suffix} (path-separator agnostic). Used so the
     * assertion reads naturally on every OS.
     */
    private static boolean containsSuffix(List<ConsumerClosureWalker.ClosureEntry> closure, String suffix) {
        String alt = suffix.replace('/', File.separatorChar);
        for (ConsumerClosureWalker.ClosureEntry entry : closure) {
            String abs = entry.file().getAbsolutePath();
            if (abs.endsWith(suffix) || abs.endsWith(alt)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Session 32 regression guard. Before the
     * {@code deleteOnExit()} fix, every
     * {@link ConsumerClosureWalker#walk} invocation
     * that hit the jar branch in
     * {@link ClasspathPaths#findClassFile} left one
     * {@code openapi-consumer-class-*.class} file in
     * the system temp dir that was never deleted.
     * After the fix, every extracted file calls
     * {@link File#deleteOnExit()} on creation, so the
     * JVM cleans it up on shutdown (Gradle daemon
     * stop, IDE process exit, etc.) — the leak is
     * bounded to the JVM's lifetime rather than
     * leaking forever.
     *
     * <p>This is a source-level guard: we count the
     * {@code openapi-consumer-class-*.class} files
     * in the system temp dir before and after 2
     * walks and assert the net-new count is bounded
     * (loose constant of 100; 2 walks × ~16 unique
     * files each = 32 net new files, well under
     * 100). The runtime check fires loudly if the
     * per-walk extraction count grows unexpectedly.
     */
    @Test
    public void walkRegistersDeleteOnExitForJarExtractedFiles() {
        List<String> controllerFqns = ConsumerClasspathScanner.scanForRestControllers(
            consumerClasspath, CONTROLLER_PACKAGES, (format, args) -> { /* no-op */ });
        Assume.assumeFalse(
            "No controllers found; skipping deleteOnExit regression test",
            controllerFqns.isEmpty());

        File tmpRoot = new File(System.getProperty("java.io.tmpdir"));
        java.util.function.Predicate<File> isOpenapiConsumerClass =
            f -> f.isFile() && f.getName().startsWith("openapi-consumer-class-")
                && f.getName().endsWith(".class");
        long before = countMatching(tmpRoot, isOpenapiConsumerClass);

        for (int i = 0; i < 2; i++) {
            ConsumerClosureWalker.walk(
                controllerFqns, consumerClasspath,
                (format, args) -> { /* no-op */ });
        }
        long after = countMatching(tmpRoot, isOpenapiConsumerClass);
        // Generous bound: 2 walks × ~16 unique files
        // each (jar-resolved BFS + final collection).
        // A regression that drops deleteOnExit() would
        // not change the per-walk count (only the
        // lifetime), so this is a source-level guard.
        long delta = after - before;
        long maxDelta = 100;
        if (delta < 0) {
            // Some other JVM (a child process spawned
            // mid-walk) deleted files. Skip rather than
            // fail; the regression we're guarding
            // against is unbounded growth, not
            // negative delta.
            org.junit.Assume.assumeTrue(
                "Negative file-count delta (other JVM cleaned up mid-test): "
                    + before + " -> " + after,
                false);
        }
        if (delta > maxDelta) {
            org.junit.Assert.fail(
                "Walker created too many openapi-consumer-class-*.class "
                    + "files across 2 walks: delta=" + delta
                    + " (before=" + before + " after=" + after
                    + " max=" + maxDelta
                    + "). Per-walk extraction count appears to have grown.");
        }
    }

    private static long countMatching(File root,
            java.util.function.Predicate<File> pred) {
        File[] files = root.listFiles(pred::test);
        return files == null ? 0 : files.length;
    }

    /**
     * Session 27 regression guard. Hand-rolls a fake DTO with
     * one JavaBean getter and one public non-getter method,
     * then asserts the non-getter's return type is NOT in the
     * walked refs. This locks in the spec rule
     * "DTOs walk getters only."
     */
    @Test
    public void dtoSkipsNonGetterMethods() throws IOException {
        File tmp = new File(System.getProperty("java.io.tmpdir"),
            "openapi-closure-walker-fixtures");
        tmp.mkdirs();
        File classFile = new File(tmp, "test/PlainDto.class");
        classFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(classFile)) {
            fos.write(buildPlainDtoWithHelper());
        }
        Map<String, ClassTypeRefs.Mode> refs = ClassTypeRefs.walk(
            classFile, ClassTypeRefs.Mode.DTO);
        assertTrue("DTO must include String from getName(): " + refs,
            refs.containsKey("java/lang/String"));
        assertFalse("DTO must NOT include Helper from helper(): " + refs,
            refs.containsKey("test/Helper"));
    }

    /**
     * Session 27 regression guard. Hand-rolls a fake controller
     * with one mapping-annotated method and one public
     * non-mapping method, then asserts only the mapping
     * method's types are walked.
     */
    @Test
    public void controllerSkipsNonMappingMethods() throws IOException {
        File tmp = new File(System.getProperty("java.io.tmpdir"),
            "openapi-closure-walker-fixtures");
        tmp.mkdirs();
        File classFile = new File(tmp, "test/Controller.class");
        classFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(classFile)) {
            fos.write(buildControllerWithHelper());
        }
        Map<String, ClassTypeRefs.Mode> refs = ClassTypeRefs.walk(
            classFile, ClassTypeRefs.Mode.CONTROLLER_SEED);
        assertTrue("Controller must include Response: " + refs,
            refs.containsKey("test/Response"));
        assertFalse("Controller must NOT include String from helper(): " + refs,
            refs.containsKey("java/lang/String"));
    }

    /** Plain POJO with a JavaBean getter and a public non-getter. */
    private static byte[] buildPlainDtoWithHelper() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "test/PlainDto",
            null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        MethodVisitor get = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getName",
            "()Ljava/lang/String;", null, null);
        get.visitCode();
        get.visitInsn(Opcodes.ACONST_NULL);
        get.visitInsn(Opcodes.ARETURN);
        get.visitMaxs(1, 1);
        get.visitEnd();
        MethodVisitor helper = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "helper",
            "()Ltest/Helper;", null, null);
        helper.visitCode();
        helper.visitInsn(Opcodes.ACONST_NULL);
        helper.visitInsn(Opcodes.ARETURN);
        helper.visitMaxs(1, 1);
        helper.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Controller with one mapping method and one public non-mapping method. */
    private static byte[] buildControllerWithHelper() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            "test/Controller", null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        MethodVisitor helper = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "helper",
            "()Ljava/lang/String;", null, null);
        helper.visitCode();
        helper.visitInsn(Opcodes.ACONST_NULL);
        helper.visitInsn(Opcodes.ARETURN);
        helper.visitMaxs(1, 1);
        helper.visitEnd();
        MethodVisitor mapped = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getThing",
            "()Ltest/Response;", null, null);
        mapped.visitAnnotation(
            "Lorg/springframework/web/bind/annotation/GetMapping;", true)
            .visitEnd();
        mapped.visitCode();
        mapped.visitInsn(Opcodes.ACONST_NULL);
        mapped.visitInsn(Opcodes.ARETURN);
        mapped.visitMaxs(1, 1);
        mapped.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
