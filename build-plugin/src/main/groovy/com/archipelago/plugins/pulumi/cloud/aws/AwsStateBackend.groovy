package com.archipelago.plugins.pulumi.cloud.aws

import com.archipelago.plugins.pulumi.cloud.BackendStatus
import com.archipelago.plugins.pulumi.cloud.StackSettings
import com.archipelago.plugins.pulumi.cloud.StateBackendProvider
import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * Per-environment S3 + KMS state backend (D33/D36): one bucket
 * (`archipelago-pulumi-state-<account>-<env>`) and one key
 * (`alias/archipelago/pulumi-state-<env>`) per environment, both derived from the
 * ambient identity so nothing account-shaped is committed (D30).
 *
 * <p>Never deletes anything. Retiring an environment is a human decision: S3
 * state loss is unrecoverable and a scheduled KMS deletion cannot be undone
 * inside its 7-day window.
 */
class AwsStateBackend implements StateBackendProvider {

    static final String BUCKET_PREFIX = 'archipelago-pulumi-state'
    static final String KEY_ALIAS_PREFIX = 'alias/archipelago/pulumi-state'
    static final String ENV_TAG = 'archipelago:env'
    static final String MANAGED_BY_TAG = 'managed-by'
    static final String MANAGED_BY = 'archipelago.pulumi-stack'
    /** D33: an unset label is `dev` — two nulls would silently share one bucket. */
    static final String DEFAULT_ENVIRONMENT = 'dev'
    /** Bound on the orphan-key scan (D36); a real account has far fewer keys. */
    private static final int MAX_KEY_SCAN = 200

    private final Project project

    AwsStateBackend(Project project) {
        this.project = project
    }

    AwsIdentity identity() {
        return AwsIdentity.resolve(project)
    }

    AwsCli cli() {
        AwsIdentity resolved = identity()
        return new AwsCli(project, resolved.profile, resolved.region)
    }

    String bucketName(String environment) {
        return bucketNameFor(identity().accountId, environment)
    }

    String keyAlias(String environment) {
        return keyAliasFor(environment)
    }

    /** D33 naming contract, kept pure so it can be asserted without AWS. */
    static String bucketNameFor(String accountId, String environment) {
        return "${BUCKET_PREFIX}-${accountId}-${label(environment)}".toString()
    }

    static String keyAliasFor(String environment) {
        return "${KEY_ALIAS_PREFIX}-${label(environment)}".toString()
    }

    static String label(String environment) {
        return environment == null || environment.trim().isEmpty() ? DEFAULT_ENVIRONMENT : environment.trim()
    }

    @Override
    String stateBackend(Project project, String environment) {
        return "s3://${bucketName(environment)}?region=${identity().region}".toString()
    }

    @Override
    String secretsProvider(Project project, String environment) {
        return "awskms://${keyAlias(environment)}?region=${identity().region}".toString()
    }

    /**
     * D37: read `<bucket>/<prefix>/.pulumi/stacks/<project>/<stack>.json` — the S3
     * backend's own checkpoint object — and lift its `secrets_providers` block.
     * A missing object simply means the stack was never created against this
     * bucket, which `createOrSelect` then does with `--secrets-provider`.
     */
    @Override
    Map<String, String> stackSecretsSettings(Project project, String stateBackend,
                                             String projectName, String stackName) {
        String bucket = StackSettings.bucketOf(stateBackend)
        String key = StackSettings.checkpointKey(stateBackend, projectName, stackName)
        if (bucket == null || key == null) {
            return [:]
        }
        AwsCli aws = cli()
        Map result = aws.run(['s3', 'cp', "s3://${bucket}/${key}".toString(), '-'] + aws.scopeArgs())
        if (AwsCli.exitOf(result) != 0) {
            return [:]
        }
        return StackSettings.fromCheckpoint(AwsCli.outputOf(result))
    }

    @Override
    BackendStatus inspect(Project project, String environment) {
        String bucket = bucketName(environment)
        String alias = keyAlias(environment)
        return new BackendStatus(bucket, alias, bucketExists(bucket), keyExists(alias))
    }

