package com.archipelago.plugins.publish.ecr

import com.archipelago.plugins.git.GitSupport
import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.pulumi.cloud.aws.AwsIdentity
import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.Project

/**
 * Command builders and probes for {@link ContainerPublishPlugin}. Nothing here
 * decides policy: the plugin calls these and owns the messages.
 *
 * The plugin is ECR-specific on purpose (the id says so), while the *registry
 * address* still comes from the provider ({@code AwsProvider.containerRegistry})
 * so no account or region literal exists in the repo (D30). Shelling out happens
 * through {@link ShellUtils} only — never {@code project.exec} — and every AWS
 * call carries the derived identity's profile and region.
 */
final class EcrSupport {

    private EcrSupport() {
    }

    /** {@code aws [--profile p] --region r <args>} using the derived identity. */
    static List<String> aws(AwsIdentity identity, List<String> args) {
        List<String> command = ['aws']
        if (identity.profile) {
            command.addAll(['--profile', identity.profile])
        }
        command.addAll(['--region', identity.region])
        command.addAll(args)
        return command
    }

    /** Read-only: repository URI, or a non-zero exit when the repo is missing. */
    static List<String> describeRepository(AwsIdentity identity, String repo) {
        return aws(identity, ['ecr', 'describe-repositories', '--repository-names', repo,
                              '--query', 'repositories[0].repositoryUri', '--output', 'text'])
    }

    /** Must match what {@code scripts/aws-bootstrap.sh} creates (D39/D41). */
    static List<String> createRepository(AwsIdentity identity, String repo) {
        return aws(identity, ['ecr', 'create-repository', '--repository-name', repo,
                              '--image-scanning-configuration', 'scanOnPush=true',
                              '--image-tag-mutability', 'IMMUTABLE',
                              '--query', 'repository.repositoryUri', '--output', 'text'])
    }

    /** Read-only: digest of an existing tag, or a non-zero exit when absent. */
    static List<String> describeImage(AwsIdentity identity, String repo, String tag) {
        return aws(identity, ['ecr', 'describe-images', '--repository-name', repo,
                              '--image-ids', "imageTag=${tag}",
                              '--query', 'imageDetails[0].imageDigest', '--output', 'text'])
    }

    static List<String> loginPassword(AwsIdentity identity) {
        return aws(identity, ['ecr', 'get-login-password'])
    }

    /** The token never reaches the process list: it is piped on stdin. */
    static List<String> dockerLogin(String registry) {
        return ['docker', 'login', '--username', 'AWS', '--password-stdin', registry]
    }

    static List<String> dockerTag(String source, String target) {
        return ['docker', 'tag', source, target]
    }

    static List<String> dockerPush(String imageRef) {
        return ['docker', 'push', imageRef]
    }

    /** {@code <branch>-<short-sha>}: the tag every deploy pull path references. */
    static String defaultTag(Project project) {
        String branch = PublishUtils.sanitizeBranch(GitSupport.getWorkingBranch(project) ?: 'detached')
        return "${branch}-${GitSupport.getShortSha(project)}"
    }

    /** Runs and returns trimmed stdout; throws a {@code GradleException} on failure. */
    static String run(Project project, List<String> command, String stdIn = null) {
        return ShellUtils.executeCommand(command as String[], project.projectDir, [:], stdIn)
    }

    /** Non-throwing probe: {@code null} when the call fails (missing repo or image). */
    static String probe(Project project, List<String> command) {
        try {
            String out = ShellUtils.executeCommand(command as String[], project.projectDir, [:], null)
            return (out == null || out.trim().isEmpty() || out.trim() == 'None') ? null : out.trim()
        } catch (Exception ignored) {
            project.logger.info("[archipelago.ecr] probe returned nothing: ${command.join(' ')}")
            return null
        }
    }
}
