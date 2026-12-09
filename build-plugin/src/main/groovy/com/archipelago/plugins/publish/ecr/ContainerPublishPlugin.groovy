package com.archipelago.plugins.publish.ecr

import com.archipelago.plugins.dockerimage.DockerImageExtension
import com.archipelago.plugins.dockerimage.DockerImagePlugin
import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.pulumi.cloud.aws.AwsIdentity
import com.archipelago.plugins.pulumi.cloud.aws.AwsProvider
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * {@code archipelago.publish-container-ecr} — publishes a service image to ECR
 * (milestone M2 of the atoll deployment plan).
 *
 * Applies {@code archipelago.docker-image} (consumers keep one image build path)
 * and registers two tasks:
 *
 * <ul>
 *   <li>{@code ecrEnsureRepository} — <b>verifies</b> that the repository exists.
 *       Repositories are account-level and shared by every environment (D39), so
 *       {@code scripts/aws-bootstrap.sh} creates them and the build does not; a
 *       missing repository fails with the exact script and
 *       {@code aws ecr create-repository} command to run. Creation happens only
 *       when {@code containerPublish { createOnMissing = true }} is set
 *       explicitly (that needs {@code ecr:CreateRepository}, which a publish
 *       identity should not normally hold).</li>
 *   <li>{@code dockerPublishImage} — {@code docker tag} + {@code docker push} of
 *       the locally built image to {@code <registry>/<repo>:<tag>}. Tags are
 *       {@code IMMUTABLE} (D41): an existing tag is a logged no-op success
 *       instead of a failure; iterate with {@code -Parchipelago.ecr.tag=<other>}.</li>
 * </ul>
 *
 * Repository names come from {@link PublishUtils#determineEcrRepoName} (D40: the
 * Gradle project path with the root project name dropped) and are the same
 * strings {@code scripts/lib/ecr-repos.txt} creates. The registry address is
 * derived at execution time from {@code AwsProvider.containerRegistry}, so no
 * account id or region literal is committed (D30).
 *
 * Honours {@code -Parchipelago.docker.skip=true}: both tasks no-op, so hosts
 * without a docker daemon still configure and run other tasks.
 */
class ContainerPublishPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.publish-container-ecr'
    static final String EXTENSION_NAME = 'containerPublish'
    static final String SKIP_PROPERTY = 'archipelago.docker.skip'
    static final String TAG_PROPERTY = 'archipelago.ecr.tag'
    static final String REPOS_MANIFEST = 'scripts/lib/ecr-repos.txt'

    @Override
    void apply(Project project) {
        project.pluginManager.apply(DockerImagePlugin.class)

        def ext = project.extensions.create(EXTENSION_NAME, ContainerPublishExtension)
        ext.repo = PublishUtils.determineEcrRepoName(project)

        // -------- ecrEnsureRepository ---------------------------------
        project.tasks.register('ecrEnsureRepository') {
            group = 'publish'
            description = "Verifies ECR repository '${ext.repo}' exists; creates it only when " +
                          "containerPublish.createOnMissing = true (D39)."
            doLast {
                if (shouldSkip(project)) { return }
                String repo = effectiveRepo(project, ext)
                AwsIdentity identity = AwsIdentity.resolve(project)
                String uri = EcrSupport.probe(project, EcrSupport.describeRepository(identity, repo))
                if (uri != null) {
                    project.logger.lifecycle("ecrEnsureRepository: ${repo} exists (${uri}).")
                    return
                }
                if (!ext.createOnMissing) {
                    throw new GradleException(missingRepositoryMessage(repo))
                }
                String created = EcrSupport.run(project, EcrSupport.createRepository(identity, repo))
                project.logger.lifecycle(
                    "ecrEnsureRepository: created ${created} (scanOnPush, IMMUTABLE tags — D41).")
            }
        }

        // -------- dockerPublishImage ----------------------------------
        project.tasks.register('dockerPublishImage') {
            group = 'publish'
            description = "Tags the locally built image and pushes it to ECR (D40 name, D41 IMMUTABLE tag)."
            dependsOn 'ecrEnsureRepository', 'dockerBuildImage'
            doLast {
                if (shouldSkip(project)) { return }
                String repo = effectiveRepo(project, ext)
                String tag = effectiveTag(project, ext)
                AwsIdentity identity = AwsIdentity.resolve(project)
                // ECR is AWS-only by design; the registry string is still derived, never a literal.
                String registry = new AwsProvider(project).containerRegistry(project)
                String imageRef = "${registry}/${repo}:${tag}"

                String existing = EcrSupport.probe(project, EcrSupport.describeImage(identity, repo, tag))
                if (existing != null) {
                    project.logger.lifecycle(
                        "dockerPublishImage: ${imageRef} already published (${existing}); tags are " +
                        "IMMUTABLE, so this run is a no-op (D41). Re-publish with -P${TAG_PROPERTY}=<other>.")
                    return
                }

                String localRef = project.extensions.getByType(DockerImageExtension).resolveImageRef()
                String password = EcrSupport.run(project, EcrSupport.loginPassword(identity))
                EcrSupport.run(project, EcrSupport.dockerLogin(registry), password)
                EcrSupport.run(project, EcrSupport.dockerTag(localRef, imageRef))
                String pushed = EcrSupport.run(project, EcrSupport.dockerPush(imageRef))
                def digest = (pushed =~ /digest: (sha256:[0-9a-f]+)/)
                project.logger.lifecycle("dockerPublishImage: pushed ${imageRef} from ${localRef}" +
                    (digest.find() ? " (${digest.group(1)})" : '') + '.')
            }
        }
    }

    private static String effectiveRepo(Project project, ContainerPublishExtension ext) {
        return ext.repo ?: PublishUtils.determineEcrRepoName(project)
    }

    /** {@code -Parchipelago.ecr.tag} → {@code tagOverride} → {@code tag} → branch-sha (D41). */
    private static String effectiveTag(Project project, ContainerPublishExtension ext) {
        String property = project.findProperty(TAG_PROPERTY)?.toString()
        if (property) { return property }
        if (ext.tagOverride) { return ext.tagOverride }
        if (ext.tag) { return ext.tag }
        return EcrSupport.defaultTag(project)
    }

    private static String missingRepositoryMessage(String repo) {
        return "ECR repository '${repo}' does not exist in the resolved account and region. " +
            "Repositories are account-level and created outside the build (D39):\n" +
            "  ./scripts/aws-bootstrap.sh --yes    # creates every repo in ${REPOS_MANIFEST}\n" +
            "or, for one repo:\n" +
            "  aws ecr create-repository --repository-name ${repo} " +
            "--image-scanning-configuration scanOnPush=true --image-tag-mutability IMMUTABLE\n" +
            "Opting in per module (containerPublish { createOnMissing = true }) needs ecr:CreateRepository, " +
            "which a publish identity should not normally hold."
    }

    /** Mirrors {@code DockerImagePlugin}: {@code -Parchipelago.docker.skip=true} no-ops both tasks. */
    private static boolean shouldSkip(Project project) {
        if (project.findProperty(SKIP_PROPERTY)?.toString() == 'true') {
            project.logger.lifecycle("Skipped (${SKIP_PROPERTY}=true). Set to false on a docker-enabled host.")
            return true
        }
        return false
    }
}

