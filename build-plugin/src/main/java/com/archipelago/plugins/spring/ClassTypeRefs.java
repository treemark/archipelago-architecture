package com.archipelago.plugins.spring;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * ASM byte-walk helpers that extract type references from a
 * class file. Two public surfaces:
 *
 * <ul>
 *   <li>{@link #classTypeNames} (full walk) — used for DTOs and
 *       other non-controller classes where field types are part
 *       of the wire schema.</li>
 *   <li>{@link #classMethodSignatureAndSuperTypesOnly} — same
 *       walk but with the field-visit callback suppressed. Used
 *       for {@code @RestController} classes so the
 *       {@code @Autowired} field's type chain (e.g. Spring Data
 *       {@code Repository} subtypes) is NOT pulled into the BFS
 *       closure. The synthetic-stub generator already drops the
 *       fields, so the BFS doesn't need to see them either.</li>
 * </ul>
 *
 * <p>All refs are in <i>internal form</i> (slashes), e.g.
 * {@code com/foo/Bar}. The BFS caller is responsible for
 * converting to FQCN form (dots) for the consumer-classpath
 * lookup, and back.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25.
 */
public final class ClassTypeRefs {

    private ClassTypeRefs() {}

    public static Set<String> classTypeNames(File classFile) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            return classTypeNames(fis);
        } catch (IOException e) {
            return Collections.emptySet();
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    public static Set<String> classTypeNames(InputStream is) throws IOException {
        byte[] bytes = is.readAllBytes();
        ClassReader cr = new ClassReader(bytes);
        final Set<String> refs = new TreeSet<>();
        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {

            private void addTypeRef(String descriptor) {
                if (descriptor == null) {
                    return;
                }
                if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
                    refs.add(descriptor.substring(1, descriptor.length() - 1));
                    return;
                }
                if (descriptor.startsWith("[")) {
                    String tail = descriptor.replaceFirst("^\\[+", "");
                    if (tail.startsWith("L") && tail.endsWith(";")) {
                        refs.add(tail.substring(1, tail.length() - 1));
                    }
                }
            }

            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName, String[] interfaces) {
                if (superName != null) {
                    refs.add(superName);
                }
                if (interfaces != null) {
                    for (String iface : interfaces) {
                        refs.add(iface);
                    }
                }
                addSignatureRefs(signature, refs);
            }

            @Override
            public org.objectweb.asm.FieldVisitor visitField(
                    int access, String name, String descriptor,
                    String signature, Object value) {
                addTypeRef(descriptor);
                addSignatureRefs(signature, refs);
                return null;
            }

            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if (descriptor != null) {
                    int paren = descriptor.indexOf('(');
                    int closeParen = descriptor.indexOf(')');
                    if (paren >= 0 && closeParen > paren) {
                        String params = descriptor.substring(paren + 1, closeParen);
                        String ret = descriptor.substring(closeParen + 1);
                        addTypeRef(params);
                        addTypeRef(ret);
                    }
                }
                addSignatureRefs(signature, refs);
                return new org.objectweb.asm.MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                            String descriptor, boolean visible) {
                        addTypeRef(descriptor);
                        return null;
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return refs;
    }

    public static Set<String> classMethodSignatureAndSuperTypesOnly(File classFile) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            return classMethodSignatureAndSuperTypesOnly(fis);
        } catch (IOException e) {
            return Collections.emptySet();
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    public static Set<String> classMethodSignatureAndSuperTypesOnly(InputStream is) throws IOException {
        byte[] bytes = is.readAllBytes();
        ClassReader cr = new ClassReader(bytes);
        final Set<String> refs = new TreeSet<>();
        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {

            private void addTypeRef(String descriptor) {
                if (descriptor == null) return;
                if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
                    refs.add(descriptor.substring(1, descriptor.length() - 1));
                    return;
                }
                if (descriptor.startsWith("[")) {
                    String tail = descriptor.replaceFirst("^\\[+", "");
                    if (tail.startsWith("L") && tail.endsWith(";")) {
                        refs.add(tail.substring(1, tail.length() - 1));
                    }
                }
            }

            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName, String[] interfaces) {
                if (superName != null) refs.add(superName);
                if (interfaces != null) for (String iface : interfaces) refs.add(iface);
                addSignatureRefs(signature, refs);
            }

            @Override
            public org.objectweb.asm.FieldVisitor visitField(
                    int access, String name, String descriptor,
                    String signature, Object value) {
                // Deliberately a no-op: skip field types
                // (the @Autowired repository field's type
                // chain would pull Spring Data into the
                // closure and re-trigger
                // JpaRepositoriesAutoConfiguration). The
                // signature walk is also skipped for the
                // same reason.
                return null;
            }

            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if (descriptor != null) {
                    int paren = descriptor.indexOf('(');
                    int closeParen = descriptor.indexOf(')');
                    if (paren >= 0 && closeParen > paren) {
                        String params = descriptor.substring(paren + 1, closeParen);
                        String ret = descriptor.substring(closeParen + 1);
                        addTypeRef(params);
                        addTypeRef(ret);
                    }
                }
                addSignatureRefs(signature, refs);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return refs;
    }

    /**
     * Walk a generic JVM {@code Signature} attribute string and
     * append every class-type argument to {@code refs}.
     *
     * <p>ASM's {@link org.objectweb.asm.signature.SignatureReader}
     * parses a signature like
     * {@code Ljava/util/List<TSortBy;>;} or
     * {@code <T:Ljava/lang/Object;>Ljava/lang/Object;} and invokes
     * the {@code visitClassType(String)} callback on a
     * {@link org.objectweb.asm.signature.SignatureVisitor} for every
     * class-type argument encountered.
     *
     * <p>This is the Session 21 add called out in
     * {@code dev-log/openapi-static-gen-session-17-pickup.md}
     * "Recommended next steps" (line 479) and
     * {@code dev-log/openapi-static-gen-session-20-pickup.md}: the
     * existing {@link #classTypeNames} and
     * {@link #classMethodSignatureAndSuperTypesOnly} walked only
     * descriptors, which carry raw types and lose generic type
     * arguments.
     *
     * <p>Null-safe: a {@code null} or empty signature is a no-op.
     */
    private static void addSignatureRefs(String signature, Set<String> refs) {
        if (signature == null || signature.isEmpty()) {
            return;
        }
        try {
            org.objectweb.asm.signature.SignatureReader sr =
                new org.objectweb.asm.signature.SignatureReader(signature);
            sr.accept(new org.objectweb.asm.signature.SignatureVisitor(
                    org.objectweb.asm.Opcodes.ASM9) {
                @Override
                public void visitClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.add(name);
                    }
                }

                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitArrayType() {
                    return this;
                }

                @Override
                public void visitInnerClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.add(name);
                    }
                }

                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitTypeArgument(char wildcard) {
                    return this;
                }
            });
        } catch (Exception ignored) {
            // Malformed signature is a bytecode-level bug in
            // the input class. The descriptor walk still covers
            // raw types.
        }
    }
}
