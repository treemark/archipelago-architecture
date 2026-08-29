package com.archipelago.plugins.spring;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Internal-form descriptors of the Spring web mapping annotations
 * that mark a {@link org.springframework.web.bind.annotation.RestController}
 * method as an HTTP endpoint. The BFS closure walk recognises a
 * controller method as an endpoint iff its annotation set
 * intersects {@link #DESCRIPTORS}.
 *
 * <p>The list is fixed and exhaustive for Spring MVC's mapping
 * family. Composite annotations (e.g. a project-defined
 * {@code @ArchipelagoEndpoint} that meta-annotates
 * {@code @GetMapping}) are intentionally NOT supported in this
 * session; meta-annotation walking would require a
 * annotation-default-value scan, which is a separate piece of
 * work (see dev-log
 * {@code openapi-static-gen/openapi-static-gen-session-27-pickup.md}).
 *
 * <p>Descriptor format: ASM's {@code visitAnnotation} receives
 * the annotation type in internal form
 * (e.g. {@code Lorg/springframework/web/bind/annotation/GetMapping;}).
 */
public final class SpringWebMappingAnnotations {

    /** {@code @GetMapping} */
    public static final String GET =
        "Lorg/springframework/web/bind/annotation/GetMapping;";

    /** {@code @PostMapping} */
    public static final String POST =
        "Lorg/springframework/web/bind/annotation/PostMapping;";

    /** {@code @PutMapping} */
    public static final String PUT =
        "Lorg/springframework/web/bind/annotation/PutMapping;";

    /** {@code @DeleteMapping} */
    public static final String DELETE =
        "Lorg/springframework/web/bind/annotation/DeleteMapping;";

    /** {@code @PatchMapping} */
    public static final String PATCH =
        "Lorg/springframework/web/bind/annotation/PatchMapping;";

    /** {@code @RequestMapping} (the catch-all — a controller method
     *  with only {@code @RequestMapping} and no specific verb mapping
     *  is still an endpoint). */
    public static final String REQUEST =
        "Lorg/springframework/web/bind/annotation/RequestMapping;";

    /**
     * Immutable set of all six descriptors. Iteration order is the
     * declaration order above (LinkedHashSet). Used by the BFS
     * visitor as the membership test in
     * {@code MethodVisitor.visitAnnotation}.
     */
    public static final Set<String> DESCRIPTORS =
        Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            GET, POST, PUT, DELETE, PATCH, REQUEST)));

    private SpringWebMappingAnnotations() {}
}
