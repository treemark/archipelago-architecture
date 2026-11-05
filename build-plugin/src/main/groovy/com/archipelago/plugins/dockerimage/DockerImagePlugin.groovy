package com.archipelago.plugins.dockerimage

import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * {@code archipelago.docker-image} — generic {@code `docker build`}
 * wrapper for consumer modules that ship their own {@code Dockerfile}.
 *
 * Recorded in `dev-log/docker-build-plugin/docker-image-plugin-plan.md`.
 *
 * Scope: strictly build-only. Run + stop orchestration is NOT this
 * plugin's concern — consumers wire their own run path (e.g. via
 * {@code docker compose}, a wrapper script, or a future sibling
 * plugin). The original four-task shape (build + run + buildAndRun
 * + stop) was trimmed intentionally; see
 * `dev-log/docker-build-plugin/docker-image-plugin-impl-scaffolding.md`
 * §"Implementation revision (build-only)" for the rationale.
 *
 * Task registered:
 * <ul>
 *   <li>{@code dockerBuildImage} — runs {@code docker build} from
 *       the extension's {@code buildContext} using the consumer's
 *       {@code Dockerfile} (defaults to {@code ./Dockerfile}).</li>
 * </ul>
 *
 * Honours {@code -Parchipelago.docker.skip=true} (NOOP with a
 * {@code [LIFECYCLE]} log line) so CI hosts without a docker daemon
 * can still configure the consumer module without breaking the
 * configuration phase.
 *
 * First consumer (planned, not yet wired):
 * {@code examples/pacific-atoll/dev-proxy/}. The plugin only
 * produces the image; dev-proxy's {@code mkcert.sh} + an external
 * {@code docker run} invocation (or a {@code docker-compose.yaml}
 * shim) handle the run half.
 */
class DockerImagePlugin implements Plugin<Project> {

    static final String EXTENSION_NAME = 'dockerImage'
    static final String SKIP_PROPERTY = 'archipelago.docker.skip'
    static final String PLUGIN_ID = 'archipelago.docker-image'

    @Override
    void apply(Project project) {
        def projectDir = project.projectDir

        // Create + populate sensible defaults. The user's
        // `dockerImage { imageName = 'foo' }` block can override
        // any of these; Gradle orders the extension's creation
        // BEFORE the configuration closure runs, so the closure's
        // assignments win.
        def ext = project.extensions.create(EXTENSION_NAME, DockerImageExtension)
        ext.dockerfile = new File(projectDir, 'Dockerfile')
        ext.imageName = PublishUtils.determineDockerImageName(project, 'local')
        ext.tag = project.version.toString()
        ext.buildContext = projectDir

        // -PArchipelago.docker.skip=true flips ext.skip AFTER the
        // user's closure has run; doLast reads ext.skip at
        // execution time so the override takes effect on the next
        // invocation.
        project.afterEvaluate {
            def skipProp = project.findProperty(SKIP_PROPERTY)?.toString()
            if (skipProp == 'true') {
                ext.skip = true
            }
        }

        // -------- dockerBuildImage ------------------------------------
        project.tasks.register('dockerBuildImage') {
            group = 'docker'
            description = "Builds the Docker image ${ext.resolveImageRef()} from the consumer's Dockerfile."
            doLast {
                if (shouldSkip(project)) { return }
                guardDockerAvailable()
                if (!ext.dockerfile.exists()) {
                    throw new GradleException(
                        "Dockerfile not found at ${ext.dockerfile.absolutePath}. " +
                        "Create one, or set 'dockerImage.dockerfile = file(...)'."
                    )
                }
                if (!ext.buildContext.exists() || !ext.buildContext.isDirectory()) {
                    throw new GradleException(
                        "dockerImage.buildContext is not a directory: " +
                        "${ext.buildContext.absolutePath}."
                    )
                }
                List<String> cmd = DockerImageSupport.composeBuildCommand(ext)
                ShellUtils.execute(cmd as String[], projectDir)
                project.logger.lifecycle("dockerBuildImage: built ${ext.resolveImageRef()}.")
            }
        }
    }

    /**
     * Honours {@code -Parchipelago.docker.skip=true}. A fine-grained
     * "do nothing on this host" override for CI / dead-host testing.
     */
    private static boolean shouldSkip(Project project) {
        def skipProp = project.findProperty(SKIP_PROPERTY)?.toString()
        if (skipProp == 'true') {
            project.logger.lifecycle(
                "Skipped (${SKIP_PROPERTY}=true). Set to false on a docker-enabled host."
            )
            return true
        }
        return false
    }

    /**
     * Throws a clear, actionable {@link GradleException} if the
     * {@code docker} binary is absent OR the daemon is unreachable.
     * Used by every task that actually shells out. Stops
     * clean-install problems at task entry.
     */
    private static void guardDockerAvailable() {
        if (!DockerImageSupport.isDockerAvailable()) {
            throw new GradleException(
                "Docker is not available on PATH, OR the docker daemon is not running. " +
                "Install Docker Desktop / set the daemon up, or set " +
                "-P${SKIP_PROPERTY}=true to no-op these tasks on this host."
            )
        }
    }
}
