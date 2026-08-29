package com.archipelago.plugins.spring;

import org.gradle.api.file.FileCollection;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * BFS over the consumer's controllers to compute the minimal
 * set of {@code .class} files the child JVM needs on its
 * classpath to populate the OpenAPI spec for the given
 * controller FQCNs. The set includes:
 *
 * <ol>
 *   <li>The controller {@code .class} files themselves.</li>
 *   <li>Every type referenced by the controllers' method
 *       signatures (parameters + return type) that has a
 *       {@code .class} file on the consumer's classpath.
 *       Framework types (out-of-package) are not pulled in
 *       because they're on the bundled base's classpath
 *       already.</li>
 *   <li>Every superclass of (1) and (2), recursively up to
 *       {@code java.lang.Object}. Springdoc's schema generator
 *       walks the class hierarchy for inherited fields /
 *       annotations and would throw
 *       {@code NoClassDefFoundError} on a missing intermediate
 *       class.</li>
 * </ol>
 *
 * <p>Implementation: ASM byte-walk only (via
 * {@link ClassTypeRefs}). No class loading. Same
 * {@link ConsumerClasspathScanner#classHasRestController}
 * pattern we use for the initial scan, but generalised.
 *
 * <p>The BFS filter is
 * {@code ClasspathPaths.findClassFile(refFqcn, consumerClasspath) != null}:
 * a type is enqueued if and only if a {@code .class} file
 * exists for it on the consumer's classpath (loose
 * {@code build/classes/...} files or a dependency-jar entry).
 * This naturally excludes framework types (e.g.
 * {@code org.springframework.http.ResponseEntity}) — they are
 * not on the consumer's classpath as loose {@code .class}
 * files — and naturally includes sibling project library types
 * (e.g.
 * {@code com.archipelago.core.pagination.model.PaginationRequest})
 * that appear as loose {@code .class} files in the sibling
 * module's {@code build/classes/java/main}.
 *
 * <p>For controllers, the per-class ref extraction uses
 * {@link ClassTypeRefs#classMethodSignatureAndSuperTypesOnly}
 * (fields are skipped so the {@code @Autowired} repository
 * field's type chain isn't pulled in). For non-controllers
 * (DTOs and other closure classes), it uses
 * {@link ClassTypeRefs#classTypeNames} (full walk — the DTO's
 * field types are part of the wire schema).
 *
 * <p>Split out of {@code SpringOpenApiBaseTask.groovy} in
 * session 25. This is the class the next session (26) will
 * change to use a {@code URLClassLoader}-based filter against
 * the bundled fat jar's {@code BOOT-INF/lib/*.jar} entries
 * (the session 24 outstanding recommendation).
 */
public final class ConsumerClosureWalker {

    private ConsumerClosureWalker() {}

    /**
     * @param controllerFqns the seeds (typically the output of
     *                  {@link ConsumerClasspathScanner#scanForRestControllers}).
     * @param consumerControllerFqns the same set, used to
     *                  decide which per-class walker to use
     *                  (field-less for controllers, full for
     *                  DTOs).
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
        LinkedList<String> queue = new LinkedList<>(controllerFqns);
        while (!queue.isEmpty()) {
            String fqcn = queue.poll();
            if (!visited.add(fqcn)) {
                continue;
            }
            // Look up the .class file in the consumer's classpath.
            File classFile = ClasspathPaths.findClassFile(fqcn, consumerClasspath);
            if (classFile == null) {
                // Controller or supertype is in controllerPackages
                // but we can't find the .class file. Either (a)
                // the type lives in a jar we didn't scan, or
                // (b) the FQN was wrong. Log and skip; the
                // child JVM will fail with a noisier
                // NoClassDefFoundError if the type is actually
                // needed.
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk could not locate .class for {}",
                    fqcn);
                continue;
            }
            try {
                boolean isController = consumerControllerFqns.contains(fqcn);
                Set<String> refs = isController
                    ? ClassTypeRefs.classMethodSignatureAndSuperTypesOnly(classFile)
                    : ClassTypeRefs.classTypeNames(classFile);
                for (String ref : refs) {
                    if (visited.contains(ref)) {
                        continue;
                    }
                    // Convert internal form (com/foo/Bar) to
                    // FQCN (com.foo.Bar) for the filter.
                    String refFqcn = ref.replace('/', '.');
                    if (ClasspathPaths.findClassFile(refFqcn, consumerClasspath) != null) {
                        queue.add(refFqcn);
                    }
                }
            } catch (Exception e) {
                warn.warn(
                    "SpringOpenApiBaseTask: closure walk failed to read types from {}: {}",
                    classFile.getAbsolutePath(), e.toString());
            }
        }
        // Materialise the visited set as a list of Files in the
        // same order they were added. The order is not
        // semantically significant (the JVM classloads each
        // class on demand), but stable order makes the lifecycle
        // log line easier to read.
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
