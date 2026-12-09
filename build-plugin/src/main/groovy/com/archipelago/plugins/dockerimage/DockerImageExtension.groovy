package com.archipelago.plugins.dockerimage

/**
 * DSL extension for {@link DockerImagePlugin} (`archipelago.docker-image`).
 *
 * Built as a strictly build-only plugin: declares what the consumer
 * wants BUILT. Run / stop orchestration is NOT in this plugin's
 * scope — consumers wire their own run path (e.g. via docker-compose,
 * a wrapper script, or a future sibling plugin).
 *
 * Fields and defaults (populated by {@code DockerImagePlugin.apply}):
 * <ul>
 *   <li>{@code dockerfile} — defaults to {@code <projectDir>/Dockerfile}.</li>
 *   <li>{@code imageName} — defaults to
 *       {@code PublishUtils.determineDockerImageName(project, 'local')}
 *       (e.g. {@code local/archipelago-architecture-examples:pacific-atoll-dev-proxy}).</li>
 *   <li>{@code tag} — defaults to {@code project.version.toString()}.</li>
 *   <li>{@code buildContext} — defaults to {@code project.projectDir}.</li>
 *   <li>{@code buildArgs} — defaults to {@code []}; each entry is
 *       passed as {@code --build-arg <entry>}.</li>
 *   <li>{@code skip} — defaults to {@code false}; mirrored from
 *       {@code -Parchipelago.docker.skip=true} in {@code afterEvaluate}.</li>
 *   <li>{@code dependsOn} — defaults to {@code []}; task names wired onto
 *       {@code dockerBuildImage} in {@code afterEvaluate}.</li>
 * </ul>
 */
class DockerImageExtension {
    File dockerfile
    String imageName
    String tag
    File buildContext
    List<String> buildArgs = []
    boolean skip = false
    /**
     * Task names {@code dockerBuildImage} should depend on (in addition to
     * the consumer's own {@code assemble} wiring). Lets a tier plugin declare
     * "stage the payload first" without hand-writing task wiring.
     */
    List<String> dependsOn = []

    /** Resolved image reference, e.g. {@code local/foo:0.0.1-main-SNAPSHOT}. */
    String resolveImageRef() {
        "${imageName}:${tag}"
    }
}
