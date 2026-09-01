package com.archipelago.plugins.spring;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ASM byte-walk that extracts type references from a class
 * file according to a per-class {@link Mode}. The mode
 * captures how the BFS reached the class and selects the
 * per-class method-admission rule.
 *
 * <p>Session 28 redesign: the visitor returns a
 * {@code Map<String, Mode>} rather than a flat
 * {@code Set<String>}. The key is the internal-form class
 * FQN; the value is the mode the BFS should use when
 * enqueuing the ref. This separates two paths the old
 * visitor conflated:
 *
 * <ol>
 *   <li><b>Supertype refs</b> \u2014 discovered on the
 *       class's superclass chain (the {@code superName}
 *       and {@code interfaces} in the {@code visit(...)}
 *       callback, plus the class-level
 *       {@code Signature} attribute). These refs carry a
 *       supertype mode (the corresponding
 *       {@code SUPERCLASS_OF_*} of the walked class's
 *       mode). The supertype walk is unconditional: even
 *       a controller's supertype chain is walked, and a
 *       DTO's supertype chain (e.g.
 *       {@code ShellForm extends Record}) is walked.</li>
 *   <li><b>Method-signature refs</b> \u2014 discovered in
 *       the descriptor or {@code Signature} attribute of
 *       a method the mode admits. Controller modes admit
 *       only public methods whose annotation set
 *       intersects
 *       {@link SpringWebMappingAnnotations#DESCRIPTORS}.
 *       DTO modes admit only public no-arg non-void
 *       methods that match the JavaBean-getter predicate
 *       (or, for record classes, every public no-arg
 *       non-void method). Enum classes admit every
 *       method (the synthetic generator copies enums
 *       verbatim, but the BFS still walks the enum's
 *       type refs so any class the enum depends on is in
 *       the closure).</li>
 * </ol>
 *
 * <p>The new shape fixes the Session 27 bug: a DTO
 * reached as a controller's return type was classified
 * as {@code SUPERCLASS_OF_CONTROLLER} and the
 * controller filter then dropped all of the DTO's
 * getter methods, so the DTO's transitive type refs
 * (e.g. {@code Size} for {@code ShellForm.size()})
 * never made it into the closure. With the recursive
 * design, the DTO is walked in {@code DTO} mode
 * regardless of how it was reached, its getters are
 * admitted, and the BFS enqueues {@code Size} (which
 * the BFS then walks in DTO mode via the enum
 * pass-through branch).
 *
 * <p>All refs are in <i>internal form</i> (slashes).
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy}
 * in session 25. The stateful visitor + per-class
 * mode landed in session 27. The recursive
 * {@code Map<String, Mode>} return type is the session
 * 28 redesign. Session 33 added a fourth phase (1b)
 * that discovers inner-class refs from
 * {@code PermittedSubclasses}, {@code NestMembers},
 * and the class-level {@code @JsonSubTypes}
 * annotation; this fixes the
 * {@code ClassNotFoundException: ValueSource$FreeValue}
 * failure that surfaced after the Session A
 * {@code core.spring.form.model.ValueSource} sealed
 * interface picked up its discriminator annotations.
 */
public final class ClassTypeRefs {

    /**
     * How the BFS reached the class currently being
     * walked. The visitor selects its method-admission
     * rule from this enum and propagates the
     * supertype-of-X mode for the supertype walk.
     */
    public enum Mode {
        /**
         * The class is one of the seed controllers (a
         * class directly annotated with
         * {@code @RestController}). Only
         * mapping-annotated methods are endpoints. The
         * supertype chain is walked in
         * {@link #SUPERCLASS_OF_CONTROLLER}.
         */
        CONTROLLER_SEED,

        /**
         * The class is a superclass of a controller
         * reached via the supertype chain. Inherited
         * mapping-annotated methods are endpoints. The
         * supertype chain is walked in this same mode.
         */
        SUPERCLASS_OF_CONTROLLER,

