package com.archipelago.plugins.pulumi.cloud.aws

import com.archipelago.plugins.shell.ShellUtils
import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * Resolves the AWS identity from the **ambient toolchain** instead of committed
 * config (D30). Because nothing account- or credential-shaped is checked in, a
 * second operator can clone the repo and deploy without editing a file or
 * guessing a value.
 *
 * <p>Resolution order, all evaluated at **task execution** time (never at
 * configuration time — that would shell out on every Gradle sync):
 *
 * <ol>
 *   <li>account id: {@code -Parchipelago.aws.account-id} / `archipelago { aws {
 *       accountId } }` is an <em>assertion only</em>; the authoritative value
 *       comes from {@code aws sts get-caller-identity}, with
 *       {@code aws configure get sso_account_id} as the offline fallback for an
 *       expired SSO session. A mismatch with the assertion fails the build.</li>
 *   <li>region: property → {@code AWS_REGION} / {@code AWS_DEFAULT_REGION} →
 *       {@code aws configure get region}.</li>
 *   <li>profile: property → {@code AWS_PROFILE} → the CLI's default chain.</li>
 * </ol>
 *
 * <p>Never parse {@code ~/.aws/config} by hand: layered precedence (env,
 * profile, sso-session, include) is a bug farm, so `aws configure get` does the
 * reading. A caller ARN that is the account root ({@code ...:root}) is refused —
 * that exact failure is recorded in the execution log.
 */
final class AwsIdentity {

    /** Per-daemon memo: `sts` costs ~2 s, and several call sites ask per build. */
    private static final Map<String, AwsIdentity> CACHE = [:]

    final String profile
    final String accountId
    final String region
    /** Caller ARN as reported by STS; {@code null} when derived offline. */
    final String arn
    /** How the account id was obtained: `sts` | `sso-account-id` | `assertion`. */
    final String accountSource

    private AwsIdentity(String profile, String accountId, String region, String arn, String accountSource) {
        this.profile = profile
        this.accountId = accountId
        this.region = region
        this.arn = arn
        this.accountSource = accountSource
    }

    static AwsIdentity resolve(Project project) {
        AwsExtension ext = project.extensions.findByType(AwsExtension)

        String profile = firstNonEmpty(
                prop(project, 'archipelago.aws.profile'), ext?.profile, System.getenv('AWS_PROFILE'))
        String region = firstNonEmpty(
                prop(project, 'archipelago.aws.region'), ext?.region,
                System.getenv('AWS_REGION'), System.getenv('AWS_DEFAULT_REGION'))
        String pinned = firstNonEmpty(
                prop(project, 'archipelago.aws.account-id'), ext?.accountId)

        String cacheKey = "${profile}|${region}|${pinned}".toString()
        synchronized (CACHE) {
            AwsIdentity cached = CACHE.get(cacheKey)
            if (cached != null) {
                return cached
            }
        }

        String account = null
        String arn = null
        String source = null

        List<String> sts = stsCall(project, profile)
        if (sts != null) {
            account = sts[0]
            arn = sts[1]
            source = 'sts'
            refuseRoot(arn, profile)
        }
        if (account == null) {
            account = configureGet(project, profile, 'sso_account_id')
            if (account != null) {
                source = 'sso-account-id'
            }
        }
        if (account == null && pinned != null) {
            // Only reachable when neither STS nor the SSO config is available
            // (e.g. an air-gapped CI runner); the pin is then all we have.
            account = pinned
            source = 'assertion'
            project.logger.warn(
                    "[archipelago.aws] could not derive the account id (aws sts / aws configure both " +
                            "failed); falling back to archipelago.aws.account-id=${pinned} (unverified).")
        }
        if (account == null) {
            throw new GradleException(awsUnavailableMessage(project, profile))
        }
        if (pinned != null && pinned != account) {
            throw new GradleException(
                    "AWS account assertion failed: archipelago.aws.account-id=${pinned} but the " +
                            "resolved identity is ${account} (profile ${profile ?: '<default chain>'}). " +
                            "Unset the property, or point AWS_PROFILE / -Parchipelago.aws.profile at the " +
                            "intended account. Nothing is deployed.")
        }
        if (region == null) {
            region = configureGet(project, profile, 'region')
        }
        if (region == null) {
            throw new GradleException(
                    "No AWS region resolved. Set AWS_REGION, pass -Parchipelago.aws.region=<region>, or " +
                            "run `aws configure set region <region> --profile ${profile ?: 'default'}`. " +
                            "The region is never committed (D30).")
        }

        def identity = new AwsIdentity(profile, account, region, arn, source)
        synchronized (CACHE) {
            CACHE.put(cacheKey, identity)
        }
        project.logger.info("[archipelago.aws] ${identity.describe()}")
        return identity
    }

