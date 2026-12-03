package com.archipelago.plugins.pulumi.cloud.aws

import com.archipelago.plugins.pulumi.cloud.CloudProvider
import com.archipelago.plugins.pulumi.cloud.StateBackendProvider
import org.gradle.api.Project

/**
 * The only implemented provider in v1 (§4.2). Reads nothing from source control:
 * the account id, region and profile are derived by {@link AwsIdentity} (D30).
 */
class AwsProvider implements CloudProvider {

    static final String PROVIDER_NAME = 'aws'

    /** D12: pin the provider plugin exactly; override with the property below. */
    static final String DEFAULT_PLUGIN_VERSION = '7.55.0'
    static final String VERSION_PROPERTY = 'archipelago.pulumi.aws.version'
    static final String STATE_BACKEND_PROPERTY = 'archipelago.pulumi.state-backend'

    private final Project project

    AwsProvider(Project project) {
        this.project = project
    }

    @Override
    String id() {
        return PROVIDER_NAME
    }

    @Override
    String pluginName() {
        return PROVIDER_NAME
    }

    @Override
    String pluginVersion() {
        return (project.findProperty(VERSION_PROPERTY) ?: DEFAULT_PLUGIN_VERSION).toString()
    }

    /** Fresh-per-call identity; {@link AwsIdentity} memoizes the CLI round trips. */
    AwsIdentity identity() {
        return AwsIdentity.resolve(project)
    }

    @Override
    Map<String, String> stackConfig(Project project) {
        return ['aws:region': AwsIdentity.resolve(project).region]
    }

    /**
     * Optional override (D33): when set it replaces the derived URL. `${accountId}`
     * and `${env}` let a CI runner express it without a committed literal (D30).
     */
    @Override
    String stateBackend(Project project, String environment) {
        Object declared = project.findProperty(STATE_BACKEND_PROPERTY)
        if (declared != null && !declared.toString().trim().isEmpty()) {
            return substitute(declared.toString().trim(), environment)
        }
        return stateBackendProvider().stateBackend(project, environment)
    }

    /** D32: state is encrypted with a per-env KMS alias, so there is no passphrase to lose. */
    @Override
    String secretsProvider(Project project, String environment) {
        return stateBackendProvider().secretsProvider(project, environment)
    }

    @Override
    StateBackendProvider stateBackendProvider() {
        return new AwsStateBackend(project)
    }

    /** Keeps the CLI's own AWS calls (S3 backend, KMS) on the resolved identity (D30). */
    @Override
    Map<String, String> cliEnv(Project project) {
        AwsIdentity identity = AwsIdentity.resolve(project)
        Map<String, String> env = new LinkedHashMap<>()
        env.put('AWS_REGION', identity.region)
        env.put('AWS_DEFAULT_REGION', identity.region)
        if (identity.profile) {
            env.put('AWS_PROFILE', identity.profile)
        }
        return env
    }

    private String substitute(String url, String environment) {
        String resolved = url
        if (resolved.contains('${accountId}')) {
            resolved = resolved.replace('${accountId}', AwsIdentity.resolve(project).accountId)
        }
        if (resolved.contains('${env}')) {
            resolved = resolved.replace('${env}', AwsStateBackend.label(environment))
        }
        return resolved
    }

    @Override
    String containerRegistry(Project project) {
        AwsIdentity identity = AwsIdentity.resolve(project)
        return "${identity.accountId}.dkr.ecr.${identity.region}.amazonaws.com"
    }

    @Override
    String imageRef(Project project, String repo, String tag) {
        return "${containerRegistry(project)}/${repo}:${tag}"
    }

    /** Derived identity handed to the program (D13) — never a committed literal. */
    @Override
    Map<String, String> beanConfig(Project project) {
        AwsIdentity identity = AwsIdentity.resolve(project)
        Map<String, String> config = new LinkedHashMap<>()
        config.put('accountId', identity.accountId)
        config.put('region', identity.region)
        if (identity.profile) {
            config.put('profile', identity.profile)
        }
        if (identity.arn) {
            config.put('callerArn', identity.arn)
        }
        return config
    }
}
