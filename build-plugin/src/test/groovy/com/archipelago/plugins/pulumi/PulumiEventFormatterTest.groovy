package com.archipelago.plugins.pulumi

import com.pulumi.automation.OperationType
import com.pulumi.automation.events.DiagnosticEvent
import com.pulumi.automation.events.EngineEvent
import com.pulumi.automation.events.SummaryEvent
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

/** Error diagnostics are counted and the summary is tracked by `PulumiRunner`. */
class PulumiEventFormatterTest {

    @Test
    void 'error diagnostics are counted, warnings and info are not'() {
        PulumiEventFormatter formatter = silentFormatter()

        formatter.accept(diagnostic('error'))
        formatter.accept(diagnostic('warning'))
        formatter.accept(diagnostic('info'))

        assertEquals(1, formatter.errorCount())
    }

    @Test
    void 'a stream without diagnostics reports no errors'() {
        PulumiEventFormatter formatter = silentFormatter()
        formatter.accept(new EngineEvent(1, 0, null, null, null, null, null, null, null, null, null))
        assertEquals(0, formatter.errorCount())
    }

    @Test
    void 'the summary event is what marks an operation as finished'() {
        PulumiEventFormatter formatter = silentFormatter()
        assertFalse(formatter.sawSummary())

        formatter.accept(new EngineEvent(1, 0, null, null, null, null, null, null, null, null, null))
        assertFalse('an event without a summary is not the end of the operation', formatter.sawSummary())

        SummaryEvent summary = new SummaryEvent(false, 3, [(OperationType.CREATE): 1], [:])
        formatter.accept(new EngineEvent(1, 0, null, null, null, null, summary, null, null, null, null))
        assertTrue(formatter.sawSummary())
    }

    private static PulumiEventFormatter silentFormatter() {
        return new PulumiEventFormatter(new PrintStream(new ByteArrayOutputStream()))
    }

    private static EngineEvent diagnostic(String severity) {
        DiagnosticEvent event = new DiagnosticEvent('urn:pulumi:dev::p::t::n', '', 'boom', '', severity, '', false)
        return new EngineEvent(1, 0, null, null, event, null, null, null, null, null, null)
    }
}