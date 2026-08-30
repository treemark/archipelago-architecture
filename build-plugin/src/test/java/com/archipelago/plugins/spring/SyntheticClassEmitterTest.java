package com.archipelago.plugins.spring;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link SyntheticClassEmitter}.
 *
 * <p>Session 28: the synthetic-stub generator is now
 * general-purpose (replaces the Session 25
 * {@code SyntheticControllerClassEmitter}). The
 * controller-path behaviour is preserved (see the existing
 * {@code SpringOpenApiSyntheticClassTest.groovy}, which is
 * {@code @Ignore}d but documents the same shape), and three
 * new surfaces are added:
 *
 * <ol>
 *   <li>The DTO mode — emits only public no-arg non-void
 *       methods that match the JavaBean-getter predicate, OR
 *       all such methods if the source class is a record
 *       ({@code ACC_RECORD}).</li>
 *   <li>The superclass modes — same filtering rule as the
 *       seed (controller supertypes admit mapping-annotated
 *       methods; DTO supertypes admit getters).</li>
 *   <li>The enum pass-through — classes with {@code ACC_ENUM}
 *       are copied verbatim, not synthesised.</li>
 * </ol>
 *
 * <p>All tests build a minimal class file in-memory via
 * ASM, run it through the emitter, and either (a) reload it
 * with a fresh {@code URLClassLoader} and check JVM
 * verifier acceptance + reflection metadata, or (b) re-read
 * the emitted bytes with ASM and assert on the structure
 * directly. The first style is the regression guard for the
 * JVM verifier (the Session 21 {@code <init>} super-call
 * fix), the second is the cleaner way to assert on the
 * emitter's contract.
 */
