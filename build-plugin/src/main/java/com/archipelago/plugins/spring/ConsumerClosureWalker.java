package com.archipelago.plugins.spring;

import org.gradle.api.file.FileCollection;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BFS over the consumer's controllers to compute the minimal
 * set of {@code .class} files the child JVM needs on its
 * classpath to populate the OpenAPI spec for the given
 * controller FQCNs. The set includes:
 *
 * <ol>
 *   <li>The controller {@code .class} files themselves.</li>
 *   <li>Every type referenced by the controllers' mapping-
 *       annotated methods (parameters + return type, plus the
 *       type args of any generic component) that has a
 *       {@code .class} file on the consumer's classpath.
 *       Framework types (out-of-package) are not pulled in
 *       because they're on the bundled base's classpath
 *       already.</li>
 *   <li>Every type referenced by the DTOs reached in (2), via
 *       the DTO's public JavaBean getters (or, for Java
 *       {@code record}s, every public no-arg non-void
 *       accessor).</li>
 *   <li>Every superclass of (1), (2), and (3), recursively up
 *       to {@code java.lang.Object}. Supertypes of controllers
 *       are walked by their mapping-annotated methods (Spring
 *       walks the hierarchy for inherited annotations);
 *       supertypes of DTOs are walked by their getters.
 *       Springdoc's schema generator walks the class hierarchy
 *       for inherited fields / annotations and would throw
 *       {@code NoClassDefFoundError} on a missing intermediate
 *       class.</li>
 * </ol>
 *
 * <p>Implementation: ASM byte-walk only (via
 * {@link ClassTypeRefs}). No class loading. Per-class walk
 * mode is decided at enqueue time and recorded in
 * {@code modeByFqcn}: a class first reached as a controller
 * seed is walked in
 * {@link ClassTypeRefs.Mode#CONTROLLER_SEED} mode; a class
 * first reached as a controller supertype is walked in
 * {@link ClassTypeRefs.Mode#SUPERCLASS_OF_CONTROLLER} mode;
 * a class first reached as a DTO is walked in
 * {@link ClassTypeRefs.Mode#DTO} mode; a class first reached
 * as a DTO supertype is walked in
 * {@link ClassTypeRefs.Mode#SUPERCLASS_OF_DTO} mode. The
 * "first arrival wins" rule applies.
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25. The session 27 refactor collapses the
 * {@code classTypeNames} /
 * {@code classMethodSignatureAndSuperTypesOnly} choice into a
 * single stateful visitor + per-class
 * {@link ClassTypeRefs.Mode}; the per-class mode is decided
 * at BFS-enqueue time and recorded here.
 */
public final class ConsumerClosureWalker {

    private ConsumerClosureWalker() {}



    /**
     * @param controllerFqns the seeds (typically the output of
     *                  {@link ConsumerClasspathScanner#scanForRestControllers}).
     * @param consumerControllerFqns the same set, used to
     *                  classify enqueued classes (a class in
     *                  this set is walked in
     *                  {@link ClassTypeRefs.Mode#CONTROLLER_SEED}
     *                  mode if it is a seed, otherwise the
     *                  recorded enqueue mode applies).
     * @param consumerClasspath the consumer's classpath (used
     *                  both to resolve the {@code .class} file
     *                  for a FQCN and to gate the BFS enqueue).
     * @param warn WARN-level logger for the "could not locate
     *                  .class for X" / "failed to read types
     *                  from X" messages.
     * @return the {@code .class} files in the closure, in
     *         stable BFS-visit order.
     */
    public static List<File> walk(
            List<String> controllerFqns,
            Set<String> consumerControllerFqns,
            FileCollection consumerClasspath,
            WarnLog warn) {
        Set<String> visited = new LinkedHashSet<>();
        Map<String, ClassTypeRefs.Mode> modeByFqcn = new HashMap<>();
        LinkedList<String> queue = new LinkedList<>();
        for (String fqcn : controllerFqns) {
            queue.add(fqcn);
            modeByFqcn.put(fqcn, ClassTypeRefs.Mode.CONTROLLER_SEED);
        }
        while (!queue.isEmpty()) {
            String fqcn = queue.poll();
            if (!visited.add(fqcn)) {
                continue;
            }
            File classFile = ClasspathPaths.findClassFile(fqcn, consumerClasspath);
            if (classFile == null) {
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk could not locate .class for {}",
                    fqcn);
                continue;
            }
            ClassTypeRefs.Mode mode = modeByFqcn.getOrDefault(
                fqcn, ClassTypeRefs.Mode.DTO);
            try {
                Set<String> refs = ClassTypeRefs.walk(classFile, mode);
                ClassTypeRefs.Mode supertypeMode =
                    (mode == ClassTypeRefs.Mode.CONTROLLER_SEED
                        || mode == ClassTypeRefs.Mode.SUPERCLASS_OF_CONTROLLER)
                        ? ClassTypeRefs.Mode.SUPERCLASS_OF_CONTROLLER
                        : ClassTypeRefs.Mode.SUPERCLASS_OF_DTO;
                for (String ref : refs) {
                    if (visited.contains(ref)) {
                        continue;
                    }
                    String refFqcn = ref.replace('/', '.');
                    if (ClasspathPaths.findClassFile(refFqcn, consumerClasspath) != null) {
                        if (!modeByFqcn.containsKey(refFqcn)) {
                            modeByFqcn.put(refFqcn, supertypeMode);
                        }
                        queue.add(refFqcn);
                    }
                }
            } catch (Exception e) {
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk failed to read types from {}: {}",
                    classFile.getAbsolutePath(), e.toString());
            }
        }
        List<File> out = new ArrayList<>(visited.size());
        for (String fqcn : visited) {
            File f = ClasspathPaths.findClassFile(fqcn, consumerClasspath);
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }
}
