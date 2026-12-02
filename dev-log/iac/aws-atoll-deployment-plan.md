# AWS deployment plan — pacific-atoll + seashell-island (Pulumi)

**Status:** plan only. No source, build, or config files were changed in this
session. Nothing in this document has been executed.
**Date:** 2026-12-02
**Scope:** (a) how to port omega-build's `ShipwellPulumi` plugin into a
first-class `archipelago.pulumi*` plugin family that feeds Gradle build facts
into the Pulumi program, and (b) the concrete AWS target architecture for
deploying `examples/pacific-atoll` with `examples/seashell-island` mounted.

## 1. Goal and non-goals

**Goal.** One command —
`./gradlew :examples:pacific-atoll:pulumi:pulumiUp -Pstack=dev` — builds the
container images, pushes them to ECR, and converges an AWS account onto a
working deployment of the atoll SPA + atoll BFF + the seashell-island SPA +
seashell BFF + Postgres, reachable at `https://app.<domain>/`, with the island
mounted underneath it exactly as
`examples/pacific-atoll/dev-proxy/nginx.conf` mounts it locally today.

**Why a plugin at all.** The Pulumi program must not re-derive build facts. The
Gradle build already knows the git branch/sha, the built image coordinates, the
SPA bundle directories, and the stack name. The plugin's whole job is to hand
those facts to the Pulumi program *by reference in the same JVM* and then hand
the stack's outputs back to the build. Everything in §4 serves that one idea.

**Non-goals for v1.** Multi-region, multi-account, GCP/Azure implementations
(extension points only — §4.2), CI workflows, WAF, autoscaling tuning,
blue/green deploys, DB migrations on deploy (omega does this; dropped per D10),
zero-downtime guarantees, cost optimisation beyond "don't put a NAT gateway in
every AZ".

## 2. Decisions locked in this session

| # | Decision | Value |
|---|----------|-------|
| D1 | Dev-log location | `dev-log/iac/` (this folder) |
| D2 | AWS shape | Option A — ECS Fargate + ALB + CloudFront + RDS |
| D3 | Region | `us-east-1` for everything, including the CloudFront ACM cert |
| D4 | Images | Real ECR images; no docker-compose shortcut. SPAs are served from S3 + CloudFront OAC, not containers (§6.1) |
| D5 | Example docs | `examples/README.md` amended so IaC is part of the example (multiple clouds eventually, AWS first) — M7 |
| D6 | Sketches | Concrete Java/Pulumi code sketches appear in this document |
| D7 | Type ownership | `PulumiGradleBean` + `PulumiProject` live in `core/pulumi`; `build-plugin` consumes that artifact (§4.9) |
| D8 | Image map keys | Gradle project paths (`:examples:pacific-atoll:atoll-spring-service`) — unique across islands |
| D9 | Image discovery | Every project applying `archipelago.docker-image` (not omega's `oPublishDocker`) |
| D10 | Runner scope | Trimmed MVP: no DB migrations, no ECS task discovery |
| D11 | Cloud extensibility | Provider-agnostic Pulumi DSL with per-provider extensions; AWS first |
| D12 | Provider version | `pulumi-aws` v7.x |
| D13 | Bean vs stack config | Bean = build facts; stack YAML = environment shape; no `requiredParams` in v1 |
| D14 | Stack decomposition | The **atoll stack owns the shared AWS elements**; island stacks reference it. No separate `platform` stack |
| D15 | Java 21 hazards | Replace the `ProcessEnvironment` reflection hack; `getDeclaredConstructor().newInstance()` |
| D16 | AWS property names | `archipelago.aws.account-id`, `archipelago.aws.region`, `archipelago.aws.profile` |

## 3. Verified current state (what the plan must build on)

- **`archipelago.pulumi` is a library plugin today, not a deployment plugin.**
  `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiPlugin.groovy`
  applies `java-library`, sets `version` from `PublishUtils`, applies
  `MavenGithubPackagesPublishPlugin`, and has an **empty** `dependencies {}`
  block ("Pulumi SDK / Cloud provider SDKs" placeholders). It registers no
  tasks, no extension, no `className`.
- **`documentation/architecture/patterns.md:39` disagrees with the source.** It
  calls `archipelago.pulumi` the "Pulumi IaC stack lifecycle (deploy, destroy,
  update)"; the truth is the library shape above. `patterns.md:38` already
  reserves `archipelago.pulumi-lib` as the shared-library id ("aspirational").
  §4.1 proposes the split that reconciles both; OQ1 asks you to confirm naming.
- **`core/pulumi` contains one marker class** (`Pulumi.java`, javadoc only) and a
  `build.gradle` applying `archipelago.pulumi` with an empty `dependencies {}`.
  It has **no `README.md`** (checked — `core/` has none either;
  `documentation/modules/core/README.md` is the only core-level doc).
- **No AWS property convention exists.** `grep -rn 'archipelago.aws\|aws.region\|
  aws.profile\|aws.account'` over `*.gradle`/`*.properties` returns nothing.
  `gradle.properties` has only publish/node/spring pins.
- **`archipelago.docker-image` is build-only and never pushes.**
  `DockerImagePlugin` registers `dockerBuildImage` (wired into `assemble`),
  honours `-Parchipelago.docker.skip=true`, and shells out only to
  `docker build`. No ECR, no login, no push anywhere in `build-plugin`.
- **Only one Dockerfile exists in the repo:**
  `examples/pacific-atoll/dev-proxy/Dockerfile` (nginx). Neither BFF has one.
- **Publish helpers already exist and are reusable:**
  `PublishUtils.determineEcrRepoName(p)` ("island/module"),
  `determineLocalDockerImageName`, `determineDockerImageName(p, registry)`,
  `determineVersion`, `sanitizeBranch`; `GitSupport.getWorkingBranch`,
  `getShortSha`.
- **The local shape this must reproduce** is
  `examples/pacific-atoll/dev-proxy/nginx.conf`: one apex host, path-based
  dispatch — `/` → atoll SPA, `/api/` → atoll BFF `:8090`, `/seashell/` →
  seashell SPA, `/seashell/api/` → seashell BFF `:8080` (the BFF owns
  `server.servlet.context-path: /seashell`, so **no rewrite**).
