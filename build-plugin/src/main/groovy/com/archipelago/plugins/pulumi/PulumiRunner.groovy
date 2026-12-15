package com.archipelago.plugins.pulumi

import com.archipelago.plugins.pulumi.cloud.BackendStatus
import com.archipelago.plugins.pulumi.cloud.CloudProvider
import com.archipelago.plugins.pulumi.cloud.StackConfig
import com.archipelago.plugins.pulumi.cloud.StackSettings
import com.archipelago.plugins.pulumi.cloud.StateBackendProvider
import com.archipelago.plugins.shell.ShellUtils
import com.fasterxml.jackson.databind.ObjectMapper
import com.pulumi.Context
import com.pulumi.automation.AutomationException
import com.pulumi.automation.ConfigValue
import com.pulumi.automation.DestroyOptions
import com.pulumi.automation.LocalWorkspace
import com.pulumi.automation.LocalWorkspaceOptions
import com.pulumi.automation.OutputValue
import com.pulumi.automation.PluginInstallOptions
import com.pulumi.automation.PreviewOptions
import com.pulumi.automation.ProjectRuntimeName
import com.pulumi.automation.ProjectSettings
import com.pulumi.automation.RefreshOptions
import com.pulumi.automation.StackSummary
import com.pulumi.automation.UpOptions
import com.pulumi.automation.Workspace
import com.pulumi.automation.WorkspaceStack
import org.gradle.api.GradleException
import org.gradle.api.Project

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Consumer

/**
 * Trimmed port of omega's `PulumiRunner` (§4.4): the Automation API path only —
 * never a raw CLI call, because `up` must run the inline program over the SDK's
 * `auto.inline` exec kind.
 *
 * <p>Dropped on purpose: DB-migration orchestration, ECS discovery, ECR
 * pre-validation (moves to `archipelago.publish-container-ecr`), recursive-execution
 * guards and `PulumiResourceDiscovery`.
 *
 * <p>Everything here is provider-neutral; {@link CloudProvider} supplies the
 * stack config, the optional backend URL and the secrets provider (D32).
 */
class PulumiRunner {

    /** Hard safety net; the monitor normally intervenes first. */
    private static final long SDK_OPERATION_TIMEOUT_MINUTES = 90
    /** How often the monitor inspects the SDK thread. */
    private static final long MONITOR_CHECK_INTERVAL_MS = 5_000
    /**
     * How long the CLI may sit in `Process.waitFor()` before it counts as stuck.
     * Long provisioning is legitimately in `waitFor()` (Aurora takes 15–20 min),
     * so this stays in the tens of minutes.
     */
    private static final long PROCESS_WAIT_STALL_MINUTES = 90

    private static final ObjectMapper JSON = new ObjectMapper()
    private static final String SECRET_MARKER = '[secret]'

    private final Project project
    private final CloudProvider provider
    private final String projectName
    private final String stackName
    private final Consumer<Context> program
    private final File workDir
    private final String stateBackend
    private final String secretsProvider
    private final String environment
    private final boolean autoProvision
    private final Map<String, String> extraEnv
    private String pulumiExecutable

    PulumiRunner(Project project, CloudProvider provider, String projectName, String stackName,
                 String environment, Consumer<Context> program, File workDir, String stateBackend,
                 String secretsProvider, boolean autoProvision, Map<String, String> extraEnv) {
        this.project = project
        this.provider = provider
        this.projectName = projectName
        this.stackName = stackName
        this.environment = environment
        this.program = program
        this.workDir = workDir
        this.stateBackend = stateBackend
        this.secretsProvider = secretsProvider
        this.autoProvision = autoProvision
        this.extraEnv = extraEnv ?: [:]
    }

    /** Creates or selects the stack, applies config, returns the handle. */
    WorkspaceStack init() {
        return init(false)
    }

    /**
     * @param refresh apply the config without a refresh cycle (kept for parity
     *                with omega; both paths use the same Automation API calls)
     */
    WorkspaceStack init(boolean refresh) {
        validateTooling()
        if (autoProvision) {
            ensureBackend()
        }
        try {
            return initStack(refresh)
        } catch (AutomationException e) {
            throw explainFailure(e)
        }
    }

    /**
     * D36: `-Parchipelago.pulumi.autoProvision=true` creates the missing state
     * backend inline. Off by default, so a typo in the environment label cannot
     * silently create a second bucket nobody expected.
     */
    private void ensureBackend() {
        StateBackendProvider backend = provider.stateBackendProvider()
        BackendStatus status = backend.inspect(project, environment)
        if (status.provisioned()) {
            return
        }
        project.logger.lifecycle("[pulumi] state backend incomplete (${status.describe()}); provisioning (D36)")
        backend.provision(project, environment).each { String step ->
            project.logger.lifecycle("  - ${step}")
        }
    }

