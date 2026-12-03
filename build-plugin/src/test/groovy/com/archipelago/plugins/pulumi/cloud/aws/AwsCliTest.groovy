package com.archipelago.plugins.pulumi.cloud.aws

import org.gradle.api.GradleException
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertTrue
import static org.junit.Assert.fail

/**
 * Regression cover for the GString trap: a Groovy interpolation in the `aws`
 * argument list makes `ProcessBuilder` throw
 * `ArrayStoreException: arraycopy: element type mismatch`. `AwsCli.asStrings` is
 * the single place that turns the list into real `String`s (D30/D36).
 */
class AwsCliTest {

    @Test
    void 'interpolated arguments are coerced to String'() {
        String label = 'dev'
        List raw = ['kms', 'list-resource-tags', '--query', "TagValue=${label}", '--output', 'text']
        assertTrue('precondition: the literal must be a GString', raw[3] instanceof GString)

        List<String> args = AwsCli.asStrings(raw)

        assertEquals(6, args.size())
        args.each { assertEquals(String, it.getClass()) }
        assertEquals('TagValue=dev', args[3])
        // Exactly what ProcessBuilder does with the list; a GString would fail here.
        assertEquals(6, args.toArray(new String[0]).length)
    }

    @Test
    void 'an uncoerced GString fails the copy ProcessBuilder performs'() {
        String label = 'dev'
        List raw = ['kms', "TagValue=${label}"]
        try {
            raw.toArray(new String[0])
            fail('expected ArrayStoreException — a GString is not a String')
        } catch (ArrayStoreException expected) {
            assertTrue(expected.getMessage().contains('element type mismatch'))
        }
    }

    @Test
    void 'non-String arguments are stringified'() {
        List<String> args = AwsCli.asStrings(['--max-items', 10, '--bucket', new File('/tmp')])
        assertEquals(['--max-items', '10', '--bucket', '/tmp'], args)
    }

    @Test
    void 'a null argument fails loudly instead of reaching the CLI'() {
        try {
            AwsCli.asStrings(['s3api', 'head-bucket', '--bucket', null])
            fail('expected GradleException')
        } catch (GradleException expected) {
            assertTrue(expected.message.contains('Null argument'))
        }
    }
}
