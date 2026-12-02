package com.archipelago.plugins.pulumi.cloud.aws

/**
 * The `archipelago { aws { ... } }` extension (D16/D30).
 *
 * <p>Every field is an **override or an assertion** — none is required and none
 * belongs in source control. Leave them all null and the identity is derived
 * from the ambient toolchain, which is what makes a fresh clone deployable
 * without editing a file.
 */
class AwsExtension {

    /** null ⇒ {@code AWS_PROFILE} ⇒ the CLI's default chain. */
    String profile

    /** null ⇒ {@code AWS_REGION} / {@code AWS_DEFAULT_REGION} ⇒ `aws configure get region`. */
    String region

    /** null ⇒ derived from STS. When set it is only *asserted*, never trusted. */
    String accountId
}