        /**
         * The class is a DTO reached as a parameter or
         * return type of a controller's
         * mapping-annotated method, or reached from
         * another DTO via the same path. Walk JavaBean
         * getters and record accessors. The supertype
         * chain is walked in {@link #SUPERCLASS_OF_DTO}.
         */
        DTO,

        /**
         * The class is a superclass of a DTO reached
         * via the supertype chain. Inherited getters /
         * record accessors are part of the wire shape.
         * The supertype chain is walked in this same
         * mode.
         */
        SUPERCLASS_OF_DTO
    }

    private ClassTypeRefs() {}

    /**
     * Walk the given class file and return the map of
     * refs discovered. Each ref is a (internal-form FQN
     * -> enqueue mode) pair. The map is in stable
     * insertion order (LinkedHashMap).
     *
     * @param classFile the class file to read.
     * @param mode how the BFS reached this class.
     * @return the refs map; empty if the file cannot be
     *         read.
     */
    public static Map<String, Mode> walk(File classFile, Mode mode) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(classFile);
            return walk(fis, mode);
        } catch (IOException e) {
            return Collections.emptyMap();
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (IOException ignored) {}
            }
        }
    }

    /**
     * Walk the given class file bytes and return the map
     * of refs discovered.
     *
     * @param is the class file contents; the stream is
     *        read fully and not closed by this method.
     * @param mode how the BFS reached this class.
     * @return the refs map.
     */
    public static Map<String, Mode> walk(InputStream is, Mode mode)
            throws IOException {
        byte[] bytes = is.readAllBytes();
        ClassReader cr = new ClassReader(bytes);
        final Map<String, Mode> refs = new LinkedHashMap<>();
        // First pass: peek at the class access flags to
        // decide whether the source is an enum or a
        // record. Enums walk every method signature;
        // records grant a permissive pass on the DTO
        // getter rule.
        final boolean[] flags = { false, false };
        // flags[0] = isEnum, flags[1] = isRecord
        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName,
                    String[] interfaces) {
                flags[0] = (access & Opcodes.ACC_ENUM) != 0;
                flags[1] = (access & Opcodes.ACC_RECORD) != 0;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES
            | ClassReader.SKIP_DEBUG);
        final boolean isEnum = flags[0];
        final boolean isRecord = flags[1];
        // Supertype mode: a controller's supertype chain
        // is walked in SUPERCLASS_OF_CONTROLLER; a DTO's
        // supertype chain is walked in SUPERCLASS_OF_DTO.
        final Mode supertypeMode = isControllerMode(mode)
            ? Mode.SUPERCLASS_OF_CONTROLLER
            : Mode.SUPERCLASS_OF_DTO;
        // Signature-ref mode: when a controller's method
        // references a type, that type is a DTO (or a
        // framework type), not a controller — it should
        // be walked in DTO mode, not the controller's
        // mode. When a DTO's method references a type,
        // that type is walked in DTO mode too.
        // (Supertype mode is the only mode that propagates
        // the walked class's controller-ness; signature
        // refs always land in the DTO half of the
        // universe.)
        final Mode signatureRefMode = Mode.DTO;

        cr.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            // Phase 1: supertype walk. The class-level
            // visit(...) callback fires once. Collect the
            // superName, interfaces, and the class-level
            // Signature attribute's class types. All
            // supertype refs get the supertype mode.
            @Override
            public void visit(int version, int access, String name,
                    String signature, String superName,
                    String[] interfaces) {
                if (superName != null
                        && !"java/lang/Object".equals(superName)) {
                    refs.put(superName, supertypeMode);
                }
                if (interfaces != null) {
                    for (String iface : interfaces) {
                        if (iface != null) {
                            refs.put(iface, supertypeMode);
                        }
                    }
                }
                if (signature != null && !signature.isEmpty()) {
                    addSignatureRefs(signature, refs, supertypeMode);
                }
            }

            // Phase 1b: inner-class refs (session 33).
            // A sealed type's permitted subclasses, a
            // nest's nest members, and a class-level
            // @JsonSubTypes annotation's value array
            // all name inner classes the BFS must
            // expand. Without this phase, a sealed
            // interface like
            // {@code core.spring.form.model.ValueSource}
            // is reached as a DTO field type, but its
            // four inner records
            // ({@code ValueSource$FreeValue} etc.)
            // are never visited, and the child JVM's
            // classloader fails to load them when
            // Springdoc's reflective extractor tries
            // to read the discriminator
            // annotations — the
            // {@code ClassNotFoundException:
            // ValueSource$FreeValue} failure that
            // motivated this session.
            //
            // Priority order: {@code PermittedSubclasses}
            // first (mandatory for sealed types — the
            // compiler is required to emit it;
            // {@code Class.getPermittedSubclasses()}
            // reads it), {@code NestMembers} second
            // (broader, lists all nest members),
            // {@code @JsonSubTypes} third
            // (Jackson-specific fallback for non-sealed
            // types that still use Jackson's
            // discriminator). All three sources
            // contribute to the same
            // {@code Map<String, Mode>} and dedupe on
            // FQCN, so the priority only affects BFS
            // visit order, not the closure shape.
            //
            // The refs are added at
            // {@code signatureRefMode = Mode.DTO}: an
            // inner record is a sibling of a DTO, not
            // a controller. The DTO getter rule then
            // walks its record components on the
            // next BFS step.
            @Override
            public void visitPermittedSubclass(String permittedSubclass) {
                if (permittedSubclass != null
                        && !permittedSubclass.isEmpty()) {
                    refs.put(permittedSubclass, signatureRefMode);
                }
            }

            @Override
            public void visitNestMember(String nestMember) {
                if (nestMember != null
                        && !nestMember.isEmpty()) {
                    refs.put(nestMember, signatureRefMode);
                }
            }

            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                    String annoDescriptor, boolean visible) {
                if (!"Lcom/fasterxml/jackson/annotation/JsonSubTypes;"
                        .equals(annoDescriptor)) {
                    return null;
                }
                // Walk the @JsonSubTypes.value array.
                // Each element is a
                // @JsonSubTypes$Type annotation with a
                // {@code value} class ref and a
                // {@code name} discriminator string. We
                // add the class refs; the discriminator
                // strings are runtime data, not type
                // refs, and are dropped on the floor.
                return new org.objectweb.asm.AnnotationVisitor(
                        Opcodes.ASM9) {
                    @Override
                    public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                            String name, String descriptor) {
                        if (!"Lcom/fasterxml/jackson/annotation/JsonSubTypes$Type;"
                                .equals(descriptor)) {
                            return null;
                        }
                        return new org.objectweb.asm.AnnotationVisitor(
                                Opcodes.ASM9) {
                            @Override
                            public void visit(String key, Object value) {
                                if ("value".equals(key)
                                        && value instanceof Type) {
                                    Type t = (Type) value;
                                    if (t.getSort() == Type.OBJECT) {
                                        String internal =
                                            t.getInternalName();
                                        if (internal != null) {
                                            refs.put(internal,
                                                signatureRefMode);
                                        }
                                    }
                                }
                            }
                        };
                    }
                };
            }

            // Phase 2: method-signature walk. The
            // visitMethod callback fires once per declared
            // method. For enums, every method's type refs
            // are collected (the synthetic generator
            // copies enums verbatim; the BFS still needs
            // to walk the type refs). For non-enums, the
            // mode's admission rule applies.
            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(
                    int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if (isEnum) {
                    // Enums: walk every method's type refs
                    // (and signature). Drop <init> and
                    // <clinit> \u2014 their type refs are
                    // already covered by the class header
                    // (the supertype is java.lang.Enum, the
                    // enum's own class is in the class
                    // header). Methods and fields are the
                    // interesting part of an enum's type
                    // graph.
                    if (!"<init>".equals(name)
                            && !"<clinit>".equals(name)) {
                        addDescriptorTypeRefs(descriptor, refs,
                            signatureRefMode);
                        addSignatureRefs(signature, refs,
                            signatureRefMode);
                    }
                    return null;
                }
                // Non-enum: per-mode admission check.
                if (!isMethodAdmittedByMode(access, name, descriptor,
                        isRecord, isControllerMode(mode))) {
                    return null;
                }
                if (isControllerMode(mode)) {
                    // For controller modes, the
                    // mapping-annotation check is
                    // required. Add the type refs
                    // optimistically, then remove them
                    // in visitEnd if the method has no
                    // mapping annotation. This keeps the
                    // visitor in one pass.
                    addDescriptorTypeRefs(descriptor, refs,
                        signatureRefMode);
                    addSignatureRefs(signature, refs,
                        signatureRefMode);
                    return new org.objectweb.asm.MethodVisitor(
                            Opcodes.ASM9) {
                        private boolean isMapping = false;
                        @Override
                        public org.objectweb.asm.AnnotationVisitor visitAnnotation(
                                String annoDescriptor,
                                boolean visible) {
                            if (SpringWebMappingAnnotations.DESCRIPTORS
                                    .contains(annoDescriptor)) {
                                isMapping = true;
                            }
                            return null;
                        }
                        @Override
                        public void visitEnd() {
                            if (!isMapping) {
                                removeDescriptorTypeRefs(
                                    descriptor, refs);
                                removeSignatureRefs(signature,
                                    refs);
                            }
                        }
                    };
                }
                // DTO mode: admission is shape-based
                // (no-arg non-void + record-or-getter)
                // and is already decided. Add the type
                // refs and return.
                addDescriptorTypeRefs(descriptor, refs,
                    signatureRefMode);
                addSignatureRefs(signature, refs, signatureRefMode);
                return null;
            }
        }, ClassReader.SKIP_FRAMES);
        return refs;
    }

    private static boolean isControllerMode(Mode mode) {
        return mode == Mode.CONTROLLER_SEED
            || mode == Mode.SUPERCLASS_OF_CONTROLLER;
    }

    /**
     * Per-mode admission control for a method on a
     * non-enum class. Universal exclusions:
     * {@code <init>}, {@code <clinit>}, static,
     * synthetic, bridge, non-public. DTO modes
     * additionally require no-arg non-void. The
     * mapping-annotation check for controller modes is
     * deferred to the {@code visitAnnotation} callback
     * (handled inside the visitor).
     */
    private static boolean isMethodAdmittedByMode(
            int access, String name, String descriptor,
            boolean isRecord, boolean controllerMode) {
        if ("<init>".equals(name) || "<clinit>".equals(name)) {
            return false;
        }
        if ((access & (Opcodes.ACC_STATIC
                | Opcodes.ACC_SYNTHETIC
                | Opcodes.ACC_BRIDGE)) != 0) {
            return false;
        }
        if ((access & Opcodes.ACC_PUBLIC) == 0) {
            return false;
        }
        if (controllerMode) {
            return true;
        }
        // DTO mode: no-arg non-void + (record or
        // JavaBean-getter).
        int paren = descriptor.indexOf('(');
        int closeParen = descriptor.indexOf(')');
        if (paren != 0 || closeParen != 1) {
            return false;
        }
        String ret = descriptor.substring(closeParen + 1);
        if (ret.isEmpty() || "V".equals(ret)) {
            return false;
        }
        if (isRecord) {
            return true;
        }
        return isJavaBeanGetter(name);
    }

    /**
     * Walk a JVM descriptor and add every class-type
     * argument to {@code refs} in the given mode.
     */
    private static void addDescriptorTypeRefs(String descriptor,
            Map<String, Mode> refs, Mode refMode) {
        if (descriptor == null) {
            return;
        }
        try {
            Type[] types = Type.getArgumentTypes(descriptor);
            for (Type t : types) {
                addClassTypeRef(t, refs, refMode);
            }
            Type ret = Type.getReturnType(descriptor);
            addClassTypeRef(ret, refs, refMode);
        } catch (Exception ignored) {
            // Malformed descriptor.
        }
    }

    /**
     * Inverse of {@link #addDescriptorTypeRefs} \u2014 used
     * when the controller-mode annotation check rejects
     * a method whose type refs were optimistically added.
     */
    private static void removeDescriptorTypeRefs(String descriptor,
            Map<String, Mode> refs) {
        if (descriptor == null) {
            return;
        }
        try {
            Type[] types = Type.getArgumentTypes(descriptor);
            for (Type t : types) {
                removeClassTypeRef(t, refs);
            }
            Type ret = Type.getReturnType(descriptor);
            removeClassTypeRef(ret, refs);
        } catch (Exception ignored) {
            // Mirror addDescriptorTypeRefs.
        }
    }

    private static void addClassTypeRef(Type t,
            Map<String, Mode> refs, Mode refMode) {
        if (t == null) {
            return;
        }
        if (t.getSort() == Type.OBJECT) {
            String internal = t.getInternalName();
            if (internal != null) {
                refs.put(internal, refMode);
            }
        } else if (t.getSort() == Type.ARRAY) {
            addClassTypeRef(t.getElementType(), refs, refMode);
        }
    }

    private static void removeClassTypeRef(Type t,
            Map<String, Mode> refs) {
        if (t == null) {
            return;
        }
        if (t.getSort() == Type.OBJECT) {
            String internal = t.getInternalName();
            if (internal != null) {
                refs.remove(internal);
            }
        } else if (t.getSort() == Type.ARRAY) {
            removeClassTypeRef(t.getElementType(), refs);
        }
    }

    /**
     * Walk a JVM {@code Signature} attribute string and
     * add every class-type argument to {@code refs} in
     * the given mode. Null-safe.
     */
    private static void addSignatureRefs(String signature,
            Map<String, Mode> refs, Mode refMode) {
        if (signature == null || signature.isEmpty()) {
            return;
        }
        try {
            org.objectweb.asm.signature.SignatureReader sr =
                new org.objectweb.asm.signature.SignatureReader(
                    signature);
            sr.accept(new org.objectweb.asm.signature.SignatureVisitor(
                    Opcodes.ASM9) {
                @Override
                public void visitClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.put(name, refMode);
                    }
                }
                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitArrayType() {
                    return this;
                }
                @Override
                public void visitInnerClassType(String name) {
                    if (name != null && !name.isEmpty()) {
                        refs.put(name, refMode);
                    }
                }
                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitTypeArgument(char wildcard) {
                    return this;
                }
            });
        } catch (Exception ignored) {
            // Malformed signature.
        }
    }

    /**
     * Inverse of {@link #addSignatureRefs}.
     */
    private static void removeSignatureRefs(String signature,
            Map<String, Mode> refs) {
        if (signature == null || signature.isEmpty()) {
            return;
        }
        try {
            org.objectweb.asm.signature.SignatureReader sr =
                new org.objectweb.asm.signature.SignatureReader(
                    signature);
            sr.accept(new org.objectweb.asm.signature.SignatureVisitor(
                    Opcodes.ASM9) {
                @Override
                public void visitClassType(String name) {
                    if (name != null) {
                        refs.remove(name);
                    }
                }
                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitArrayType() {
                    return this;
                }
                @Override
                public void visitInnerClassType(String name) {
                    if (name != null) {
                        refs.remove(name);
                    }
                }
                @Override
                public org.objectweb.asm.signature.SignatureVisitor visitTypeArgument(char wildcard) {
                    return this;
                }
            });
        } catch (Exception ignored) {
            // Mirror addSignatureRefs.
        }
    }

    /**
     * JavaBean getter predicate: name starts with
     * {@code get} followed by an uppercase letter, or
     * starts with {@code is} followed by a non-lowercase
     * character.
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
