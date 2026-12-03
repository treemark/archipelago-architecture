package com.archipelago.plugins.pulumi.cloud.aws

import com.archipelago.plugins.pulumi.cloud.BackendStatus
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/**
 * Unit tests for the D33 naming contract and the D36 status reporting.
 *
 * <p>These cover the *silent* half of the feature: the bucket/alias names and the
 * `dev` default. Both are pure functions, so nothing here touches AWS, the CLI or
 * a Gradle project — `inspect`/`provision` are exercised against a real account
 * by the runbook instead.
 */
class AwsStateBackendTest {

    @Test
    void 'unset environment defaults to dev'() {
        assertEquals('dev', AwsStateBackend.label(null))
        assertEquals('dev', AwsStateBackend.label(''))
        assertEquals('dev', AwsStateBackend.label('   '))
    }

    @Test
    void 'environment label is trimmed but otherwise preserved'() {
        assertEquals('prod', AwsStateBackend.label('  prod '))
        assertEquals('jd-test', AwsStateBackend.label('jd-test'))
    }

    @Test
    void 'bucket name carries the account id and the environment'() {
        assertEquals('archipelago-pulumi-state-123456789012-dev',
                AwsStateBackend.bucketNameFor('123456789012', null))
        assertEquals('archipelago-pulumi-state-123456789012-prod',
                AwsStateBackend.bucketNameFor('123456789012', 'prod'))
    }

    @Test
    void 'key alias is per environment and never per account'() {
        assertEquals('alias/archipelago/pulumi-state-dev', AwsStateBackend.keyAliasFor(null))
        assertEquals('alias/archipelago/pulumi-state-prod', AwsStateBackend.keyAliasFor('prod'))
    }

    @Test
    void 'status reports complete only when bucket and key both exist'() {
        BackendStatus half = new BackendStatus('b', 'alias/k', true, false)
        assertFalse(half.provisioned())
        assertTrue(half.describe().contains('bucket=b (present)'))
        assertTrue(half.describe().contains('key=alias/k (missing)'))

        BackendStatus full = new BackendStatus('b', 'alias/k', true, true)
        assertTrue(full.provisioned())
    }
}