- **SPA bundles are Vite `dist-spa/`** in both
  `atoll-react-ui/vite.config.ts:112` and
  `seashell-island/react-ui/vite.config.ts:130`; seashell's Vite `base` is
  `/seashell/`.
- **Env surface for the BFFs**: seashell reads `POSTGRES_URL`,
  `POSTGRES_USER`, `POSTGRES_PASSWORD`; the atoll BFF's island registry is
  `atoll.islands[0].baseUrl` (Spring relaxed binding →
  `ATOLL_ISLANDS_0_BASEURL`) plus `archipelago.security.google.client-id`.
- **Tooling on this machine**: Pulumi CLI **not installed**, AWS CLI **not
  installed**, no `~/.aws`, no `~/.pulumi`. Docker 28.3.0, Java 21.0.9, Gradle
  wrapper 8.14. M0 covers installing both CLIs.
- **omega-build sources read for this plan**: `PulumiGradleBean.java`,
  `PulumiProject.java`, `PulumiResourceDiscovery.java`, `PulumiRunner.java`
  (init / up / env / entrypoint paths), `ShipwellPulumiPlugin.groovy`
  (`getEntryPoint`, ECR pre-validation), `PulumiEventFormatter.java`, and
  `build-plugin/README.md` §ShipwellPulumi.

## 4. Porting `ShipwellPulumi` → the `archipelago.pulumi*` family

### 4.1 Plugin split, module layout, task surface

omega's `ShipwellPulumi` does four things in one plugin: registers tasks,
constructs the bean, loads the stack class in-process, and runs the Automation
API. archipelago needs a **library half** (bean + interface, published, so stack
modules compile against it) and an **application half** (extension + tasks +
runner). Proposal:

| Plugin id | Shape | Applied by |
|-----------|-------|------------|
| `archipelago.pulumi-lib` | Current `PulumiPlugin` behavior verbatim: `java-library` + version + Maven publish + Pulumi SDK deps | `core/pulumi`, future component modules |
| `archipelago.pulumi-stack` | New. `java` + `PulumiStackExtension` + the tasks in §4.4 + the in-process entrypoint loader | `examples/<atoll\|island>/pulumi` |
| `archipelago.pulumi` | Deprecated alias delegating to `pulumi-lib` (keeps `core/pulumi/build.gradle` green during migration; delete at M7) | — |
| `archipelago.publish-container-ecr` | New. `dockerPublishImage` + `ecrEnsureRepository` (§4.6) | Image-producing modules |
| `archipelago.aws` | Extension only (no plugin class): `archipelago { aws { … } }`, created by `pulumi-stack` and `publish-container-ecr` | n/a |

Files to create or change:

```
core/pulumi/src/main/java/com/archipelago/core/pulumi/
  PulumiProject.java            # interface (extends Consumer<Context>) + setBean
  PulumiGradleBean.java         # immutable build facts + builder
build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/
  PulumiLibPlugin.groovy        # renamed PulumiPlugin (library half, unchanged behavior)
  PulumiPlugin.groovy           # deprecated alias -> PulumiLibPlugin
  PulumiStackPlugin.groovy      # NEW: extension, tasks, entrypoint loading
  PulumiStackExtension.groovy   # NEW: className/stack/cloud/stateBackend/images
  PulumiRunner.groovy           # NEW: trimmed port of omega's PulumiRunner
  PulumiEventFormatter.groovy   # straight port (provider-agnostic)
  cloud/CloudProvider.groovy    # SPI (§4.2)
  cloud/aws/AwsProvider.groovy  # only implemented provider in v1
  cloud/gcp/GcpProvider.groovy  # throws "planned"
  cloud/azure/AzureProvider.groovy
build-plugin/src/main/groovy/com/archipelago/plugins/containerpublish/
  ContainerPublishPlugin.groovy    # NEW
  ContainerPublishExtension.groovy # NEW
  EcrSupport.groovy                # NEW: login / ensureRepository / push
examples/pacific-atoll/pulumi/       # NEW module (stack program + Pulumi.dev.yaml)
examples/seashell-island/pulumi/     # NEW module
examples/*/*/Dockerfile              # NEW: the two BFFs (§6.1)
settings.gradle                      # + include the two pulumi modules
gradle.properties                    # + archipelago.aws.* (D16)
```

The runner stays **Groovy** so it matches every other plugin in `build-plugin`;
the bean/interface stay **plain Java** in `core/pulumi` (no Lombok — that
artifact ends up on both the plugin classpath and every stack module's
classpath, so it must be dependency-free apart from the Pulumi SDK).


### 4.2 Provider-agnostic DSL (D11)

The extension is Pulumi-shaped, not AWS-shaped. Everything provider-specific
lives behind `CloudProvider`:

```groovy
// examples/pacific-atoll/pulumi/build.gradle
plugins {
    id 'java'
    id 'archipelago.pulumi-stack'
}

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

dependencies { implementation project(':core:pulumi') }

pulumi {
    className   = 'com.archipelago.pacific.atoll.pulumi.PacificAtollStack'
    projectName = 'pacific-atoll'          // defaults to project.name
    stack       = 'dev'                    // -Pstack overrides
    cloud       = 'aws'                    // 'aws' | 'gcp' | 'azure'
    // unset => Pulumi Cloud backend (pulumi login / PULUMI_ACCESS_TOKEN).
    // set => self-managed backend, and PULUMI_CONFIG_PASSPHRASE becomes required.
    // stateBackend = 's3://archipelago-pulumi-state?region=us-east-1'
    // default: every project applying archipelago.docker-image under the root
    images = [ ':examples:pacific-atoll:atoll-spring-service' ]
}
```

```groovy
// SPI — build-plugin/.../plugins/pulumi/cloud/CloudProvider.groovy
interface CloudProvider {
    String id()                                   // 'aws'
    Map<String, String> stackConfig(Project p)    // e.g. ['aws:region': 'us-east-1']
    String stateBackend(Project p)                // default backend URL, or null
    String containerRegistry(Project p)           // '<acct>.dkr.ecr.<region>.amazonaws.com'
    String imageRef(Project p, String repo, String tag)
    String pluginName()                           // 'aws' (Pulumi provider plugin)
    String pluginVersion()                        // e.g. '7.6.0'
}
```