    @Override
    List<String> provision(Project project, String environment) {
        String env = label(environment)
        String bucket = bucketName(environment)
        String alias = keyAlias(environment)
        List<String> steps = []

        if (bucketExists(bucket)) {
            steps << "bucket ${bucket}: already present"
        } else {
            createBucket(bucket, env)
            steps << "bucket ${bucket}: created in ${identity().region}"
        }
        applyBucketSettings(bucket, steps)

        if (keyExists(alias)) {
            steps << "kms key ${alias}: already present"
        } else {
            String keyId = findTaggedKey(env)
            if (keyId == null) {
                keyId = createKey(env, steps)
            } else {
                steps << "kms key ${keyId}: reused (created by an interrupted run, ${ENV_TAG}=${env})"
            }
            createAlias(keyId, alias, steps)
        }
        return steps
    }

    // ------------------------------------------------------------ bucket probes

    private boolean bucketExists(String bucket) {
        AwsCli cli = cli()
        Map result = cli.run(['s3api', 'head-bucket', '--bucket', bucket] + cli.scopeArgs())
        int exit = AwsCli.exitOf(result)
        String output = AwsCli.outputOf(result)
        if (exit == 0) {
            return true
        }
        String lower = output.toLowerCase(Locale.ROOT)
        if (exit == 404 || lower.contains('nosuchbucket') || lower.contains('not found')) {
            return false
        }
        if (exit == 403 || lower.contains('forbidden')) {
            throw new GradleException(
                    "The state bucket ${bucket} exists but is not accessible to this identity " +
                            "(${identity().describe()}). It belongs to another account or role: point " +
                            "-Parchipelago.aws.profile (or -Parchipelago.pulumi.state-backend) at the right one " +
                            "— D33/D36.")
        }
        if (exit == 301 || lower.contains('permanentredirect') || lower.contains('moved permanently')) {
            throw new GradleException(
                    "The state bucket ${bucket} lives in a different region than ${identity().region}. " +
                            "Set -Parchipelago.aws.region to the bucket's region (D33).")
        }
        throw new GradleException(
                "`aws s3api head-bucket --bucket ${bucket}` failed (exit ${exit}): ${output.trim()}")
    }

    private void createBucket(String bucket, String environment) {
        AwsCli cli = cli()
        List<String> args = ['s3api', 'create-bucket', '--bucket', bucket]
        if (cli.region && cli.region != 'us-east-1') {
            // us-east-1 rejects an explicit LocationConstraint; every other region requires one.
            args.addAll(['--create-bucket-configuration', "LocationConstraint=${cli.region}".toString()])
        }
        args.addAll(cli.scopeArgs())
        Map result = cli.run(args)
        int exit = AwsCli.exitOf(result)
        String output = AwsCli.outputOf(result)
        if (exit != 0 && !output.contains('BucketAlreadyOwnedByYou')) {
            throw new GradleException(
                    "Could not create the state bucket ${bucket} (exit ${exit}): ${output.trim()}\n" +
                            "Needs s3:CreateBucket in account ${identity().accountId}. The name is derived per " +
                            "environment (D33); override it with -Parchipelago.pulumi.state-backend.")
        }
    }

    /** Idempotent: repairs versioning / public-access-block / encryption drift on every run. */
    private void applyBucketSettings(String bucket, List<String> steps) {
        AwsCli cli = cli()
        cli.runStrict("enabling versioning on ${bucket}",
                ['s3api', 'put-bucket-versioning', '--bucket', bucket,
                 '--versioning-configuration', 'Status=Enabled'] + cli.scopeArgs())
        cli.runStrict("blocking public access on ${bucket}",
                ['s3api', 'put-public-access-block', '--bucket', bucket,
                 '--public-access-block-configuration',
                 'BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true']
                        + cli.scopeArgs())
        cli.runStrict("enabling default encryption on ${bucket}",
                ['s3api', 'put-bucket-encryption', '--bucket', bucket,
                 '--server-side-encryption-configuration',
                 '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}']
                        + cli.scopeArgs())
        steps << "bucket ${bucket}: versioning + public-access-block + SSE AES256 applied"
    }

    // --------------------------------------------------------------- kms probes

    private boolean keyExists(String alias) {
        AwsCli cli = cli()
        Map result = cli.run(['kms', 'describe-key', '--key-id', alias] + cli.scopeArgs())
        int exit = AwsCli.exitOf(result)
        if (exit == 0) {
            return true
        }
        String output = AwsCli.outputOf(result)
        if (output.toLowerCase(Locale.ROOT).contains('notfoundexception')) {
            return false
        }
        throw new GradleException(
                "`aws kms describe-key --key-id ${alias}` failed (exit ${exit}): ${output.trim()}\n" +
                        "Needs kms:DescribeKey in ${identity().accountId} (runbook MP5/D36).")
    }