public class SyntheticClassEmitterTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File workDir;
    private File classesDir;

    @Before
    public void setUp() throws IOException {
        workDir = tmp.newFolder("synthetic-emitter");
        classesDir = tmp.newFolder("classes");
    }

    // ── controller mode ──────────────────────────────────────

    /**
     * Controller with a single public {@code @GetMapping}
     * method. Synthetic should preserve the mapping method
     * (with annotations) and a no-arg {@code <init>}; should
     * drop any field.
     */
    @Test
    public void controller_emitsMappingMethodAndDropsField()
            throws Exception {
        File source = writeToClasses(
            "test/MyController", buildControllerClass(
                "test/MyController",
                "test/MyResponse",
                "Lorg/springframework/web/bind/annotation/GetMapping;",
                true /* withField */));
        File out = new File(workDir, "MyController.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);

        // Re-read the synthetic and inspect its structure.
        SyntheticStructure s = readStructure(out);
        assertEquals("test/MyController", s.fqcn);
        assertEquals("java/lang/Object", s.superName);
        assertEquals(0, s.interfaces == null ? 0 : s.interfaces.length);
        assertEquals("Synthetic should have no fields", 0, s.fields.size());
        assertTrue("Synthetic should have getThing",
            s.methodNames.contains("getThing"));
        assertTrue("Synthetic should have no-arg <init>",
            s.methodNames.contains("<init>"));
        assertEquals("Synthetic <init> must be no-arg",
            1, s.noArgInitCount);
        // The mapping annotation should still be on getThing.
        assertTrue("getThing must carry the mapping annotation",
            s.mappingAnnotated.contains("getThing"));
    }

    /**
     * Controller with both a mapping-annotated method and a
     * non-mapping public helper. Synthetic should preserve
     * the mapping method but drop the helper.
     */
    @Test
    public void controller_dropsNonMappingHelper() throws Exception {
        File source = writeToClasses(
            "test/Ctl",
            buildControllerWithHelper("test/Ctl"));
        File out = new File(workDir, "Ctl.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);
        SyntheticStructure s = readStructure(out);
        assertTrue("getThing must be present", s.methodNames.contains("getThing"));
        assertFalse("helper must be dropped",
            s.methodNames.contains("helper"));
    }

    /**
     * Session 29 regression test. Controller with two
     * mapping-annotated methods. The synthetic must emit
     * BOTH (with their mapping annotations preserved), not
     * just the last one. The session 28
     * {@code precomputeMappingMethods} tracked per-method
     * state on the ClassVisitor and gated emission on the
     * ClassVisitor's own {@code visitEnd}, which fires once
     * at class-end with the fields still holding the
     * identity of the last method. The result was a
     * precomputed set of size 1, and the emit pass dropped
     * every earlier method. This is the test that would
     * have caught the regression in session 28; the existing
     * 12 tests all built single-method controllers, which
     * the bug happened to handle correctly.
     */
    @Test
    public void controller_emitsAllMappingMethods() throws Exception {
        File source = writeToClasses(
            "test/MultiCtl",
            buildControllerWithTwoMappingMethods(
                "test/MultiCtl",
                "test/FirstResp",
                "test/SecondResp",
                "Lorg/springframework/web/bind/annotation/GetMapping;"));
        File out = new File(workDir, "MultiCtl.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);
        SyntheticStructure s = readStructure(out);
        // Both mapping methods must survive. Under the bug,
        // only getSecond (the last) would be in the set.
        assertTrue("getFirst must be present, was: " + s.methodNames,
            s.methodNames.contains("getFirst"));
        assertTrue("getSecond must be present, was: " + s.methodNames,
            s.methodNames.contains("getSecond"));
        // And both must still carry the mapping annotation.
        assertTrue("getFirst must carry the mapping annotation",
            s.mappingAnnotated.contains("getFirst"));
        assertTrue("getSecond must carry the mapping annotation",
            s.mappingAnnotated.contains("getSecond"));
        // No other methods besides the no-arg <init> and
        // the two mapping methods.
        assertEquals(
            "Synthetic should have exactly <init>, getFirst, getSecond: "
                + s.methodNames, 3, s.methodNames.size());
    }

    /**
     * Session 29 regression test (second leaf). A DTO
     * class with multiple declared constructors (e.g.
     * Lombok-generated data classes like {@code SortBy}
     * with a no-arg {@code <init>} and a parameterised
     * {@code <init>}) must produce a synthetic with
     * exactly one no-arg {@code <init>()V}. The session
     * 28 {@code emitSynthetic} called {@code emitNoArgInit}
     * for every {@code <init>} visit — no-arg and
     * parameterised — which generated duplicate
     * {@code <init>()V} entries and failed the JVM
     * verifier with "Duplicate method name
     * \"<init>\" with signature \"()V\"". The fix gates
     * the no-arg emit on a once-per-emit flag.
     */
    @Test
    public void dto_emitsSingleNoArgInitWhenMultipleConstructors()
            throws Exception {
        File source = writeToClasses(
            "test/LombokDto",
            buildDtoWithTwoConstructors("test/LombokDto"));
        File out = new File(workDir, "LombokDto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertEquals(
            "Synthetic should have exactly one no-arg <init>()V, "
                + "initDescriptors=" + s.initDescriptors,
            1, s.noArgInitCount);
        // And no parameterised <init> at all.
        for (String desc : s.initDescriptors) {
            assertFalse("Synthetic must not have a parameterised <init>: "
                + desc, desc.startsWith("(") && !desc.startsWith("()"));
        }
    }

    /**
     * Controller with a constructor that takes a parameter.
     * The synthetic must replace the original constructor
     * with a no-arg one (Session 23 fix), and the
     * constructor's parameter type must NOT appear in the
     * synthetic's declared-constructors list.
     */
    @Test
    public void controller_replacesConstructorWithNoArg() throws Exception {
        File source = writeToClasses(
            "test/Ctl",
            buildClassWithParamCtor("test/Ctl",
                "Ltest/SomeService;"));
        File out = new File(workDir, "Ctl.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);
        SyntheticStructure s = readStructure(out);
        assertEquals(1, s.noArgInitCount);
        // No declared <init> with a parameter.
        for (String desc : s.initDescriptors) {
            assertFalse("Synthetic must not have a parameterised <init>: "
                + desc, desc.startsWith("(") && !desc.startsWith("()"));
        }
    }

    /**
     * Class walked in {@code SUPERCLASS_OF_CONTROLLER} mode
     * with a public {@code @GetMapping} method. Synthetic
     * should emit the mapping method (Spring walks the
     * hierarchy for inherited mapping annotations).
     */
    @Test
    public void controllerSuperclass_emitsMappingMethod()
            throws Exception {
        File source = writeToClasses(
            "test/BaseController",
            buildControllerClass("test/BaseController",
                "test/Resp",
                "Lorg/springframework/web/bind/annotation/GetMapping;",
                false));
        File out = new File(workDir, "BaseController.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.SUPERCLASS_OF_CONTROLLER);
        SyntheticStructure s = readStructure(out);
        assertTrue(s.methodNames.contains("getThing"));
    }

    // ── DTO mode ──────────────────────────────────────────────

    /**
     * Plain POJO DTO with a JavaBean getter and a public
     * non-getter. Synthetic should emit only the getter.
     */
    @Test
    public void dto_emitsGettersAndDropsHelpers() throws Exception {
        File source = writeToClasses(
            "test/Dto",
            buildPlainDto("test/Dto"));
        File out = new File(workDir, "Dto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertTrue("getName must be present",
            s.methodNames.contains("getName"));
        assertFalse("helper must be dropped",
            s.methodNames.contains("helper"));
        assertEquals(0, s.fields.size());
        assertEquals(1, s.noArgInitCount);
    }

    /**
     * Plain POJO DTO with a {@code isX} getter. The getter
     * starts with {@code is} followed by an uppercase
     * letter; should be admitted by the JavaBean-getter
     * predicate.
     */
    @Test
    public void dto_emitsIsGetter() throws Exception {
        File source = writeToClasses(
            "test/Dto",
            buildIsGetterDto("test/Dto"));
        File out = new File(workDir, "Dto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertTrue(s.methodNames.contains("isActive"));
    }

    /**
     * Record DTO. Records get a permissive pass: every
     * public no-arg non-void method is emitted, regardless
     * of name. So {@code name()} and {@code species()} (the
     * record's component accessors) should be present even
     * though they don't match the JavaBean-getter predicate.
     */
    @Test
    public void dto_record_emitsAllAccessors() throws Exception {
        File source = writeToClasses(
            "test/RDto",
            buildRecordDto("test/RDto"));
        File out = new File(workDir, "RDto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertTrue("Record component accessor 'name' must be present",
            s.methodNames.contains("name"));
        assertTrue("Record component accessor 'species' must be present",
            s.methodNames.contains("species"));
    }

    /**
     * Session 30: a record's {@code Record} attribute
     * (its components) must survive the synthetic rewrite.
     * Before the fix, the emitter's {@code visit(...)}
     * override hard-coded the synthetic's
     * {@code superName = java/lang/Object}, which caused
     * ASM's {@code ClassWriter} to silently drop
     * {@code visitRecordComponent} callbacks (the writer
     * enforces a record-specific invariant: a class with
     * a {@code Record} attribute must extend
     * {@code java.lang.Record}). With the fix, the
     * synthetic for a record source extends
     * {@code java/lang/Record} and the components are
     * forwarded. This is the test the session 28
     * {@code dto_record_emitsAllAccessors} regression
     * guard should have caught but didn't — it only
     * checked method-name presence, not the
     * {@code Record} attribute itself.
     */
    @Test
    public void dto_record_preservesRecordAttribute()
            throws Exception {
        File source = writeToClasses(
            "test/RDtoReal",
            buildRealRecordDto("test/RDtoReal",
                "name", "Ljava/lang/String;",
                "count", "I"));
        File out = new File(workDir, "RDtoReal.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertTrue("Synthetic must carry ACC_RECORD",
            s.isRecord);
        assertEquals("Synthetic superName must be Record "
            + "(ClassWriter record-superclass invariant)",
            "java/lang/Record", s.superName);
        assertEquals("Record attribute must carry both "
            + "components in declaration order",
            java.util.Arrays.asList("name", "count"),
            s.recordComponentNames);
        assertEquals("Component descriptors must match the "
            + "source's",
            java.util.Arrays.asList(
                "Ljava/lang/String;", "I"),
            s.recordComponentDescriptors);
        // Accessor methods still present (existing
        // dto_record_emitsAllAccessors contract).
        assertTrue("name() accessor must be present",
            s.methodNames.contains("name"));
        assertTrue("count() accessor must be present",
            s.methodNames.contains("count"));
        // For records, the synthetic emits the
        // canonical <init>(<comp-types>)V (so Jackson /
        // JDK14Util can find it — see emitCanonicalInit).
        // The source's record has exactly one <init>
        // (the canonical), so the synthetic also has
        // exactly one. A no-arg <init>()V is emitted
        // only when the source has multiple <init>
        // methods (Lombok-style data classes); records
        // never do.
        assertEquals(
            "Synthetic record must have exactly one <init>",
            1, s.initDescriptors.size());
        assertTrue(
            "Synthetic <init> must be the canonical one",
            s.initDescriptors.contains(
                "(Ljava/lang/String;I)V"));
        // Relocate the synthetic into a package-shaped
        // subdir so URLClassLoader can find it by FQN
        // (mirror the synthetic_initIsJvmLoadable
        // pattern).
        File pkgDir = new File(workDir, "test");
        pkgDir.mkdirs();
        File relocated = new File(pkgDir, "RDtoReal.class");
        if (relocated.exists()) {
            relocated.delete();
        }
        assertTrue(out.renameTo(relocated));
        // Strongest assertion: the synthetic is reflectively
        // loadable and Class.getRecordComponents() returns
        // the same components. Catches a synthetic that's
        // structurally right (Record attribute present)
        // but JVM-verifier-rejected (wrong super-call in
        // <init>).
        java.net.URLClassLoader cl = new java.net.URLClassLoader(
            new java.net.URL[] { workDir.toURI().toURL() },
            getClass().getClassLoader());
        try {
            Class<?> loaded = Class.forName(
                "test.RDtoReal", true, cl);
            assertNotNull(loaded);
            java.lang.reflect.RecordComponent[] comps =
                loaded.getRecordComponents();
            assertNotNull("getRecordComponents() must not "
                + "return null on a record", comps);
            assertEquals("Loaded record must expose 2 "
                + "components", 2, comps.length);
            assertEquals("name", comps[0].getName());
            assertEquals("count", comps[1].getName());
            assertEquals(String.class, comps[0].getType());
            assertEquals(int.class, comps[1].getType());
        } finally {
            try { cl.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * Session 30: component-level annotations on a
     * record's source {@code RecordComponent} attribute
     * must survive the synthetic rewrite. The synthetic
     * has a fresh {@code <init>} and the accessors are
     * re-emitted from the source's methods, so the
     * annotations are not on the synthetic's
     * <em>methods</em> — they're on the
     * <em>components</em> in the synthetic's
     * {@code Record} attribute, where reflection
     * ({@code RecordComponent.getAnnotation(...)})
     * finds them. This is the second half of the session
     * 28 next-step #1.
     */
    @Test
    public void dto_record_preservesComponentAnnotations()
            throws Exception {
        // Write the @Marker annotation class into the
        // work dir (same dir as the synthetic, in a
        // package-shaped subdir) so URLClassLoader can
        // resolve it via Class.forName. Avoid using
        // classesDir for the Marker because the
        // URLClassLoader's parent (the JUnit system
        // classloader) takes precedence over the URL
        // list for non-existent classes and would throw
        // ClassNotFoundException before URLClassLoader
        // walks its URLs.
        File markerDir = new File(workDir, "test/anno");
        markerDir.mkdirs();
        File markerFile = new File(markerDir, "Marker.class");
        try (FileOutputStream fos =
                new FileOutputStream(markerFile)) {
            fos.write(buildMarkerAnnotationClass());
        }
        File source = writeToClasses(
            "test/RDtoAnnotated",
            buildAnnotatedRecordDto(
                "test/RDtoAnnotated",
                "Ltest/anno/Marker;"));
        File out = new File(workDir, "RDtoAnnotated.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        // Relocate the synthetic into a package-shaped
        // subdir so URLClassLoader can find it by FQN.
        File pkgDir = new File(workDir, "test");
        pkgDir.mkdirs();
        File relocated = new File(pkgDir,
            "RDtoAnnotated.class");
        if (relocated.exists()) {
            relocated.delete();
        }
        assertTrue(out.renameTo(relocated));
        // Strongest assertion: load and read back via
        // reflection. RecordComponent.getAnnotation(...)
        // is the API Springdoc would use.
        java.net.URLClassLoader cl = new java.net.URLClassLoader(
            new java.net.URL[] { workDir.toURI().toURL() },
            getClass().getClassLoader());
        try {
            Class<?> loaded = Class.forName(
                "test.RDtoAnnotated", true, cl);
            assertNotNull(loaded);
            java.lang.reflect.RecordComponent[] comps =
                loaded.getRecordComponents();
            assertNotNull(comps);
            assertEquals(1, comps.length);
            @SuppressWarnings("unchecked")
            Class<? extends java.lang.annotation.Annotation>
                markerClass = (Class<? extends java.lang.annotation.Annotation>)
                    Class.forName("test.anno.Marker", true, cl);
            java.lang.annotation.Annotation anno =
                comps[0].getAnnotation(markerClass);
            assertNotNull("Component annotation must survive "
                + "the synthetic rewrite", anno);
        } finally {
            try { cl.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * Class walked in {@code SUPERCLASS_OF_DTO} mode with
     * a JavaBean getter. Synthetic should emit the getter.
     */
    @Test
    public void dtoSuperclass_emitsGetters() throws Exception {
        File source = writeToClasses(
            "test/BaseDto",
            buildPlainDto("test/BaseDto"));
        File out = new File(workDir, "BaseDto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.SUPERCLASS_OF_DTO);
        SyntheticStructure s = readStructure(out);
        assertTrue(s.methodNames.contains("getName"));
    }

    /**
     * DTO with a method that has parameters (e.g.
     * {@code toBuilder()}). DTO mode requires no-arg, so
     * this method must be dropped.
     */
    @Test
    public void dto_dropsMethodsWithParameters() throws Exception {
        File source = writeToClasses(
            "test/Dto",
            buildDtoWithHelper("test/Dto"));
        File out = new File(workDir, "Dto.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        SyntheticStructure s = readStructure(out);
        assertFalse("toBuilder(int) must be dropped",
            s.methodNames.contains("toBuilder"));
    }

    // ── enum pass-through ────────────────────────────────────

    /**
     * Enum class. The emitter must detect {@code ACC_ENUM}
     * and copy the original bytes verbatim, NOT synthesise.
     * The structural skeleton of an enum (the $VALUES array,
     * the generated values()/valueOf(String) methods, the
     * enum-constant fields) cannot be reconstructed by a
     * general-purpose emitter.
     */
    @Test
    public void enum_isCopiedVerbatim() throws Exception {
        File source = writeToClasses(
            "test/MyEnum",
            buildEnumClass("test/MyEnum"));
        File out = new File(workDir, "MyEnum.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.DTO);
        // The synthetic should be byte-for-byte identical to
        // the source (enum pass-through).
        assertArrayEquals(
            "Enum class must be copied verbatim",
            readAllBytes(source),
            readAllBytes(out));
    }

    // ── structural-skeleton contract (all non-enum modes) ────

    /**
     * The Session 21 fix: the synthetic's {@code <init>}
     * must call {@code super()} before returning, otherwise
     * the JVM verifier rejects the class at load time with
     * "Constructor must call super() or this() before
     * return". Load the synthetic via URLClassLoader and
     * confirm it can be reflectively loaded (which would
     * fail with VerifyError if the super-call were missing).
     */
    @Test
    public void synthetic_initIsJvmLoadable() throws Exception {
        File source = writeToClasses(
            "test/Ctl",
            buildControllerClass("test/Ctl", "test/R",
                "Lorg/springframework/web/bind/annotation/GetMapping;",
                true));
        File out = new File(workDir, "Ctl.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);
        // Move into a package-shaped dir so URLClassLoader
        // can find it by FQN.
        File pkgDir = new File(workDir, "test");
        pkgDir.mkdirs();
        File relocated = new File(pkgDir, "Ctl.class");
        if (relocated.exists()) {
            relocated.delete();
        }
        assertTrue(out.renameTo(relocated));
        URLClassLoader loader = new URLClassLoader(
            new URL[] { workDir.toURI().toURL() },
            getClass().getClassLoader());
        try {
            Class<?> synth = loader.loadClass("test.Ctl");
            assertNotNull(synth);
            // The synthetic should have a no-arg constructor.
            synth.getDeclaredConstructor();
        } finally {
            loader.close();
        }
    }

    /**
     * The synthetic's body for a non-void object-returning
     * method should be a {@code return null;} (or equivalent
     * one-instruction body). The point of this test is to
     * guard against regressions where the body instructions
     * reference types not on the classpath — which is the
     * session 24 verifier bug.
     */
    @Test
    public void synthetic_methodBodyIsSingleInstruction()
            throws Exception {
        File source = writeToClasses(
            "test/Ctl",
            buildControllerClass("test/Ctl", "test/R",
                "Lorg/springframework/web/bind/annotation/GetMapping;",
                false));
        File out = new File(workDir, "Ctl.class");
        SyntheticClassEmitter.emit(source, out,
            ClassTypeRefs.Mode.CONTROLLER_SEED);
        SyntheticStructure s = readStructure(out);
        // The single emitted method is getThing. Its code
        // length should be tiny (a few bytes: the
        // instruction + maybe maxs).
        Integer codeLen = s.codeLengths.get("getThing");
        assertNotNull("getThing code length missing", codeLen);
        assertTrue("getThing body should be <= 6 bytes (got " + codeLen + ")",
            codeLen <= 6);
    }

    // ── helpers ──────────────────────────────────────────────

    private static byte[] readAllBytes(File f) throws IOException {
        try (InputStream in = new java.io.FileInputStream(f)) {
            return readAllBytesFromStream(in);
        }
    }

    private static byte[] readAllBytesFromStream(InputStream in)
            throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private File writeToClasses(String fqcnOrInternal, byte[] bytes)
            throws IOException {
        // Accept either FQCN (dots) or internal name (slashes).
        String[] parts = fqcnOrInternal.replace('/', '.')
            .split("\\.");
        File pkg = classesDir;
        for (int i = 0; i < parts.length - 1; i++) {
            pkg = new File(pkg, parts[i]);
        }
        pkg.mkdirs();
        File f = new File(pkg, parts[parts.length - 1] + ".class");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(bytes);
        }
        return f;
    }

    /** Controller class with one mapping-annotated method
     *  and optionally one field. */
    private static byte[] buildControllerClass(
            String fqcn, String responseInternal,
            String mappingAnnotation, boolean withField) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        if (withField) {
            cw.visitField(Opcodes.ACC_PRIVATE,
                "someField", "Ljava/lang/Object;",
                null, null).visitEnd();
        }
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        MethodVisitor m = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getThing",
            "()L" + responseInternal + ";", null, null);
        m.visitAnnotation(mappingAnnotation, true).visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.ACONST_NULL);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(1, 1);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Controller class with two mapping-annotated methods
     * (each returning a distinct response type), for the
     * Session 29 regression test. The methods are emitted
     * in source order; the first is the "earlier" method
     * that the broken session 28
     * {@code precomputeMappingMethods} would drop
     * (it kept only the last method).
     */
    private static byte[] buildControllerWithTwoMappingMethods(
            String fqcn, String firstRespInternal,
            String secondRespInternal,
            String mappingAnnotation) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        // First mapping method (the one the bug would drop).
        MethodVisitor first = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getFirst",
            "()L" + firstRespInternal + ";", null, null);
        first.visitAnnotation(mappingAnnotation, true).visitEnd();
        first.visitCode();
        first.visitInsn(Opcodes.ACONST_NULL);
        first.visitInsn(Opcodes.ARETURN);
        first.visitMaxs(1, 1);
        first.visitEnd();
        // Second mapping method (the one the bug kept).
        MethodVisitor second = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getSecond",
            "()L" + secondRespInternal + ";", null, null);
        second.visitAnnotation(mappingAnnotation, true).visitEnd();
        second.visitCode();
        second.visitInsn(Opcodes.ACONST_NULL);
        second.visitInsn(Opcodes.ARETURN);
        second.visitMaxs(1, 1);
        second.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * DTO class with two declared constructors — a no-arg
     * {@code <init>()V} and a parameterised
     * {@code <init>(Ljava/lang/String;)V}. Mirrors the
     * shape of a Lombok-generated data class
     * (e.g. {@code SortBy}). The synthetic must emit
     * exactly one no-arg {@code <init>()V} regardless of
     * how many constructors the source declares; see
     * {@code dto_emitsSingleNoArgInitWhenMultipleConstructors}.
     */
    private static byte[] buildDtoWithTwoConstructors(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        // No-arg ctor.
        MethodVisitor noArg = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        noArg.visitCode();
        noArg.visitVarInsn(Opcodes.ALOAD, 0);
        noArg.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        noArg.visitInsn(Opcodes.RETURN);
        noArg.visitMaxs(1, 1);
        noArg.visitEnd();
        // Parameterised ctor — a single String parameter
        // so the descriptor differs from the no-arg ctor.
        MethodVisitor param = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>",
            "(Ljava/lang/String;)V", null, null);
        param.visitCode();
        param.visitVarInsn(Opcodes.ALOAD, 0);
        param.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        param.visitInsn(Opcodes.RETURN);
        param.visitMaxs(1, 2);
        param.visitEnd();
        // A JavaBean getter so the DTO mode has something
        // to admit (otherwise the synthetic would be just
        // <init>, which is still a valid case but doesn't
        // exercise the multi-ctor path as fully).
        MethodVisitor get = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "getName",
            "()Ljava/lang/String;", null, null);
        get.visitCode();
        get.visitInsn(Opcodes.ACONST_NULL);
        get.visitInsn(Opcodes.ARETURN);
        get.visitMaxs(1, 1);
        get.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildControllerWithHelper(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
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

    private static byte[] buildClassWithParamCtor(
            String fqcn, String ctorParam) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>",
            "(" + ctorParam + ")V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildPlainDto(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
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

    private static byte[] buildIsGetterDto(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        MethodVisitor is = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "isActive",
            "()Z", null, null);
        is.visitCode();
        is.visitInsn(Opcodes.ICONST_0);
        is.visitInsn(Opcodes.IRETURN);
        is.visitMaxs(1, 1);
        is.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildRecordDto(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        // ACC_FINAL is implicit for records. The
        // legacy fixture didn't set it because the
        // session 28 test (dto_record_emitsAllAccessors)
        // only checks method names and never loads the
        // class; the JVM doesn't reject the class for
        // missing ACC_FINAL — it just degrades the
        // record-ness to false on load. Setting it here
        // makes the legacy fixture match real record
        // classes (ShellForm, etc.) and is harmless for
        // the existing test.
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER
                | Opcodes.ACC_FINAL | Opcodes.ACC_RECORD,
            fqcn, null, "java/lang/Record", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>",
            "(Ljava/lang/String;Ljava/lang/String;)V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Record", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        // name() — record component accessor
        MethodVisitor name = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "name",
            "()Ljava/lang/String;", null, null);
        name.visitCode();
        name.visitInsn(Opcodes.ACONST_NULL);
        name.visitInsn(Opcodes.ARETURN);
        name.visitMaxs(1, 1);
        name.visitEnd();
        // species() — record component accessor
        MethodVisitor species = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "species",
            "()Ljava/lang/String;", null, null);
        species.visitCode();
        species.visitInsn(Opcodes.ACONST_NULL);
        species.visitInsn(Opcodes.ARETURN);
        species.visitMaxs(1, 1);
        species.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }


    /**
     * Session 30: build a real Java record with a real
     * {@code Record} attribute. Unlike the legacy
     * {@link #buildRecordDto} (which sets {@code ACC_RECORD}
     * but never calls {@code cw.visitRecordComponent(...)}),
     * this fixture emits the components via
     * {@link RecordComponentVisitor}. The resulting class
     * is structurally a valid record —
     * {@code Class.getRecordComponents()} returns the
     * components if the synthetic can be loaded by the JVM.
     *
     * <p>Components are passed as alternating
     * {@code (name, descriptor)} pairs, e.g.
     * {@code buildRealRecordDto("test/R", "name", "Ljava/lang/String;", "count", "I")}.
     * Each component gets a public no-arg accessor that
     * returns the default value for its type.
     */
    private static byte[] buildRealRecordDto(String fqcn,
            String... componentPairs) {
        if (componentPairs.length % 2 != 0) {
            throw new IllegalArgumentException(
                "components must be (name, descriptor) pairs");
        }
        // COMPUTE_MAXS: record canonical constructors have
        // JVM-verifier-enforced maxs/locals (the verifier
        // checks that the constructor's locals match the
        // record's component shape). Hand-computing them
        // is error-prone; let the writer compute them.
        ClassWriter cw = new ClassWriter(
            ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER
                | Opcodes.ACC_FINAL | Opcodes.ACC_RECORD,
            fqcn, null, "java/lang/Record", null);
        // Canonical constructor descriptor: each
        // component's descriptor concatenated.
        StringBuilder ctorDesc = new StringBuilder("(");
        for (int i = 0; i < componentPairs.length; i += 2) {
            ctorDesc.append(componentPairs[i + 1]);
        }
        ctorDesc.append(")V");
        // Canonical constructor: just calls Record.<init>
        // (real records would assign to fields, but the
        // emitter drops fields, so the canonical
        // constructor's body is irrelevant).
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>",
            ctorDesc.toString(), null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Record", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(0, 0);  // ignored: COMPUTE_MAXS
        ctor.visitEnd();
        // Emit each component's Record attribute entry
        // and its public no-arg accessor.
        for (int i = 0; i < componentPairs.length; i += 2) {
            String compName = componentPairs[i];
            String compDesc = componentPairs[i + 1];
            cw.visitRecordComponent(
                compName, compDesc, null).visitEnd();
            MethodVisitor acc = cw.visitMethod(
                Opcodes.ACC_PUBLIC, compName,
                "()" + compDesc, null, null);
            acc.visitCode();
            // Default value: null for objects, 0 for int, etc.
            if (compDesc.startsWith("L")
                    || compDesc.startsWith("[")) {
                acc.visitInsn(Opcodes.ACONST_NULL);
                acc.visitInsn(Opcodes.ARETURN);
            } else if ("I".equals(compDesc)
                    || "Z".equals(compDesc)
                    || "B".equals(compDesc)
                    || "C".equals(compDesc)
                    || "S".equals(compDesc)) {
                acc.visitInsn(Opcodes.ICONST_0);
                acc.visitInsn(Opcodes.IRETURN);
            } else if ("J".equals(compDesc)) {
                acc.visitInsn(Opcodes.LCONST_0);
                acc.visitInsn(Opcodes.LRETURN);
            } else if ("F".equals(compDesc)) {
                acc.visitInsn(Opcodes.FCONST_0);
                acc.visitInsn(Opcodes.FRETURN);
            } else if ("D".equals(compDesc)) {
                acc.visitInsn(Opcodes.DCONST_0);
                acc.visitInsn(Opcodes.DRETURN);
            } else {
                acc.visitInsn(Opcodes.ACONST_NULL);
                acc.visitInsn(Opcodes.ARETURN);
            }
            acc.visitMaxs(0, 0);  // ignored: COMPUTE_MAXS
            acc.visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Session 30: build a single-component record whose
     * component carries a {@code @Marker} annotation. Used
     * by {@code dto_record_preservesComponentAnnotations}
     * to assert the annotation round-trips through the
     * synthetic. The {@code Marker} annotation is
     * hand-rolled via ASM (no Java source).
     */
    private static byte[] buildAnnotatedRecordDto(String fqcn,
            String markerAnnoDesc) {
        // COMPUTE_MAXS: see buildRealRecordDto above.
        ClassWriter cw = new ClassWriter(
            ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER
                | Opcodes.ACC_FINAL | Opcodes.ACC_RECORD,
            fqcn, null, "java/lang/Record", null);
        // Canonical ctor: (Ljava/lang/String;)V
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>",
            "(Ljava/lang/String;)V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Record", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(0, 0);  // ignored: COMPUTE_MAXS
        ctor.visitEnd();
        // Single component "value" with a
        // RecordComponentVisitor that adds the @Marker
        // annotation. The annotation shows up on the
        // synthetic's Record attribute (not on the
        // accessor method), which is what
        // RecordComponent.getAnnotation(...) reads.
        RecordComponentVisitor rcv = cw.visitRecordComponent(
            "value", "Ljava/lang/String;", null);
        rcv.visitAnnotation(markerAnnoDesc, true).visitEnd();
        rcv.visitEnd();
        // Accessor.
        MethodVisitor valueAcc = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "value",
            "()Ljava/lang/String;", null, null);
        valueAcc.visitCode();
        valueAcc.visitInsn(Opcodes.ACONST_NULL);
        valueAcc.visitInsn(Opcodes.ARETURN);
        valueAcc.visitMaxs(0, 0);  // ignored: COMPUTE_MAXS
        valueAcc.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Session 30: hand-roll a {@code @Marker} annotation
     * class (Java runtime annotations). Used by the
     * {@code dto_record_preservesComponentAnnotations} test
     * to load and inspect the synthetic's record-component
     * annotation via reflection. Source-free because the
     * build-plugin's test classpath is not a real Java
     * source root.
     */
    static byte[] buildMarkerAnnotationClass() {
        ClassWriter cw = new ClassWriter(0);
        // Real Java annotation types carry ACC_ABSTRACT
        // (implicitly abstract) and explicitly do NOT
        // carry ACC_SUPER. The JVM rejects annotation
        // types with "Illegal class modifiers" if
        // ACC_SUPER is set. The flags here match
        // `javac`'s output for a hand-written
        // `@interface Marker` (verified via javap -v).
        //
        // Also: add @Retention(RetentionPolicy.RUNTIME)
        // so the annotation is visible at runtime via
        // RecordComponent.getAnnotation(...). Without
        // RUNTIME retention, getAnnotation returns null
        // (the annotation defaults to CLASS retention
        // and is dropped from the runtime-visible set).
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC
                | Opcodes.ACC_ABSTRACT
                | Opcodes.ACC_ANNOTATION
                | Opcodes.ACC_INTERFACE,
            "test/anno/Marker", null,
            "java/lang/Object",
            new String[] { "java/lang/annotation/Annotation" });
        org.objectweb.asm.AnnotationVisitor anno = cw.visitAnnotation(
            "Ljava/lang/annotation/Retention;", true);
        anno.visitEnum("value", "Ljava/lang/annotation/RetentionPolicy;", "RUNTIME");
        anno.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }


    private static byte[] buildDtoWithHelper(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
            fqcn, null, "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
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
        MethodVisitor tb = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "toBuilder",
            "(I)Ljava/lang/String;", null, null);
        tb.visitCode();
        tb.visitInsn(Opcodes.ACONST_NULL);
        tb.visitInsn(Opcodes.ARETURN);
        tb.visitMaxs(1, 1);
        tb.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildEnumClass(String fqcn) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21,
            Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER | Opcodes.ACC_ENUM,
            fqcn, null, "java/lang/Enum", null);
        // The enum needs at least one constant and the
        // standard ctor. We don't need the methods to be
        // well-formed because the enum pass-through test
        // only checks byte-for-byte copy.
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC
                | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
            "A", "L" + fqcn + ";", null, null).visitEnd();
        MethodVisitor ctor = cw.visitMethod(
            Opcodes.ACC_PRIVATE, "<init>",
            "(Ljava/lang/String;I)V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitVarInsn(Opcodes.ALOAD, 1);
        ctor.visitVarInsn(Opcodes.ILOAD, 2);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Enum", "<init>", "(Ljava/lang/String;I)V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(3, 3);
        ctor.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Re-reads a .class file's structure for assertions. */
    private static SyntheticStructure readStructure(File f)
            throws IOException {
        SyntheticStructure s = new SyntheticStructure();
        byte[] bytes = readAllBytes(f);
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName,
                    String[] interfaces) {
                s.fqcn = name;
                s.superName = superName;
                s.interfaces = interfaces;
                s.isRecord = (access & Opcodes.ACC_RECORD) != 0;
            }
            @Override
            public FieldVisitor visitField(int access, String name,
                    String descriptor, String signature, Object value) {
                s.fields.add(name + ":" + descriptor);
                return null;
            }
            @Override
            public RecordComponentVisitor visitRecordComponent(
                    String name, String descriptor, String signature) {
                s.recordComponentNames.add(name);
                s.recordComponentDescriptors.add(descriptor);
                // Return a default visitor that forwards
                // annotation callbacks to the underlying
                // RecordComponentVisitor (so the writer
                // accepts them and they show up on the
                // emitted Record attribute). The test
                // doesn't currently assert on the
                // annotations; this is future-proofing for
                // dto_record_preservesComponentAnnotations.
                return new RecordComponentVisitor(Opcodes.ASM9) {};
            }
            @Override
            public MethodVisitor visitMethod(int access, String name,
                    String descriptor, String signature,
                    String[] exceptions) {
                s.methodNames.add(name);
                if ("<init>".equals(name)) {
                    s.initDescriptors.add(descriptor);
                    if ("()V".equals(descriptor)) {
                        s.noArgInitCount++;
                    }
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitCode() {
                        s.codeLengths.put(name, 0);  // mark present
                    }
                    @Override
                    public void visitInsn(int opcode) {
                        s.codeLengths.merge(name, 1, Integer::sum);
                    }
                    @Override
                    public void visitVarInsn(int opcode, int var) {
                        s.codeLengths.merge(name, 2, Integer::sum);
                    }
                    @Override
                    public void visitMethodInsn(int opcode, String owner,
                            String mname, String mdesc, boolean isInterface) {
                        s.codeLengths.merge(name, 3, Integer::sum);
                    }
                    @Override
                    public void visitLdcInsn(Object value) {
                        s.codeLengths.merge(name, 2, Integer::sum);
                    }
                    @Override
                    public void visitIntInsn(int opcode, int operand) {
                        s.codeLengths.merge(name, 2, Integer::sum);
                    }
                    @Override
                    public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                            String descriptor, boolean visible) {
                        if (SpringWebMappingAnnotations.DESCRIPTORS
                                .contains(descriptor)) {
                            s.mappingAnnotated.add(name);
                        }
                        return null;
                    }
                };
            }
        }, 0);
        return s;
    }

    /** Holder for the synthetic's class metadata. */
    private static final class SyntheticStructure {
        String fqcn;
        String superName;
        String[] interfaces;
        boolean isRecord;
        final Set<String> fields = new LinkedHashSet<>();
        final Set<String> methodNames = new LinkedHashSet<>();
        final List<String> initDescriptors = new ArrayList<>();
        int noArgInitCount;
        final java.util.Map<String, Integer> codeLengths =
            new java.util.HashMap<>();
        final Set<String> mappingAnnotated = new LinkedHashSet<>();
        // Session 30: capture the Record attribute's
        // component metadata. Names and descriptors are
        // stored in declaration order (the
        // RecordComponentVisitor callback order).
        final List<String> recordComponentNames =
            new ArrayList<>();
        final List<String> recordComponentDescriptors =
            new ArrayList<>();
    }
}