    /**
     * D37: `Pulumi.<stack>.yaml` is generated per machine *and per account* — it
     * carries the stack data key (`encryptedkey`) wrapped by that account's KMS key
     * — so it is never committed. The CLI resolves the secrets provider from it
     * before reading any state and otherwise falls back to `passphrase` ("passphrase
     * must be set with PULUMI_CONFIG_PASSPHRASE"), so when it names no provider the
     * block is read back out of the backend checkpoint. A stack that does not exist
     * yet is created by `createOrSelect` with `--secrets-provider`, which writes the
     * file itself with this account's key.
     */
    private void restoreStackSettings() {
        File perStack = new File(workDir, StackConfig.perStackFile(stackName))
        if (!StackSettings.needsProvider(perStack)) {
            return
        }
        Map<String, String> settings = provider.stateBackendProvider()
                .stackSecretsSettings(project, stateBackend, projectName, stackName)
        if (settings.isEmpty()) {
            return
        }
        StackSettings.write(perStack, settings)
        project.logger.lifecycle("[pulumi] restored ${perStack.name} from the backend " +
                "(${settings.get(StackSettings.SECRETS_PROVIDER) ?: settings.get(StackSettings.ENCRYPTION_SALT)}) (D37)")
    }

    private WorkspaceStack initStack(boolean refresh) {
        restoreStackSettings()
        Map<String, String> processEnvironment = new LinkedHashMap<>(System.getenv())
        processEnvironment.putAll(extraEnv)
        if (stateBackend) {
            // Per-run backend override; the CLI reads PULUMI_BACKEND_URL.
            processEnvironment.put('PULUMI_BACKEND_URL', stateBackend)
        }

        ProjectSettings settings = ProjectSettings.builder(projectName, ProjectRuntimeName.JAVA)
                .description("archipelago.pulumi-stack: ${project.path}")
                .build()

        LocalWorkspaceOptions.Builder options = LocalWorkspaceOptions.builder()
                .workDir(workDir.toPath())
                .projectSettings(settings)
                .program(program)
                .environmentVariables(processEnvironment)
                .pulumiCommand(new PulumiCliCommand(pulumiExecutable))
        if (secretsProvider) {
            // D32: applied when the stack is *created*; an existing stack keeps the
            // provider it was created with (`pulumi stack change-secrets-provider`).
            options.secretsProvider(secretsProvider)
        }

        Workspace workspace = LocalWorkspace.create(options.build())
        installProviderPlugin(workspace)
        WorkspaceStack stack = WorkspaceStack.createOrSelect(stackName, workspace)
        applyStackConfig(stack)
        if (refresh) {
            runWithStallMonitor('refresh') {
                stack.refresh(updateOptions(RefreshOptions.builder(), new PulumiEventFormatter()).build())
            }
        }
        project.logger.lifecycle("[pulumi] ${projectName}/${stackName} ready (backend: ${stateBackend ?: 'logged-in'})")
        return stack
    }

    /**
     * `Pulumi.TEMPLATE.yaml` merged with `Pulumi.<stack>.yaml` (per-stack wins),
     * then the provider's derived stack config, which is authoritative (D30: no
     * account- or region literals in committed files).
     */
    void applyStackConfig(WorkspaceStack stack) {
        Map<String, ConfigValue> config = new LinkedHashMap<>()
        File template = new File(workDir, StackConfig.TEMPLATE_FILE)
        File perStack = new File(workDir, StackConfig.perStackFile(stackName))
        StackConfig.qualified(StackConfig.merge(template, perStack), projectName)
                .each { String key, Object value -> config.put(key, StackConfig.toConfigValue(value)) }
        provider.stackConfig(project).each { key, value ->
            config.put(key.toString(), new ConfigValue(value == null ? '' : value.toString(), false))
        }
        if (!config.isEmpty()) {
            stack.setAllConfig(config)
        }
    }

    void preview() {
        PulumiEventFormatter formatter = new PulumiEventFormatter()
        WorkspaceStack stack = init()
        def result = runWithStallMonitor('preview') {
            stack.preview(updateOptions(PreviewOptions.builder(), formatter).build())
        }
        printChangeSummary(result.changeSummary())
        failOnDiagnostics(formatter, 'preview')
    }

