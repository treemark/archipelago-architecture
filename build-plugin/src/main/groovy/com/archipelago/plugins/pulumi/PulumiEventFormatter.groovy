package com.archipelago.plugins.pulumi

import com.pulumi.automation.OperationType
import com.pulumi.automation.events.DiagnosticEvent
import com.pulumi.automation.events.EngineEvent
import com.pulumi.automation.events.ResourcePreEvent
import com.pulumi.automation.events.StepEventMetadata
import com.pulumi.automation.events.SummaryEvent

import java.util.function.Consumer

/**
 * Renders the Automation API's structured events as Pulumi's native tree.
 * Provider-agnostic: no cloud coupling, so it survives every provider (§4.4).
 */
class PulumiEventFormatter implements Consumer<EngineEvent> {

    private final PrintStream out
    private boolean headerPrinted
    private boolean summarySeen
    private int errors

    PulumiEventFormatter() {
        this(System.out)
    }

    PulumiEventFormatter(PrintStream out) {
        this.out = out
    }

    @Override
    void accept(EngineEvent event) {
        if (event == null) {
            return
        }
        ResourcePreEvent pre = event.resourcePreEvent()
        if (pre != null) {
            printResource(pre)
            return
        }
        DiagnosticEvent diagnostic = event.diagnosticEvent()
        if (diagnostic != null) {
            printDiagnostic(diagnostic)
            return
        }
        SummaryEvent summary = event.summaryEvent()
        if (summary != null) {
            printSummary(summary)
        }
    }

    /** Error-severity diagnostics seen so far (the SDK returns normally on them). */
    int errorCount() {
        return errors
    }

    /** True once the engine reached the end of the operation and printed its summary. */
    boolean sawSummary() {
        return summarySeen
    }

    /** CLI text that is not part of the event stream (rare in JSON mode). */
    void standardOutput(String line) {
        if (line == null || line.isEmpty()) {
            return
        }
        out.println(line)
    }

    private void printResource(ResourcePreEvent pre) {
        StepEventMetadata meta = pre.metadata()
        if (meta == null) {
            return
        }
        ensureHeader()
        String urn = meta.urn() ?: ''
        int depth = depth(urn)
        String indent = '    ' + ('  ' * Math.max(depth - 1, 0))
        String connector = depth <= 1 ? '  ' : '└─ '
        String type = meta.type() ?: ''
        out.println("${symbol(meta.op())}  ${indent}${connector}${pad(type, 34)}${name(urn)}")
    }

    private void printDiagnostic(DiagnosticEvent diagnostic) {
        String severity = diagnostic.severity() ?: 'info'
        String message = diagnostic.message() ?: ''
        if ('error'.equalsIgnoreCase(severity)) {
            errors++
            out.println("error: ${message.trim()}")
        } else if ('warning'.equalsIgnoreCase(severity)) {
            out.println("warning: ${message.trim()}")
        }
    }

    private void printSummary(SummaryEvent summary) {
        summarySeen = true
        Map<OperationType, Integer> changes = summary.resourceChanges() ?: [:]
        List<String> parts = []
        changes.each { op, count ->
            if (count != null && count > 0) {
                parts << "${count} ${op.toString().toLowerCase(Locale.ROOT).replace('_', ' ')}"
            }
        }
        out.println()
        out.println(parts.isEmpty() ? 'no changes' : parts.join(', '))
        out.println("Duration: ${summary.durationSeconds()}s")
        if (summary.isMaybeCorrupt()) {
            out.println('warning: the update may not have completed cleanly — run pulumiRefresh')
        }
    }

    private void ensureHeader() {
        if (headerPrinted) {
            return
        }
        headerPrinted = true
        out.println("     ${pad('Type', 34)}Name")
    }

    private static String symbol(OperationType op) {
        if (op == null) {
            return '   '
        }
        switch (op) {
            case OperationType.CREATE:
            case OperationType.CREATE_REPLACEMENT:
                return ' + '
            case OperationType.UPDATE:
            case OperationType.REFRESH:
                return ' ~ '
            case OperationType.DELETE:
            case OperationType.DELETE_REPLACED:
                return ' - '
            case OperationType.REPLACE:
                return '+- '
            case OperationType.READ:
            case OperationType.READ_REPLACEMENT:
                return ' > '
            case OperationType.IMPORT:
            case OperationType.IMPORT_REPLACEMENT:
                return ' = '
            default:
                return '   '
        }
    }

    /** `urn:stack::project$comp$type::name` → nesting level of the resource. */
    private static int depth(String urn) {
        if (!urn) {
            return 1
        }
        int dollars = urn.count('$')
        return dollars <= 0 ? 1 : dollars + 1
    }

    private static String name(String urn) {
        int index = urn.lastIndexOf('::')
        return index >= 0 ? urn.substring(index + 2) : urn
    }

    private static String pad(String value, int width) {
        if (value.length() >= width) {
            return value + ' '
        }
        return value.padRight(width)
    }
}
