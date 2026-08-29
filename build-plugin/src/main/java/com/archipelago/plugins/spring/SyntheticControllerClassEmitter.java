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
 * for {@code originalClassFile}, a {@code @RestController} class.
 * The synthetic has the same FQN, class-level annotations, method
 * signatures (access flags, name, descriptor, signature attribute,
 * exceptions, method-level annotations, parameter annotations) as
 * the original — but no fields, no superclass (extends
 * {@code java.lang.Object}), no interfaces, and minimal method
 * bodies ({@code return;} for void, {@code return null;} for
 * object-return methods) so the JVM verifier accepts the class
 * file.
 *
 * <p>Why this is the right design: the consumer's
 * {@code @RestController} classes may have {@code @Autowired}
 * fields whose types (e.g. Spring Data {@code JpaRepository}
 * subtypes) are NOT on the child JVM's classpath. The original
 * class file's {@code Class.getDeclaredFields()} call would fail
 * with {@code NoClassDefFoundError} for those field types, and
 * even successful field-walks would drag the Spring Data
 * {@code Repository} marker interface into the closure,
 * triggering {@code JpaRepositoriesAutoConfiguration} and
 * breaking the Session 17 autoconfig-isolation guarantee. The
 * synthetic stub has no fields, so the field walk can't fire,
 * and the JPA autoconfig isn't triggered. Springdoc's
 * {@code RequestMappingHandlerMapping} sees the controller's
 * {@code @GetMapping}/{@code @PostMapping} annotations
 * (preserved by the synthetic) and populates the spec.
 *
 * <p>Constructor-dropping (Session 23): the original
 * constructor (e.g.
 * {@code ShellFormController(ShellFormService)}) is dropped
 * entirely and a no-arg public {@code <init>} is re-emitted
 * with the body
 * {@code aload_0; invokespecial java/lang/Object.<init>:()V; return}.
 * Without this, Spring's
 * {@code AutowiredAnnotationBeanPostProcessor} would try to
 * autowire {@code ShellFormService} at context-refresh time and
 * throw {@code UnsatisfiedDependencyException}. The original
 * constructor's body instructions, parameter annotations, and
 * any constructor-level annotations are all dropped (the
 * default {@link MethodVisitor} no-op base silently discards
 * them).
 *
 * <p>Static-initialiser drop: {@code <clinit>} is dropped
 * entirely (return {@code null} from the visit override). The
 * synthetic has no static state.
 *
 * <p>Implementation: ASM's {@link ClassReader} +
 * {@link org.objectweb.asm.ClassVisitor} +
 * {@link ClassWriter} (with {@code COMPUTE_MAXS} +
 * {@code COMPUTE_FRAMES}). The custom {@code ClassVisitor}
 * rewrites the class header (super = Object, no interfaces) and
 * intercepts {@code visitMethod} to drop the original bytecode
 * body but re-emit the annotations + parameter annotations +
 * the {@code Signature} attribute, then emits a one-instruction
 * body.
 *
 * <p>Opcodes: {@code V21} (Java 21, matches the project's build
 * target). ASM 9.x is binary-compatible across 9.x for the
 * read-only {@code ClassReader} / write-only {@code ClassWriter}
 * API surface used here.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25.
 */
public final class SyntheticControllerClassEmitter {

    private SyntheticControllerClassEmitter() {}

    /**
     * Emit the synthetic stub for {@code originalClassFile} to
     * {@code outputFile}. The output file's parent directories
     * are NOT created; the caller (the Groovy task's temp-dir
     * write loop) is responsible for {@code mkdirs()}.
     */
    public static void emit(File originalClassFile, File outputFile) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(originalClassFile);
            byte[] bytes = fis.readAllBytes();
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
            new ClassReader(bytes).accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, cw) {

                @Override
                public void visit(int version, int access, String name,
                        String signature, String superName, String[] interfaces) {
                    // Drop the superclass chain (hard-code Object)
                    // and the interfaces. Springdoc's
                    // RequestMappingHandlerMapping doesn't need
                    // either; it cares about the method-level
                    // @GetMapping / @PostMapping annotations,
                    // which we preserve.
                    super.visit(version, access, name, signature,
                        "java/lang/Object", null);
                }

                // Drop all fields. The synthetic has no fields
                // so the @Autowired field-injection leaf can't
                // fire. (The constructor-injection leaf is
                // handled in visitMethod below.)
                @Override
                public org.objectweb.asm.FieldVisitor visitField(
                        int access, String name, String descriptor,
                        String signature, Object value) {
                    return null;
                }

                // Re-emit each method with the same access +
                // name + signature + exceptions, but with a
                // minimal body and ALL annotations preserved.
                // The MethodVisitor base on the ClassWriter
                // handles annotation-default values + parameter
                // annotations + type annotations via the standard
                // visit calls; we forward them by NOT overriding
                // those callbacks.
                @Override
                public MethodVisitor visitMethod(
                        int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    if ("<clinit>".equals(name)) {
                        // Drop static initialisers entirely.
                        return null;
                    }
                    if ("<init>".equals(name)) {
                        // Drop the original constructor. Re-emit
                        // a no-arg public <init> below — the
                        // ClassWriter is given the descriptor
                        // ()V, so the original parameter list
                        // (and any parameter annotations like
                        // @Autowired) never appears in the
                        // synthetic. Constructor-level
                        // annotations are also dropped (not
                        // passed through).
                        MethodVisitor stubMv = super.visitMethod(
                            Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
                        return new MethodVisitor(Opcodes.ASM9, stubMv) {
                            boolean codeStarted = false;
                            @Override
                            public void visitCode() {
                                if (codeStarted) {
                                    return;
                                }
                                codeStarted = true;
                                super.visitCode();
                                // Prologue: every constructor
                                // must call a super or
                                // alternative <init> before any
                                // return, or the JVM verifier
                                // rejects the .class file with
                                // "Constructor must call super()
                                // or this() before return".
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitMethodInsn(
                                    Opcodes.INVOKESPECIAL,
                                    "java/lang/Object",
                                    "<init>",
                                    "()V",
                                    false);
                                super.visitInsn(Opcodes.RETURN);
                            }
                        };
                    }
                    // All other methods: re-emit with a minimal
                    // body. Use the ClassWriter's visitMethod to
                    // get a MethodVisitor that handles the
                    // access flags, name, descriptor, signature,
                    // exceptions, and annotations.
                    MethodVisitor mv = super.visitMethod(
                        access, name, descriptor, signature, exceptions);
                    if (mv == null) {
                        return null;
                    }
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        boolean codeStarted = false;
                        @Override
                        public void visitCode() {
                            if (codeStarted) {
                                return;
                            }
                            codeStarted = true;
                            super.visitCode();
                            // For <init> (handled above), we
                            // already emitted aload_0 +
                            // invokespecial Object.<init>. For
                            // regular methods, the body is just
                            // the default-value return.
                            if ("<init>".equals(name)) {
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitMethodInsn(
                                    Opcodes.INVOKESPECIAL,
                                    "java/lang/Object",
                                    "<init>",
                                    "()V",
                                    false);
                            }
                            // Body: bare return for void, return
                            // null for object-return. Primitives
                            // return 0 (their default value) via
                            // the appropriate opcode. The
                            // one-instruction body satisfies the
                            // JVM verifier (every non-abstract
                            // method must have a return).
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
                                // Object return: push null, areturn.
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
        } catch (IOException e) {
            throw new RuntimeException(
                "Failed to emit synthetic controller class for "
                + originalClassFile.getAbsolutePath(), e);
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }
}