    void up() {
        PulumiEventFormatter formatter = new PulumiEventFormatter()
        WorkspaceStack stack = init()
        Map<String, String> outputs
        try {
            def result = runWithStallMonitor('up') {
                stack.up(updateOptions(UpOptions.builder(), formatter).build())
            }
            outputs = asDisplayOutputs(result.outputs())
        } catch (Exception e) {
            // Engine errors outrank the output-parsing recovery below.
            failOnDiagnostics(formatter, 'up')
            if (!(formatter.sawSummary() && isOutputParseFailure(e))) {
                throw e
            }
            project.logger.warn('[pulumi] up finished, but pulumi-java could not parse the ' +
                    'stack outputs (they are not all strings); reading them with the CLI instead')
            outputs = readStackOutputs()
        }
        printOutputs(outputs)
        failOnDiagnostics(formatter, 'up')
    }

    void destroy() {
        PulumiEventFormatter formatter = new PulumiEventFormatter()
        WorkspaceStack stack = init()
        runWithStallMonitor('destroy') {
            stack.destroy(updateOptions(DestroyOptions.builder(), formatter).build())
            return null
        }
        failOnDiagnostics(formatter, 'destroy')
        project.logger.lifecycle("[pulumi] ${projectName}/${stackName} destroyed (state until pulumiStackRm)")
    }

    void refresh() {
        PulumiEventFormatter formatter = new PulumiEventFormatter()
        WorkspaceStack stack = init()
        runWithStallMonitor('refresh') {
            stack.refresh(updateOptions(RefreshOptions.builder(), formatter).build())
            return null
        }
        failOnDiagnostics(formatter, 'refresh')
    }

    void cancel() {
        WorkspaceStack stack = init()
        stack.cancel()
        project.logger.lifecycle("[pulumi] cancel requested for ${projectName}/${stackName}")
    }

    void stackList() {
        Workspace workspace = workspace()
        List<StackSummary> stacks = workspace.listStacks()
        if (stacks.isEmpty()) {
            project.logger.lifecycle('[pulumi] no stacks in this project yet')
            return
        }
        stacks.each { StackSummary summary ->
            project.logger.lifecycle("  ${summary.isCurrent() ? '*' : ' '} ${summary.name()}" +
                    "  resources=${summary.resourceCount() ?: 0}  lastUpdate=${summary.lastUpdate() ?: 'never'}")
        }
    }

    void stackRm() {
        workspace().removeStack(stackName)
        project.logger.lifecycle("[pulumi] removed stack ${projectName}/${stackName}")
    }

    // ------------------------------------------------------------ hang monitor

