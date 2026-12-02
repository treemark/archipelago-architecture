package com.archipelago.plugins.pulumi

import com.archipelago.plugins.pulumi.cloud.aws.AwsExtension
import org.gradle.api.model.ObjectFactory

/**
 * Container for provider extensions: `archipelago { aws { ... } }` (D16/D30).
 * Only the AWS member exists in v1; GCP/Azure members arrive with their
 * providers (D11), so no build file has to change later.
 */
class ArchipelagoExtension {

    final AwsExtension aws

    ArchipelagoExtension(ObjectFactory objects) {
        this.aws = objects.newInstance(AwsExtension)
    }
}
