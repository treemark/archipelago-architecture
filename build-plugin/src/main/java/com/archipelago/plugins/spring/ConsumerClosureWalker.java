package com.archipelago.plugins.spring;

import org.gradle.api.file.FileCollection;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BFS over the consumer's controllers to compute the
 * minimal set of {@code .class} files the child JVM needs
 * on its classpath to populate the OpenAPI spec for the
 * given controller FQCNs. The set includes:
 *
 * <ol>
 *   <li>The controller {@code .class} files themselves.</li>
 *   <li>Every type referenced by the controllers'
 *       mapping-annotated methods (parameters + return
 *       type, plus the type args of any generic
 *       component) that has a {@code .class} file on
 *       the consumer's classpath. Framework types
 *       (out-of-package) are not pulled in because
 *       they're on the bundled base's classpath
 *       already.</li>
 *   <li>Every type referenced by the DTOs reached in
 *       (2), via the DTO's public JavaBean getters (or,
 *       for Java {@code record}s, every public no-arg
 *       non-void accessor).</li>
 *   <li>Every superclass of (1), (2), and (3),
 *       recursively up to {@code java.lang.Object}.
 *       Supertypes of controllers are walked by their
 *       mapping-annotated methods (Spring walks the
 *       hierarchy for inherited annotations);
 *       supertypes of DTOs are walked by their getters.
 *       Springdoc's schema generator walks the class
 *       hierarchy for inherited fields / annotations
 *       and would throw
 *       {@code NoClassDefFoundError} on a missing
 *       intermediate class.</li>
 * </ol>
 *
 * <p>Session 28 recursive design: the walker is no
 * longer a simple "BFS over a flat set of refs" loop.
 * The {@link ClassTypeRefs#walk} method returns a
 * {@code Map<String, Mode>} where each ref carries the
 * mode the BFS should use when enqueuing it. This
 * separates the supertype walk (unconditional, in
 * supertype mode) from the method-signature walk
 * (mode-conditional, in the walked class's mode). The
 * walker is implemented as an explicit worklist
 * (depth-first via an {@link ArrayDeque}'s
 * {@code push}/{@code pop} \u2014 equivalent to recursion
 * without JVM stack depth concerns for the typical
 * <100-class closure).
 *
 * <p>Dedupe is by {@code fqcn}; first arrival wins.
 * The mode a class is walked in is determined by the
 * path that first reached it. This is the right
 * semantics: a class reached as a controller's return
 * type is walked in {@link ClassTypeRefs.Mode#DTO}
 * (the method-signature ref mode the BFS attached to
 * it on enqueue), and its supertype chain is walked in
 * {@link ClassTypeRefs.Mode#SUPERCLASS_OF_DTO}. A
 * class reached as a supertype of a controller is
 * walked in
 * {@link ClassTypeRefs.Mode#SUPERCLASS_OF_CONTROLLER}.
 *
 * <p>The return type is a list of {@link ClosureEntry}
 * — one per visited FQCN, in stable DFS-visit order.
 * Each entry carries the FQCN, the {@code .class}
 * file, and the {@link ClassTypeRefs.Mode} the BFS
 * assigned to it. The caller (the Groovy task) uses
 * the mode to pick the right synthetic-class
 * generator. The FQCN (session 33) is the
 * self-describing identifier; the file path is
 * opaque when the resolution went through
 * {@link ClasspathPaths#findClassFile}'s jar branch.
 *
 * <p>Split out of
 * {@code SpringOpenApiBaseTask.groovy} in session 25.
 * The stateful visitor + per-class mode landed in
 * session 27. The recursive
 * {@code Map<String, Mode>}-driven walk is the session
 * 28 redesign. Session 33 added the FQCN to each
 * {@link ClosureEntry} and taught the BFS to expand
 * inner-class refs via {@code PermittedSubclasses},
 * {@code NestMembers}, and {@code @JsonSubTypes}
 * (see {@link ClassTypeRefs}).
 */
public final class ConsumerClosureWalker {

    /**
     * One visited FQCN in the closure. Pairs the
     * resolved {@code .class} file with the
     * {@link ClassTypeRefs.Mode} the BFS assigned to
     * it. The synthetic-class generator uses the mode
     * to decide which methods to emit.
     *
     * <p>Session 33: adds the FQCN the BFS used to find
     * the file. The file path is opaque when the
     * resolution went through
     * {@link ClasspathPaths#findClassFile}'s jar branch
     * (the entry was extracted to
     * {@code /var/folders/.../T/openapi-consumer-class-<random>.class})
     * — only the FQCN identifies which class the bytes
     * actually carry. Tests, logs, and the dev-log
     * diagnostic for this session all read the FQCN,
     * not the path. The 2-arg constructor delegates
     * to the 3-arg form with a {@code null} FQCN for
     * callers that pre-date the field; the walker
     * itself always passes the real FQCN.
     */
    public static final class ClosureEntry {
        private final File file;
        private final ClassTypeRefs.Mode mode;
        private final String fqcn;

        public ClosureEntry(File file, ClassTypeRefs.Mode mode) {
            this(file, mode, null);
        }

        public ClosureEntry(File file, ClassTypeRefs.Mode mode,
                String fqcn) {
            this.file = file;
            this.mode = mode;
            this.fqcn = fqcn;
        }

        public File file() { return file; }
        public ClassTypeRefs.Mode mode() { return mode; }
        public String fqcn() { return fqcn; }

        @Override
        public String toString() {
            return "ClosureEntry[mode=" + mode
                + ", fqcn=" + fqcn
                + ", file=" + file + "]";
        }
    }

    private ConsumerClosureWalker() {}

    /**
     * @param controllerFqns the seeds (typically the
     *        output of
     *        {@link ConsumerClasspathScanner#scanForRestControllers}),
     *        each enqueued in
     *        {@link ClassTypeRefs.Mode#CONTROLLER_SEED}.
     *        The per-FQCN mode is decided at enqueue
     *        time from the worklist; a previous
     *        signature also took a second
     *        {@code Set<String> consumerControllerFqns}
     *        argument that the walker never consulted
     *        (dropped in session 32).
     * @param consumerClasspath the consumer's
     *        classpath (used both to resolve the
     *        {@code .class} file for a FQCN and to
     *        gate the BFS enqueue).
     * @param warn WARN-level logger for the "could
     *        not locate .class for X" / "failed to
     *        read types from X" messages.
     * @return the closure entries in stable
     *         DFS-visit order.
     */
    public static List<ClosureEntry> walk(
            List<String> controllerFqns,
            FileCollection consumerClasspath,
            WarnLog warn) {
        // Session 32: findClassFile now registers
        // deleteOnExit() on each jar-extracted file;
        // pre-session-32 the files leaked forever. See
        // dev-log/openapi-static-gen-session-32.
        Set<String> visited = new LinkedHashSet<>();
        Map<String, ClassTypeRefs.Mode> modeByFqcn = new HashMap<>();
        Deque<FqcnMode> worklist = new ArrayDeque<>();
        for (String fqcn : controllerFqns) {
            worklist.push(new FqcnMode(fqcn,
                ClassTypeRefs.Mode.CONTROLLER_SEED));
            modeByFqcn.put(fqcn, ClassTypeRefs.Mode.CONTROLLER_SEED);
        }
        while (!worklist.isEmpty()) {
            FqcnMode head = worklist.pop();
            String fqcn = head.fqcn;
            ClassTypeRefs.Mode mode = head.mode;
            if (!visited.add(fqcn)) {
                continue;
            }
            File classFile = ClasspathPaths.findClassFile(fqcn,
                consumerClasspath);
            if (classFile == null) {
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk could not locate .class for {}",
                    fqcn);
                continue;
            }
            Map<String, ClassTypeRefs.Mode> refs;
            try {
                refs = ClassTypeRefs.walk(classFile, mode);
            } catch (Exception e) {
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk failed to read types from {}: {}",
                    classFile.getAbsolutePath(), e.toString());
                continue;
            }
            for (Map.Entry<String, ClassTypeRefs.Mode> e
                    : refs.entrySet()) {
                String refInternal = e.getKey();
                ClassTypeRefs.Mode refMode = e.getValue();
                String refFqcn = refInternal.replace('/', '.');
                File refFile = ClasspathPaths.findClassFile(refFqcn,
                    consumerClasspath);
                if (refFile == null) {
                    continue;  // framework type or absent
                }
                if (visited.contains(refFqcn)) {
                    continue;
                }
                // First arrival wins. If we've never
                // recorded a mode for this FQCN, use
                // the mode the ref carries. If we
                // have, keep the existing mode (the
                // first arrival's role is canonical).
                if (!modeByFqcn.containsKey(refFqcn)) {
                    modeByFqcn.put(refFqcn, refMode);
                }
                worklist.push(new FqcnMode(refFqcn,
                    modeByFqcn.get(refFqcn)));
            }
        }
        List<ClosureEntry> out = new ArrayList<>(visited.size());
        for (String fqcn : visited) {
            File f = ClasspathPaths.findClassFile(fqcn,
                consumerClasspath);
            if (f != null) {
                ClassTypeRefs.Mode m = modeByFqcn.getOrDefault(
                    fqcn, ClassTypeRefs.Mode.DTO);
                // Session 33: pass the FQCN so the
                // entry is self-describing. The file
                // path is opaque when the resolution
                // went through the jar-extract branch.
                out.add(new ClosureEntry(f, m, fqcn));
            }
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Worklist entry: a FQCN paired with the mode
     * the BFS should use when walking it. The mode
     * comes from the {@code Map<String, Mode>} the
     * parent walk's {@code ClassTypeRefs.walk} call
     * returned for this ref, OR from the seed's
     * initial mode (CONTROLLER_SEED).
     */
    private static final class FqcnMode {
        final String fqcn;
        final ClassTypeRefs.Mode mode;
        FqcnMode(String fqcn, ClassTypeRefs.Mode mode) {
            this.fqcn = fqcn;
            this.mode = mode;
        }
    }
}