    /**
     * Runs one Automation API call under the stall monitor ported from omega
     * (§4.4). Two SDK stalls are known: (1) the file-backed `EventLogWatcher`
     * never terminates, so its `close()` blocks on `join()`; (2) with the gRPC
     * event stream the CLI finishes its work but never exits, leaving the SDK in
     * `Process.waitFor()`. (1) is defused by interrupting the watcher thread,
     * (2) by killing the stuck CLI once it has stalled for
     * {@link #PROCESS_WAIT_STALL_MINUTES}.
     */
    private <T> T runWithStallMonitor(String operationName, Callable<T> sdkCall) {
        Set<Long> threadsBefore = Thread.getAllStackTraces().keySet().collect { Thread t -> t.id } as Set<Long>
        String sdkThreadName = "pulumi-sdk-${operationName}".toString()
        ExecutorService executor = Executors.newSingleThreadExecutor({ Runnable runnable ->
            Thread thread = new Thread(runnable, sdkThreadName)
            thread.setDaemon(true)
            return thread
        } as ThreadFactory)
        // Explicit Callable wrapper: `submit(Closure)` binds to the Runnable overload,
        // whose Future yields null (observed 2026-12-02: preview returned null).
        Future<T> future = executor.submit(new Callable<T>() {
            @Override
            T call() throws Exception {
                return sdkCall.call()
            }
        })
        AtomicBoolean monitoring = new AtomicBoolean(true)
        AtomicLong stallSince = new AtomicLong(0L)

        Thread monitor = new Thread({
            while (monitoring.get()) {
                try {
                    Thread.sleep(MONITOR_CHECK_INTERVAL_MS)
                } catch (InterruptedException ignored) {
                    return
                }
                if (!monitoring.get()) {
                    return
                }
                String frames = stackTraceOf(sdkThreadName)
                if (frames == null) {
                    return // the SDK call already returned
                }
                if (frames.contains('EventLogWatcher') && frames.contains('join')) {
                    int interrupted = interruptWatcherThreads(threadsBefore)
                    project.logger.warn("[pulumi] ${operationName}: EventLogWatcher stall, " +
                            "interrupted ${interrupted} watcher thread(s)")
                    if (interrupted > 0) {
                        return
                    }
                }
                boolean waitingOnProcess = frames.contains('waitFor')
                        && (frames.contains('PulumiCliCommand') || frames.contains('LocalPulumiCommand')
                        || frames.contains('runInternal'))
                if (!waitingOnProcess) {
                    stallSince.set(0L)
                    continue
                }
                long since = stallSince.get()
                if (since == 0L) {
                    stallSince.set(System.currentTimeMillis())
                    continue
                }
                if ((System.currentTimeMillis() - since) / 60_000L >= PROCESS_WAIT_STALL_MINUTES) {
                    int killed = killStuckPulumiProcesses()
                    project.logger.warn("[pulumi] ${operationName}: CLI stalled " +
                            "${PROCESS_WAIT_STALL_MINUTES} minutes, destroyed ${killed} process(es)")
                    if (killed > 0) {
                        return
                    }
                }
            }
        }, "pulumi-hang-monitor-${operationName}".toString())
        monitor.setDaemon(true)
        monitor.start()

        try {
            return future.get(SDK_OPERATION_TIMEOUT_MINUTES, TimeUnit.MINUTES)
        } catch (TimeoutException e) {
            interruptWatcherThreads(threadsBefore)
            killStuckPulumiProcesses()
            future.cancel(true)
            throw new GradleException("pulumi ${operationName} did not finish within " +
                    "${SDK_OPERATION_TIMEOUT_MINUTES} minutes; the CLI was killed. Check " +
                    "`pulumi stack ls` and the cloud console before re-running.", e)
        } catch (ExecutionException e) {
            Throwable cause = e.cause
            if (cause instanceof AutomationException) {
                throw explainFailure((AutomationException) cause)
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause
            }
            throw new GradleException("pulumi ${operationName} failed: ${cause?.message}", cause)
        } finally {
            monitoring.set(false)
            monitor.interrupt()
            interruptWatcherThreads(threadsBefore)
            executor.shutdownNow()
        }
    }

    /**
     * Interrupts threads created after the snapshot whose stack traces mention the
     * SDK's event log plumbing. Returns how many were hit; the monitor thread and
     * the CLI process threads created by this runner are not matched.
     */
    private int interruptWatcherThreads(Set<Long> threadsBefore) {
        int interrupted = 0
        Thread.getAllStackTraces().each { Thread thread, StackTraceElement[] frames ->
            if (threadsBefore.contains(thread.id)) {
                return
            }
            String trace = frames.collect { StackTraceElement frame -> frame.toString() }.join('\n')
            if (trace.contains('EventLogWatcher') || trace.contains('eventlog')) {
                project.logger.warn("[pulumi] interrupting stalled thread ${thread.name} [${thread.state}]")
                thread.interrupt()
                interrupted++
            }
        }
        return interrupted
    }

    /** Stack trace of a live thread by name, or null when it has finished. */
    private static String stackTraceOf(String threadName) {
        Map<Thread, StackTraceElement[]> traces = Thread.getAllStackTraces()
        Thread thread = traces.keySet().find { Thread candidate -> candidate.name == threadName }
        return thread == null ? null
                : traces.get(thread).collect { StackTraceElement frame -> frame.toString() }.join('\n')
    }

    /**
     * Destroys CLI processes the SDK left behind in `auto.inline` mode — the
     * signature of a gRPC event-stream run whose work finished but whose process
     * never exited.
     */
    private int killStuckPulumiProcesses() {
        int destroyed = 0
        Iterator<ProcessHandle> handles = ProcessHandle.allProcesses().iterator()
        while (handles.hasNext()) {
            ProcessHandle handle = handles.next()
            try {
                if (!handle.isAlive()) {
                    continue
                }
                String commandLine = handle.info().commandLine().orElse('')
                if (commandLine.contains('pulumi') && commandLine.contains('--exec-kind auto.inline')) {
                    project.logger.warn("[pulumi] destroying stuck CLI pid ${handle.pid()}: " +
                            truncateCommand(commandLine))
                    handle.destroyForcibly()
                    destroyed++
                }
            } catch (Exception ignored) {
                // process vanished, or it is not ours to inspect
            }
        }
        return destroyed
    }

