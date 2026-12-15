package com.archipelago.plugins.pulumi

import com.pulumi.automation.AutomationException
import org.gradle.api.GradleException
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/** The post-`up` output recovery for non-string stack outputs. */
class PulumiRunnerTest {

    @Test
    void 'non-string outputs render as JSON and secrets stay masked'() {
        String masked = '{"availabilityZones":"[secret]","vpcCidr":"10.42.0.0/16"}'
        String plaintext = '{"availabilityZones":["us-east-2a","us-east-2b"],"vpcCidr":"10.42.0.0/16"}'

        Map<String, String> outputs = PulumiRunner.displayOutputs(masked, plaintext)

        assertEquals('[secret]', outputs.get('availabilityZones'))
        assertEquals('10.42.0.0/16', outputs.get('vpcCidr'))
    }

    @Test
    void 'object and numeric outputs render as compact JSON'() {
        String json = '{"network":{"vpcCidr":"10.42.0.0/16"},"count":2}'

        Map<String, String> outputs = PulumiRunner.displayOutputs(json, json)

        assertEquals('{"vpcCidr":"10.42.0.0/16"}', outputs.get('network'))
        assertEquals('2', outputs.get('count'))
    }

    @Test
    void 'blank or empty output JSON yields no outputs'() {
        assertTrue(PulumiRunner.displayOutputs('', '').isEmpty())
        assertTrue(PulumiRunner.displayOutputs(null, '{}').isEmpty())
    }

    @Test
    void 'a Gson parse failure anywhere in the cause chain is recognised'() {
        Throwable gson = gsonSyntaxError('Expected a string but was BEGIN_ARRAY')
        Throwable wrapped = new AutomationException('stack.up failed', gson)

        assertTrue(PulumiRunner.isOutputParseFailure(wrapped))
        assertTrue(PulumiRunner.isOutputParseFailure(gson))
        assertFalse(PulumiRunner.isOutputParseFailure(new GradleException('1 error(s)')))
    }

    private static Throwable gsonSyntaxError(String message) {
        // gson is runtime-scoped in the Pulumi SDK, so instantiate it reflectively.
        return (Throwable) Class.forName('com.google.gson.JsonSyntaxException')
                .getConstructor(String).newInstance(message)
    }
}
