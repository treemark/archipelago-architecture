package com.archipelago.plugins.pulumi

import com.pulumi.automation.AutomationException
import com.pulumi.automation.CommandException
import com.pulumi.automation.CommandResult
import com.pulumi.automation.CommandRunOptions
import com.pulumi.automation.PulumiCommand
import com.pulumi.automation.StackAlreadyExistsException
import com.pulumi.automation.StackNotFoundException
import com.pulumi.automation.Version
import com.pulumi.automation.events.EngineEvent
import com.pulumi.automation.events.internal.EventsServer
import com.pulumi.automation.serialization.internal.LocalSerializer
import io.grpc.Server
import io.grpc.ServerBuilder

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer

/**
 * A {@link PulumiCommand} that runs an **absolute** CLI path.
 *
 * <p>The Automation API ships {@code LocalPulumiCommand}, which hardcodes the
 * command name {@code pulumi} and relies on the child process resolving it. The
 * JDK resolves via the **parent** JVM's PATH (the child environment's PATH is
 * ignored — verified 2026-12-02), so a Gradle daemon started from a minimal
 * environment cannot find a Homebrew CLI even though the operator's shell can
 * ({@code error=2, No such file or directory}). {@code ShellUtils.getExecutableOnPath}
 * is how every other exec site in this plugin resolves binaries, so the same
 * helper feeds this class.
 *
 * <p>Engine events mirror {@code LocalPulumiCommand}: CLI ≥ 3.205 streams them
 * over gRPC (an {@link EventsServer} on an ephemeral port, handed to the CLI as
 * {@code --event-log tcp://127.0.0.1:<port>}), older CLIs write a JSONL file.
 * Without the gRPC transport CLI 3.278 writes nothing for `--event-log <file>`
 * and the SDK dies in {@code NoSummaryEventException} (observed 2026-12-02). The
 * file path is drained by our own thread: the SDK's {@code EventLogWatcher.close()}
 * blocks forever on {@code join()} when the CLI wrote no events, which turned a
 * plain login failure into a hung build.
 */
class PulumiCliCommand implements PulumiCommand {

    /** First CLI release that streams engine events over gRPC instead of a file. */
    private static final Version GRPC_EVENT_LOG_VERSION = Version.parse('3.205.0')
    /** Event payloads can carry large state diffs; matches the SDK's own limit. */
    private static final int MAX_INBOUND_MESSAGE_SIZE = 419430400
    /** Same patterns the SDK uses to specialise CLI failures. */
    private static final java.util.regex.Pattern NOT_FOUND_PATTERN =
            java.util.regex.Pattern.compile('no stack named.*found')
    private static final java.util.regex.Pattern ALREADY_EXISTS_PATTERN =
            java.util.regex.Pattern.compile('stack.*already exists')

    private final String executable
    private Version resolvedVersion

    PulumiCliCommand(String executable) {
        if (!executable) {
            throw new AutomationException('pulumi executable path is required (ShellUtils.getExecutableOnPath returned null)')
        }
        this.executable = executable
    }

    @Override
    Version version() {
        if (resolvedVersion == null) {
            CommandResult result = run(['version'], CommandRunOptions.Empty)
            if (result.code() != 0) {
                throw new AutomationException("`pulumi version` failed with exit code ${result.code()}: " +
                        "${result.standardError()}".toString())
            }
            resolvedVersion = Version.parse(result.standardOutput().trim().replaceFirst('^v', ''))
        }
        return resolvedVersion
    }

    @Override
    CommandResult run(List<String> args, CommandRunOptions options) {
        CommandRunOptions opts = options == null ? CommandRunOptions.Empty : options
        List<String> safeArgs = args == null ? (List<String>) [] : args
        if (opts.onEngineEvent() == null) {
            // Nothing streams: keep the invocation plain. This is also the version
            // probe, which must not recurse into the gRPC branch.
            return exec(safeArgs, opts, null, null)
        }
        if (!version().isHigherThanOrEquivalentTo(GRPC_EVENT_LOG_VERSION)) {
            return runWithFileEventLog(safeArgs, opts)
        }
        return runWithGrpcEventLog(safeArgs, opts)
    }

    /** CLI ≥ 3.205: an in-process gRPC server collects the events. */
    private CommandResult runWithGrpcEventLog(List<String> args, CommandRunOptions opts) {
        EventsServer eventsServer = new EventsServer(opts.onEngineEvent())
        Server server = ServerBuilder.forPort(0)
                .maxInboundMessageSize(MAX_INBOUND_MESSAGE_SIZE)
                .addService(eventsServer)
                .build()
                .start()
        try {
            return exec(args, opts, "tcp://127.0.0.1:${server.port}".toString(), null)
        } finally {
            server.shutdown()
        }
    }

    /** Legacy CLI: a JSONL file drained by our own reader thread. */
    private CommandResult runWithFileEventLog(List<String> args, CommandRunOptions opts) {
        File eventLog = File.createTempFile('archipelago-pulumi-events-', '.json')
        eventLog.deleteOnExit()
        try {
            return exec(args, opts, eventLog.absolutePath, eventLog)
        } finally {
            eventLog.delete()
        }
    }

