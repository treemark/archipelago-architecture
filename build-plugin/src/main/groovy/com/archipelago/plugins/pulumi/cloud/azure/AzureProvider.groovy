package com.archipelago.plugins.pulumi.cloud.azure

import com.archipelago.plugins.pulumi.cloud.CloudProvider
import org.gradle.api.Project

/**
 * Placeholder so the extension, bean and task names are provider-neutral before
 * Azure exists (D11/§4.2). Constructing it fails fast with an actionable message.
 */
class AzureProvider implements CloudProvider {

    static final String MESSAGE =
            "archipelago.pulumi-stack: provider 'azure' is planned; only 'aws' is implemented"

    AzureProvider(Project project) {
        throw new UnsupportedOperationException(MESSAGE)
    }

    @Override
    String id() { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    Map<String, String> stackConfig(Project project) { throw new UnsupportedOperationException(MESSAGE) }

    @Override
    String stateBackend(Project project) { throw new UnsupportedOperationException(MESSAGE) }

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
