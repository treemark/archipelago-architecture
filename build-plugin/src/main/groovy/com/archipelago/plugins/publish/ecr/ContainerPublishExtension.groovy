package com.archipelago.plugins.publish.ecr

/**
 * DSL extension for {@link ContainerPublishPlugin}
 * (`archipelago.publish-container-ecr`).
 *
 * <pre>
 * containerPublish {
 *     repo = 'examples/pacific-atoll/atoll-spring-service'  // default: project path, root dropped (D40)
 *     tag  = 'main-1a2b3c4'                                 // default: &lt;branch&gt;-&lt;short-sha&gt; (D41)
 * }
 * </pre>
 *
 * Every field is optional; nothing is resolved at configuration time (no git and
 * no AWS call until a task runs).
 */
class ContainerPublishExtension {

    /** ECR repository name. Default: {@code PublishUtils.determineEcrRepoName} (D40). */
    String repo

    /** Image tag. Default: {@code <branch>-<short-sha>} (D41). */
    String tag

    /** Highest-precedence tag override set by a build script or CI job. */
    String tagOverride

    /**
     * When {@code true}, {@code ecrEnsureRepository} creates the repository
     * itself (needs {@code ecr:CreateRepository}). Default {@code false}: the
     * account-level repositories are created by {@code scripts/aws-bootstrap.sh}
     * (D39), so a publish on an unknown name fails loudly instead of quietly
     * inventing a repository next to the ones the script owns.
     */
    boolean createOnMissing = false
}
