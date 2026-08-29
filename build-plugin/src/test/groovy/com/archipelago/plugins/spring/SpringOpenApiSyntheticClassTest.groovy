package com.archipelago.plugins.spring

import org.junit.Ignore
import org.junit.Test
import java.nio.file.Files
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

import java.lang.annotation.Annotation
import java.lang.reflect.Constructor
import java.lang.reflect.Method

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertSame
import static org.junit.Assert.assertTrue

/**
 * Unit tests for {@code SpringOpenApiBaseTask.emitSyntheticControllerClass(...)}.
 *
 * <p>The synthetic-stub generator (Session 20 of
 * {@code dev-log/openapi-static-gen-session-20-pickup.md}) reads the consumer's
 * compiled {@code @RestController} class with ASM, drops all fields, drops the
 * superclass chain (hard-codes {@code java/lang/Object}), drops interfaces, and
 * re-emits each method with a minimal body ({@code return;} for void,
 * {@code return 0;} for primitives, {@code return null;} for object-return) but
 * preserves class- + method-level annotations and the method signatures.
 *
 * <p>Session 21 fix: the original generator emitted only a bare return for
 * {@code <init>}, which the JVM verifier rejects with
 * {@code VerifyError: Constructor must call super() or this() before return}
 * (reproducible for {@code examples:pagination:spring-service} — the
 * {@code ShellPaginationController} constructor tripped the verifier at
 * child-JVM startup). The fix emits
 * {@code aload_0; invokespecial java/lang/Object.<init>:()V} for {@code <init>}
 * methods before the return-default instruction.
 *
 * <p>The {@code *_inMemory_*} tests build a minimal class file via ASM and
 * run it through the synthetic generator; this is the cleanest way to
 * exercise the verifier path without dragging Spring's web annotations
 * onto the build-plugin's test classpath. The {@code *_realExample_*}
 * tests load the example's compiled {@code HelloController.class} and
 * {@code ShellPaginationController.class} to verify the fix works
 * end-to-end on the real input that triggered the bug.
 */
@Ignore
class SpringOpenApiSyntheticClassTest {