    private String createKey(String environment, List<String> steps) {
        AwsCli cli = cli()
        Map result = cli.run(['kms', 'create-key',
                              '--description', "archipelago pulumi state (${environment})".toString(),
                              '--key-usage', 'ENCRYPT_DECRYPT',
                              '--query', 'KeyMetadata.KeyId', '--output', 'text'] + cli.scopeArgs())
        int exit = AwsCli.exitOf(result)
        String output = AwsCli.outputOf(result)
        if (exit != 0) {
            throw new GradleException(
                    "Could not create the state encryption key for '${environment}' (exit ${exit}): " +
                            "${output.trim()}\nNeeds kms:CreateKey (and kms:TagResource) in " +
                            "${identity().accountId}. A non-admin SSO role often lacks it — the key is created " +
                            "once per environment (D33/D36).")
        }
        String keyId = output.trim()
        if (keyId.isEmpty()) {
            throw new GradleException("`aws kms create-key` returned no key id; cannot continue (D36).")
        }
        Map tagged = cli.run(['kms', 'tag-resource', '--key-id', keyId,
                              '--tags', "TagKey=${ENV_TAG},TagValue=${environment}".toString(),
                              "TagKey=${MANAGED_BY_TAG},TagValue=${MANAGED_BY}".toString()] + cli.scopeArgs())
        if (AwsCli.exitOf(tagged) != 0) {
            project.logger.warn("[pulumi] could not tag state key ${keyId} (${ENV_TAG}=${environment}): " +
                    "${AwsCli.outputOf(tagged).trim()}. An interrupted run then cannot resume it by tag; " +
                    "delete the orphan by hand if that happens (D36).")
        }
        steps << "kms key ${keyId}: created and tagged ${ENV_TAG}=${environment}"
        return keyId
    }

    private void createAlias(String keyId, String alias, List<String> steps) {
        AwsCli cli = cli()
        Map result = cli.run(['kms', 'create-alias', '--alias-name', alias,
                              '--target-key-id', keyId] + cli.scopeArgs())
        int exit = AwsCli.exitOf(result)
        String output = AwsCli.outputOf(result)
        if (exit != 0) {
            if (output.contains('AlreadyExistsException')) {
                throw new GradleException(
                        "The alias ${alias} already points at a different key. Aliases are per environment " +
                                "(D33): delete it (`aws kms delete-alias --alias-name ${alias}`) or override " +
                                "-Parchipelago.pulumi.state-backend (D36).")
            }
            throw new GradleException(
                    "Could not create the alias ${alias} -> ${keyId} (exit ${exit}): ${output.trim()}")
        }
        steps << "kms alias ${alias}: points at ${keyId}"
    }

    /**
     * Recovers a key created by a run that died between `create-key` and
     * `create-alias` (D36): the key is tagged, so it can be found again instead
     * of leaking one orphan key per retry. Bounded scan; any failure returns null
     * and a fresh key is created.
     */
    private String findTaggedKey(String environment) {
        AwsCli cli = cli()
        Map listed = cli.run(['kms', 'list-keys', '--query', 'Keys[].KeyId', '--output', 'text']
                + cli.scopeArgs())
        if (AwsCli.exitOf(listed) != 0) {
            project.logger.info("[pulumi] kms:ListKeys unavailable (${AwsCli.outputOf(listed).trim()}); " +
                    "skipping orphan-key recovery")
            return null
        }
        List<String> keyIds = AwsCli.outputOf(listed).trim().readLines()*.trim().findAll { String id -> id }
        for (String keyId : keyIds.take(MAX_KEY_SCAN)) {
            Map tags = cli.run(['kms', 'list-resource-tags', '--key-id', keyId,
                                '--query', "Tags[?TagKey=='${ENV_TAG}'].TagValue".toString(),
                                '--output', 'text']
                    + cli.scopeArgs())
            if (AwsCli.exitOf(tags) == 0 && AwsCli.outputOf(tags).trim() == environment) {
                return keyId
            }
        }
        return null
    }
}


