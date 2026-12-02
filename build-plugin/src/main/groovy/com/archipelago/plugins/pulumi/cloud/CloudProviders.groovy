package com.archipelago.plugins.pulumi.cloud

import com.archipelago.plugins.pulumi.cloud.aws.AwsProvider
import com.archipelago.plugins.pulumi.cloud.azure.AzureProvider
import com.archipelago.plugins.pulumi.cloud.gcp.GcpProvider
import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * `pulumi.cloud` → {@link CloudProvider}. Adding a provider later is one class
 * plus one case here (D11); the DSL, bean and task names never change.
 */
final class CloudProviders {

    private CloudProviders() {
    }

    static CloudProvider of(Project project, String cloud) {
        String id = (cloud ?: 'aws').trim().toLowerCase(Locale.ROOT)
        switch (id) {
            case 'aws':
                return new AwsProvider(project)
            case 'gcp':
                return new GcpProvider(project)
            case 'azure':
                return new AzureProvider(project)
            default:
                throw new GradleException(
                        "Unknown pulumi.cloud '${cloud}'. Known: aws (implemented), gcp (planned), azure (planned).")
        }
    }
}