`AwsProvider` reads `archipelago.aws.account-id`, `.region`, `.profile` (D16)
and fails fast with a `GradleException` naming the missing property and the
`gradle.properties` line to add. `GcpProvider`/`AzureProvider` exist so the DSL,
the bean, and the task names are already provider-neutral; each throws
`UnsupportedOperationException("archipelago.pulumi-stack: provider 'gcp' is
planned; only 'aws' is implemented")` from `apply()`. Adding GCP later = one
provider class + `archipelago { gcp { project, region } }` + optional shared
components in `core/pulumi/.../components/`. **No `aws` token appears in the
extension, the bean, or the task names** — only in `AwsProvider` and in the
stack programs' `pulumi-aws` imports.

### 4.3 The bean and the interface (in `core/pulumi`)

```java
package com.archipelago.core.pulumi;

/** The stack program's contract. Mirrors omega's PulumiProject. */
public interface PulumiProject extends java.util.function.Consumer<com.pulumi.Context> {
    /** Injected by archipelago.pulumi-stack before accept(ctx) runs. Never null. */
    void setBean(PulumiGradleBean bean);
}
```

```java
package com.archipelago.core.pulumi;

/** Build facts handed from the Gradle build to the Pulumi program, by reference. */
public final class PulumiGradleBean {
    private final String cloud;                        // 'aws'
    private final String stack;                        // -Pstack
    private final String environment;                  // -Penv, nullable
    private final String gitBranch;
    private final String gitSha;
    private final Map<String, String> containerImages; // gradle path -> full image ref
    private final Map<String, String> artifactDirs;    // gradle path -> dir on disk
    private final Map<String, String> params;          // reserved; empty in v1
    private final Map<String, String> cloudConfig;     // provider addenda (acct/region/profile)

    /** Lookup by Gradle path; throws with the full key list when absent. */
    public String image(String gradlePath) { ... }
    public String artifactDir(String gradlePath) { ... }
    // accessors + Builder
}
```

