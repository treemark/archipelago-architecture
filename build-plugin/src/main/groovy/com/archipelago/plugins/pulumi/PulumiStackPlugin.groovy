package com.archipelago.plugins.pulumi

import com.archipelago.plugins.dockerimage.DockerImagePlugin
import com.archipelago.plugins.git.GitSupport
import com.archipelago.plugins.publish.PublishUtils
import com.archipelago.plugins.pulumi.cloud.BackendStatus
import com.archipelago.plugins.pulumi.cloud.CloudProvider
import com.archipelago.plugins.pulumi.cloud.CloudProviders
import com.archipelago.plugins.pulumi.cloud.StateBackendProvider
import com.archipelago.plugins.pulumi.cloud.aws.AwsExtension
import com.archipelago.plugins.shell.ShellUtils
import com.pulumi.Context
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task

import java.util.function.Consumer

/**
 * Lifecycle half of the Pulumi tier (D10/D29): the `pulumi { }` extension, the
 * nine stack tasks (one of which — `pulumiBootstrapState`, D36 — provisions the
 * per-environment backend), the in-process entrypoint loader, and the Automation
 * API runs.
 *
 * <p>Applied by stack modules (`examples/<tier>/pulumi`). Libraries apply
 * {@code archipelago.pulumi-lib} instead.
 *
 * <p>The program is loaded from the module's own runtime classpath and the
 * {@code PulumiGradleBean} is built **inside that loader** (D31) — `build-plugin`
 * never depends on the published `core/pulumi` artifact, so a fresh clone builds
 * and deploys without a `publishToMavenLocal` step.
 */
class PulumiStackPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.pulumi-stack'
    static final String EXTENSION_NAME = 'pulumi'
    static final String ARCHIPELAGO_EXTENSION = 'archipelago'
    /** D33: the backend is per environment, so an unset label must not stay null. */
    static final String DEFAULT_ENVIRONMENT = 'dev'
    /** D36: opt-in inline provisioning of a missing state backend. */
    static final String AUTO_PROVISION_PROPERTY = 'archipelago.pulumi.autoProvision'

    @Override
    void apply(Project project) {
        project.plugins.apply('java')

        PulumiStackExtension extension = project.extensions.create(EXTENSION_NAME, PulumiStackExtension)
        registerAwsExtension(project)

        register(project, extension, 'pulumiPreview', 'Previews the Pulumi stack (no cloud writes).') { PulumiRunner runner ->
            runner.preview()
        }
        register(project, extension, 'pulumiUp', 'Creates/updates the Pulumi stack and prints its outputs.') { PulumiRunner runner ->
            runner.up()
        }
        register(project, extension, 'pulumiDestroy', 'Destroys the Pulumi stack resources (state is kept).') { PulumiRunner runner ->
            runner.destroy()
        }
        register(project, extension, 'pulumiRefresh', 'Refreshes the stack state from the cloud.') { PulumiRunner runner ->
            runner.refresh()
        }
        register(project, extension, 'pulumiCancel', 'Cancels an in-progress stack update.') { PulumiRunner runner ->
            runner.cancel()
        }
        register(project, extension, 'pulumiStackRm', 'Removes the stack and its history from the backend.') { PulumiRunner runner ->
            runner.stackRm()
        }
        register(project, extension, 'pulumiStackList', 'Lists the stacks of this Pulumi project.') { PulumiRunner runner ->
            runner.stackList()
        }
        registerLogin(project, extension)
        registerBootstrap(project, extension)
    }

    /**
     * `archipelago { aws { profile / region / accountId } }` (D16/D30). Optional:
     * every field is an override or an assertion, so an untouched build derives
     * the identity from the ambient toolchain. If another plugin already owns the
     * `archipelago` extension the AWS one is registered flat as `archipelagoAws`.
     */
    private static void registerAwsExtension(Project project) {
        def existing = project.extensions.findByName(ARCHIPELAGO_EXTENSION)
        if (existing == null) {
            project.extensions.create(ARCHIPELAGO_EXTENSION, ArchipelagoExtension, project.objects)
        } else if (project.extensions.findByType(AwsExtension) == null) {
            project.logger.info("[pulumi] '${ARCHIPELAGO_EXTENSION}' extension already exists; " +
                    "AWS overrides are available as 'archipelagoAws { }' on this project.")
            project.extensions.create('archipelagoAws', AwsExtension)
        }
    }

    private static void register(Project project, PulumiStackExtension extension,
                                 String name, String description, Closure action) {
        project.tasks.register(name) { Task task ->
            task.group = 'pulumi'
            task.description = description
            task.outputs.upToDateWhen { false }
            task.dependsOn(prerequisites(project, extension))
            task.doLast {
                action.call(runner(project, extension))
            }
        }
    }

    private static void registerLogin(Project project, PulumiStackExtension extension) {
        project.tasks.register('pulumiLogin') { Task task ->
            task.group = 'pulumi'
            task.description = 'Logs the Pulumi CLI into the configured self-managed backend (runbook MP6).'
            task.outputs.upToDateWhen { false }
            task.doLast {
                login(project, extension)
            }
        }
    }

    /**
     * D36: provisions the per-environment state bucket + KMS alias that
     * `pulumiUp` needs, because the platform stack cannot create its own backend
     * (D34). Explicit, idempotent, and never part of `pulumiUp`'s graph unless
     * `-Parchipelago.pulumi.autoProvision=true` asks for it inline.
     */
    private static void registerBootstrap(Project project, PulumiStackExtension extension) {
        project.tasks.register('pulumiBootstrapState') { Task task ->
            task.group = 'pulumi'
            task.description = "Provisions this environment's state bucket + encryption key " +
                    '(idempotent, never deletes; D36).'
            task.outputs.upToDateWhen { false }
            task.doLast {
                bootstrapState(project, extension)
            }
        }
    }

    /** Probe → create → re-report. Safe to re-run: `already present` is success (D36). */
    private static void bootstrapState(Project project, PulumiStackExtension extension) {
        String environment = resolveEnvironment(project, extension)
        CloudProvider provider = CloudProviders.of(project, extension.cloud)
        StateBackendProvider backend = provider.stateBackendProvider()
        BackendStatus before = backend.inspect(project, environment)
        project.logger.lifecycle("[pulumi] ${environment}: ${before.describe()}")
        backend.provision(project, environment).each { String step ->
            project.logger.lifecycle("  - ${step}")
        }
        project.logger.lifecycle("[pulumi] state backend:   ${backend.stateBackend(project, environment)}")
        project.logger.lifecycle("[pulumi] secrets provider: ${backend.secretsProvider(project, environment)}")
        project.logger.lifecycle('[pulumi] nothing was deleted (D36): retiring this environment is a manual step.')
    }

    /**
     * Runs `pulumi login <backend>` + `pulumi whoami` (runbook MP6). There is no
     * passphrase any more: state is encrypted with the per-env KMS key (D32), so
     * the operator's SSO role is the only credential (D30).
     */
    private static void login(Project project, PulumiStackExtension extension) {
        String environment = resolveEnvironment(project, extension)
        CloudProvider provider = CloudProviders.of(project, extension.cloud)
        String stateBackend = extension.stateBackend ?: provider.stateBackend(project, environment)
        if (stateBackend == null || stateBackend.trim().isEmpty()) {
            throw new GradleException("pulumiLogin needs a backend URL: set pulumi { stateBackend } or " +
                    "-Parchipelago.pulumi.state-backend=s3://... (runbook MP6). Nothing is committed (D30).")
        }
        File pulumi = ShellUtils.getExecutableOnPath('pulumi')
        if (pulumi == null) {
            throw new GradleException("The 'pulumi' CLI is not on PATH (runbook MP4).")
        }
        Map<String, String> cliEnvironment = provider.cliEnv(project)
        runCli(project, [pulumi.absolutePath, 'login', '--non-interactive', stateBackend.trim()], cliEnvironment)
        runCli(project, [pulumi.absolutePath, 'whoami'], cliEnvironment)
        project.logger.lifecycle("[pulumi] logged in to ${stateBackend.trim()} (${environment})")
    }

    private static void runCli(Project project, List<String> command, Map<String, String> environment) {
        ProcessBuilder builder = new ProcessBuilder(command)
        builder.directory(project.rootDir)
        builder.redirectErrorStream(true)
        builder.environment().putAll(environment ?: [:])
        Process process = builder.start()
        String output = process.inputStream.text
        int exit = process.waitFor()
        if (exit != 0) {
            throw new GradleException("`${command.join(' ')}` failed (exit ${exit}): ${output.trim()}")
        }
        project.logger.lifecycle(output.trim())
    }

    // ---------------------------------------------------------------- wiring

    private static PulumiRunner runner(Project project, PulumiStackExtension extension) {
        String className = requireClassName(extension)
        String stackName = resolveStack(project, extension)
        String environment = resolveEnvironment(project, extension)
        CloudProvider provider = CloudProviders.of(project, extension.cloud)
        String stateBackend = extension.stateBackend ?: provider.stateBackend(project, environment)
        String secretsProvider = provider.secretsProvider(project, environment)
        String projectName = (extension.projectName ?: project.name).toString()
        boolean autoProvision = resolveAutoProvision(project, extension)

        project.logger.lifecycle("[pulumi] ${project.path}: cloud=${provider.id()} stack=${stackName} " +
                "env=${environment} program=${className} " +
                "backend=${stateBackend ?: 'logged-in (pulumi login)'}")

        Consumer<Context> program = programConsumer(project, provider, stackName, environment, className)
        return new PulumiRunner(project, provider, projectName, stackName, environment, program,
                project.projectDir, stateBackend, secretsProvider, autoProvision, provider.cliEnv(project))
    }

    /** `-Parchipelago.pulumi.autoProvision` > `pulumi { autoProvision }` > false (D36). */
    private static boolean resolveAutoProvision(Project project, PulumiStackExtension extension) {
        Object override = project.findProperty(AUTO_PROVISION_PROPERTY)
        if (override != null && !override.toString().trim().isEmpty()) {
            return override.toString().trim().equalsIgnoreCase('true')
        }
        return extension.autoProvision
    }

    /** `classes` + the image builds + the SPA builds this stack consumes (§4.4). */
    private static List<Object> prerequisites(Project project, PulumiStackExtension extension) {
        List<Object> dependencies = [project.tasks.named('classes')]

        // The inline program loads its classes through a URLClassLoader built from
        // this module's runtime classpath, where sibling projects show up as jars.
        // Depending on the configuration makes Gradle build those jars first; a
        // stale jar is otherwise served (observed 2026-12-02: `PulumiGradleBean`
        // missing from :core:pulumi because its jar predated the class).
        dependencies << project.configurations.runtimeClasspath

        (extension.images ?: []).each { String path ->
            Project imageProject = project.rootProject.findProject(path)
            if (imageProject == null) {
                throw new GradleException("pulumi.images references '${path}', which is not a project path.")
            }
            if (imageProject.tasks.findByName('dockerPublishImage') != null) {
                dependencies << imageProject.tasks.named('dockerPublishImage')
            } else if (imageProject.tasks.findByName('dockerBuildImage') != null) {
                // `archipelago.publish-container-ecr` lands at M2; until then build
                // locally so the tag the bean reports actually exists.
                dependencies << imageProject.tasks.named('dockerBuildImage')
            } else {
                project.logger.warn("[pulumi] pulumi.images entry ${path} has no docker task; skipping.")
            }
        }

        (extension.artifactDirs ?: []).each { String path ->
            Project artifactProject = project.rootProject.findProject(path)
            if (artifactProject == null || artifactProject.tasks.findByName('assemble') == null) {
                throw new GradleException("pulumi.artifactDirs references '${path}', which is not an " +
                        "assemblable project path.")
            }
            dependencies << artifactProject.tasks.named('assemble')
        }
        return dependencies
    }

    /**
     * The inline program: load the class from this module's runtime classpath,
     * build the bean inside that classloader, inject it, run (D31). The program's
     * loader is also the thread context loader while it runs, so `ServiceLoader`
     * and `ResourceBundle` see the module's jars instead of Gradle's (observed
     * 2026-12-14: "no EnvironmentFactory for cloud 'aws'").
     */
    private static Consumer<Context> programConsumer(Project project, CloudProvider provider,
                                                     String stackName, String environment,
                                                     String className) {
        // Resolve Gradle state on the task's thread. The inline program runs on the
        // SDK's own thread, where touching a configuration throws "resolved from a
        // thread not managed by Gradle" (observed 2026-12-02).
        ClassLoader loader = programClassLoader(project)
        Map<String, Object> facts = beanFacts(project, provider, stackName, environment)
        return { Context context ->
            ClassLoader previous = Thread.currentThread().contextClassLoader
            Thread.currentThread().contextClassLoader = loader
            try {
                Object bean = PulumiBeanFactory.createBean(loader, facts)
                Object program = PulumiBeanFactory.createProgram(loader, className, bean)
                program.accept(context)
            } finally {
                Thread.currentThread().contextClassLoader = previous
            }
        } as Consumer<Context>
    }

    private static ClassLoader programClassLoader(Project project) {
        List<URL> urls = project.sourceSets.main.runtimeClasspath.files.collect { File file ->
            file.toURI().toURL()
        }
        return new URLClassLoader(urls as URL[], PulumiStackPlugin.classLoader)
    }

    /** Build facts, computed at task execution (never at configuration time). */
    private static Map<String, Object> beanFacts(Project project, CloudProvider provider,
                                                 String stackName, String environment) {
        Project root = project.rootProject
        String branch = GitSupport.getWorkingBranch(project) ?: 'detached'
        String sha = GitSupport.getShortSha(project)
        String tag = "${PublishUtils.sanitizeBranch(branch)}-${sha}"

        Map<String, String> images = new LinkedHashMap<>()
        containerProjects(root).each { Project imageProject ->
            String repo = PublishUtils.determineEcrRepoName(imageProject)
            images[imageProject.path] = provider.imageRef(project, repo, tag)
        }

        Map<String, String> artifactDirs = new LinkedHashMap<>()
        root.subprojects.each { Project candidate ->
            File dist = new File(candidate.projectDir, 'dist-spa')
            if (dist.isDirectory()) {
                artifactDirs[candidate.path] = dist.absolutePath
            }
        }

        return [
                cloud          : provider.id(),
                stack          : stackName,
                environment    : environment,
                gitBranch      : branch,
                gitSha         : sha,
                containerImages: images,
                artifactDirs   : artifactDirs,
                params         : [:],
                cloudConfig    : provider.beanConfig(project)
        ]
    }

    /** Read-only discovery (D9): every project applying `archipelago.docker-image`. */
    private static List<Project> containerProjects(Project root) {
        return root.subprojects.findAll { Project candidate ->
            candidate.plugins.findPlugin(DockerImagePlugin) != null
        }.toList()
    }

    private static String requireClassName(PulumiStackExtension extension) {
        String className = extension.className
        if (className == null || className.trim().isEmpty()) {
            throw new GradleException(
                    "pulumi { className } is required: the FQCN of this module's PulumiProject implementation " +
                            "(e.g. 'com.archipelago.examples.pulumismoke.SmokeStack').")
        }
        return className.trim()
    }

    /** `-Pstack` > `pulumi { stack }` > `dev`. */
    private static String resolveStack(Project project, PulumiStackExtension extension) {
        Object override = project.findProperty('stack')
        String value = override != null ? override.toString() : extension.stack
        if (value == null || value.trim().isEmpty()) {
            throw new GradleException("No stack name: set pulumi { stack = 'dev' } or pass -Pstack=<name>.")
        }
        return value.trim()
    }

    /** `-Penv` > `pulumi { environment }` > `dev` (D33: the backend is per environment). */
    private static String resolveEnvironment(Project project, PulumiStackExtension extension) {
        Object override = project.findProperty('env')
        if (override != null && !override.toString().trim().isEmpty()) {
            return override.toString().trim()
        }
        String declared = extension.environment
        return declared == null || declared.trim().isEmpty() ? DEFAULT_ENVIRONMENT : declared.trim()
    }
}
