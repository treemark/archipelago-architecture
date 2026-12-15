package com.archipelago.plugins.pulumi.cloud

import com.fasterxml.jackson.databind.ObjectMapper
import com.pulumi.automation.ConfigValue
import org.junit.After
import org.junit.Before
import org.junit.Test

import java.nio.file.Files

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/**
 * Stack config resolution: `Pulumi.TEMPLATE.yaml` is the committed baseline,
 * `Pulumi.<stack>.yaml` is generated per machine and per account (D37) and
 * normally declares nothing but the secrets provider. The per-stack file must
 * therefore *override*, never replace, the template.
 */
class StackConfigTest {

    private static final String TEMPLATE = '''config:
  aws:region: us-east-2
  network:vpcCidr: 10.42.0.0/16
  network:azCount: 2
  db:password:
    secure: v1:AAAA==
'''

    /** What D37 restore leaves behind: provider keys only, no `config:` block. */
    private static final String RESTORED = '''secretsprovider: awskms://alias/archipelago/pulumi-state-dev?region=us-east-2
encryptedkey: AQICAHg7Xutj==
'''

    private File dir

    @Before
    void setUp() {
        dir = Files.createTempDirectory('stack-config').toFile()
    }

    @After
    void tearDown() {
        dir.deleteDir()
    }

    @Test
    void 'per-stack file name follows the Pulumi convention'() {
        assertEquals('Pulumi.dev.yaml', StackConfig.perStackFile('dev'))
    }

    @Test
    void 'a restored per-stack file does not hide the template'() {
        File template = write(StackConfig.TEMPLATE_FILE, TEMPLATE)
        File perStack = write(StackConfig.perStackFile('dev'), RESTORED)

        Map<String, Object> merged = StackConfig.merge(template, perStack)

        assertEquals(4, merged.size())
        assertEquals('us-east-2', merged.get('aws:region'))
        assertEquals('10.42.0.0/16', merged.get('network:vpcCidr'))
        assertEquals(2, merged.get('network:azCount'))
        assertEquals('v1:AAAA==', ((Map) merged.get('db:password')).get('secure'))
    }

    @Test
    void 'per-stack values win over the template'() {
        File template = write(StackConfig.TEMPLATE_FILE, TEMPLATE)
        File perStack = write(StackConfig.perStackFile('dev'), '''config:
  network:azCount: 3
  network:natCount: 1
''')

        Map<String, Object> merged = StackConfig.merge(template, perStack)

        assertEquals(3, merged.get('network:azCount'))
        assertEquals(1, merged.get('network:natCount'))
        // Template-only keys survive the override.
        assertEquals('10.42.0.0/16', merged.get('network:vpcCidr'))
        assertEquals(5, merged.size())
    }

    @Test
    void 'template alone is enough on a fresh clone'() {
        File template = write(StackConfig.TEMPLATE_FILE, TEMPLATE)
        Map<String, Object> merged = StackConfig.merge(template, new File(dir, 'Pulumi.dev.yaml'))
        assertEquals(4, merged.size())
    }

    @Test
    void 'no usable file yields no config'() {
        File perStack = write(StackConfig.perStackFile('dev'), RESTORED)
        assertTrue(StackConfig.read(new File(dir, 'missing.yaml')).isEmpty())
        assertTrue(StackConfig.read(perStack).isEmpty())
        assertTrue(StackConfig.merge(new File(dir, StackConfig.TEMPLATE_FILE), perStack).isEmpty())
        assertTrue(StackConfig.merge(null, null).isEmpty())

        write('scalar.yaml', 'just a string\n')
        assertTrue(StackConfig.read(new File(dir, 'scalar.yaml')).isEmpty())

        write('broken.yaml', 'config: [unclosed\n')
        assertTrue(StackConfig.read(new File(dir, 'broken.yaml')).isEmpty())
    }

    @Test
    void 'provider keys never leak into the config block'() {
        File template = write(StackConfig.TEMPLATE_FILE, TEMPLATE)
        Map<String, Object> merged = StackConfig.merge(template, write(StackConfig.perStackFile('dev'), RESTORED))
        assertFalse(merged.containsKey(StackSettings.SECRETS_PROVIDER))
        assertFalse(merged.containsKey(StackSettings.ENCRYPTED_KEY))
    }

    @Test
    void 'a nested object becomes a JSON value, not an empty string'() {
        File template = write(StackConfig.TEMPLATE_FILE, '''config:
  network:
    vpcCidr: 10.42.0.0/16
    azCount: 2
    natCount: 1
''')
        Map<String, Object> config = StackConfig.qualified(
                StackConfig.merge(template, new File(dir, 'Pulumi.dev.yaml')), 'archipelago-environment')

        assertEquals(['archipelago-environment:network'], config.keySet().asList())
        ConfigValue value = StackConfig.toConfigValue(config.get('archipelago-environment:network'))

        assertFalse(value.isSecret())
        Map parsed = new ObjectMapper().readValue(value.value(), Map.class)
        assertEquals('10.42.0.0/16', parsed.get('vpcCidr'))
        assertEquals(2, parsed.get('azCount'))
        assertEquals(1, parsed.get('natCount'))
    }

    @Test
    void 'template keys are qualified so a per-stack key really overrides them'() {
        File template = write(StackConfig.TEMPLATE_FILE, '''config:
  network:
    vpcCidr: 10.42.0.0/16
  domain: archipelago-architecture.com
''')
        File perStack = write(StackConfig.perStackFile('dev'), '''config:
  archipelago-environment:domain: example.com
''')
        Map<String, Object> config = StackConfig.qualified(
                StackConfig.merge(template, perStack), 'archipelago-environment')

        assertEquals(2, config.size())
        assertEquals('example.com', config.get('archipelago-environment:domain'))
        assertEquals('10.42.0.0/16',
                ((Map) config.get('archipelago-environment:network')).get('vpcCidr'))
    }

    @Test
    void 'the secure and value envelopes are still honoured'() {
        ConfigValue secret = StackConfig.toConfigValue([secure: 'v1:AAAA=='])
        assertTrue(secret.isSecret())
        assertEquals('v1:AAAA==', secret.value())

        ConfigValue plain = StackConfig.toConfigValue([value: 'x'])
        assertFalse(plain.isSecret())
        assertEquals('x', plain.value())

        ConfigValue scalar = StackConfig.toConfigValue(2)
        assertFalse(scalar.isSecret())
        assertEquals('2', scalar.value())
        assertEquals('', StackConfig.toConfigValue(null).value())
    }

    private File write(String name, String text) {
        File file = new File(dir, name)
        file.setText(text, 'UTF-8')
        return file
    }
}
