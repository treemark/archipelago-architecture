package com.archipelago.plugins.pulumi.cloud.gcp

import com.archipelago.plugins.pulumi.cloud.CloudProvider
import com.archipelago.plugins.pulumi.cloud.StateBackendProvider
import org.gradle.api.Project

/**
 * Placeholder so the extension, bean and task names are provider-neutral before
 * GCP exists (D11/§4.2). Constructing it fails fast with an actionable message;
 * adding GCP for real = this class + `archipelago { gcp { project, region } }`.
 */
class GcpProvider implements CloudProvider {

    static final String MESSAGE =
            "archipelago.pulumi-stack: provider 'gcp' is planned; only 'aws' is implemented"

    GcpProvider(Project project) {
        throw new UnsupportedOperationException(MESSAGE)
    }

    @Override
    String id() { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    Map<String, String> stackConfig(Project project) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String stateBackend(Project project, String environment) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String secretsProvider(Project project, String environment) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    StateBackendProvider stateBackendProvider() { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    Map<String, String> cliEnv(Project project) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String containerRegistry(Project project) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String imageRef(Project project, String repo, String tag) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String pluginName() { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String pluginVersion() { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    Map<String, String> beanConfig(Project project) { throw new UnsupportedOperationException(MESSAGE) }
}