    private static String truncateCommand(String commandLine) {
        return commandLine.length() <= 120 ? commandLine : commandLine.substring(0, 120) + '...'
    }

    // ---------------------------------------------------------------- helpers

    private static def updateOptions(def builder, PulumiEventFormatter formatter) {
        return builder
                .onEvent(formatter)
                .onStandardOutput({ String line -> formatter.standardOutput(line) } as Consumer<String>)
    }

    private Workspace workspace() {
        validateTooling()
        try {
            return LocalWorkspace.create(LocalWorkspaceOptions.builder()
                    .workDir(workDir.toPath())
                    .environmentVariables(cliEnvironment())
                    .pulumiCommand(new PulumiCliCommand(pulumiExecutable))
                    .build())
        } catch (AutomationException e) {
            throw explainFailure(e)
        }
    }

    /**
     * Translates the CLI's terse backend failures into the runbook step (MP5/MP6),
     * because "this command requires logging in" and "NoSuchBucket" both arrive
     * without the command that fixes them. Everything else propagates untouched —
     * engine errors are the developer's, not ours to rewrite.
     */
    private Throwable explainFailure(AutomationException e) {
        String text = String.valueOf(e.message)
        String lower = text.toLowerCase(Locale.ROOT)
        boolean loginProblem = lower.contains('logging in') || lower.contains('requires login')
                || lower.contains('pulumi_access_token') || lower.contains('no credentials')
                || lower.contains('unauthorized')
        if (loginProblem) {
            return new GradleException(
                    "The Pulumi CLI has no usable backend session (runbook MP6). Log in once — no passphrase is " +
                            "needed (D32: state is encrypted with the per-env KMS key):\n" +
                            "  ./gradlew pulumiLogin   # logs in to " +
                            "${stateBackend ?: 's3://<state-bucket>?region=<region>'}\n" +
                            "then re-run this task. Original error: ${text}".toString(), e)
        }
        boolean backendProblem = lower.contains('nosuchbucket') || lower.contains('no such bucket')
                || lower.contains('unable to open state file') || lower.contains('error loading checkpoint')
                || lower.contains('failed to create snapshot manager')
        if (backendProblem) {
            return new GradleException(
                    "The state backend for environment '${environment}' is missing or unreadable (D33/D36): " +
                            "${text}\n" +
                            "  ./gradlew pulumiBootstrapState   # creates the bucket + KMS key, idempotent\n" +
                            "(or re-run this task with -Parchipelago.pulumi.autoProvision=true to create it inline).\n" +
                            "Backend: ${stateBackend ?: 'logged-in (pulumi login)'}".toString(), e)
        }
        return e
    }

    private Map<String, String> cliEnvironment() {
        Map<String, String> processEnvironment = new LinkedHashMap<>(System.getenv())
        processEnvironment.putAll(extraEnv)
        if (stateBackend) {
            processEnvironment.put('PULUMI_BACKEND_URL', stateBackend)
        }
        return processEnvironment
    }

    private void installProviderPlugin(Workspace workspace) {
        try {
            workspace.installPlugin(provider.pluginName(), provider.pluginVersion(),
                    PluginInstallOptions.builder().build())
        } catch (Exception e) {
            project.logger.warn("[pulumi] could not pre-install provider plugin " +
                    "${provider.pluginName()}@${provider.pluginVersion()} (${e.message}); " +
                    "the CLI resolves it on demand.")
        }
    }

    /**
     * Fail fast, in the developer's language, before the CLI emits a wall of
     * engine errors (runbook MP4). The CLI itself was resolved in
     * {@link #pulumiExecutable} — the daemon's PATH may not match the operator's
     * shell (D31). State encryption no longer needs a passphrase (D32), so the
     * only remaining pre-flight is the binary.
     */
    private void validateTooling() {
        if (pulumiExecutable == null) {
            // D31/tooling note: the daemon's PATH may not match the operator's
            // shell, so resolve the CLI ourselves and hand the Automation API an
            // absolute path (PulumiCliCommand) instead of the bare name.
            File resolved = ShellUtils.getExecutableOnPath('pulumi')
            if (resolved == null) {
                throw new GradleException(
                        "The 'pulumi' CLI is not on PATH (runbook MP4). The Automation API drives the CLI, so " +
                                "the binary must be installed even though the stack program runs in-process. " +
                                "Searched PATH=${System.getenv('PATH')}")
            }
            pulumiExecutable = resolved.absolutePath
        }
    }

