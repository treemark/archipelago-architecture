package com.archipelago.plugins.dockerimage

import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException

/**
 * Static helpers for {@link DockerImagePlugin}. With the plugin
 * scoped to build-only, the surface narrows to the two operations
 * the {@code dockerBuildImage} task needs — a docker-availability
 * precheck + the build command composer.
 *
 * Why not {@code project.exec}? {@link ShellUtils#execute} throws
 * on non-zero exit (good for {@code docker build}, which must
 * succeed), but for "is the daemon reachable?" we want exit-code
 * as data, not an aborted task. {@link #isDockerAvailable} uses
 * {@link ProcessBuilder} directly so an absent daemon returns
 * cleanly as {@code false}, not as a thrown exception.
 */
class DockerImageSupport {

    /**
     * Returns {@code true} iff the {@code docker} binary is on
     * {@code PATH} AND {@code docker info} exits 0 (i.e. the daemon
     * is reachable). Used by the build task to fail fast with a
     * clear message instead of leaking "command not found".
     */
    static boolean isDockerAvailable() {
        if (ShellUtils.getExecutableOnPath('docker') == null) {
            return false
        }
        try {
            def process = new ProcessBuilder('docker', 'info')
                .redirectErrorStream(true)
                .start()
            // Drain so the process doesn't block on a full pipe.
            process.inputStream.text
            return process.waitFor() == 0
        } catch (Exception ignored) {
            return false
        }
    }

    /**
     * Composes {@code docker build --file <dockerfile>
     * [--build-arg <arg>]* --tag <ref> <buildContext>}. Pure; no
     * side effects.
     */
    static List<String> composeBuildCommand(DockerImageExtension ext) {
        def cmd = ['docker', 'build']
        ext.buildArgs.each { arg -> cmd << '--build-arg' << arg }
        cmd << '--file' << ext.dockerfile.absolutePath
        cmd << '--tag' << ext.resolveImageRef()
        cmd << ext.buildContext.absolutePath
        return cmd
    }
}
