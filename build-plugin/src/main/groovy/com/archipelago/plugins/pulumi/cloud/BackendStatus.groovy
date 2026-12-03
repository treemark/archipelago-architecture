package com.archipelago.plugins.pulumi.cloud

/**
 * What the state backend for one environment looks like *right now* (D36).
 * Purely descriptive: inspecting never creates anything.
 */
final class BackendStatus {

    /** Bucket (AWS), container (GCS), storage account (Azure). */
    final String bucket
    /** Key identifier the secrets provider encrypts with (an alias on AWS). */
    final String keyAlias
    final boolean bucketExists
    final boolean keyExists

    BackendStatus(String bucket, String keyAlias, boolean bucketExists, boolean keyExists) {
        this.bucket = bucket
        this.keyAlias = keyAlias
        this.bucketExists = bucketExists
        this.keyExists = keyExists
    }

    boolean provisioned() {
        return bucketExists && keyExists
    }

    String describe() {
        return "bucket=${bucket} (${bucketExists ? 'present' : 'missing'}), " +
                "key=${keyAlias} (${keyExists ? 'present' : 'missing'})".toString()
    }
}