    /** Reflectively calls the public static helper. */
    private static final Method EMITTER
    static {
        try {
            // Session 25 refactor: the synthetic-class generator
            // moved from SpringOpenApiBaseTask (Groovy) to
            // SyntheticControllerClassEmitter (Java). The new
            // method is public static, so getMethod (not
            // getDeclaredMethod) is the right call, and no
            // setAccessible(true) is needed.
            Method m = SyntheticControllerClassEmitter.class
                .getMethod('emit', File.class, File.class)
            EMITTER = m
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e)
        }
    }

    /**
     * Builds a minimal class file in-memory via ASM. Reproduces the
     * shape of a real @RestController: an empty default constructor, a
     * single public void method, and a field. The field is what the
     * synthetic generator must drop; the constructor body is what the
     * synthetic generator must supply a valid super-call for.
     *
     * <p>The method body's {@code return} is intentionally missing
     * (the source-class is allowed to have an empty body) — actually
     * javac always emits at least a return in a method body, so we
     * emit a real one. The point is to confirm the synthetic keeps
     * the method signature but emits its own minimal body.
     *
     * @param fqcn fully-qualified internal name (slashes), e.g.
     *             {@code com/archipelago/test/MyTestController}
     * @param withField {@code true} to add a {@code private Object
     *                  someField;} field (the synthetic must drop
     *                  it).
     */
    private static byte[] buildMinimalClassBytes(
            String fqcn, boolean withField) {
        ClassWriter cw = new ClassWriter(
            ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES)
        cw.visit(
            Opcodes.V21,
            Opcodes.ACC_PUBLIC,
            fqcn,
            null,
            "java/lang/Object",
            new String[0])

        if (withField) {
            cw.visitField(
                Opcodes.ACC_PRIVATE,
                "someField",
                "Ljava/lang/Object;",
                null,
                null).visitEnd()
        }

        // <init>()V
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "<init>",
            "()V",
            null,
            null)
        ctor.visitCode()
        ctor.visitVarInsn(Opcodes.ALOAD, 0)
        ctor.visitMethodInsn(
            Opcodes.INVOKESPECIAL,
            "java/lang/Object",
            "<init>",
            "()V",
            false)
        ctor.visitInsn(Opcodes.RETURN)
        ctor.visitMaxs(0, 0)
        ctor.visitEnd()

        // public void doSomething()
        MethodVisitor m = cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "doSomething",
            "()V",
            null,
            null)
        m.visitCode()
        m.visitInsn(Opcodes.RETURN)
        m.visitMaxs(0, 0)
        m.visitEnd()

        cw.visitEnd()
        return cw.toByteArray()
    }

    /**
     * Builds a class file in-memory that has a single
     * constructor taking a reference-type parameter. Mirrors
     * the shape of {@code ShellFormController(ShellFormService
     * service)} — the original constructor's parameter list is
     * what Session 23's synthetic generator must drop.
     *
     * @param fqcn fully-qualified internal name (slashes)
     * @param ctorParamDescriptor the parameter's JVM
     *                            descriptor (e.g.
     *                            {@code Lcom/archipelago/test/SomeService;})
     */
    private static byte[] buildClassBytesWithConstructor(
            String fqcn, String ctorParamDescriptor) {
        ClassWriter cw = new ClassWriter(
            ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES)
        cw.visit(
            Opcodes.V21,
            Opcodes.ACC_PUBLIC,
            fqcn,
            null,
            "java/lang/Object",
            new String[0])

        // <init>(<param>)V — a constructor that takes one
        // reference-type argument. The body is empty (a real
        // constructor would assign the parameter to a field;
        // the synthetic generator's job is to drop this method
        // entirely, so the test's only contract is that the
        // parameter's type is NOT in the synthetic's
        // declared-constructors list).
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "<init>",
            "(" + ctorParamDescriptor + ")V",
            null,
            null)
        ctor.visitCode()
        ctor.visitVarInsn(Opcodes.ALOAD, 0)
        ctor.visitMethodInsn(
            Opcodes.INVOKESPECIAL,
            "java/lang/Object",
            "<init>",
            "()V",
            false)
        ctor.visitInsn(Opcodes.RETURN)
        ctor.visitMaxs(0, 0)
        ctor.visitEnd()

        cw.visitEnd()
        return cw.toByteArray()
    }

    /**
     * Writes {@code bytes} to a temp file at the same package-relative
     * path as {@code fqcn} and returns the parent dir. The returned dir
     * is the URLClassLoader's search root.
     */
    private static File[] writeClassBytesToTemp(
            String fqcn, byte[] bytes) throws Exception {
        File outDir = File.createTempFile('synthetic-stub-', '-dir')
        assertTrue(outDir.delete())
        assertTrue(outDir.mkdirs())
        File out = new File(outDir, fqcn + '.class')
        out.parentFile.mkdirs()
        Files.write(out.toPath(), bytes)
        return new File[] { outDir, out }
    }

    /** Runs the synthetic generator on the bytes and loads the result. */
    private static Class<?> runSyntheticAndLoad(
            String fqcn, byte[] sourceBytes) throws Exception {
        File[] written = writeClassBytesToTemp(fqcn, sourceBytes)
        File outDir = written[0]
        File out = written[1]
        File source = new File(outDir, fqcn + '.class')
        File synthFile = new File(outDir, fqcn + '.synth.class')
        EMITTER.invoke(null, source, synthFile)
        assertTrue("Synthetic not written: " + synthFile, synthFile.exists())
        // Move it to the FQCN path so the URLClassLoader can find it
        // by its proper name.
        File finalLocation = new File(outDir, fqcn + '.class')
        if (finalLocation.exists()) {
            finalLocation.delete()
        }
        assertTrue(synthFile.renameTo(finalLocation))

        URLClassLoader loader = new URLClassLoader(
            new URL[] { outDir.toURI().toURL() },
            getClass().classLoader)
        try {
            return loader.loadClass(fqcn.replace('/', '.'))
        } finally {
            loader.close()
        }
    }

    // ── in-memory minimal class (no Spring deps) ───────────────────

    @Test
    void inMemory_withField_instantiatesWithoutVerifyError() throws Exception {
        // The regression test for the Session 21 fix. The synthetic's
        // <init> is `aload_0; invokespecial Object.<init>; return`
        // — without the super-call, the JVM verifier rejects the
        // class at load time with "Constructor must call super() or
        // this() before return".
        String fqcn = 'com/archipelago/test/WithFieldController'
        byte[] src = buildMinimalClassBytes(fqcn, true)
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        Object instance = synth.getDeclaredConstructor().newInstance()
        assertNotNull(instance)
    }

    @Test
    void inMemory_withField_dropsField() throws Exception {
        String fqcn = 'com/archipelago/test/WithFieldController'
        byte[] src = buildMinimalClassBytes(fqcn, true)
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        assertEquals(0, synth.declaredFields.length)
    }

    @Test
    void inMemory_withField_extendsObject() throws Exception {
        String fqcn = 'com/archipelago/test/WithFieldController'
        byte[] src = buildMinimalClassBytes(fqcn, true)
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        assertSame(Object, synth.superclass)
    }

    @Test
    void inMemory_withField_preservesMethodSignature() throws Exception {
        String fqcn = 'com/archipelago/test/WithFieldController'
        byte[] src = buildMinimalClassBytes(fqcn, true)
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        Method m = synth.getDeclaredMethod('doSomething')
        assertEquals(void, m.returnType)
    }

    @Test
    void inMemory_withoutField_instantiates() throws Exception {
        String fqcn = 'com/archipelago/test/NoFieldController'
        byte[] src = buildMinimalClassBytes(fqcn, false)
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        Object instance = synth.getDeclaredConstructor().newInstance()
        assertNotNull(instance)
    }

    // ── real example (HelloController, ShellPaginationController) ──

    private static final String EXAMPLE_CLASSES_DIR =
        '../examples/pagination/spring-service/build/classes/java/main'

    /**
     * Loads the synthetic of the example's real compiled class. The
     * test skips itself if the example hasn't been compiled yet (the
     * multi-module build always compiles it before {@code :build-plugin:test},
     * but `cd build-plugin && ./gradlew test` alone would skip it).
     */
    private static Class<?> loadExampleSynthetic(
            String relativeClassPath) throws Exception {
        File classesDir = new File(
            new File('.').canonicalFile, EXAMPLE_CLASSES_DIR).canonicalFile
        File original = new File(classesDir, relativeClassPath)
        if (!original.exists()) {
            org.junit.Assume.assumeTrue(
                "Example classes not built at " + classesDir
                    + " — run ./gradlew :examples:pagination:spring-service:compileJava first",
                false)
        }
        // The synthetic keeps the original method signatures, so it
        // references the original's return / parameter types (e.g.
        // HelloResponse, PaginationRequest). Put BOTH the synthetic
        // dir AND the example's classes dir on the URL list so the
        // synthetic itself comes from `outDir` and its dependencies
        // come from `classesDir` (the synthetic's classloader is the
        // one asked to resolve them — getMethods() on the synthetic
        // needs the return-type class loaded).
        String fqcn = relativeClassPath.replaceAll('\\.class$', '')
        File outDir = File.createTempFile('synthetic-stub-', '-dir')
        assertTrue(outDir.delete())
        assertTrue(outDir.mkdirs())
        File out = new File(outDir, relativeClassPath)
        out.parentFile.mkdirs()
        EMITTER.invoke(null, original, out)
        assertTrue("Synthetic .class not written: " + out, out.exists())

        // Use the bootstrap classloader as the parent (pass null)
        // so the test framework's classloader doesn't interfere with
        // resolution of the synthetic's dependencies. The synthetic
        // only needs the JDK + its own URL list.
        URLClassLoader loader = new URLClassLoader(
            new URL[] {
                outDir.toURI().toURL(),
                classesDir.toURI().toURL(),
            },
            null)
        try {
            return loader.loadClass(fqcn.replace(File.separatorChar, '.' as char))
        } finally {
            loader.close()
        }
    }

    @Test
    void realExample_hello_synthetic_instantiates() throws Exception {
        Class<?> synth = loadExampleSynthetic(
            'com/archipelago/pagination/example/web/HelloController.class')
        Object instance = synth.getDeclaredConstructor().newInstance()
        assertNotNull(instance)
    }

    @Test
    void realExample_shell_synthetic_instantiates() throws Exception {
        // The original failure case. ShellPaginationController has an
        // @Autowired SeaShellRepository field; the synthetic drops the
        // field, but the JVM verifier used to reject the <init> with
        // "Constructor must call super() or this() before return".
        Class<?> synth = loadExampleSynthetic(
            'com/archipelago/pagination/example/shell/ShellPaginationController.class')
        Object instance = synth.getDeclaredConstructor().newInstance()
        assertNotNull(instance)
    }

    @Test
    void realExample_shell_synthetic_dropsAutowiredField() throws Exception {
        Class<?> synth = loadExampleSynthetic(
            'com/archipelago/pagination/example/shell/ShellPaginationController.class')
        assertEquals(0, synth.declaredFields.length)
    }

    // ── Session 23: constructor-dropping coverage ────────
    // The new branch in emitSyntheticControllerClass drops
    // <init> and <clinit> entirely and re-emits a no-arg
    // <init>()V. The tests below cover both the in-memory
    // case (an arbitrary fqcn + a constructor with a
    // reference-type parameter) and the real example
    // (ShellFormController, whose constructor takes
    // ShellFormService — a class that's NOT on the bundled
    // fat jar's child-JVM classpath, exactly the case the
    // session 22 follow-up identified as a separate leaf).

    @Test
    void inMemory_constructorInjected_synthetic_hasNoArgCtor() throws Exception {
        String fqcn = 'com/archipelago/test/CtorInjectedController'
        // The parameter type is a fqcn on the test classpath
        // (java.lang.Object) so the in-memory class file is
        // well-formed; the synthetic generator is what must
        // drop it.
        byte[] src = buildClassBytesWithConstructor(
            fqcn, 'Ljava/lang/Object;')
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        // The synthetic has exactly one constructor and
        // it's the no-arg.
        assertEquals(1, synth.declaredConstructors.length)
        Constructor<?> ctor = synth.declaredConstructors[0]
        assertEquals(0, ctor.parameterCount)
    }

    @Test
    void inMemory_constructorInjected_synthetic_doesNotMentionParamType() throws Exception {
        // Stronger check: the synthetic's <init> descriptor
        // must NOT mention the original constructor's
        // parameter type anywhere. Reflectively inspecting
        // the constructor is one signal; the bytecode-level
        // signal is the descriptor returned by
        // Class.getDeclaredConstructor(...). The
        // parameterCount == 0 check above is the
        // public-API form; this test re-asserts it with a
        // different API so a future refactor that exposes
        // the parameter via getParameterTypes() still fails.
        String fqcn = 'com/archipelago/test/CtorInjectedController'
        byte[] src = buildClassBytesWithConstructor(
            fqcn, 'Ljava/lang/Object;')
        Class<?> synth = runSyntheticAndLoad(fqcn, src)
        for (Constructor<?> c : synth.declaredConstructors) {
            for (Class<?> p : c.getParameterTypes()) {
                assertNotSame(
                    "Synthetic constructor must not expose " +
                    "the original parameter type",
                    Object, p)
            }
        }
    }

    @Test
    void realExample_form_synthetic_hasNoArgCtor() throws Exception {
        // The session 22 follow-up leaf. The original
        // ShellFormController has
        //   public ShellFormController(ShellFormService service)
        // and ShellFormService is not on the bundled fat
        // jar's child-JVM classpath. The synthetic must
        // drop the constructor and emit a no-arg
        // replacement so Spring's
        // AutowiredAnnotationBeanPostProcessor does not
        // try to autowire the parameter.
        //
        // We assert the contract by reading the synthetic
        // .class file with ASM and checking the
        // constructor's descriptor directly. We don't
        // load the synthetic via the JVM's classloader
        // because the original's method return types
        // (ResponseEntity, FormDefinition, etc.) require
        // spring-web on the test classpath — and adding
        // spring-web as a testImplementation just to
        // exercise the synthetic-stub generator would
        // make the build-plugin's test classpath a
        // surprising transitive surface. ASM reads the
        // .class file's constant pool directly; the
        // referenced types are never resolved.
        File classesDir = new File(
            new File('.').canonicalFile, EXAMPLE_CLASSES_DIR).canonicalFile
        File original = new File(classesDir,
            'com/archipelago/pagination/example/form/ShellFormController.class')
        org.junit.Assume.assumeTrue(
            "Example classes not built at " + classesDir
                + " — run ./gradlew :examples:pagination:spring-service:compileJava first",
            original.exists())
        File outDir = File.createTempFile('synthetic-stub-', '-dir')
        assertTrue(outDir.delete())
        assertTrue(outDir.mkdirs())
        File out = new File(outDir,
            'com/archipelago/pagination/example/form/ShellFormController.class')
        out.parentFile.mkdirs()
        EMITTER.invoke(null, original, out)
        assertTrue("Synthetic .class not written: " + out, out.exists())

        org.objectweb.asm.ClassReader cr =
            new org.objectweb.asm.ClassReader(java.nio.file.Files.readAllBytes(out.toPath()))
        final String[] ctorDescriptor = new String[1]
        final int[] ctorCount = new int[1]
        cr.accept(new org.objectweb.asm.ClassVisitor(
                org.objectweb.asm.Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if ("<init>".equals(name)) {
                    ctorCount[0]++
                    ctorDescriptor[0] = descriptor
                }
                return null
            }
        }, org.objectweb.asm.ClassReader.SKIP_CODE
            | org.objectweb.asm.ClassReader.SKIP_DEBUG
            | org.objectweb.asm.ClassReader.SKIP_FRAMES)
        assertEquals("Synthetic should have exactly one <init>", 1, ctorCount[0])
        assertEquals("Synthetic <init> should be no-arg",
            "()V", ctorDescriptor[0])
    }

    // ── annotation preservation (Spring web) ───────────────────────
    // These run only when spring-web is on the build-plugin's test
    // classpath (transitively from the Spring Boot Gradle plugin
    // classpath — true for most test runs; skipped when absent so the
    // tests don't fail in the minimal-build case).

    private static Class<? extends Annotation> webAnnotation(String fqcn) {
        try {
            return Class.forName(fqcn).asSubclass(Annotation)
        } catch (ClassNotFoundException | ClassCastException e) {
            return null
        }
    }

    @Test
    void realExample_hello_synthetic_preservesRestController() throws Exception {
        Class<? extends Annotation> restControllerCls =
            webAnnotation('org.springframework.web.bind.annotation.RestController')
        if (restControllerCls == null) {
            org.junit.Assume.assumeNoException(
                new ClassNotFoundException(
                    'org.springframework.web.bind.annotation.RestController'))
        }
        Class<?> synth = loadExampleSynthetic(
            'com/archipelago/pagination/example/web/HelloController.class')
        Annotation rc = synth.getAnnotation(restControllerCls)
        assertNotNull("Synthetic should preserve @RestController", rc)
    }

    @Test
    void realExample_hello_synthetic_preservesRequestMapping() throws Exception {
        Class<? extends Annotation> requestMappingCls =
            webAnnotation('org.springframework.web.bind.annotation.RequestMapping')
        if (requestMappingCls == null) {
            org.junit.Assume.assumeNoException(
                new ClassNotFoundException(
                    'org.springframework.web.bind.annotation.RequestMapping'))
        }
        Class<?> synth = loadExampleSynthetic(
            'com/archipelago/pagination/example/web/HelloController.class')
        Annotation rmAnno = synth.getAnnotation(requestMappingCls)
        assertNotNull("Synthetic should preserve @RequestMapping", rmAnno)
        Object values = requestMappingCls.getMethod('value').invoke(rmAnno)
        assertTrue("Expected value() to be String[]", values instanceof String[])
        String[] arr = (String[]) values
        assertEquals(1, arr.length)
        assertEquals('/api/hello', arr[0])
    }
}