Rationale per field: `containerImages` replaces omega's `dockerImages` (path keys
per D8); `artifactDirs` lets the stack upload each SPA's `dist-spa/` without
knowing the repo layout; `gitBranch`/`gitSha` let the stack tag resources and
match the image tag; `stack`/`environment` are the two knobs every program needs
and neither should be read from `System.getenv` inside the program. `params`
survives only as a reserved empty map so a future `requiredParams` feature
(omega's `-PgitPAT` flow) is additive rather than breaking (D13).


### 4.4 Runner surface (D10) and the task graph

omega's `PulumiRunner` is ~1,733 lines; roughly 60% of it is Shipwell-specific
(DB migration orchestration, ECS `run-task`, AWS-CLI subnet/SG/cluster
discovery, the hardcoded `omega-pulumi-state` backend). The port targets **~350
lines**:

Keep:
- `init(...)` / `initWithoutRefresh(...)` — `LocalWorkspace.createOrSelectStack`
  with `ProjectSettings(projectName, ProjectRuntimeName.JAVA)`, provider plugin
  install, and `stackConfig(...)` from `CloudProvider`.
- `invokePulumiUp / Preview / Destroy / Refresh / Cancel` — the SDK path (never
  raw CLI: `up` must run the inline program over `--exec-kind auto.inline`, per
  the long comment at `PulumiRunner.java:420-433`).
- `loadStackConfig(stack)` — parse `Pulumi.<stack>.yaml`, fall back to
  `Pulumi.TEMPLATE.yaml`, apply via `stack.setConfig(...)`; also mirror
  `-Penv` overrides. (The Automation API + a self-managed backend does not read
  stack YAML on its own; this is why omega carried it.)
- `listStacks`, `stackRm`, and `stack outputs` after `up`.
- `PulumiEventFormatter` **verbatim** — it reproduces the native tree output and
  has no Shipwell coupling. Best single unit to lift.
- A minimal `buildPulumiEnvironment()` (PATH augmentation for Homebrew /
  `~/.pulumi/bin` paths), because the Automation API still needs the `pulumi`
  CLI binary on disk.

Drop entirely: `runDatabaseMigrations`, `discoverNetworkConfigJava`,
`discoverAllMigrationTasksJava`, `getClusterArnForService`, `pulumiDataLoad`,
ECR image pre-validation (moves to §4.6), `enforceRequiredStackName`,
`preventRecursiveExecution` (moot — the plugin simply isn't applied to the root
project), and `PulumiResourceDiscovery` (its role was feeding data-load tasks;
revisit as a separate future plugin, not v1).

Tasks registered by `archipelago.pulumi-stack`:

| Task | Behavior |
|------|----------|
| `pulumiPreview` | `stack.preview()` with the event formatter |
| `pulumiUp` | `stack.up()`; prints outputs sorted by key |
| `pulumiDestroy` | `stack.destroy()` (optionally followed by `pulumiStackRm`) |
| `pulumiRefresh` | `stack.refresh()` |
| `pulumiCancel` | `stack.cancel()` |
| `pulumiStackRm` | `workspace.removeStack(stackName)` |
| `pulumiStackList` | prints `workspace.listStacks()` |

`pulumiUp` (and each other pulumi task) `dependsOn` a computed prerequisite set:
`classes` (compile the stack program) + `<image>:dockerPublishImage` for every
project in `pulumi.images` + `<artifact>:assemble` for every project whose
`dist-spa/` the bean exposes. That single dependency edge is what makes
"one command deploys the example" true.

Passphrase policy (D15): if `pulumi.stateBackend` is **unset** (Pulumi Cloud,
default secrets provider) no passphrase is needed. If it **is** set, require
`PULUMI_CONFIG_PASSPHRASE` from the environment and fail with an actionable
message; do **not** fetch it from Secrets Manager in v1, and do **not** reflect
into `java.lang.ProcessEnvironment` (unopened on JDK 16+, so it silently no-ops
on Java 21 today).

### 4.5 Image discovery by Gradle path (D8, D9)

```groovy
// PulumiStackPlugin — resolved lazily so plugin application order doesn't matter
private static List<Project> containerProjects(Project root) {
    root.subprojects.findAll { it.plugins.findPlugin(DockerImagePlugin) != null }
}
```

Bean construction (inside the task action, i.e. after prerequisites have run):

```groovy
def images = [:]
containerProjects(rootProject).each { p ->
    def repo = PublishUtils.determineEcrRepoName(p)          // 'pacific-atoll/atoll-spring-service'
    def tag  = "${GitSupport.getWorkingBranch(p)}-${GitSupport.getShortSha(p)}"
    images[p.path] = provider.imageRef(p, repo, tag)          // '<acct>.dkr.ecr.<region>.amazonaws.com/...'
}
```

`p.path` is `:examples:pacific-atoll:atoll-spring-service` — unique, unlike
omega's `p.name`, which would collide the moment a second island ships a
`spring-service`. Sanitise the branch half with `PublishUtils.sanitizeBranch`
(`/` → `-`) exactly as omega did. `artifactDirs` gets an entry for every
project whose `<projectDir>/dist-spa` exists at task time, keyed the same way.

Deliberate difference from omega: discovery is **read-only**. omega's
`determineEcrImageName` performed `EcrSupport.login` + `ensureRepository` for
every docker project as a side effect of bean construction, so even
`pulumiPreview` mutated ECR. Here, creating repositories and logging in belongs
to the publish task (§4.6), and the bean only computes strings.


### 4.6 `archipelago.publish-container-ecr` (the missing push half)

`archipelago.docker-image` builds and never pushes; ECR has no support anywhere
in `build-plugin` today. New plugin, deliberately dependency-free (shells out to
the `aws` CLI so the developer's SSO session / CI's assumed role both work —
the same rationale omega documented for its Secrets Manager fetch):

```groovy
// examples/pacific-atoll/atoll-spring-service/build.gradle
plugins {
    id 'archipelago.docker-image'
    id 'archipelago.publish-container-ecr'
}

containerPublish {
    // repository defaults to PublishUtils.determineEcrRepoName(project)
    // tag defaults to "<branch>-<sha>" via GitSupport
    // buildArgs, extraTags ('latest' for dev only) optional
}
```

| Task | Behavior |
|------|----------|
| `ecrEnsureRepository` | `aws ecr describe-repositories` → `create-repository` when absent; `scanOnPush=true`, `imageTagMutability=IMMUTABLE` |
| `dockerPublishImage` | `dockerPublishImage` dependsOn `dockerBuildImage` + `ecrEnsureRepository`; then `aws ecr get-login-password \| docker login --password-stdin`, `docker tag <local> <ecr>`, `docker push <ecr>`; prints the pushed reference at lifecycle level so the log is greppable |

Honours `-Parchipelago.docker.skip=true` (same contract as `DockerImagePlugin`).
`pulumi-stack` adds `dockerPublishImage` to the pulumi tasks' prerequisites, so
ordering is: build image → ensure repo → push → `pulumi up` consumes the URI.
Local image naming comes from `PublishUtils.determineLocalDockerImageName(p)`,
so the tag/push pair can never disagree with what `dockerBuildImage` produced.

### 4.7 Java 21 hazards to fix while porting (D15)

1. `clazz.newInstance()` (`ShipwellPulumiPlugin.groovy:1356`) is deprecated
   since Java 9 → `clazz.getDeclaredConstructor().newInstance()`.
2. `PulumiRunner.injectProcessEnvVar` reaches into
   `java.lang.ProcessEnvironment`'s private `m` field. That package is **not
   open** on JDK 16+, so on this machine's Java 21 it throws
   `InaccessibleObjectException`, gets swallowed by the `catch`, and the
   passphrase silently fails to reach CLI subprocesses. Replace with
   `LocalWorkspaceOptions.environmentVariables(...)` (which covers `pulumi up`
   in inline mode) and, if a raw CLI subprocess is ever needed, an explicit
   `ProcessBuilder.environment()` — never process-global reflection.
3. The inline gRPC program server runs inside the **Gradle daemon's** JVM
   (`org.gradle.jvmargs=-Xmx4g` in `gradle.properties`). If a provider plugin
   ever needs `--add-opens`, it must be added to the *daemon* args, not to the
   stack module's test JVM — note this in the plugin javadoc so nobody debugs it
   twice.

### 4.8 Per-provider adapters: what "AWS first, GCP/Azure later" costs

| Concern | v1 (AWS) | GCP equivalent | Azure equivalent |
|---------|----------|----------------|------------------|
| Registry | ECR | Artifact Registry | ACR |
| State backend | S3 (optional) or Pulumi Cloud | GCS or Pulumi Cloud | `azblob://` or Pulumi Cloud |
| Provider plugin | `aws` v7.x | `gcp` | `azure-native` |
| Auth used by the plugin | `archipelago.aws.profile` (CLI/SSO) | `GOOGLE_CREDENTIALS` / ADC | `ARM_*` env vars |

The provider only touches the four rows above plus `stackConfig()`; everything
else (bean, tasks, formatter, config loading) is provider-free by construction.

### 4.9 The composite-build wrinkle (and why D7 still works)

`settings.gradle` puts `includeBuild 'build-plugin'` under `pluginManagement`,
so `build-plugin` is an **independent build**. A plugin build cannot depend on a
project of the build that includes it (that would be a cycle), therefore
`build-plugin` cannot `implementation project(':core:pulumi')`.

Resolution: `build-plugin` consumes the **published** artifact.

```groovy
// build-plugin/build.gradle
repositories { mavenLocal(); /* + GitHub Packages as today */ }
dependencies {
    implementation "com.archipelago:archipelago-architecture-core-pulumi:${corePulumiVersion}"
}
```

Development loop: `./gradlew :core:pulumi:publishToMavenLocal` then rebuild the
plugin build (this is the workflow `build-plugin/README.md` §Development
already prescribes, just in the other direction).

Why the types still line up at runtime: `getEntryPoint` builds
`new URLClassLoader(urls, this.class.classLoader)` — **parent-first**. The stack
module's own `implementation project(':core:pulumi')` copy is therefore shadowed
inside that loader, and `setBean(bean)` sees the plugin's copy of
`PulumiGradleBean`. Consequences to document in the plugin javadoc:

- the bean must be on the **plugin** classpath (`implementation`, not
  `compileOnly`), otherwise `setBean` fails with a `NoClassDefFoundError`;
- the bean's public shape is a **binary contract between the plugin version and
  the stack module**: keep changes additive (add fields/methods, never remove or
  reorder `Builder` methods) and pin `corePulumiVersion` in
  `build-plugin/gradle.properties` so a stack cannot silently compile against a
  different bean shape than the plugin injects.


## 5. AWS target architecture (us-east-1, Option A)

### 5.1 Stack decomposition (D14)

Two Pulumi projects, two stacks each (`dev`, later `prod`). **The atoll stack is
the platform layer** — there is no separate `platform` stack. The atoll may
assume it is the only atoll in the account, so it owns every shared element;
islands attach to it and own only their own resources plus their own data.

```
pacific-atoll project (stack: dev)          seashell-island project (stack: dev)
├── Route53 + ACM                           ├── StackReference("pacific-atoll/dev")
├── VPC (2 AZ: public + private, 1 NAT)     ├── Target group  (port 8080, /seashell/actuator/health)
├── ECS Fargate cluster                     ├── Listener rule (priority 100: /seashell/api/*)
├── ALB  (HTTPS:443, CloudFront-only SG)    ├── ECS task def + service (private subnets)
├── S3: atoll SPA, seashell SPA             ├── RDS PostgreSQL (db.t4g.micro, single AZ)
├── CloudFront (all behaviors)              ├── Secrets Manager: DB creds
├── CloudFront Function (SPA fallback)      ├── S3 objects for seashell dist-spa → atoll bucket
├── Atoll BFF ECS service + TG (port 8090)  └── CloudWatch log group
└── CloudWatch log groups
```

Ownership rule that keeps it acyclic: **the atoll creates the bucket, the island
writes objects into it**. The island's stack reads the bucket name from the
`StackReference`, so there is one direction of dependency and no cross-stack
chicken-and-egg.

Stack exports from `pacific-atoll` (consumed by `StackReference`):

`vpcId`, `privateSubnetIds`, `publicSubnetIds`, `clusterName`, `httpsListenerArn`,
`albSecurityGroupId`, `atollSpaBucket`, `spaBucketForIsland` (a map keyed by
island id, e.g. `seashellIsland`), `distributionDomain`, `hostedZoneId`.

Not exported: the island's target group, listener rule, service, and database —
the island creates those itself. The atoll exports only what an island cannot
safely create (network, edge, shared buckets).

```java
// examples/seashell-island/pulumi/src/main/java/.../SeashellIslandStack.java
var atoll = new StackReference("pacific-atoll/dev");
var subnets = atoll.requireOutput("privateSubnetIds").applyValue(List.class::cast);
var cluster = atoll.requireOutput("clusterName").applyValue(String.class::cast);
var listenerArn = atoll.requireOutput("httpsListenerArn").applyValue(String.class::cast);
```

### 5.2 Resource inventory (atoll stack)

| Resource | Setting (dev) | Notes |
|----------|---------------|-------|
| VPC | `10.42.0.0/16` | 2 AZs (`us-east-1a/1b`), 2 private + 2 public subnets |
| NAT | **one**, in `us-east-1a` | dev cost; prod = one per AZ |
| ALB | internet-facing, HTTPS only | SG ingress 443 **only from the CloudFront origin-facing managed prefix list**; plus a mandatory custom header check (`X-Archipelago-Origin`) in the listener rules' conditions |
| ACM | `app.<domain>` (+ `*.<domain>` if islands get subdomains later) | must live in `us-east-1` for CloudFront (D3) |
| Route53 | existing hosted zone lookup by name | `app.<domain>` A/AAAA alias → CloudFront |
| CloudFront | one distribution, default + six ordered behaviors (§5.3) | `redirect-to-https`, IPv6, HTTP/2+3, access logging to a dedicated log bucket |
| S3 | `atoll-spa-<account>-<region>`, `seashell-spa-<account>-<region>` | private, BPA on, SSE-S3, no public access; CloudFront OAC only |
| CloudFront Function | `spa-router` | viewer-request, §5.4 |
| ECS cluster | `pacific-atoll-<stack>` | Container Insights off (dev) |
| Atoll BFF service | 0.25 vCPU / 0.5 GB, 1 task, port 8090 | health check `GET /api/auth/me` → expect 401 (proves the app is up without a token) |
| RDS (island stack) | `db.t4g.micro`, 20 GB gp3, single-AZ, `postgres 16` | deletion protection **off** in dev, `dev` skip-final-snapshot; prod flips both |
| Secrets | `pacific-atoll/<stack>/google-client-id` (plain, non-secret), `seashell-island/<stack>/db` (managed) | DB URL assembled in the island stack from the RDS endpoint |

### 5.3 CloudFront behaviors — a 1:1 map of `nginx.conf`

| Path pattern | nginx today (`dev-proxy/nginx.conf`) | AWS |
|---|---|---|
| `/` (default) | `root /srv/atoll; try_files $uri /index.html; no-cache` | Origin: atoll SPA bucket via OAC. Viewer-request function rewrites extension-less paths to `/index.html`. Cache policy `CachingDisabled` for HTML, `CachingOptimized` for `/assets/*` |
| `/assets/*` | immutable, missing file = real 404 | Same origin; **no** function rewrite; `CachingOptimized`, TTL 1 year immutable |
| `/api/*` | `proxy_pass :8090` | Origin: atoll ALB + TG 8090, `AllowedMethods=ALL`, cache policy `CachingDisabled`, origin-request policy `AllViewerExceptHostHeader` (forwards `Authorization`, `Cookie`) |
| `/seashell` | `return 301 /seashell/` | Viewer-request function returns a 301 to `/seashell/` |
| `/seashell/` | `root /srv/seashell-root; try_files $uri /seashell/index.html` | Origin: seashell SPA bucket via OAC + function fallback to `/seashell/index.html` |
| `/seashell/assets/*` | immutable, real 404 | Same origin, no rewrite, immutable caching |
| `/seashell/api/*` | `proxy_pass :8080`, **no rewrite** (BFF owns `context-path: /seashell`) | Origin: seashell ALB + island TG 8080; path forwarded unchanged |

Two details that must not be lost in translation:

1. **Ordering.** CloudFront evaluates behaviors longest-pattern-first, matching
   nginx's longest-prefix rule. So `/seashell/api/*` beats `/seashell/*` and
   `/seashell/assets/*` beats `/seashell/*` without any explicit priority.
2. **`/api/*` is the atoll; `/seashell/api/*` is the island.** Getting these
   backwards silently 404s every island request, because the island BFF's
   controller paths are `/api/**` *inside* the `/seashell` context path. The
   verification step in M4 curls both.


### 5.4 SPA hosting: S3 + OAC + a CloudFront Function

nginx's `try_files $uri /index.html` cannot be expressed with CloudFront's
**custom error responses**, because those are per-distribution, not per-behavior
— a 404 from `/seashell/assets/*` would be rewritten into the atoll's
`index.html`, which is exactly the bug the "missing asset is a real 404" rule
exists to prevent. The per-behavior mechanism is a viewer-request function.

```javascript
// cloudfront/spa-router.js — attached to the two SPA behaviors only
function handler(event) {
  var req = event.request;
  var uri = req.uri;
  if (uri.endsWith('/')) { req.uri = uri + 'index.html'; return req; }
  var last = uri.substring(uri.lastIndexOf('/') + 1);
  if (last.indexOf('.') === -1) {
    // BrowserRouter deep link: /seashell/beaches/42 -> /seashell/index.html
    req.uri = uri.substring(0, uri.lastIndexOf('/') + 1) + 'index.html';
  }
  return req;
}
```

Property notes:
- `defaultRootObject` stays **unset**; the function maps `/` → `/index.html`, so
  there is exactly one mechanism.
- The function is not attached to `/assets/*` or `/seashell/assets/*`, which is
  what preserves real 404s for missing hashed bundles.
- HTML objects are uploaded with `Cache-Control: no-cache` (mirroring nginx's
  `add_header Cache-Control "no-cache"`), hashed assets with
  `public, max-age=31536000, immutable`. The stack sets `contentType` and
  `cacheControl` per object while walking `bean.artifactDir(...)`.

```java
// upload sketch (atoll stack) — pulumi-aws v7 with plain BucketObjects
try (var files = Files.walk(Path.of(bean.artifactDir(":examples:pacific-atoll:atoll-react-ui")))) {
    files.filter(Files::isRegularFile).forEach(f -> {
        var rel = root.relativize(f).toString();
        var opts = new BucketObjectArgs.Builder()
            .bucket(spaBucket.bucket())
            .key(rel)
            .source(new FileAsset(f.toString()))
            .contentType(contentTypeFor(rel))
            .cacheControl(rel.endsWith("index.html")
                ? "no-cache" : "public, max-age=31536000, immutable")
            .build();
        new BucketObject("spa-" + rel, opts, pulumiChildOpts);
    });
}
```

`sync`-style deletion of stale hashed assets is a v2 nice-to-have (needs
`aws s3 sync --delete` or a tracked-manifest approach in the program). Call it
out in OQ3 rather than pretend a `BucketObject` walk is a sync.

### 5.5 Data layer (seashell-island stack only)

- RDS PostgreSQL 16 in the **private** subnets; SG allows 5432 **only** from the
  island ECS service's SG.
- Credentials generated in the stack and stored as a Secrets Manager secret;
  the task definition's `secrets` block maps
  `POSTGRES_URL`/`POSTGRES_USER`/`POSTGRES_PASSWORD` to the secret JSON keys —
  matching the exact env names `examples/seashell-island/spring-service/src/main/resources/application.yml`
  reads, so **no application code changes**.
- `server.servlet.context-path: /seashell` and `server.port: 8080` are already
  production-shaped; the island stack only has to point a TG at 8080 and
  forward a real container port.
- Flyway runs at boot (`spring.flyway.enabled: true`), so no migration task is
  needed in the deploy path — which is another reason D10 drops omega's
  migration orchestration.
- The atoll BFF is non-data-owning (per `examples/pacific-atoll/README.md`), so
  the atoll stack provisions **no** database.


## 6. Build wiring

### 6.1 Container images vs static hosting (D4 clarification)

Four deployables, two artefacts kinds:

| Deployable | Artefact | Why |
|---|---|---|
| atoll BFF (`atoll-spring-service`) | ECR image, Fargate service on 8090 | It is a JVM process |
| seashell BFF (`seashell-island/spring-service`) | ECR image, Fargate service on 8080 | Same |
| atoll SPA (`atoll-react-ui`) | `dist-spa/` → S3 + CloudFront OAC | Static bundle; nginx served it as files locally. A container would add a nginx image, a task, and an ALB target for zero benefit |
| seashell SPA (`seashell-island/react-ui`) | `dist-spa/` → S3 + CloudFront OAC | Same |

So **two Dockerfiles**, not four. If you want SPA-in-container instead (e.g. to
keep a per-island nginx), the only change is: add a `nginx:alpine` Dockerfile
copying `dist-spa/`, apply `archipelago.docker-image` +
`archipelago.publish-container-ecr`, and point the SPA behaviors at a TG
instead of an S3 origin. The rest of this plan is unaffected.

New Dockerfiles — single-stage, because the jar is built by Gradle (context =
module dir, matching `DockerImagePlugin`'s default):

```dockerfile
# examples/pacific-atoll/atoll-spring-service/Dockerfile
# Jar built on the host: dockerBuildImage dependsOn bootJar.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY build/libs/*.jar app.jar
EXPOSE 8090
ENTRYPOINT ["java","-jar","/app/app.jar"]
```

```groovy
// examples/pacific-atoll/atoll-spring-service/build.gradle (additions)
dockerImage { buildContext = project.projectDir }   // default; set explicitly to document it
tasks.named('dockerBuildImage') { dependsOn 'bootJar' }
```

Deliberate choice: the jar is built by Gradle, never by Docker, so the image
step stays a `COPY` and the module's `.gitignore`d `build/libs` is the only
contract. The alternative (multi-stage, `buildContext = rootProject.projectDir`,
`COPY . .` + `./gradlew bootJar` inside the image) would work but drags the whole
repo into the context with no `.dockerignore` in place today; M2 keeps it as the
fallback if the host-built jar proves fragile in CI.

### 6.2 SPA base paths

- atoll: default Vite `base: '/'` → served at `/`, assets at `/assets/*`. ✔
  matches the default behavior; objects sit at the bucket root.
- seashell: `base: '/seashell/'` (`examples/seashell-island/react-ui/vite.config.ts`)
  → emits `index.html` plus `assets/*` that reference `/seashell/assets/*`. The
  island therefore uploads its bundle **under the `seashell/` key prefix**, which
  makes the URL path, the object key, and the CloudFront function's rewrite
  target (`/seashell/index.html`) all agree with no origin path and no rewrite.

The prefix the island uses is its own `pathPrefix` from the atoll's registry
(`atoll.islands[0].pathPrefix: /seashell` in
`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`).
Two sources of truth for one string is a footgun, so the island stack reads
`pathPrefix` from `Pulumi.<stack>.yaml` and M4 asserts the two agree.

### 6.3 Configuration matrix

| Where | Key | Value in dev | Source |
|---|---|---|---|
| `gradle.properties` | `archipelago.aws.account-id` / `.region` / `.profile` | `1234…` / `us-east-1` / SSO profile | D16 |
| `Pulumi.dev.yaml` (atoll) | `domain`, `hostedZoneName`, `googleClientId` | `archipelago-architecture.com` etc. | stack config (D13) |
| `Pulumi.dev.yaml` (atoll) | `atollBff.desiredCount`, `cpu`, `memory` | `1`, `256`, `512` | stack config |
| `Pulumi.dev.yaml` (island) | `rds.instanceClass`, `rds.allocatedStorage` | `db.t4g.micro`, `20` | stack config |
| ECS task env (atoll BFF) | `ATOLL_ISLANDS_0_BASEURL` | `https://app.<domain>/seashell/` | island registry; must be the **public** URL or the iframe `src` and `allowedOrigins` are wrong |
| ECS task env (atoll BFF) | `ARCHIPELAGO_SECURITY_GOOGLE_CLIENTID` | same client id as stack config | relaxed binding for `archipelago.security.google.client-id` |
| ECS task secret (island) | `POSTGRES_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | from Secrets Manager | §5.5 |
| Google console (manual) | Authorized JS origin + redirect URI | `https://app.<domain>` | outside Pulumi — M5 checklist item |

The atoll's `atoll.islands[0].baseUrl` lives in the **island's** public URL,
which creates a small ordering wrinkle: the atoll BFF needs the final domain
before the island exists. Because the domain is deterministic
(`app.<domain>` + `/seashell/`), the atoll stack can be deployed first with that
value and the island second — no circular dependency, just an ordering note in
M3/M4.


## 7. Milestones and verification

Each milestone is independently verifiable and independently revertible. Stop
for review after each (per `AGENTS.md` §5 "acting on steps defined in a markdown
file").

### M0 — Prerequisites (no repo changes)

1. Install the CLIs (neither is on this machine today): `brew install pulumi
   awscli` (or the `curl -fsSL https://get.pulumi.com | sh` installer).
2. Configure the AWS profile that `archipelago.aws.profile` will name, e.g.
   `aws configure sso` → `aws sso login --profile <p>`.
3. Decide the backend (OQ2): Pulumi Cloud (`pulumi login`) or self-managed
   (`aws s3 mb s3://archipelago-pulumi-state && pulumi login
   s3://archipelago-pulumi-state?region=us-east-1&profile=<p>`).
4. Confirm a Route53 hosted zone exists for the apex domain.

**Verify:** `pulumi version` (≥ 3.100), `aws sts get-caller-identity --profile
<p>` returns the intended account, `aws route53 list-hosted-zones --query
"HostedZones[?Name=='<domain>.']"` returns one zone.

### M1 — Plugin port + a smoke stack

Deliver §4.1–§4.4 plus a throwaway `examples/pulumi-smoke` module whose program
creates one S3 bucket named `smoke-<stack>-<gitSha>` and logs
`bean.gitBranch()`, `bean.stack()`, and `bean.image(...)` keys. The smoke stack
is deliberately **not** production code; it proves in-process bean injection, the
event formatter, and the task graph before any AWS resource exists.

**Verify:** `./gradlew :examples:pulumi-smoke:pulumiPreview -Pstack=dev` prints
the formatted tree and "1 to create"; `pulumiUp` then `aws s3 ls | grep
smoke-dev`; `pulumiDestroy`; `pulumiStackList`; no
`InaccessibleObjectException` and no `--add-opens` needed on Java 21.0.9.

### M2 — ECR publish path

Deliver §4.6, the two Dockerfiles, and `archipelago.docker-image` +
`archipelago.publish-container-ecr` on both BFF modules.

**Verify:** `./gradlew :examples:pacific-atoll:atoll-spring-service:dockerPublishImage
-Parchipelago.aws.profile=<p>`; `aws ecr describe-images --repository-name
pacific-atoll/atoll-spring-service --query 'imageDetails[0].imageTags'`;
`docker run -p 8090:8090 <ref>` then
`curl -s -o /dev/null -w '%{http_code}' localhost:8090/api/auth/me` → `401`
(app up, gate working).

### M3 — Atoll stack: network, edge, both SPAs, atoll BFF

Deliver §5.1 (atoll side), §5.2, §5.3, §5.4, and the seashell SPA upload path
(bucket + objects only; the island stack lands in M4).

**Verify:**
```
curl -sI https://app.<domain>/                       # 200, text/html
curl -sI https://app.<domain>/assets/<hashed>.js     # 200, immutable cache header
curl -sI https://app.<domain>/some/deep/link         # 200, text/html (function fallback)
curl -s  https://app.<domain>/api/auth/me -o /dev/null -w '%{http_code}\n'   # 401
curl -sI https://<alb-dns>                           # 403 (CloudFront-only SG + header check)
curl -sI https://app.<domain>/seashell/assets/nope.js # 404, NOT html
```


### M4 — Seashell-island stack

Deliver `examples/seashell-island/pulumi` (§5.1 island side, §5.5): StackReference,
TG 8080, listener rule priority 100 on `/seashell/api/*`, ECS service, RDS,
Secrets Manager, Flyway-at-boot.

**Verify:**
```
curl -s  https://app.<domain>/seashell/api/v3/api-docs | head -c 200   # JSON
curl -sI https://app.<domain>/seashell/            # 200, text/html
curl -sI https://app.<domain>/seashell             # 301 -> /seashell/
curl -sI https://app.<domain>/seashell/api/nope    # 404 JSON from the BFF, not html
aws ecs execute-command ... --command "psql \$POSTGRES_URL -c '\dt'"  # beach/sea_shell tables
```

### M5 — Authentication and the atoll registry

- Google Cloud Console: add `https://app.<domain>` as an authorized JavaScript
  origin and redirect URI (manual, cannot be done from Pulumi).
- Atoll BFF task env: `ARCHIPELAGO_SECURITY_GOOGLE_CLIENTID`,
  `ATOLL_ISLANDS_0_BASEURL=https://app.<domain>/seashell/`.

**Verify:** `curl -H "Authorization: Bearer $TOKEN"
https://app.<domain>/api/atoll/remotes` → the manifest with the seashell
`baseUrl`; browser: sign in, the island iframe mounts, the bearer handshake
completes (the same end state as
`dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md`,
but over HTTPS at a real domain).

### M6 — Hardening pass

SG lockdown re-checked, no secret literals in task definitions, log retention
14 days, ECS deployment circuit breaker + rollback, CloudFront access logging,
AWS Budget alarm, `./gradlew :examples:pacific-atoll:pulumi:pulumiRefresh`
reports no drift, and one `destroy`/`up` cycle from empty.

### M7 — Docs and ADR

- `examples/README.md`: replace "Examples are **not** deployed anywhere" with the
  IaC-is-part-of-the-example statement (D5) — AWS first, GCP/Azure planned.
- `documentation/architecture/patterns.md:38-39`: the plugin table now matches
  the source (`pulumi-lib` = library, `pulumi-stack` = lifecycle,
  `publish-container-ecr` = image publishing) — resolves the conflict found in
  §3.
- `core/pulumi/README.md`: new (the module has none today) — module purpose,
  bean/interface contract, "additive-only" binary-compat rule from §4.9.
- `examples/pacific-atoll/dev-proxy/README.md`: one line that nginx.conf mirrors
  the AWS behavior table in §5.3.
- `dev-log/iac/README.md`: append this session to the chronology.

## 8. Risks

| # | Risk | Mitigation |
|---|------|------------|
| R1 | **Composite-build type sharing** (§4.9): `build-plugin` can only see `core/pulumi` as a published artifact | `publishToMavenLocal` dev loop; `implementation` (not `compileOnly`) so parent-first delegation holds; additive-only bean changes |
| R2 | Pulumi + AWS CLIs are absent on this machine | M0, before any code |
| R3 | Google OAuth rejects the new origin / redirect URI | M5 checklist; the local flow already proved the shape via mkcert at `dev.archipelago-architecture.com` |
| R4 | `BASEURL`-driven `allowedOrigins` derived from `/api/atoll/remotes`: a wrong (internal ALB) URL silently breaks the postMessage handshake | Always the **public** CloudFront URL; M5 asserts it |
| R5 | CloudFront cannot do per-behavior HTML fallbacks via error responses | CloudFront Function (§5.4) attached to SPA behaviors only |
| R6 | `/api/*` vs `/seashell/api/*` mix-up | Both curled in M3/M4; path table in §5.3 copied from nginx.conf |
| R7 | Stale hashed assets accumulate in S3 | Accepted for v1; OQ3 |
| R8 | `pulumi-aws` v7 API drift vs. the v6 examples read from omega | Pin exactly; M1 smoke stack validates the SDK surface before M3 |
| R9 | Cost surprise (NAT, RDS, CloudFront egress) | Single NAT, `db.t4g.micro` single-AZ, 14-day log retention, budget alarm at M6 |
| R10 | The atoll stack owns shared resources, so `pulumiDestroy` on it takes the whole edge down | Documented ordering: destroy islands first, then the atoll; `prod` gets deletion protection on RDS + the buckets |


## 9. Open questions (need your call before M1)

- **OQ1 — Plugin id naming.** Two docs already claim the ids: source says
  `archipelago.pulumi` = library, `patterns.md` says `archipelago.pulumi` =
  lifecycle. Proposal: `pulumi-lib` (library) + `pulumi-stack` (lifecycle) +
  `pulumi` kept as a deprecated alias until M7. Alternative: keep `pulumi` for
  the library and add `pulumi-stack` only. Either way one doc must be edited.
- **OQ2 — State backend default.** Proposal: default to Pulumi Cloud (zero setup,
  free tier, secret encryption included, no passphrase); `stateBackend` opt-in
  for self-managed. Confirm — self-managed S3 needs a bucket, a `profile=` in
  the URL, and a passphrase policy (§4.4), which is the friction omega carried.
- **OQ3 — Stale asset cleanup.** v1 uploads without deleting. Want `--delete`
  semantics (tracked-object manifest in the program, or a `aws s3 sync`
  post-step in a `pulumiAfterUp` task) in v1 or v2?
- **OQ4 — Island SPA bucket ownership.** §5.1 says the atoll creates the bucket
  (`spaBucketForIsland`) and the island writes objects into it. Confirm that
  split (vs. each island creating its own bucket and the atoll resolving it
  through a `StackReference` in the other direction, which needs the island
  deployed first).
- **OQ5 — `prod` stack shape.** §5.2 is dev-shaped (single NAT, single-AZ RDS,
  deletion protection off, 1 task). Prod values are a data-only diff in
  `Pulumi.prod.yaml`; confirm that is enough for now, or whether prod should get
  its own milestone.

## 10. Recommended next steps

1. Answer OQ1–OQ5 (or accept the proposals as written).
2. Start M0 (CLI install + backend decision) — nothing else can be verified
   without it.
3. Then M1 (plugin port + smoke stack) in a new Act-mode session, with the
   dev-log appended between milestones as usual.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | New. Full AWS deployment + plugin-port plan (decisions D1–D16, §4 port design, §5 AWS architecture, §6 build wiring, §7 milestones M0–M7, §8 risks, §9 open questions). Planning only — no code, build, or config changes. |
| `dev-log/iac/README.md` | 2026-12-02 | New subfolder index + chronology. |
| `dev-log/README.md` | 2026-12-02 | Added the `iac/` bullet to §Subfolders. |

