package com.archipelago.plugins.pulumi.cloud.aws

import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * Silent wrapper around the `aws` CLI (D30). The plugin never builds an SDK
 * client: a CLI call has no credential file to ship and no second precedence
 * chain to reason about. {@link AwsIdentity} and {@link AwsStateBackend} both go
 * through here.
 *
 * <p>Output is merged (stderr into stdout) and only surfaced on failure; callers
 * resolve once per task execution, never at configuration time.
 */
final class AwsCli {

    static final String EXECUTABLE = 'aws'

    private final Project project
    final String profile
    final String region

    AwsCli(Project project, String profile, String region) {
        this.project = project
        this.profile = profile
        this.region = region
    }

    /** Profile/region flags for a subcommand that accepts them. */
    List<String> scopeArgs() {
        List<String> args = []
        if (profile) {
            args.addAll(['--profile', profile])
        }
        if (region) {
            args.addAll(['--region', region])
        }
        return args
    }

    /** @return {@code [exit: int, output: String]}. */
    Map run(List<String> args) {
        return runCommand(project, [EXECUTABLE] + args)
    }

    /** As {@link #run(List)}, but a non-zero exit raises naming {@code what} was attempted. */
    String runStrict(String what, List<String> args) {
        Map result = run(args)
        int exit = exitOf(result)
        String output = String.valueOf(result.output)
        if (exit != 0) {
            throw new GradleException(
                    "`aws ${args.join(' ')}` failed (exit ${exit}) while ${what}: ${output.trim()}" +
                            (profile ? "\n(resolved profile: '${profile}')" : ''))
        }
        return output.trim()
    }

    static int exitOf(Map result) {
        Object exit = result == null ? null : result.exit
        return exit == null ? -1 : (exit as Number).intValue()
    }

    static String outputOf(Map result) {
        return result == null ? '' : String.valueOf(result.output)
    }

    /**
     * A Groovy interpolation is a {@link groovy.lang.GString}, not a `String`, so
     * `ProcessBuilder` rejects it while copying the list into a `String[]`
     * (`ArrayStoreException: arraycopy: element type mismatch`). Coerce once,
     * here, instead of trusting every call site to remember `.toString()`.
     */
    static List<String> asStrings(List command) {
        List<String> args = new ArrayList<String>(command.size())
        for (Object arg : command) {
            if (arg == null) {
                throw new GradleException("Null argument in the aws command: ${command.join(' ')}")
            }
            args.add(arg.toString())
        }
        return args
    }

    /** Runs `aws …` from the repo root with merged output. */
    static Map runCommand(Project project, List<String> command) {
        if (ShellUtils.getExecutableOnPath(EXECUTABLE) == null) {
            throw new GradleException(
                    "The AWS CLI ('aws') is not on PATH. Install it (runbook MP4): the account id, region and " +
                            "the state backend are derived with it rather than committed (D30).")
        }
        def builder = new ProcessBuilder(asStrings(command))
        builder.directory(project.rootDir)
        builder.redirectErrorStream(true)
        def process = builder.start()
        String output = process.inputStream.text
        int exit = process.waitFor()
        return [exit: exit, output: output]
    }
}