    /**
     * pulumi-java returns normally even when the engine reports error diagnostics
     * (observed 2026-12-14: `1 errored`, exit 0), so the task would pass a broken
     * stack. Fail off the event stream instead.
     */
    private void failOnDiagnostics(PulumiEventFormatter formatter, String operation) {
        int errors = formatter.errorCount()
        if (errors > 0) {
            throw new GradleException("pulumi ${operation} reported ${errors} error(s) — see the diagnostics above")
        }
    }

    private void printOutputs(Map<String, String> outputs) {
        if (outputs == null || outputs.isEmpty()) {
            return
        }
        project.logger.lifecycle('')
        project.logger.lifecycle('Outputs:')
        outputs.keySet().sort().each { String key ->
            project.logger.lifecycle("    ${key}: ${outputs.get(key)}")
        }
    }

    private static Map<String, String> asDisplayOutputs(Map<String, OutputValue> outputs) {
        Map<String, String> display = new LinkedHashMap<String, String>()
        if (outputs != null) {
            outputs.each { String key, OutputValue value ->
                display.put(key, value.isSecret() ? SECRET_MARKER : render(value.value()))
            }
        }
        return display
    }

    /**
     * pulumi-java 1.17.0 parses `pulumi stack output --json` into a
     * `Map<String, String>` (LocalWorkspace.getStackOutputs), so a stack with list
     * or object outputs throws a Gson parse error *after* a successful update.
     * gson is runtime-scoped, so match by class name.
     */
    static boolean isOutputParseFailure(Throwable failure) {
        Throwable current = failure
        while (current != null) {
            String name = current.class.name
            if (name == 'com.google.gson.JsonParseException' || name == 'com.google.gson.JsonSyntaxException') {
                return true
            }
            current = current.cause
        }
        return false
    }

    /**
     * The masked and `--show-secrets` JSON of `pulumi stack output` → the lines
     * printed under `Outputs:`. Secrets stay masked; non-string values render as
     * compact JSON, because pulumi-java cannot carry them.
     */
    static Map<String, String> displayOutputs(String maskedJson, String plaintextJson) {
        Map<String, String> display = new LinkedHashMap<String, String>()
        Map plaintext = parseJsonObject(plaintextJson)
        if (plaintext.isEmpty()) {
            return display
        }
        Map masked = parseJsonObject(maskedJson)
        plaintext.each { Object key, Object value ->
            String name = key.toString()
            boolean secret = masked.get(name) == SECRET_MARKER
            display.put(name, secret ? SECRET_MARKER : render(value))
        }
        return display
    }

    private Map<String, String> readStackOutputs() {
        return displayOutputs(runStackOutputJson(false), runStackOutputJson(true))
    }

    private String runStackOutputJson(boolean showSecrets) {
        List<String> command = [pulumiExecutable, 'stack', 'output', '--json', '--stack', stackName]
        if (showSecrets) {
            command << '--show-secrets'
        }
        ProcessBuilder builder = new ProcessBuilder(command)
        builder.directory(workDir)
        builder.environment().putAll(cliEnvironment())
        // stderr to a file: reading two pipes sequentially can deadlock.
        File errorFile = File.createTempFile('pulumi-stack-output', '.err')
        try {
            builder.redirectError(errorFile)
            Process process = builder.start()
            String stdout = process.inputStream.getText('UTF-8')
            int exit = process.waitFor()
            String stderr = errorFile.getText('UTF-8')
            if (exit != 0) {
                throw new GradleException("`pulumi ${command.drop(1).join(' ')}` failed " +
                        "(exit ${exit}): ${stderr.trim()}")
            }
            return stdout
        } finally {
            errorFile.delete()
        }
    }

    private static Map parseJsonObject(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new LinkedHashMap()
        }
        return JSON.readValue(json, Map.class)
    }

    private static String render(Object value) {
        if (value == null) {
            return ''
        }
        if (value instanceof CharSequence) {
            return value.toString()
        }
        return JSON.writeValueAsString(value)
    }

    private void printChangeSummary(Map<com.pulumi.automation.OperationType, Integer> changes) {
        if (changes == null || changes.isEmpty()) {
            project.logger.lifecycle('[pulumi] preview: no changes')
            return
        }
        List<String> parts = []
        changes.each { op, count ->
            if (count != null && count > 0) {
                parts << "${count} ${op.toString().toLowerCase(Locale.ROOT).replace('_', ' ')}"
            }
        }
        project.logger.lifecycle("[pulumi] preview: ${parts.join(', ')}")
    }
}