    /** One-line summary for logs; never contains credentials. */
    String describe() {
        String caller = arn ? ", caller=${arn}" : ''
        return "profile=${profile ?: '<default chain>'}, account=${accountId} (${accountSource}), " +
                "region=${region}" + caller
    }

    /**
     * The root account is never a deployment identity: SSO sessions we care
     * about are assumed roles, and a `login_session` caller cannot be scoped.
     */
    private static void refuseRoot(String arn, String profile) {
        if (arn != null && arn.endsWith(':root')) {
            throw new GradleException(
                    "Refusing to deploy as the account root (${arn}). The resolved AWS identity for " +
                            "profile '${profile ?: '<default chain>'}' is a root login session. Run " +
                            "`aws sso login --profile <profile>` and set AWS_PROFILE (or " +
                            "-Parchipelago.aws.profile=<profile>) to a role profile — see runbook MP1/MP3.")
        }
    }

    private static String awsUnavailableMessage(Project project, String profile) {
        return "Could not determine the AWS account id. Tried `aws sts get-caller-identity" +
                (profile ? " --profile ${profile}" : '') + "` and `aws configure get sso_account_id" +
                (profile ? " --profile ${profile}" : '') + "`. Most likely the SSO session expired: run " +
                "`aws sso login --profile ${profile ?: '<profile>'}` and retry. Nothing is committed for " +
                "this value on purpose (D30) — set -Parchipelago.aws.account-id only to *assert* an account."
    }

    /** @return `[accountId, arn]`, or {@code null} when STS is unavailable. */
    private static List<String> stsCall(Project project, String profile) {
        def result = run(project, ['aws', 'sts', 'get-caller-identity',
                                   '--query', '[Account,Arn]', '--output', 'text'] + profileArgs(profile))
        if (result.exit != 0) {
            project.logger.info("[archipelago.aws] sts get-caller-identity failed (exit ${result.exit}): " +
                    "${result.output.trim()}")
            return null
        }
        def fields = result.output.trim().split(/\s+/)
        if (fields.length < 2) {
            project.logger.info("[archipelago.aws] unexpected sts output: ${result.output.trim()}")
            return null
        }
        return [fields[0], fields[1]]
    }

    /** @return the trimmed value, or {@code null} when the key is absent. */
    private static String configureGet(Project project, String profile, String key) {
        def result = run(project, ['aws', 'configure', 'get', key] + profileArgs(profile))
        if (result.exit != 0) {
            project.logger.info("[archipelago.aws] aws configure get ${key} failed (exit ${result.exit})")
            return null
        }
        def value = result.output.trim()
        return value ? value : null
    }

    private static List<String> profileArgs(String profile) {
        return profile ? ['--profile', profile] : []
    }

    /** Silent, merged-output CLI invocation — output is only surfaced on failure. */
    private static Map run(Project project, List<String> command) {
        if (ShellUtils.getExecutableOnPath('aws') == null) {
            throw new GradleException(
                    "The AWS CLI ('aws') is not on PATH. Install it (runbook MP4): the account id is " +
                            "derived with `aws sts get-caller-identity` rather than committed (D30).")
        }
        def builder = new ProcessBuilder(command)
        builder.directory(project.rootDir)
        builder.redirectErrorStream(true)
        def process = builder.start()
        String output = process.inputStream.text
        int exit = process.waitFor()
        return [exit: exit, output: output]
    }

    private static String firstNonEmpty(Object... values) {
        for (Object value : values) {
            if (value != null) {
                String text = value.toString().trim()
                if (!text.isEmpty() && !text.equalsIgnoreCase('null')) {
                    return text
                }
            }
        }
        return null
    }

    private static String prop(Project project, String name) {
        Object value = project.findProperty(name)
        return value == null ? null : value.toString()
    }
}
