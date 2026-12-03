package com.archipelago.plugins.pulumi.cloud

import org.junit.After
import org.junit.Before
import org.junit.Test
import org.yaml.snakeyaml.Yaml

import java.nio.file.Files

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertNull
import static org.junit.Assert.assertTrue

/**
 * D37: `Pulumi.<stack>.yaml` is generated per machine and per account (it carries
 * the KMS-wrapped stack key), so it is never committed and is restored from the
 * backend checkpoint instead. Everything below is pure string/file work; the S3
 * read itself is exercised against a real account by the runbook.
 */
class StackSettingsTest {

    private static final String CLOUD_CHECKPOINT = '''{
      "checkpoint": {
        "latest": {
          "secrets_providers": {
            "type": "cloud",
            "state": {
              "url": "awskms://alias/archipelago/pulumi-state-dev?region=us-east-2",
              "encryptedkey": "AQICAHg7Xutj=="
            }
          }
        }
      }
    }'''

    private File dir

    @Before
    void setUp() {
        dir = Files.createTempDirectory('stack-settings').toFile()
    }

    @After
    void tearDown() {
        dir.deleteDir()
    }

    @Test
    void 'state backend URL splits into bucket and prefix'() {
        String plain = 's3://archipelago-pulumi-state-1234-dev?region=us-east-2'
        assertEquals('archipelago-pulumi-state-1234-dev', StackSettings.bucketOf(plain))
        assertEquals('', StackSettings.prefixOf(plain))

        String prefixed = 's3://bucket/team/state?region=us-east-2'
        assertEquals('bucket', StackSettings.bucketOf(prefixed))
        assertEquals('team/state', StackSettings.prefixOf(prefixed))
        assertEquals('team/state', StackSettings.prefixOf('s3://bucket/team/state/'))
    }

    @Test
    void 'checkpoint key follows the S3 backend layout'() {
        assertEquals('.pulumi/stacks/pulumi-smoke/dev.json',
                StackSettings.checkpointKey('s3://bucket?region=us-east-2', 'pulumi-smoke', 'dev'))
        assertEquals('team/state/.pulumi/stacks/pulumi-smoke/dev.json',
                StackSettings.checkpointKey('s3://bucket/team/state', 'pulumi-smoke', 'dev'))
    }

    @Test
    void 'non-S3 backends are not restorable'() {
        assertFalse(StackSettings.isS3(null))
        assertFalse(StackSettings.isS3('gs://bucket'))
        assertNull(StackSettings.bucketOf('gs://bucket'))
        assertNull(StackSettings.checkpointKey('gs://bucket', 'p', 'dev'))
        assertNull(StackSettings.checkpointKey('s3://bucket', null, 'dev'))
    }

    @Test
    void 'cloud secrets provider is lifted from the checkpoint'() {
        Map<String, String> settings = StackSettings.fromCheckpoint(CLOUD_CHECKPOINT)
        assertEquals(2, settings.size())
        assertEquals('awskms://alias/archipelago/pulumi-state-dev?region=us-east-2',
                settings.get(StackSettings.SECRETS_PROVIDER))
        assertEquals('AQICAHg7Xutj==', settings.get(StackSettings.ENCRYPTED_KEY))
    }

    @Test
    void 'legacy passphrase salt is lifted from the checkpoint'() {
        String json = '{"checkpoint":{"latest":{"secrets_providers":' +
                '{"type":"passphrase","state":{"salt":"v1:CfLbZ0ZjkvE=:v1:hXZKZ="}}}}}'
        Map<String, String> settings = StackSettings.fromCheckpoint(json)
        assertEquals(1, settings.size())
        assertEquals('v1:CfLbZ0ZjkvE=:v1:hXZKZ=', settings.get(StackSettings.ENCRYPTION_SALT))
    }

    @Test
    void 'unusable checkpoint payloads yield no settings'() {
        assertTrue(StackSettings.fromCheckpoint(null).isEmpty())
        assertTrue(StackSettings.fromCheckpoint('').isEmpty())
        assertTrue(StackSettings.fromCheckpoint('not json').isEmpty())
        assertTrue(StackSettings.fromCheckpoint('{"checkpoint":{}}').isEmpty())
        assertTrue(StackSettings.fromCheckpoint('{"checkpoint":{"latest":{}}}').isEmpty())
        // A provider URL without a wrapped key is half a provider: leave it alone.
        assertTrue(StackSettings.fromCheckpoint('{"checkpoint":{"latest":' +
                '{"secrets_providers":{"type":"cloud","state":{"url":"awskms://x"}}}}}').isEmpty())
    }

    @Test
    void 'a settings file without a provider needs restoring'() {
        File file = new File(dir, 'Pulumi.dev.yaml')
        assertTrue(StackSettings.needsProvider(file))

        file.setText('config:\n  aws:region: us-east-2\n', 'UTF-8')
        assertTrue(StackSettings.needsProvider(file))

        file.setText('secretsprovider: awskms://alias/k?region=us-east-2\nencryptedkey: AQ==\n', 'UTF-8')
        assertFalse(StackSettings.needsProvider(file))

        file.setText('encryptionsalt: v1:abc=\nconfig:\n  aws:region: us-east-2\n', 'UTF-8')
        assertFalse(StackSettings.needsProvider(file))
    }

    @Test
    void 'write preserves the config block and appends the provider'() {
        File file = new File(dir, 'Pulumi.dev.yaml')
        StackSettings.write(file, StackSettings.fromCheckpoint(CLOUD_CHECKPOINT))
        assertFalse(StackSettings.needsProvider(file))

        file.setText('config:\n  aws:region: us-east-2', 'UTF-8')
        StackSettings.write(file, StackSettings.fromCheckpoint(CLOUD_CHECKPOINT))
        String text = file.getText('UTF-8')
        assertTrue(text.startsWith('config:\n  aws:region: us-east-2\n'))
        assertEquals(1, text.count('secretsprovider:'))

        Map document = (Map) new Yaml().load(text)
        assertEquals('awskms://alias/archipelago/pulumi-state-dev?region=us-east-2',
                document.get(StackSettings.SECRETS_PROVIDER))
        assertEquals('AQICAHg7Xutj==', document.get(StackSettings.ENCRYPTED_KEY))
        assertEquals('us-east-2', ((Map) document.get('config')).get('aws:region'))
    }
}
