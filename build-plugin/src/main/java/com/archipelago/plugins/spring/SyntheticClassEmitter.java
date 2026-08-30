package com.archipelago.plugins.spring;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Emit a synthetic stub {@code .class} file to {@code outputFile}
 * for {@code originalClassFile}. The synthetic is a structural
 * skeleton — a JVM-loadable class file with the original FQN,
 * class-level annotations, declared-method signatures (access
 * flags, name, descriptor, signature, exceptions, method-level
 * annotations, parameter annotations), but:
 *
 * <ul>
 *   <li>No fields.</li>
 *   <li>No declared constructors (a single no-arg public
 *       {@code <init>} is re-emitted with a super-call body).</li>
 *   <li>No static initialisers.</li>
 *   <li>No lambdas / synthetic / bridge methods.</li>
 *   <li>Empty method bodies (a default-value return
 *       instruction: {@code return;} for void, {@code return 0;}
 *       for primitives, {@code return null;} for object return).
 *       The class is concrete, not abstract, so each emitted
 *       method carries a one-instruction {@code Code} attribute
 *       that satisfies the JVM verifier.</li>
 *   <li>Superclass reset to {@code java.lang.Object}, no
 *       interfaces.</li>
 * </ul>
 *
 * <p>Which methods are emitted depends on the per-class
 * {@link ClassTypeRefs.Mode} passed in by the caller (the BFS
 * closure walker decides the role at enqueue time):
 *
 * <ul>
 *   <li>{@code CONTROLLER_SEED} / {@code SUPERCLASS_OF_CONTROLLER} —
 *       emit only public methods whose annotation set
 *       intersects {@link SpringWebMappingAnnotations#DESCRIPTORS}.
 *       This is the Session 20/23 controller behaviour,
 *       generalised to both controller seeds and their
 *       supertypes.</li>
 *   <li>{@code DTO} / {@code SUPERCLASS_OF_DTO} — emit only
 *       public no-arg non-void methods that either match the
 *       JavaBean-getter predicate ({@code getX} / {@code isX})
 *       or, if the source class has {@code ACC_RECORD}, every
 *       public no-arg non-void method regardless of name
 *       (record-component accessors). This matches the
 *       Session 27 BFS's getter rule.</li>
 * </ul>
 *
 * <p><b>Enum pass-through:</b> classes with the
 * {@code ACC_ENUM} flag are copied verbatim — the synthetic
 * generator's structural-skeleton rewrite does not preserve
 * the constant pool layout that the {@code Enum} reflective
 * methods ({@code values()}, {@code valueOf(String)}) depend
 * on, and re-emitting the enum's static initialiser by hand
 * is out of scope. The BFS may pull enums into the closure
 * (e.g. {@code Size} is the type of {@code ShellForm.size});
 * copying them verbatim keeps them loadable and reflectable.
 *
 * <p><b>Why a no-arg constructor on every synthetic:</b>
 * Spring's bean factory instantiates {@code @RestController}
 * beans by default. The no-arg constructor has no
 * parameters, so Spring's
 * {@code AutowiredAnnotationBeanPostProcessor} has nothing to
 * autowire. This both (a) avoids the Session 23
 * {@code UnsatisfiedDependencyException} footgun (the
 * original constructor with a parameter would otherwise
 * trigger autowire of an absent service) and (b) keeps the
 * class concrete (a class with no declared constructors is
 * legal but the explicit no-arg form is friendlier to the
 * bean factory's reflection).
 *
 * <p>Replaces the Session 25
 * {@code SyntheticControllerClassEmitter} (controller-only).
 * The controller path's behaviour is preserved: same no-arg
 * {@code <init>} with super-call, same default-value-return
 * method bodies, same annotation + signature + parameter-
 * annotation forwarding. The new file adds the four-mode
 * routing + the enum pass-through + the DTO getter filter.
 */
public final class SyntheticClassEmitter {

    private SyntheticClassEmitter() {}

    /**
     * Emit the synthetic stub for {@code originalClassFile} to
     * {@code outputFile}. The output file's parent directories
     * are NOT created; the caller (the Groovy task's temp-dir
     * write loop) is responsible for {@code mkdirs()}.
     *
     * @param originalClassFile the source {@code .class} file.
     * @param outputFile the destination {@code .class} file.
     * @param mode the per-class walk mode the BFS assigned to
     *             this FQCN. Determines which methods are
     *             emitted. Enums (source-class carries
     *             {@code ACC_ENUM}) are detected from the
     *             source file's access flags and bypass the
     *             mode-specific filter (verbatim copy).
     */
    public static void emit(File originalClassFile, File outputFile,
            ClassTypeRefs.Mode mode) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(originalClassFile);
            byte[] bytes = fis.readAllBytes();
            // Probe the source class for ACC_ENUM. A class
            // marked as an enum needs its constant pool
            // preserved verbatim (the Enum reflective methods
            // look up enum constants from a private static
            // array that the synthetic rewrite would not
            // recreate), so we just copy the bytes.
            final boolean[] flags = { false, false };
            // flags[0] = isEnum, flags[1] = isRecord
            new ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(int version, int access,
                            String name, String signature,
                            String superName, String[] interfaces) {
                        flags[0] = (access & Opcodes.ACC_ENUM) != 0;
                        flags[1] = (access & Opcodes.ACC_RECORD) != 0;
                    }
                },
                ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG
                    | ClassReader.SKIP_FRAMES);
            if (flags[0]) {
                Files.write(outputFile.toPath(), bytes);
                return;
            }
            emitSynthetic(bytes, outputFile, mode, flags[1]);
        } catch (IOException e) {
            throw new RuntimeException(
                "Failed to emit synthetic class for "
                + originalClassFile.getAbsolutePath(), e);
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    private static void emitSynthetic(byte[] sourceBytes, File outputFile,
            ClassTypeRefs.Mode mode, boolean isRecord)
            throws IOException {
        ClassWriter cw = new ClassWriter(
            ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        new ClassReader(sourceBytes).accept(
            new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, cw) {

                // Pre-compute the set of declared method
                // (name + descriptor) tuples that the source
                // class's controller methods carry, when the
                // mode is a controller mode. This lets the
                // visitMethod override decide admission in
                // O(1) per method.
                private final java.util.Set<String> mappingMethods =
                    precomputeMappingMethods(sourceBytes, mode);

                // Session 29: only one no-arg <init>()V is
                // emitted for the synthetic, on the first
                // <init> visit. Classes with multiple
                // declared constructors (e.g. Lombok-generated
                // data classes like SortBy with a no-arg
                // `<init>` and a parameterised `<init>`) would
                // otherwise produce duplicate `<init>` entries
                // and fail the JVM verifier with
                // "Duplicate method name "<init>" with
                // signature "()V"".
                private boolean noArgInitEmitted = false;

                // Session 30: capture the record's
                // component descriptors as
                // visitRecordComponent fires (ASM fires
                // record-components BEFORE methods, so
                // the list is fully populated by the
                // time visitMethod sees the canonical
                // <init>). Used to emit a canonical
                // record constructor on the synthetic
                // so Jackson / JDK14Util can find it
                // (without it, Jackson throws
                // "Failed to find the canonical Record
                // constructor" and Springdoc omits the
                // schema entirely).
                private final java.util.List<String>
                    recordComponentDescriptors =
                        new java.util.ArrayList<>();
                private boolean canonicalInitEmitted = false;

                @Override
                public void visit(int version, int access, String name,
                        String signature, String superName,
                        String[] interfaces) {
                    // Drop the superclass chain. For non-record
                    // classes, hard-code Object (session 28
                    // design: dropping the framework supertype
                    // chain — e.g. JpaRepository — is the whole
                    // point of the synthetic). For records,
                    // hard-code Record instead: ASM's
                    // ClassWriter enforces a record-specific
                    // invariant that a class with a Record
                    // attribute must extend java.lang.Record,
                    // and silently drops visitRecordComponent
                    // callbacks when the superclass is anything
                    // else (session 30). Keep the source-class
                    // access flags minus ACC_ABSTRACT (we don't
                    // re-emit abstract methods) and minus
                    // ACC_INTERFACE / ACC_ANNOTATION (we
                    // shouldn't see those in this path, but be
                    // defensive).
                    int newAccess = access
                        & ~(Opcodes.ACC_ABSTRACT
                            | Opcodes.ACC_INTERFACE
                            | Opcodes.ACC_ANNOTATION);
                    String newSuperName = isRecord
                        ? "java/lang/Record"
                        : "java/lang/Object";
                    super.visit(version, newAccess, name, signature,
                        newSuperName, null);
                }

                // Drop all fields.
                @Override
                public org.objectweb.asm.FieldVisitor visitField(
                        int access, String name, String descriptor,
                        String signature, Object value) {
                    return null;
                }

                // Session 30: forward the Record attribute so
                // Class.getRecordComponents() on the synthetic
                // returns the source's components. Without this
                // override, ASM's default forwarder would call
                // super.visitRecordComponent(...) on the writer,
                // but the writer's record-superclass invariant
                // (enforced in the class-level visit(...) call
                // above) silently drops those callbacks when
                // the superclass is java/lang/Object. With the
                // superName reset to java/lang/Record for record
                // sources, the writer accepts the forwarded
                // components and emits a Record attribute on
                // the synthetic. The component descriptor is
                // also captured so the canonical record
                // constructor can be emitted in visitMethod.
                @Override
                public org.objectweb.asm.RecordComponentVisitor visitRecordComponent(
                        String name, String descriptor, String signature) {
                    if (!isRecord) {
                        return null;
                    }
                    recordComponentDescriptors.add(descriptor);
                    return super.visitRecordComponent(
                        name, descriptor, signature);
                }

                @Override
                public MethodVisitor visitMethod(
                        int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    if ("<clinit>".equals(name)) {
                        return null;
                    }
                    if ("<init>".equals(name)) {
                        if (isRecord
                                && !canonicalInitEmitted
                                && !recordComponentDescriptors.isEmpty()) {
                            // Session 30: for records, emit
                            // the canonical <init>(<comp-types>)V
                            // FIRST (before the no-arg fallback).
                            // Jackson's JDK14Util looks up
                            // the canonical constructor by
                            // descriptor; without it the
                            // schema is omitted from the spec.
                            // The body just calls
                            // Record.<init>:()V and returns
                            // (the synthetic drops fields,
                            // so there's no field to assign
                            // to).
                            canonicalInitEmitted = true;
                            return emitCanonicalInit(
                                cw, recordComponentDescriptors);
                        }
                        if (noArgInitEmitted) {
                            return null;
                        }
                        noArgInitEmitted = true;
                        return emitNoArgInit(cw, isRecord);
                    }
                    if (!shouldEmitMethod(name, descriptor, access,
                            mode, isRecord, mappingMethods)) {
                        return null;
                    }
                    int newAccess = access
                        & ~(Opcodes.ACC_NATIVE
                            | Opcodes.ACC_SYNTHETIC
                            | Opcodes.ACC_BRIDGE
                            | Opcodes.ACC_FINAL);
                    MethodVisitor mv = super.visitMethod(
                        newAccess, name, descriptor, signature,
                        exceptions);
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        private boolean codeStarted = false;
                        @Override
                        public void visitCode() {
                            if (codeStarted) {
                                return;
                            }
                            codeStarted = true;
                            super.visitCode();
                            // Empty body: bare return for
                            // void, return 0 for primitives,
                            // return null for object return.
                            Type ret = Type.getReturnType(descriptor);
                            int sort = ret.getSort();
                            if (sort == Type.VOID) {
                                super.visitInsn(Opcodes.RETURN);
                            } else if (sort == Type.BOOLEAN
                                    || sort == Type.CHAR
                                    || sort == Type.BYTE
                                    || sort == Type.SHORT
                                    || sort == Type.INT) {
                                super.visitInsn(Opcodes.ICONST_0);
                                super.visitInsn(Opcodes.IRETURN);
                            } else if (sort == Type.LONG) {
                                super.visitInsn(Opcodes.LCONST_0);
                                super.visitInsn(Opcodes.LRETURN);
                            } else if (sort == Type.FLOAT) {
                                super.visitInsn(Opcodes.FCONST_0);
                                super.visitInsn(Opcodes.FRETURN);
                            } else if (sort == Type.DOUBLE) {
                                super.visitInsn(Opcodes.DCONST_0);
                                super.visitInsn(Opcodes.DRETURN);
                            } else {
                                super.visitInsn(Opcodes.ACONST_NULL);
                                super.visitInsn(Opcodes.ARETURN);
                            }
                            super.visitMaxs(0, 0);
                        }
                    };
                }
            }, 0);  // 0 = don't skip anything; we need annotations.
        byte[] syntheticBytes = cw.toByteArray();
        Files.write(outputFile.toPath(), syntheticBytes);
    }

    /**
     * Emit the no-arg public {@code <init>}()V that every
     * synthetic carries. Body:
     * {@code aload_0; invokespecial java/lang/Object.<init>:()V; return}.
     * The JVM verifier requires the super-call (without it,
     * a "Constructor must call super() or this() before
     * return" VerifyError fires at class-load time — the
     * Session 21 fix).
     *
     * <p>The writer is wrapped in a {@link MethodVisitor}
     * that drops the parameter-annotation-related callbacks
     * ({@code visitAnnotableParameterCount},
     * {@code visitParameterAnnotation},
     * {@code visitParameter}, and parameter-level
     * {@code visitTypeAnnotation}). The ClassReader forwards
     * these callbacks from the source class's
     * {@code <init>} — which may carry parameter annotations
     * (e.g. {@code @Autowired} on a constructor parameter,
     * or Jakarta {@code @Valid}/{@code @NotBlank} on a
     * record canonical constructor's parameters) — to the
     * writer for the new no-arg constructor. The new
     * constructor has descriptor {@code ()V} (0 parameters),
     * so the source's parameter-annotation indices
     * (e.g. index 2 for the third parameter) are out of
     * bounds for the new writer. The wrapping visitor
     * discards those callbacks silently; the source's
     * method-level annotations (if any) on the original
     * {@code <init>} are also dropped (the new
     * {@code <init>} is a fresh method with no annotations).
     *
     * <p><b>Session 30:</b> when {@code isRecord} is true,
     * the no-arg {@code <init>} calls
     * {@code java.lang.Record.<init>:()V} as its super-call
     * (instead of {@code java.lang.Object.<init>:()V}), to
     * match the synthetic's {@code superName = java/lang/Record}
     * (set in the class-level {@code visit(...)} override).
     * Without this, the JVM verifier rejects the class at
     * load time with
     * "Constructor must call super() or this()".
     */
    private static MethodVisitor emitNoArgInit(ClassWriter cw,
            boolean isRecord) {
        String superInternalName = isRecord
            ? "java/lang/Record"
            : "java/lang/Object";
        MethodVisitor mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL,
            superInternalName, "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        return new MethodVisitor(Opcodes.ASM9, mv) {
            // The source <init> may have method-level
            // annotations; we drop them (the new <init> is
            // a fresh method). We also drop
            // parameter-annotation callbacks (the new
            // <init> has 0 parameters).
            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                    String descriptor, boolean visible) {
                return null;
            }
            @Override
            public void visitAnnotableParameterCount(int parameterCount,
                    boolean visible) {
                // Drop: the new <init> has 0 parameters.
            }
            @Override
            public org.objectweb.asm.AnnotationVisitor visitParameterAnnotation(
                    int parameter, String descriptor, boolean visible) {
                return null;
            }
            @Override
            public void visitParameter(String name, int access) {
                // Drop: the new <init> has no named parameters.
            }
            @Override
            public org.objectweb.asm.AnnotationVisitor visitTypeAnnotation(
                    int typeRef,
                    org.objectweb.asm.TypePath typePath,
                    String descriptor, boolean visible) {
                // The new <init> has no parameter type
                // annotations. Forward non-parameter type
                // annotations (e.g. on the receiver or
                // return type) to the wrapped writer.
                if ((typeRef & 0xFF000000) == 0x01000000) {
                    // 0x01000000 = TARGET_TYPE_PARAMETER.
                    return null;
                }
                return super.visitTypeAnnotation(
                    typeRef, typePath, descriptor, visible);
            }
        };
    }

    /**
     * Session 30: emit the canonical record constructor
     * {@code <init>(<comp-types>)V} on the synthetic. The
     * descriptor is built from the record's component
     * descriptors (captured in {@code visitRecordComponent}).
     * The body is {@code aload_0; invokespecial
     * java/lang/Record.<init>:()V; return} — the
     * synthetic drops the component backing fields, so
     * there's nothing to assign; the JVM only requires
     * the canonical constructor's <em>shape</em>
     * (descriptor) to match the components.
     *
     * <p>Without this, Jackson's {@code JDK14Util.findCanonicalRecordConstructor}
     * throws {@code "Failed to find the canonical
     * Record constructor"}, Springdoc catches it as a
     * "graceful exception", and the schema is omitted
     * from the spec entirely. The no-arg {@code <init>()V}
     * (still emitted by {@link #emitNoArgInit}) is for
     * Spring's bean factory; both constructors coexist
     * on the synthetic.
     */
    private static MethodVisitor emitCanonicalInit(
            ClassWriter cw,
            java.util.List<String> componentDescriptors) {
        StringBuilder desc = new StringBuilder("(");
        for (String d : componentDescriptors) {
            desc.append(d);
        }
        desc.append(")V");
        MethodVisitor mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC, "<init>", desc.toString(),
            null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL,
            "java/lang/Record", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        return new MethodVisitor(Opcodes.ASM9, mv) {
            // Drop parameter-annotation-related callbacks:
            // the source's canonical constructor may have
            // component annotations (e.g. Jakarta
            // @NotBlank on a record component), and the
            // synthetic's canonical constructor has the
            // same parameters, so we forward them. The
            // annotations go on the synthetic's method
            // parameters (NOT the components — those are
            // in the Record attribute, emitted via
            // visitRecordComponent). This is intentional
            // (mirrors the source).
            @Override
            public void visitAnnotableParameterCount(
                    int parameterCount, boolean visible) {
                // Forward the parameter count.
                super.visitAnnotableParameterCount(
                    parameterCount, visible);
            }
            @Override
            public org.objectweb.asm.AnnotationVisitor visitParameterAnnotation(
                    int parameter, String descriptor, boolean visible) {
                return super.visitParameterAnnotation(
                    parameter, descriptor, visible);
            }
        };
    }

    /**
     * Pre-compute the set of declared (name, descriptor) pairs
     * whose method carries a Spring web mapping annotation.
     * Used by the controller mode to gate admission in O(1)
     * per method during the emit pass.
     *
     * <p>For DTO modes, the returned set is empty (the
     * admission check doesn't look at annotations).
     */
    private static java.util.Set<String> precomputeMappingMethods(
            byte[] sourceBytes, ClassTypeRefs.Mode mode) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (mode != ClassTypeRefs.Mode.CONTROLLER_SEED
                && mode != ClassTypeRefs.Mode.SUPERCLASS_OF_CONTROLLER) {
            return out;
        }
        new ClassReader(sourceBytes).accept(
            new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
                @Override
                public org.objectweb.asm.MethodVisitor visitMethod(
                        int access, final String name, final String descriptor,
                        String signature, String[] exceptions) {
                    // Session 29: the per-method state (name,
                    // descriptor, hasMapping) lives in `final`
                    // locals on the MethodVisitor, not in
                    // ClassVisitor fields. Earlier versions
                    // tracked the state in ClassVisitor fields
                    // and gated emission on the ClassVisitor's
                    // own `visitEnd` — that fires once, at
                    // class-end, when the fields still hold the
                    // identity of the *last* method. The result
                    // was a precomputed set with one entry
                    // (the last method), so the emit pass
                    // dropped every earlier mapping-annotated
                    // method. A regression test now lives in
                    // SyntheticClassEmitterTest at
                    // `controller_emitsAllMappingMethods`.
                    if ((access & Opcodes.ACC_PUBLIC) == 0) {
                        return null;
                    }
                    final boolean[] hasMapping = { false };
                    return new org.objectweb.asm.MethodVisitor(
                            Opcodes.ASM9) {
                        @Override
                        public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                                String annoDescriptor, boolean visible) {
                            if (SpringWebMappingAnnotations.DESCRIPTORS
                                    .contains(annoDescriptor)) {
                                hasMapping[0] = true;
                            }
                            return null;
                        }
                        @Override
                        public void visitEnd() {
                            // MethodVisitor.visitEnd fires
                            // once per method, so the closure
                            // captures the right (name,
                            // descriptor) pair for every
                            // mapping-annotated method, not
                            // just the last one.
                            if (hasMapping[0]) {
                                out.add(name + ":" + descriptor);
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG
                | ClassReader.SKIP_FRAMES);
        return out;
    }

    /**
     * Mode-dependent admission check. Returns true if a
     * declared method on a class walked in {@code mode}
     * should appear in the synthetic.
     */
    private static boolean shouldEmitMethod(String name,
            String descriptor, int access,
            ClassTypeRefs.Mode mode, boolean isRecord,
            java.util.Set<String> mappingMethods) {
        if (name == null) {
            return false;
        }
        if ("<init>".equals(name) || "<clinit>".equals(name)) {
            return false;
        }
        // Drop static, synthetic, bridge across all modes.
        if ((access & (Opcodes.ACC_STATIC
                | Opcodes.ACC_SYNTHETIC
                | Opcodes.ACC_BRIDGE)) != 0) {
            return false;
        }
        if ((access & Opcodes.ACC_PUBLIC) == 0) {
            return false;
        }
        switch (mode) {
            case CONTROLLER_SEED:
            case SUPERCLASS_OF_CONTROLLER:
                return mappingMethods.contains(name + ":" + descriptor);
            case DTO:
            case SUPERCLASS_OF_DTO:
                Type[] args = Type.getArgumentTypes(descriptor);
                if (args.length != 0) {
                    return false;
                }
                Type ret = Type.getReturnType(descriptor);
                if (ret.getSort() == Type.VOID) {
                    return false;
                }
                if (isRecord) {
                    // Permissive pass for records: every
                    // public no-arg non-void method is a
                    // component accessor or a canonical
                    // equals/hashCode/toString.
                    return true;
                }
                return isJavaBeanGetter(name);
            default:
                return false;
        }
    }

    /**
     * True if {@code name} matches the JavaBean-getter
     * predicate: starts with {@code get} followed by an
     * uppercase letter, or starts with {@code is} followed
     * by a non-lowercase character. Mirrors the predicate in
     * {@link ClassTypeRefs}.
     */
    private static boolean isJavaBeanGetter(String name) {
        if (name == null || name.length() < 3) {
            return false;
        }
        if (name.startsWith("get")
                && name.length() > 3
                && Character.isUpperCase(name.charAt(3))) {
            return true;
        }
        if (name.startsWith("is")
                && name.length() > 2
                && !Character.isLowerCase(name.charAt(2))) {
            return true;
        }
        return false;
    }
}
