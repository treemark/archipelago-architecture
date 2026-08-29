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
 * ASM byte-walk that extracts type references from a class file
 * according to a per-class {@link Mode}. The mode captures how
 * the class was reached in the BFS closure walk: a controller
 * seed is walked by its mapping-annotated methods; a DTO is
 * walked by its public JavaBean getters (or, if the class is a
 * Java {@code record}, by every public no-arg non-void
 * accessor); a superclass of either is walked by the same rule
 * that applies to the descendant that pulled it in.
 *
 * <p>Filtering rules per mode (the core contract of this class):
 *
 * <ul>
 *   <li>{@link Mode#CONTROLLER_SEED} — walk only public,
 *       non-static, non-abstract, non-synthetic,
 *       non-{@code <init>}, non-{@code <clinit>} methods whose
 *       annotation set intersects
 *       {@link SpringWebMappingAnnotations#DESCRIPTORS}. Drop
 *       fields. Walk the superclass chain in
 *       {@link Mode#SUPERCLASS_OF_CONTROLLER}.</li>
 *   <li>{@link Mode#SUPERCLASS_OF_CONTROLLER} — same method
 *       rule as {@link Mode#CONTROLLER_SEED} (only
 *       mapping-annotated methods are endpoints, even when
 *       inherited). Walk the superclass chain in this same
 *       mode, recursively up to {@code java.lang.Object}.</li>
 *   <li>{@link Mode#DTO} — walk only public, non-static,
 *       non-synthetic, non-{@code <init>}, non-{@code <clinit>}
 *       methods that take no parameters, are non-void, and
 *       satisfy the JavaBean-getter predicate
 *       ({@code getX(...)} / {@code isX(...)} for some X), OR
 *       are a record-style accessor (the class file carries
 *       the {@code ACC_RECORD} access flag). Drop fields.
 *       Walk the superclass chain in
 *       {@link Mode#SUPERCLASS_OF_DTO}.</li>
 *   <li>{@link Mode#SUPERCLASS_OF_DTO} — same method rule as
 *       {@link Mode#DTO}. Walk the superclass chain in this
 *       same mode, recursively.</li>
 * </ul>
 *
 * <p>Why two flavours of DTO accessor: Java {@code record}s
 * emit public no-arg non-void accessors named after their
 * components (e.g. {@code id()}, {@code species()}); Lombok
 * {@code @Data} / hand-written POJOs emit JavaBean getters
 * ({@code getId()}, {@code isActive()}). Under a strict
 * JavaBean rule alone, records would contribute nothing to the
 * closure, so the visitor grants records a permissive "any
 * no-arg non-void public method" pass. The record flag is read
 * once per class via the {@code access} argument to
 * {@code ClassVisitor.visit(...)}; ordinary classes that
 * happen to expose a {@code helper()} method still don't get
 * walked because they don't carry {@code ACC_RECORD}.
 *
 * <p>All refs are in <i>internal form</i> (slashes), e.g.
 * {@code com/foo/Bar}. The BFS caller is responsible for
 * converting to FQCN form (dots) for the consumer-classpath
 * lookup, and back.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25; the stateful visitor + per-class {@link Mode}
 * landed in session 27 (see
 * {@code dev-log/openapi-static-gen/openapi-static-gen-session-27-pickup.md}).
 */
public final class ClassTypeRefs {

    /**
     * How the BFS reached the class currently being walked.
     * The visitor selects its method- and supertype-walk rules
     * from this enum.
     */
    public enum Mode {
        /**
         * The class is one of the seed controllers (a class
         * directly annotated with {@code @RestController}).
         * Only mapping-annotated methods are endpoints. Walk
         * the superclass chain in
         * {@link #SUPERCLASS_OF_CONTROLLER}.
         */
        CONTROLLER_SEED,

        /**
         * The class is a superclass of a controller reached
         * via the supertype chain. Inherited mapping-annotated
         * methods are endpoints (Spring's
         * {@code RequestMappingHandlerMapping} walks the
         * hierarchy for inherited annotations). Walk the
         * superclass chain in this same mode.
         */
        SUPERCLASS_OF_CONTROLLER,

        /**
         * The class is a DTO reached as a parameter or return
         * type of a controller's mapping-annotated method (or
         * reached from another DTO via the same path). Walk
         * JavaBean getters and record accessors only. Walk
         * the superclass chain in {@link #SUPERCLASS_OF_DTO}.
         */
        DTO,

        /**
         * The class is a superclass of a DTO reached via the
         * supertype chain. Inherited getters / record accessors
         * are part of the wire shape. Walk the superclass chain
         * in this same mode.
         */
        SUPERCLASS_OF_DTO
    }

    private ClassTypeRefs() {}



    /**
     * Walk the given class file and return the set of class
     * types referenced by the methods, supertypes, and
     * class-level signature selected by {@code mode}.
     *
     * @param classFile the class file to read.
     * @param mode how the BFS reached this class.
     * @return the internal-form refs, in stable (TreeSet)
     *         order. Empty if the file cannot be read.
     */
    public static Set<String> walk(File classFile, Mode mode) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            return walk(fis, mode);
        } catch (IOException e) {
            return Collections.emptySet();
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }


    /**
     * Walk the given class file bytes and return the set of
     * class types referenced by the methods, supertypes, and
     * class-level signature selected by {@code mode}.
     *
     * @param is the class file contents; the stream is read
     *        fully and not closed by this method.
     * @param mode how the BFS reached this class.
     * @return the internal-form refs, in stable (TreeSet)
     *         order.
     */
    public static Set<String> walk(InputStream is, Mode mode) throws IOException {
        byte[] bytes = is.readAllBytes();
        ClassReader cr = new ClassReader(bytes);
        final Set<String> refs = new TreeSet<>();
        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {

            /**
             * Set in {@code visit(...)} from the class-level
             * access flags. Drives the DTO-mode "is this class
             * a record, and therefore do its no-arg non-void
             * accessors count as getters" decision.
             */
            private boolean isRecord = false;

            /**
             * Tracks whether the current method (in
             * {@code visitMethod} → {@code visitAnnotation})
             * has been admitted by the mode rule. Only admitted
             * methods contribute their type refs.
             */
            private boolean currentMethodIsMapping = false;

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
                isRecord = (access & Opcodes.ACC_RECORD) != 0;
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
                // Fields are not walked. For controllers this
                // keeps @Autowired Spring Data Repository
                // subtypes out of the closure; for DTOs the
                // getter walk (which reads the class-level
                // Signature attribute for generic type args)
                // covers the same ground without dragging in
                // non-serialised fields.
                return null;
            }

            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if (descriptor == null) {
                    return null;
                }
                if (!isMethodAdmittedByMode(access, name, descriptor)) {
                    currentMethodIsMapping = false;
                    return null;
                }
                // The method passes the shape check. For DTO
                // modes that is sufficient; for controller
                // modes the mapping-annotation check happens
                // inside the returned MethodVisitor's
                // visitAnnotation callback, and the type refs
                // are deferred to visitEnd so the
                // mapping-annotation check has a chance to
                // gate them.
                currentMethodIsMapping =
                    (mode != Mode.CONTROLLER_SEED
                        && mode != Mode.SUPERCLASS_OF_CONTROLLER);
                int paren = descriptor.indexOf('(');
                int closeParen = descriptor.indexOf(')');
                String params = null;
                String ret = null;
                if (paren >= 0 && closeParen > paren) {
                    params = descriptor.substring(paren + 1, closeParen);
                    ret = descriptor.substring(closeParen + 1);
                }
                final String fParams = params;
                final String fRet = ret;
                final String fSignature = signature;
                if (mode == Mode.CONTROLLER_SEED
                        || mode == Mode.SUPERCLASS_OF_CONTROLLER) {
                    return new org.objectweb.asm.MethodVisitor(
                            org.objectweb.asm.Opcodes.ASM9) {
                        @Override
                        public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                                String annoDescriptor, boolean visible) {
                            addTypeRef(annoDescriptor);
                            if (!currentMethodIsMapping
                                    && SpringWebMappingAnnotations.DESCRIPTORS
                                        .contains(annoDescriptor)) {
                                currentMethodIsMapping = true;
                            }
                            return null;
                        }
                        @Override
                        public void visitEnd() {
                            if (currentMethodIsMapping) {
                                addTypeRef(fParams);
                                addTypeRef(fRet);
                                addSignatureRefs(fSignature, refs);
                            }
                        }
                    };
                }
                // DTO modes: emit refs immediately. The shape
                // check has already passed, and DTO mode does
                // not depend on annotations.
                addTypeRef(params);
                addTypeRef(ret);
                addSignatureRefs(signature, refs);
                return null;
            }


            /**
             * Per-mode admission control for a method. The
             * controller-side rules key on
             * {@link SpringWebMappingAnnotations#DESCRIPTORS}
             * (deferred to the {@code visitAnnotation} callback
             * after the shape check passes); the DTO-side rules
             * key on JavaBean naming or record status.
             */
            private boolean isMethodAdmittedByMode(
                    int access, String name, String descriptor) {
                // Universal exclusions: static, abstract,
                // synthetic, constructors, class init,
                // non-public.
                if ((access & Opcodes.ACC_STATIC) != 0) {
                    return false;
                }
                if ((access & Opcodes.ACC_ABSTRACT) != 0) {
                    return false;
                }
                if ((access & Opcodes.ACC_SYNTHETIC) != 0) {
                    return false;
                }
                if ("<init>".equals(name) || "<clinit>".equals(name)) {
                    return false;
                }
                if ((access & Opcodes.ACC_PUBLIC) == 0) {
                    return false;
                }
                switch (mode) {
                    case CONTROLLER_SEED:
                    case SUPERCLASS_OF_CONTROLLER:
                        // Shape passes; the mapping-annotation
                        // check is deferred to
                        // MethodVisitor.visitAnnotation.
                        return true;
                    case DTO:
                    case SUPERCLASS_OF_DTO:
                        // No-arg non-void. The descriptor must
                        // have ')' immediately after '(' (i.e.
                        // no parameters), and the return type
                        // must not be V.
                        int paren = descriptor.indexOf('(');
                        int closeParen = descriptor.indexOf(')');
                        if (paren != 0 || closeParen != 1) {
                            return false;
                        }
                        String ret = descriptor.substring(closeParen + 1);
                        if (ret == null || ret.isEmpty()
                                || "V".equals(ret)) {
                            return false;
                        }
                        if (isRecord) {
                            return true;
                        }
                        return isJavaBeanGetter(name);
                    default:
                        return false;
                }
            }

            /**
             * JavaBean getter predicate: name starts with
             * {@code get} followed by an uppercase letter, or
             * starts with {@code is} followed by either an
             * uppercase letter or a non-lowercase character
             * (covers {@code isActive()}, {@code isOpen()},
             * etc.). Anything else (e.g. {@code name()},
             * {@code helper()}) is rejected.
             */
            private boolean isJavaBeanGetter(String name) {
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
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return refs;
    }


    /**
     * Walk a generic JVM {@code Signature} attribute string and
     * append every class-type argument to {@code refs}.
     *
     * <p>ASM's
     * {@link org.objectweb.asm.signature.SignatureReader}
     * parses a signature like
     * {@code Ljava/util/List<TSortBy;>;} or
     * {@code <T:Ljava/lang/Object;>Ljava/lang/Object;} and
     * invokes the {@code visitClassType(String)} callback on a
     * {@link org.objectweb.asm.signature.SignatureVisitor} for
     * every class-type argument encountered.
     *
     * <p>For DTOs whose class-level signature carries the
     * generic type args of their fields (Lombok {@code @Data}
     * POJOs and Java {@code record}s both do this), this is
     * the path that pulls in {@code SortBy}, {@code ShellRow},
     * etc. — the descriptor walk would only see the erased
     * types.
     *
     * <p>Null-safe: a {@code null} or empty signature is a
     * no-op.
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
            // the input class. The descriptor walk still
            // covers raw types.
        }
    }
}