    private CommandResult exec(List<String> args, CommandRunOptions opts, String eventLogArg, File drainFile) {
        List<String> command = [executable]
        command.addAll(withSdkArgs(args, eventLogArg))

        Map<String, String> environment = new LinkedHashMap<>(System.getenv())
        environment.putAll(opts.additionalEnv() == null ? [:] : opts.additionalEnv())
        // Marks the run as machine-driven and unlocks the hidden --event-log flag.
        environment.put('PULUMI_AUTOMATION_API', 'true')
        if (eventLogArg != null) {
            environment.put('PULUMI_DEBUG_COMMANDS', 'true')
        }

        ProcessBuilder builder = new ProcessBuilder(command)
        if (opts.workingDir() != null) {
            builder.directory(opts.workingDir().toFile())
        }
        builder.environment().putAll(environment)

        AtomicBoolean processFinished = new AtomicBoolean(false)
        Thread eventReader = drainFile == null ? null
                : startEventReader(drainFile, opts.onEngineEvent(), processFinished)

        Process process
        try {
            process = builder.start()
        } catch (IOException e) {
            throw new AutomationException(e)
        }

        if (opts.standardInput() != null) {
            process.getOutputStream().write(opts.standardInput().getBytes(StandardCharsets.UTF_8))
            process.getOutputStream().flush()
        }
        process.getOutputStream().close()

        StringBuilder stdout = new StringBuilder()
        StringBuilder stderr = new StringBuilder()
        Thread outReader = Thread.start { drain(process.getInputStream(), opts.onStandardOutput(), stdout) }
        Thread errReader = Thread.start { drain(process.getErrorStream(), opts.onStandardError(), stderr) }

        int code = process.waitFor()
        outReader.join()
        errReader.join()
        processFinished.set(true)
        if (eventReader != null) {
            eventReader.join()
        }

        CommandResult result = new CommandResult(code, stdout.toString(), stderr.toString())
        if (code != 0) {
            throw createExceptionFromResult(result)
        }
        return result
    }

    /**
     * Mirrors the SDK's own mapping. {@code WorkspaceStack.createOrSelect} only
     * recovers from a {@link StackNotFoundException}, so a plain
     * {@code CommandException} silently breaks the create fallback (observed
     * 2026-12-02: `createOrSelect('dev')` failed with "no stack named 'dev' found"
     * instead of creating the stack).
     */
    private static CommandException createExceptionFromResult(CommandResult result) {
        String stderr = result.standardError() == null ? '' : result.standardError()
        if (NOT_FOUND_PATTERN.matcher(stderr).find()) {
            return new StackNotFoundException(result)
        }
        if (ALREADY_EXISTS_PATTERN.matcher(stderr).find()) {
            return new StackAlreadyExistsException(result)
        }
        return new CommandException(result)
    }

    /**
     * `subcommand --non-interactive [--event-log <path>] rest...` — the shape
     * the CLI expects; flags placed after the subcommand so global parsing wins.
     */
    private static List<String> withSdkArgs(List<String> args, String eventLogPath) {
        if (args.isEmpty()) {
            return new ArrayList<String>()
        }
        List<String> result = [args.get(0), '--non-interactive']
        if (eventLogPath != null) {
            result.add('--event-log')
            result.add(eventLogPath)
        }
        result.addAll(args.subList(1, args.size()))
        return result
    }

    /**
     * Drains the CLI's `--event-log` JSONL file until the CLI has exited and the
     * file is fully consumed. Malformed lines are ignored: a partial event must
     * never break a deployment.
     */
    private static Thread startEventReader(File eventLog, Consumer<EngineEvent> sink,
                                           AtomicBoolean processFinished) {
        LocalSerializer serializer = new LocalSerializer()
        Runnable loop = {
            BufferedReader lines = null
            try {
                lines = Files.newBufferedReader(eventLog.toPath(), StandardCharsets.UTF_8)
                while (true) {
                    String line = lines.readLine()
                    if (line == null) {
                        if (processFinished.get()) {
                            return
                        }
                        Thread.sleep(50)
                        continue
                    }
                    if (line.trim().isEmpty()) {
                        continue
                    }
                    try {
                        sink.accept(serializer.deserializeJson(line, EngineEvent.class))
                    } catch (Exception ignored) {
                        // skip: unknown event kind or a line the CLI half-flushed
                    }
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt()
            } finally {
                if (lines != null) {
                    lines.close()
                }
            }
        } as Runnable
        Thread reader = new Thread(loop, 'pulumi-event-log')
        reader.setDaemon(true)
        reader.start()
        return reader
    }

    private static void drain(InputStream stream, Consumer<String> consumer, StringBuilder sink) {
        new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).withCloseable { reader ->
            String line
            while ((line = reader.readLine()) != null) {
                sink.append(line).append('\n')
                if (consumer != null) {
                    consumer.accept(line)
                }
            }
        }
    }
}
