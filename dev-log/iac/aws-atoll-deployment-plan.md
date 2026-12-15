# AWS deployment plan — pacific-atoll + seashell-island (Pulumi)

**Status:** rev 20. M0–M1 are **executed** (see
`dev-log/iac/aws-atoll-deployment-execution.md`), **M1.5** (operator bootstrap
scripts), **M2** (ECR publish path) and **M3** (environment stack) are **done**;
M4–M10 are pending. The plugin family in §4 exists, both BFFs publish images, and
one `dev` environment stack deploys; no atoll or island stack does yet.
**Rev 20 (D52–D54):** the environment name is a **required** input for every
atoll and island stack run (no `dev` default), and the environment reference,
hostname label, SSM prefix and task-role lookup all derive from it — asserted in
the build and again at preview time.
**Rev 19 vocabulary:** the middle tier is an **environment**, not a "platform"
(D46) — the model is account → environment → stack, canonical in
`documentation/architecture/deployment-levels.md`. The rename is applied
throughout; the only literal "platform" strings left are historical: change-log
rows, D14 (superseded), and the `archipelago:platform` tag the MP8 zone already
carries in AWS.
**Date:** 2026-12-02
**Scope:** (a) how to port omega-build's `ShipwellPulumi` plugin into a
first-class `archipelago.pulumi*` plugin family that feeds Gradle build facts
into the Pulumi program, (b) the concrete AWS target architecture for
deploying `examples/pacific-atoll` with `examples/seashell-island` mounted,
(c) the requirement that the atoll and every island stay independently
deployable (§5.6, goal 2), and (d) the cross-provider configuration and secrets
SPI at runtime (§6, goal 3).

## 1. Goal and non-goals

**Goal 1 — one command.** One command —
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

**Goal 2 — independent deployability.** The environment, every atoll and every
island must be deployable **individually and as a whole, into any AWS account**,
without editing code:

| Operation | Command | Requires |
|---|---|---|
| environment only | `:examples:environment:pulumi:pulumiUp -Pstack=<env>` | nothing (first run in a new account: NS delegation at the registrar, MP9) |
| atoll only | `:examples:pacific-atoll:pulumi:pulumiUp` | the environment stack (reads its outputs) |
| one island only | `:examples:seashell-island:pulumi:pulumiUp` | an already-deployed atoll stack (reads its outputs) |
| whole account | one root aggregator task (§5.6) | nothing |
| update one island | that island's `pulumiUp` | no atoll deploy |
| destroy one island | that island's `pulumiDestroy` | atoll must survive; siblings untouched |
| everything | aggregator destroy, islands → atolls → environment | nothing |

Each project keeps its own Pulumi project + stack, so no island's lifecycle
operation can mutate the atoll's or a sibling's state. This is the deployment
expression of the framework's *most important* value — "if a group of business
functions cannot be developed, branched, tested, deployed, and operated
independently … then it is not a modular design"
(`documentation/architecture/fundamentals.md` §"Framework values"). §5.6 states
the ownership rules, the residual couplings, and what has to change in §5
because of this goal.

**Goal 4 — a reusable environment tier** (account → environment → stack, D46).
Environment-level services are not atoll-specific, and one environment will host
several atolls and several versions of the same atoll. So network, cluster,
key/secret store, DNS sub-zones, certificates and task roles live in their own
**environment** stack, built from a provider-agnostic library in
`core/pulumi/environment` + `core/pulumi/environment/<provider>` — the same
aggregator/sibling shape as `core/spring/authentication` and `core/spring/configuration`,
mirrored into the IaC tier (D22–D24, renamed by D46/D47). §5.7 is the resource
split, §4.10 the library. A second atoll, or a second version of pacific-atoll,
reuses the same environment deployment and differs only in stack config.

**Goal 3 — cross-provider configuration and secrets.** Runtime configuration and
secret *reading* gets the same provider-agnostic treatment as the IaC layer: one
SPI in `core/spring/configuration`, provider implementations as siblings
(`core/spring/configuration/aws` first; `gcp`, `azure` later), so a BFF never
imports a cloud SDK and switching clouds is a dependency swap. The IaC half
already has the seam (`CloudProvider`, §4.2); §6 extends it with `config()` /
`secrets()` so Pulumi stacks *write* what the runtime SPI *reads*, under one
namespace convention. §6 has the module layout, the SPI, the Spring attach
point, and the AWS implementation.

**Non-goals for v1.** Multi-region (one environment stack per (account, env) **and
region**); **multi-account fan-out from one stack** (the goal is that the same
stack set deploys into *any single* account, not that one deploy spans accounts);
GCP/Azure *implementations* (extension points only — §4.2, §4.10); CI workflows,
WAF, autoscaling tuning, blue/green *orchestration* (side-by-side atoll stacks are
a config exercise on one environment — §5.7.4 — but nothing here automates the
cutover), DB migrations on deploy (omega does this; dropped per D10),
zero-downtime guarantees, cost optimisation beyond "don't put a NAT gateway in
every AZ".

## 2. Decisions locked in this session

| # | Decision | Value |
|---|----------|-------|
| D1 | Dev-log location | `dev-log/iac/` (this folder) |
| D2 | AWS shape | Option A — ECS Fargate + ALB + CloudFront + RDS |
| D3 | Region | ~~`us-east-1` for everything~~ — **amended rev 4 (D26):** deploy region `us-east-2`; only the CloudFront certificate lives in `us-east-1` |
| D4 | Images | Real ECR images; no docker-compose shortcut. SPAs are served from S3 + CloudFront OAC, not containers (§7.1) |
| D5 | Example docs | `examples/README.md` amended so IaC is part of the example (multiple clouds eventually, AWS first) — M10 |
| D6 | Sketches | Concrete Java/Pulumi code sketches appear in this document |
| D7 | Type ownership | `PulumiGradleBean` + `PulumiProject` live in `core/pulumi`; `build-plugin` links to them **reflectively** (no published-artifact dependency — fresh-clone safe, D31) (§4.9) |
| D8 | Image map keys | Gradle project paths (`:examples:pacific-atoll:atoll-spring-service`) — unique across islands |
| D9 | Image discovery | Every project applying `archipelago.docker-image` (not omega's `oPublishDocker`) |
| D10 | Runner scope | Trimmed MVP: no DB migrations, no ECS task discovery |
| D11 | Cloud extensibility | Provider-agnostic Pulumi DSL with per-provider extensions; AWS first |
| D12 | Provider version | `pulumi-aws` v7.x |
| D13 | Bean vs stack config | Bean = build facts; stack YAML = environment shape; no `requiredParams` in v1 |
| D14 | Stack decomposition | ~~The **atoll stack owns the shared AWS elements**; island stacks reference it. No separate `platform` stack~~ — **superseded by D22** (rev 3: the account-level tier gets its own stack) |
| D15 | Java 21 hazards | Replace the `ProcessEnvironment` reflection hack; `getDeclaredConstructor().newInstance()` |
| D16 | AWS property names | `archipelago.aws.profile`, `archipelago.aws.region` — both **optional** (env-first); `archipelago.aws.account-id` is an **optional assertion**, never a source of truth (D30) |
| D17 | Independent deployability | Atoll and each island deploy/destroy independently; whole-account via a root aggregator task. Per-project Pulumi state; islands only ever `read` atoll outputs (§5.6) |
| D18 | Edge wiring ownership | The atoll stack generates every CloudFront behavior from its `islands` config map. Adding an island = one additive atoll `pulumiUp`; updating an island = no atoll deploy |
| D19 | Runtime config SPI | `core/spring/configuration` (aggregator: SPI + Spring attach) + `core/spring/configuration/<provider>` impls; AWS first (SSM Parameter Store + Secrets Manager) (§6) |
| D20 | Config namespace | `/archipelago/<env>/<atoll-id>/<stack>/<island-id>/<spring.property.key>` (the `<env>` level was added by rev 19/D46) — written by Pulumi, read by the SPI, `/` → `.` mapped onto real Spring keys so no app code changes (§6.2) |
| D21 | Secrets mechanism split | Container env secrets stay in the ECS task definition `secrets` block; SSM carries Spring-shaped config; the SPI's `SecretSource` is only for values Spring must resolve in place (§6.7) |
| D22 | Environment stack (**renamed by D46**) | Third tier: one **environment** stack per (account, env) owns VPC + IGW + NAT, the ECS cluster, the KMS key pair, the SSM root and one runtime task role. It is **atoll-agnostic** — no atoll, island or stack is named there; each atoll carves its own subnets inside the shared VPC and the atoll **re-exports** environment values so islands still read only the atoll (§5.1, §5.7) |
| D23 | Environment as a core library (**renamed by D47**) | `core/pulumi/environment` (specs + `Environment`/`EnvironmentFactory` via `ServiceLoader`) + `core/pulumi/environment/<provider>`; `examples/environment/pulumi` is a thin program, not the implementation (§4.10) |
| D24 | Multiple atolls per account | Atoll *identity* = `archipelago.atoll.id` (drives the SSM namespace and every AWS name); atoll *instance* = the stack name, which is free-form (D50). N atolls or N versions share one environment stack and differ only in `Pulumi.<stack>.yaml` (§5.7.4) |
| D25 | Zone lifecycle | The environment owns the zone **declaration**: look it up by name, create only when `hostedZone.create=true` (`protect: true`, exports `hostedZoneNameServers`), and issue certificates only once `hostedZone.delegated=true`. Registrar NS delegation stays manual (runbook MP9) |
| D26 | Region + certificates | Deploy region `us-east-2`. CloudFront requires its certificate in `us-east-1`, and an ALB can only attach a certificate from its own region, so there are **two** wildcard certs — `wildcardCertArn` (`us-east-1`, CloudFront) and `regionalCertArn` (`us-east-2`, ALB listener) — created through one `us-east-1` provider alias. A deployment in any other region needs a third cert (R18) |
| D27 | State backend | Self-managed S3: `s3://archipelago-pulumi-state-<account>-<env>?region=us-east-2&profile=ArchipelagoAdmin`, **no locking** → single writer (R19). Bootstrap is manual (runbook MP5); MP6 is the `pulumiLogin` task. Secrets provider is `awskms` (D32), bucket + key per environment (D33) — ~~`passphrase`~~ superseded |
| D28 | AWS profile | `ArchipelagoAdmin`, an alias over the existing `archipelago-admin` SSO session (account `273397486240`, `AdministratorAccess`, `us-east-2`). The root `aws login` session is never used |
| D29 | Plugin ids (OQ1) | `archipelago.pulumi-lib` (library: `core/pulumi`, `core/pulumi/environment`, `…/<provider>`) + `archipelago.pulumi-stack` (lifecycle: `examples/<tier>/pulumi`), with `archipelago.pulumi` kept as a deprecated alias to `pulumi-lib` until M10. This is what §4 already assumes; the doc edits (`documentation/architecture/patterns.md`, `fundamentals.md`) land at M10 |
| D30 | No committed identity | **Nothing account- or credential-shaped is checked in.** Account id, region and profile are *derived* inside the task action from the ambient toolchain (`aws sts get-caller-identity` → `aws configure get`), never at configuration time. `archipelago.aws.account-id` survives only as an **optional assertion**; a mismatch fails the build. Any task that touches AWS refuses a `:root`/`login_session` caller. Rationale: a second operator must clone and deploy without editing a file or guessing a value (§4.2, §7.3) |
| D31 | Plugin↔contract linkage | `build-plugin` builds `PulumiGradleBean` **reflectively** inside the program's `URLClassLoader` instead of depending on the published `core/pulumi` artifact. Supersedes the rev-4 publish-to-`mavenLocal` dev loop: a fresh clone builds with no prior publish step (§4.9) |
| D32 | Secrets provider | **`awskms`** (KMS), not `passphrase`: `awskms://alias/archipelago/pulumi-state-<env>?region=<region>`. No shared human-held secret — each operator's SSO role is authorized by the key policy (mirrors §5.7.3's `kms:ViaService` delegation). Supersedes the rev-6 `archipelago.pulumi.passphrase` property, the `PULUMI_CONFIG_PASSPHRASE` injection, and the passphrase half of `pulumiLogin` (§4.4) |
| D33 | State isolation per environment | State bucket **and** KMS alias are **per environment** (`archipelago-pulumi-state-<account>-<env>` / `alias/archipelago/pulumi-state-<env>`), derived from the environment label (`-Penv` > `pulumi { environment }` > `dev`; atoll/island modules set `requireEnvironment`, so there is no default there — D52). Tier (environment/atoll/island) stays a key prefix inside the bucket. Gives blast-radius isolation and a seam for per-env access control (D35) |
| D34 | State key vs runtime CMKs | The Pulumi **state-secrets key** (D32) is a manual pre-Pulumi bootstrap resource, kept **separate** from the environment's runtime `-config`/`-secrets` CMKs (§5.7.3), which the environment stack creates itself. Merging them is a chicken-and-egg: the environment stack needs a secrets provider before it can create any key |
| D35 | Prod controls deferred | v1 targets **dev environments** only. Prod-level write gating (release-role bucket/key policy, CI-only deploy) is deferred; the per-env split (D33) leaves the seam for it |
| D36 | State-backend provisioning | The plugin **provisions** the per-env bucket + KMS alias itself (option C) instead of the manual runbook step: an explicit idempotent `pulumiBootstrapState` task probes then creates (bucket + versioning + public-access-block + SSE, KMS key tagged `archipelago:env` + alias), `pulumiUp` fails fast pointing at it, and `-Parchipelago.pulumi.autoProvision=true` (default `false`) creates it inline. Never auto-deletes |
| D37 | Stack settings are generated, never committed | `Pulumi.<stack>.yaml` is machine- **and account-specific**: it names the secrets provider *and* carries `encryptedkey`, the stack data key wrapped by that account's KMS key (D32), so it is not committed (D30). The CLI resolves the provider from this file *before* it reads any state and otherwise falls back to `passphrase` ("passphrase must be set"), so `PulumiRunner.restoreStackSettings` reads `checkpoint.latest.secrets_providers` out of the backend checkpoint and rewrites the file (`StackSettings` + `StateBackendProvider.stackSecretsSettings`). `examples/pulumi-smoke` ships `Pulumi.TEMPLATE.yaml` — stack config only — as the committed fallback |
| D38 | Zone pre-created by hand | MP8 was taken **before** M3 (2026-12-03): `aws route53 create-hosted-zone` created apex zone `Z0892798WLNH7DIJRVPH` (tagged `archipelago:platform`). The environment therefore declares `hostedZone.create=false` + `hostedZone.delegated=true` permanently and only looks the zone up by name; Pulumi never owns or deletes it, and M3's three-step bootstrap collapses into one up that issues both certificates. The delegation set must be recorded per account. MP9 verified 2026-12-03 21:57 EST; the earlier manual run had left a duplicate zone (`Z0574402E4MVK4P9SLYC`, same account), **deleted 2026-12-08** so the by-name lookup is unambiguous |
| D39 | ECR repositories are account-level | One repository per image, shared by every environment (island/env/branch live in the tag), so neither a per-stack Pulumi resource nor the publish task may own creation. `scripts/aws-bootstrap.sh` creates them from `scripts/lib/ecr-repos.txt` — create-only, idempotent, never deleted — and builds only verify. Ordering works because M2 publishes before M3's first `pulumi up`, and a publish identity needs no `ecr:CreateRepository` |
| D40 | ECR repo name = Gradle project path, root project dropped | `:examples:pacific-atoll:atoll-spring-service` → `examples/pacific-atoll/atoll-spring-service`. The previous `determineEcrRepoName` walked the parent chain to the root and produced `archipelago-architecture/examples/…`, contradicting its own javadoc and §8's verify command; ECR cannot rename a repository, so this was settled before anything created one. Deeper consumer nesting now matches the manifest automatically; the root project throws |
| D41 | `IMMUTABLE` tags, no-op re-publish | A tag can never change under a running deploy. Re-publishing an existing tag logs a no-op success instead of failing; iterate with `-Parchipelago.ecr.tag=<x>`. `extraTags` (`latest`) is dropped — incompatible with immutability. No lifecycle policy this milestone: it would delete images, contradicting the create-only posture |
| D42 | Tiers scaffold the stock Dockerfile | `ContainerScaffoldingSupport` auto-provisions a `Dockerfile` (+ `nginx.conf` for react) at configuration time when `archipelago.docker-image` is applied, plus a `scaffoldContainerDockerfile` task for `-Poverwrite=true` regeneration. Idempotent — never overwrites; escape hatch `-Parchipelago.<tier>.scaffoldDockerfile=false`. So `publish-container-ecr` never knows or cares whether the payload is a jar, a Vite bundle, or a future Python/Node artifact |
| D43 | Staged image context, one fixed name | Each tier registers `stageContainerContext` (a `Sync` into `build/docker/`) and points `dockerImage.buildContext` at it; the Dockerfile COPYs one fixed name (`app.jar` / `dist/`). Kills the `build/libs` jar-glob and the `archiveFileName` rename, and keeps `node_modules` out of a react context |
| D44 | One image per Gradle module | A single `repo`/`tag`/`dockerImage` per project. A second image (e.g. a worker beside an API) is a second module — the granularity `pulumi-stack`/ECS already assume. A `containerPublish { images { … } }` map is deferred until a real multi-image consumer exists |
| D45 | Port ownership: the image declares none | The Java Dockerfile has no `EXPOSE`; the app binds `application.yml`'s `server.port` (overridable by `SERVER_PORT`), so the container, `bootRun`, the IDE `.run` config, the Vite proxy and `dev-proxy` all agree by default. nginx listens on 80 (its own fixed convention). Production injects `containerPort`/`SERVER_PORT` from the stack (M4); local side-by-side is host-port mapping |
| D46 | Deployment levels: account → environment → stack | **"Platform" is renamed "environment"** (D22/D23 amended). *Account*: role templates, ECR repos, apex zone, state backend — create-only, outside Pulumi. *Environment* `(account, env)`: VPC + IGW + NAT, cluster, runtime KMS pair, SSM root `/archipelago/<env>`, one task role — atoll-agnostic. *Stack*: one atoll assembly (atoll + N islands) sharing identity, owning its own subnets, sub-zone, certs and roles. Canonical vocabulary: `documentation/architecture/deployment-levels.md` |
| D47 | `Platform*` → `Environment*` in code | `core/pulumi/environment{,/aws}`, `EnvironmentSpec`/`Environment`/`EnvironmentFactory`, `examples/environment/pulumi`, project `archipelago-environment` with **one stack per env** (`archipelago-environment/<env>`). The factory is `String id(); Environment create(PulumiGradleBean bean)` — the program JVM never sees a Gradle `Project`, and the bean already carries `stack` and `environment` separately |
| D48 | Task roles are environment-scoped; stacks own no IAM | The account holds a role *template* (trust policy only, no permissions); the environment stack instantiates it once as `archipelago-<env>-task`, scoped to `/archipelago/<env>/*` + `kms:Decrypt` on the runtime keys, and exports a single `taskRoleArn`. Atoll and island stacks create **no** IAM resource. Intra-env sharing of one role is accepted risk R22 |
| D49 | Three-level DNS, per-atoll certificates | `<domain>` (account) → `<atoll>.<env>.<domain>` delegated sub-zone (created by the atoll, NS record in the apex) → `*.<atoll>.<env>.<domain>` cert + records (stack). Hostname `<stack>.<atoll-or-omit>.<env>.<domain>`; `atoll.dnsSubdomain` overrides the atoll segment and **empty omits it** (prod drops the label). Answers OQ8 for per-atoll certs; prod records use `CREATE`, so a label collision fails the deploy |
| D50 | Stack names are free-form; `DnsLabel` sanitizer | A branch, an RC or an operator's name becomes the stack name, so a program-side sanitizer maps it to `[a-z0-9-]{1,63}` (leading alphanumeric) and asserts the result in `pulumiPreview`. `-Pstack` stays byte-exact — nothing silently rewrites the operator's input. Only precedent in the repo: `PublishUtils.sanitizeBranch` |
| D51 | `vpcCidr`/`natCount` are spec fields; dev cost floor | Slices are validated against `network.vpcCidr`; `network.natCount` is 1 in dev/qa (~$16/mo) and 2 in prod (~$33/mo). Every dev stack carries a ~$30–40/mo floor (ALB + CloudFront + island RDS), so a documented `spa-only` profile is the cheap path rather than an undocumented accident |
| D52 | Environment name is mandatory for atoll and island stacks | Atoll and island `pulumi` modules set `pulumi { requireEnvironment = true }`: `-Penv` (or `pulumi { environment }`) is then required by **every** task in the module, and an unset label throws a `GradleException` naming the fix from the task action (D30 style). The environment tier keeps the `dev` default (D33). No env ⇒ no deploy, so the per-env backend and the env label can never drift apart |
| D53 | Env is one source of truth; the reference is derived and asserted | `archipelago.environment` is **required** in atoll/island stack config and must equal the resolved `-Penv` — checked by the plugin before Pulumi runs and re-checked by the program. The environment reference is always `archipelago-environment/<env>`; `archipelago.environment.stack` is **deleted** (never a second literal). The env stack exports `env`, which the atoll asserts against its own (§5.1.1) |
| D54 | Island → atoll reference is config, not a literal | `archipelago.atoll.stack` (required in island config) replaces `new StackReference("pacific-atoll/dev")`; the atoll exports `environment` + `atollId`, which the island asserts against its own `-Penv` and `archipelago.atoll.id`. Island SSM prefix, hostname label and tags all derive from the same env label |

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
  §4.1 proposes the split that reconciles both; **confirmed as D29** (`pulumi-lib`
  library + `pulumi-stack` lifecycle, `pulumi` as a deprecated alias).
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
- **Tooling on this machine** (rev 4): Pulumi CLI **3.278.0** and AWS CLI
  **2.43.1** installed via Homebrew (`/opt/homebrew/bin`). AWS access is
  Identity Center SSO (profile `ArchipelagoAdmin`, account `273397486240`,
  region `us-east-2`); no `~/.aws/credentials`, no Pulumi backend yet. The
  account has **no Route53 hosted zone**, and `archipelago-architecture.com` is
  registered and parked at GoDaddy (D25 defers zone creation to M3). Docker
  28.3.0, Java 21.0.9, Gradle wrapper 8.14.
- **No configuration or secrets abstraction exists at runtime.** No
  `core/spring/configuration` module, no cloud SDK on any `core/spring/*`
  classpath, and zero hits for `ssm`/`SecretsManager` in Java sources. The only
  provision is ECS-style env placeholders
  (`${POSTGRES_URL:…}` in `examples/seashell-island/spring-service/…/application.yml`)
  plus committed literals for the Google client id. The one existing seam is a
  comment, not code: `AtollRemotesAutoConfiguration.atollIslands(...)` is
  `@ConditionalOnMissingBean(name = "atollIslands")` and its javadoc already
  names "a SSM-Parameter-Store-backed implementation in production" as the
  intended swap — §6 makes that seam real without changing the atoll lib.
- **Examples are subprojects of the root build, not composite builds.**
  `settings.gradle` `include(...)`s `examples:seashell-island:spring-service`,
  `examples:pacific-atoll:atoll-spring-service`, etc. Only `build-plugin` is an
  `includeBuild`. So a root aggregator task **can** `dependsOn` / `mustRunAfter`
  another module's tasks (§5.6) — the cross-build restriction that forces §4.9's
  `publishToMavenLocal` loop does not apply here.
- **Tier-module conventions to copy for new modules** (from
  `core/spring/atoll/build.gradle` and `core/spring/authentication/google/build.gradle`):
  `plugins { id 'archipelago.spring-lib' }` (Lombok + `spring-boot-starter`
  arrive from the parent `core/spring/build.gradle` `allprojects` block — never
  re-declared), `description = 'core-spring-<name> — …'`, `api project(...)` for
  types that are part of the framework contract and `implementation` for
  provider-only deps, auto-config registered in
  `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
  Artifact name is the hierarchy joined by `-` (`PublishUtils.determineArtifactName`),
  e.g. `core-spring-configuration-aws`.
- **The IaC tier already has the shape the environment library needs.** `core/pulumi`
  is a publishable `java-library` (`archipelago.pulumi`), so
  `core/pulumi/environment` + `core/pulumi/environment/aws` can be ordinary subprojects
  applying `archipelago.pulumi-lib` — no new plugin id and no new publish path.
  The aggregator/sibling rule from the Spring tier carries over verbatim: the
  contract declares `api` of nothing but the Pulumi SDK, the provider module
  declares `implementation` of the AWS provider so the AWS types stay off
  consumer classpaths.
- **Pulumi's reuse mechanism is `ComponentResource`.** The Java SDK ships
  `com.pulumi.resources.ComponentResource` + `ComponentResourceOptions`: a library
  returns a component plus typed outputs, and *any* program can instantiate it —
  the environment stack today, or (OQ9) an atoll that embeds one for a
  single-atoll account. This repo has no such component yet, so M3 proves the
  mechanism on the smallest possible environment before M4 depends on it.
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
| `archipelago.pulumi-lib` | Current `PulumiPlugin` behavior verbatim: `java-library` + version + Maven publish + Pulumi SDK deps | `core/pulumi`, `core/pulumi/environment`, `core/pulumi/environment/<provider>` (§4.10) |
| `archipelago.pulumi-stack` | New. `java` + `PulumiStackExtension` + the tasks in §4.4 + the in-process entrypoint loader | `examples/<environment\|atoll\|island>/pulumi` |
| `archipelago.pulumi` | Deprecated alias delegating to `pulumi-lib` (keeps `core/pulumi/build.gradle` green during migration; delete at M10) | — |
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
  PulumiStackExtension.groovy   # NEW: className/stack/cloud/stateBackend/images/requireEnvironment (D52)
  PulumiRunner.groovy           # NEW: trimmed port of omega's PulumiRunner
  PulumiEventFormatter.groovy   # straight port (provider-agnostic)
  PulumiBeanFactory.groovy      # NEW: reflective bridge to core/pulumi (D31)
  cloud/CloudProvider.groovy    # SPI (§4.2)
  cloud/CloudProviders.groovy   # NEW: id -> provider factory ('aws' implemented)
  cloud/aws/AwsProvider.groovy  # only implemented provider in v1
  cloud/aws/AwsIdentity.groovy  # NEW: D30 derivation (sts → configure get) + :root guard
  cloud/aws/AwsExtension.groovy # NEW: archipelago { aws { … } }
  cloud/gcp/GcpProvider.groovy  # throws "planned"
  cloud/azure/AzureProvider.groovy
build-plugin/src/main/groovy/com/archipelago/plugins/containerpublish/
  ContainerPublishPlugin.groovy    # NEW
  ContainerPublishExtension.groovy # NEW
  EcrSupport.groovy                # NEW: login / ensureRepository / push
examples/pacific-atoll/pulumi/       # NEW module (stack program + Pulumi.dev.yaml)
examples/seashell-island/pulumi/     # NEW module
examples/environment/pulumi/          # NEW module: thin environment program (§4.10)
core/pulumi/environment/              # NEW: environment contract (§4.10)
core/pulumi/environment/aws/          # NEW: AwsEnvironment component (§5.7)
examples/*/*/Dockerfile              # NEW: the two BFFs (§7.1)
settings.gradle                      # + the three pulumi stack modules, the two
                                     #   environment library modules (§4.10), and the
                                     #   core/spring/configuration pair (§6.1)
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
    // D52: atoll/island modules require -Penv (no default); the env tier keeps 'dev'
    requireEnvironment = true
    // unset => derived per environment (D33): s3://archipelago-pulumi-state-<account>-<env>
    // with secretsProvider awskms://alias/archipelago/pulumi-state-<env> (D32) — no passphrase.
    // set => replaces the derived URL; ${accountId} / ${env} are substituted.
    // stateBackend = 's3://archipelago-pulumi-state-<account>-dev?region=us-east-2'
    // autoProvision = true            // D36: create a missing backend inline (default false)
    // default: every project applying archipelago.docker-image under the root
    images = [ ':examples:pacific-atoll:atoll-spring-service' ]
}
```

```groovy
// SPI — build-plugin/.../plugins/pulumi/cloud/CloudProvider.groovy
interface CloudProvider {
    String id()                                   // 'aws'
    Map<String, String> stackConfig(Project p)    // e.g. ['aws:region': 'us-east-2']
    String stateBackend(Project p, String env)    // 's3://archipelago-pulumi-state-<acct>-<env>?region=…' (D33)
    String secretsProvider(Project p, String env) // 'awskms://alias/archipelago/pulumi-state-<env>?region=…' (D32)
    StateBackendProvider stateBackendProvider()   // inspect/provision (D36)
    Map<String, String> cliEnv(Project p)         // AWS_PROFILE / AWS_REGION for the CLI (D30)
    String containerRegistry(Project p)           // '<acct>.dkr.ecr.<region>.amazonaws.com'
    String imageRef(Project p, String repo, String tag)
    String pluginName()                           // 'aws' (Pulumi provider plugin)
    String pluginVersion()                        // e.g. '7.6.0'
    ConfigStore config()                          // runtime config store (§6.6)
    SecretStore secrets()                         // runtime secret store (§6.6)
}

// cloud/StateBackendProvider.groovy — provisioning is a separate job (D36)
interface StateBackendProvider {
    String stateBackend(Project p, String env)
    String secretsProvider(Project p, String env)
    BackendStatus inspect(Project p, String env)  // read-only probe
    List<String> provision(Project p, String env) // idempotent create; never deletes
    // D37: lift secretsprovider/encryptedkey out of the stack checkpoint
    Map<String, String> stackSecretsSettings(Project p, String url, String project, String stack)
}
```

`AwsProvider` **derives** the account id, region and profile from the ambient
toolchain (D30); no account or credential value is committed. Resolution runs
inside the task action (never at configuration time) in this order:

| Value | 1st | 2nd | 3rd | Never |
|---|---|---|---|---|
| account id | `-Parchipelago.aws.account-id` → **assertion only**, cross-checked and failed on mismatch | `aws sts get-caller-identity --query Account` (authoritative, also works for CI/OIDC roles) | `aws configure get sso_account_id --profile <p>` (offline fallback for an expired SSO session) | a committed literal |
| region | `-Parchipelago.aws.region` | `AWS_REGION` / `AWS_DEFAULT_REGION` | `aws configure get region --profile <p>` | a committed literal |
| profile | `-Parchipelago.aws.profile` | `AWS_PROFILE` | the CLI's default chain | a committed literal |

Every AWS-touching task additionally refuses to run when the resolved caller ARN
is the account root (`…:root`) — that exact failure is recorded in the execution
log. A failed resolution raises a `GradleException` that names the fix
(`aws sso login --profile <p>`, or set `AWS_PROFILE`), never a guessed value.
`GcpProvider`/`AzureProvider` exist so the DSL,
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
    private final String environment;                  // -Penv; non-null when requireEnvironment (D52)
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

Secrets-provider policy (D15/D32): the runner creates every stack with the
`awskms` provider — `awskms://alias/archipelago/pulumi-state-<env>?region=<region>`
(D32) — so there is **no shared passphrase** to store or distribute; each
operator's SSO role is authorized by the key policy. `pulumiLogin` records the
backend only (`pulumi login s3://…`, no passphrase). Do **not** fetch a
passphrase from Secrets Manager and do **not** reflect into
`java.lang.ProcessEnvironment` (unopened on JDK 16+). The rev-6
`archipelago.pulumi.passphrase` property and `PULUMI_CONFIG_PASSPHRASE`
injection are **superseded by D32** and will be removed when the code lands.

#### 4.4.1 State-backend provisioning (D36)

D33 makes the backend per environment, so a first `pulumiUp` in a new env needs
its bucket + KMS alias to already exist — and D34 says the environment stack cannot
create them (it needs a secrets provider first). The plugin therefore
**provisions** them itself (option C):

- `pulumiBootstrapState` (group `pulumi`) probes then creates, idempotently:
  `aws s3api head-bucket` (0 = exists, 404 = create, 403 = not yours) →
  `create-bucket` (+ `--create-bucket-configuration LocationConstraint` except
  `us-east-1`), `put-bucket-versioning` (Enabled), `put-public-access-block` (all
  true), `put-bucket-encryption` (AES256); then `aws kms describe-key --key-id
  alias/…` → `create-key` (tagged `archipelago:env`, `managed-by`) → `create-alias`.
  `BucketAlreadyOwnedByYou` / `AlreadyExistsException` count as success; never
  auto-deletes.
- `pulumiUp` **fails fast** and points at `pulumiBootstrapState` when the backend
  is absent; `-Parchipelago.pulumi.autoProvision=true` creates it inline (dev
  convenience, default off).
- The SPI is `cloud/StateBackendProvider` (`inspect` / `provision` /
  `stateBackend` / `secretsProvider`), implemented by `AwsStateBackend` on the
  `AwsIdentity` CLI path (derived account/region/profile, root-refusal). The
  runner passes the provider via `LocalWorkspaceOptions.secretsProvider(...)`
  (present in `pulumi-java` 1.17.0), recorded when the stack is **created**; a
  passphrase-era stack needs `pulumi stack change-secrets-provider awskms://…`.
- Environment label: `-Penv` > `pulumi { environment }` > **`dev`** (D33) for the
  environment tier. Atoll and island modules set `pulumi { requireEnvironment = true }`,
  which removes the default: an unset label throws
  `GradleException("No environment name: pass -Penv=<env> or set pulumi { environment = '<env>' }.")`
  from the task action, for **every** task in the module — the backend is per env
  (D33), so an env-less run would silently target `dev`'s state (D52).
- D53: with `requireEnvironment`, stack config is cross-checked too —
  `archipelago.environment` is required in `Pulumi.<stack>.yaml`/`TEMPLATE` and
  must equal the resolved label, failing **before** any Pulumi call.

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
    id 'archipelago.publish-container-ecr'   // also applies archipelago.docker-image
}

containerPublish {
    // repo defaults to PublishUtils.determineEcrRepoName(project) — D40
    // tag defaults to "<branch>-<sha>" via GitSupport, overridden by
    // containerPublish.tag / tagOverride / -Parchipelago.ecr.tag — D41
    // createOnMissing defaults to false: the script owns creation (D39)
}
```

| Task | Behavior |
|------|----------|
| `ecrEnsureRepository` | `aws ecr describe-repositories` and **verify**; create only with `containerPublish { createOnMissing = true }` (needs `ecr:CreateRepository`). A missing repo throws a `GradleException` naming `./scripts/aws-bootstrap.sh --yes` and the exact `aws ecr create-repository … scanOnPush=true --image-tag-mutability IMMUTABLE` command (D39) |
| `dockerPublishImage` | dependsOn `ecrEnsureRepository` + `dockerBuildImage`; probes `describe-images` for the tag first (an existing tag is a logged no-op — D41), else `aws ecr get-login-password \| docker login --password-stdin`, `docker tag <local> <ecr>`, `docker push`; prints the pushed reference + digest at lifecycle level so the log is greppable |

Honours `-Parchipelago.docker.skip=true` (same contract as `DockerImagePlugin`).
`pulumi-stack` is meant to add `dockerPublishImage` to the pulumi tasks'
prerequisites, so ordering is: build image → ensure repo → push → `pulumi up`
consumes the URI. **Not wired yet** (M2): the bean already carries `imageRef`, and
the prerequisite edges land with M4, when a stack first references an image.
Nothing is resolved at configuration time (no git, no AWS, no docker): the
registry comes from `AwsProvider.containerRegistry`, the identity from
`AwsIdentity` (D30), and the local image reference is read off the `dockerImage`
extension, so the tag/push pair can never disagree with what `dockerBuildImage`
produced.

The plugin is deliberately **runtime-agnostic**: it does not know whether the
image contains a JVM jar, a Vite bundle or a Python wheel. What the image holds
is the tier plugin's job — `spring-service` and `react-container` scaffold a
stock Dockerfile and stage the payload into `build/docker/` when
`archipelago.docker-image` is applied (D42, D43), and `dockerBuildImage` depends
on the staging via the generic `dockerImage.dependsOn` knob. The image itself
declares no port (D45).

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

Resolution (rev 5 — **D31**): `build-plugin` never depends on the artifact at
all. `PulumiStackPlugin` builds the bean **reflectively, inside the program's own
classloader** — no `mavenLocal` dependency, no publish step:

```
loader   = URLClassLoader(programRuntimeClasspath, pluginClassLoader)
beanType = loader.loadClass('com.archipelago.core.pulumi.PulumiGradleBean')
bean     = beanType.getMethod('of', 5 x String, 4 x Map)
                    .invoke(null, cloud, stack, environment, gitBranch, gitSha,
                            containerImages, artifactDirs, params, cloudConfig)
program  = loader.loadClass(className).getDeclaredConstructor().newInstance()
program.getClass().getMethod('setBean', beanType).invoke(program, bean)
program.accept(ctx)                    // Groovy dynamic dispatch -> Consumer<Context>
```

Why this beats the published-artifact route:

- **A fresh clone builds.** No `publishToMavenLocal` before the first build, so
  "clone and stand it up" needs no undocumented step.
- **No binary-contract pin.** There is no `corePulumiVersion` to keep in step;
  the program's own copy of the bean (from `implementation project(':core:pulumi')`)
  is the one injected.
- **Parent-first delegation stops mattering.** `com.pulumi:pulumi` still resolves
  exactly once — it is `api` in `build-plugin/build.gradle` *and* added by
  `pulumi-stack` to the program — so both sides see one `com.pulumi.Context`.

The cost is that the linkage is by **name**: `PulumiGradleBean.of(...)`'s
parameter list and `PulumiProject.setBean` are a *source-level* contract held by
`PulumiBeanFactory`. Keep changes additive, and land a signature change in the
same commit as the plugin edit (major bump of `archipelago.pulumi-stack`).


### 4.10 `core/pulumi/environment` — the reusable environment library (D23, D46, D47)

The environment-level tier ships as a **library**, not as an example, so a
consumer repository can compose its own environment without copying a Pulumi
program. Module layout mirrors `core/spring/authentication` (contract in the
parent, provider as a sibling):

```
core/pulumi/environment/                   (archipelago.pulumi-lib)
  EnvironmentSpec.java    # record: region, vpcCidr, azCount, natCount, domain, env
  NetworkOutputs.java     # vpcId, vpcCidr, azs, publicRouteTableId, natGatewayIds, reservedCidrs
  SecretStoreSpec.java    # kms aliases, ssm root, env-wide policy template
  EnvironmentOutputs.java # network + taskRoleArn + clusterName + keyArns + zoneId + ssmRoot
  InfraSubnets.java       # carves the reserved infra subnets from the last /24
  Environment.java        # SPI: EnvironmentOutputs provision(Context ctx, EnvironmentSpec s)
  EnvironmentFactory.java # SPI: String id(); Environment create(PulumiGradleBean bean)  (ServiceLoader)
core/pulumi/environment/aws/               (archipelago.pulumi-lib)
  AwsEnvironment.java        # implements Environment as a ComponentResource
  AwsEnvironmentFactory.java # id() = 'aws'
  META-INF/services/com.archipelago.core.pulumi.environment.EnvironmentFactory
examples/environment-stack/                (archipelago.pulumi-stack)
  EnvironmentStack.java   # ~10 lines: read spec, resolve factory by bean.cloud(), export
```

Why a `ServiceLoader` factory rather than `new AwsEnvironment(spec)` in the
program: the program then carries **no cloud token** — the same rule §4.2
enforces for the extension — and a GCP implementation is one new module plus one
`META-INF/services` line, with no change to any example. The factory takes the
`PulumiGradleBean` rather than a Gradle `Project` (D47): the program's JVM has no
Gradle types on its classpath, and the bean already carries `stack` and
`environment` as separate facts. `EnvironmentSpec` is a record (data, not code)
so `Pulumi.<stack>.yaml` remains the only environment shape (D13).

The spec keys are the environment's whole public surface:

| `EnvironmentSpec` field | `Pulumi.<env>.yaml` key | dev value |
|---|---|---|
| `env` | none — resolved (`-Penv` > `pulumi { environment }`; `dev` default for this tier only, mandatory for atoll/island — D52) | `dev` |
| `region` | `aws:region` (via `stackConfig`) | `us-east-2` |
| `vpcCidr` | `network.vpcCidr` | `10.42.0.0/16` |
| `azCount` / `natCount` | `network.azCount`, `network.natCount` | `2` / `1` (prod `2`) |
| `ssmRoot` | none — derived `/archipelago/<env>` | `/archipelago/dev` |
| `domain` / `hostedZoneName` | `domain`, `hostedZoneName` (+ pinned `hostedZone.create=false`, D38) | §5.7.3 |

Consumers declare two dependencies and nothing else:

```groovy
// examples/pacific-atoll/pulumi/build.gradle
dependencies {
    implementation project(':core:pulumi')
    implementation project(':core:pulumi:environment:aws')   // or :gcp, :azure later
}
```

`core/pulumi/environment/aws` keeps the AWS provider (and the AWS SDK) as
`implementation`, so the atoll and island programs never compile against AWS
types — they read a `StackReference` of the **environment** stack and re-export
(D22, §5.1). The account level has no module here at all: it is a script.


## 5. AWS target architecture (us-east-2, Option A)

### 5.1 Stack decomposition (D22, supersedes D14)

Three Pulumi projects, each with its own stacks (`dev`, later `qa`/`uat`/`prod`):

- **environment** (`archipelago-environment`, **one stack per env**) — the
  (account, env) tier: VPC + NAT + per-slice subnets, ECS cluster, the two KMS
  keys, the per-atoll DNS sub-zones + certificates, the SSM root
  `/archipelago/<env>`, and one task role per (env, owner). Changes rarely;
  every stack in the environment reads it (§5.7).
- **atoll** (`pacific-atoll`) — one atoll deployment: ALB, edge, SPA bucket, atoll
  BFF, plus a **re-export** of the environment values its islands need.
- **island** (`seashell-island`) — unchanged by D22: still one `StackReference`
  (the atoll), still owns its own data, and since D48 owns no IAM at all.

The account level is not a Pulumi project: role templates, ECR repositories, the
apex zone and the state backend are create-only and live in
`scripts/aws-bootstrap.sh` + `aws-manual-prerequisites.md`.

```
archipelago-environment/<env>            pacific-atoll (stack: dev)          seashell-island (stack: dev)
├── VPC 2 AZ + natCount NATs             ├── StackReference(env/<env>)       ├── StackReference(atoll/dev)
├── Subnets per stack slice              ├── ALB (HTTPS, CF-only SG)         ├── TG 8080 + listener rule
├── ECS Fargate cluster                  ├── S3: ONE spa bucket (atoll root) ├── ECS task def + service
├── KMS: config + secrets CMKs           ├── CloudFront + function           ├── RDS PostgreSQL (private)
├── DNS: <atoll>.<env> + wildcard ACM    ├── Route53 record <stack>.<atoll>. ├── Secrets Manager: DB creds
├── Task roles per (env, owner)          ├── Atoll BFF service + TG          ├── S3 objects under seashell/
└── SSM root /archipelago/<env>          └── CloudWatch log groups           └── CloudWatch log group
```

The reference direction is a **chain, never a cycle**: island → atoll → environment.
Three rules keep it that way and keep the lifecycles independent (D17):

1. **Re-export, never skip a tier.** The atoll exports the environment values its
   islands need (`vpcId`, subnet ids, `clusterName`, certificate ARN, key ARNs,
   `taskRoleArn`), so an island has exactly one `StackReference` and no island
   program ever names an environment stack or its outputs. Swapping the
   environment for a different provider's therefore touches atoll stacks only.
2. **One owner per concern.** Environment: network, cluster, keys, certificates,
   DNS sub-zones, task roles. Atoll: edge, bucket, atoll service. Island: TG,
   rule, service, data. Nothing is created twice and no tier reads "sideways"
   from a peer.
3. **Single-resource resources stay with the atoll** — the SPA bucket (islands
   write into their own `<pathPrefix>/` key prefix) and the CloudFront
   distribution (islands contribute a target group + listener rule only). §5.6
   turns these into the deploy/destroy matrix and states the consequences.

#### 5.1.1 Exports and the reference graph

Environment exports (`archipelago-environment/<env>`):

`env`, `vpcId`, `vpcCidr`, `availabilityZones`, `publicRouteTableId`,
`natGatewayIds`, `reservedCidrs`, `clusterName`, `kmsConfigKeyArn`,
`kmsSecretsKeyArn`, `hostedZoneId`, `hostedZoneName`, `taskRoleArn`, `ssmRoot`.
`env` exists so an atoll or island can assert that the stack it read is its own
environment (D53); it is an output-only addition (no resource diff).

Atoll exports (`pacific-atoll/dev`) — the islands' entire view of the world. The
first few are **pass-throughs** of the values above; the rest are atoll-owned:

`vpcId`, `privateSubnetIds`, `clusterName`, `kmsConfigKeyArn`, `kmsSecretsKeyArn`
(pass-through) · `certificateArn`, `httpsListenerArn`, `albSecurityGroupId`,
`spaBucket`, `distributionDomain`, `hostedZoneId` (atoll-owned — the atoll
creates its own subnets, sub-zone and certs) · `environment`, `atollId` (identity,
asserted by islands — D54).

Not exported by anything: an island's target group, listener rule, service,
database and secret — the island creates those itself. Each tier exports only
what the tier below cannot safely create.

```java
// examples/pacific-atoll/pulumi/src/main/java/.../PacificAtollStack.java
// D53: env comes from the bean (-Penv, mandatory — D52) and is asserted against
// stack config; the environment stack name is derived, never a config literal.
var envName  = bean.environment();
if (!envName.equals(ctx.config().require("archipelago.environment"))) { throw … }
var env      = new StackReference("archipelago-environment/" + envName);
var actual   = env.requireOutput("env").applyValue(String.class::cast);
// … assert actual == envName before creating anything (D53)
var vpcId    = env.requireOutput("vpcId").applyValue(String.class::cast);
var azs      = env.requireOutput("availabilityZones").applyValue(List.class::cast);
var publicRt = env.requireOutput("publicRouteTableId").applyValue(String.class::cast);
var natIds   = env.requireOutput("natGatewayIds").applyValue(List.class::cast);
var cluster  = env.requireOutput("clusterName").applyValue(String.class::cast);
var taskRole = env.requireOutput("taskRoleArn").applyValue(String.class::cast);
var zoneId   = env.requireOutput("hostedZoneId").applyValue(String.class::cast);
// … then create the atoll's own subnets, sub-zone, certs and export the
// pass-throughs plus `environment` and `atollId` (D54).

// examples/seashell-island/pulumi/src/main/java/.../SeashellIslandStack.java
// D54: the atoll stack name is config, not a literal; the env is the island's own -Penv.
var atollStack = ctx.config().require("archipelago.atoll.stack");
var atoll = new StackReference("pacific-atoll/" + atollStack);   // exactly one reference
// … assert atoll.requireOutput("environment") == bean.environment() and
// atoll.requireOutput("atollId") == ctx.config().require("archipelago.atoll.id")
var subnets = atoll.requireOutput("privateSubnetIds").applyValue(List.class::cast);
var cluster = atoll.requireOutput("clusterName").applyValue(String.class::cast);
var listenerArn = atoll.requireOutput("httpsListenerArn").applyValue(String.class::cast);
```

The environment stack's name is **derived**: `archipelago-environment/<env>`, with
`<env>` from the mandatory `-Penv` (D52/D53) — one source of truth for the state
backend (D33), the reference, the hostname label, the SSM prefix and the task-role
lookup. `archipelago.environment` in stack config is an assertion, the same shape
D16/D30 gave `archipelago.aws.account-id`; a second account, or several atolls
sharing one environment stack, still needs no code change.

### 5.2 Resource inventory

#### 5.2.1 Environment stack (`archipelago-environment/<env>`)

| Resource | Setting (dev) | Notes |
|----------|---------------|-------|
| VPC | `network.vpcCidr` (`10.42.0.0/16`), `network.azCount` AZs (`us-east-2a/2b`) | one per **(account, env)**, never per atoll (D46) |
| Subnets | one reserved infra public subnet per AZ, carved from the last `/24` of `network.vpcCidr` | hosts the NAT gateways; exported as `reservedCidrs` so atolls avoid them. Atolls carve their own app subnets inside the VPC |
| NAT | `network.natCount` gateways — 1 in dev/qa, 2 in prod | a spec field (D51) because it is the biggest dev lever (~$16 vs ~$33/mo); a shared NAT is why stacks stop paying for egress twice |
| ECS cluster | `archipelago-<env>` | Container Insights off (dev); atoll and island stacks both schedule into it |
| KMS | `alias/archipelago/<env>-config` (SSM SecureString) + `-secrets` (Secrets Manager) | key policy delegates via `kms:ViaService` for `ssm`/`secretsmanager` in this account, so a role created **later** can decrypt without editing the key (R16) |
| IAM | one runtime task role from the account template — `archipelago-<env>-task` | D48: permissions scoped to `/archipelago/<env>/*` + the runtime keys; exported as `taskRoleArn` |
| Route53 | apex zone looked up by name (D38) | exported as `hostedZoneId`; the atoll creates its own sub-zone `<atoll>.<env>.<domain>` and NS record in the apex (D49) |
| ACM | none | the atoll creates `*.<atoll>.<env>.<domain>` in **`us-east-1`** (CloudFront) and **`us-east-2`** (ALB) (D26, D49) |
| SSM root | `/archipelago/<env>` (a marker parameter) | the namespace root from §6.2; the environment owns the root, each stack writes only its own subtree |
| CloudWatch | `/archipelago/<env>` log group | Flow Logs off in dev (`network.flowLogs=false`) |

No atoll-level resource lives here: no subnet slice, no sub-zone, no cert, no
ALB, no CloudFront, no bucket, no service. Exports are §5.1.1's list; `env`
(rev 20) was added there so an atoll or island can assert which environment it is
reading (D53).

#### 5.2.2 Atoll stack (`pacific-atoll`)

| Resource | Setting (dev) | Notes |
|----------|---------------|-------|
| ALB | internet-facing, HTTPS only | SG ingress 443 **only from the CloudFront origin-facing managed prefix list**; plus a mandatory custom header check (`X-Archipelago-Origin`) in the listener rules' conditions |
| ACM | `*.<atoll>.<env>.<domain>` in `us-east-1` (CloudFront) + `us-east-2` (ALB), DNS-validated in the atoll's sub-zone | the atoll creates both certs (D26, D49, answers OQ8) |
| Route53 | `<stack>.<atoll-or-omit>.<env>.<domain>` A/AAAA alias → CloudFront + the delegated sub-zone `<atoll>.<env>.<domain>` and its NS record in the apex | the atoll creates its own sub-zone + records, reading `hostedZoneId` from the environment (D49); prod uses `CREATE`, so a collision fails the deploy |
| CloudFront | one distribution; default behavior + per-island behaviors generated from the `islands` map (D18) — six for seashell (§5.3) | `redirect-to-https`, IPv6, HTTP/2+3, access logging to a dedicated log bucket |
| S3 | one bucket `spa-<account>-<atoll-id>-<stack>` | private, BPA on, SSE-S3, no public access; CloudFront OAC only. Atoll objects at the root, island objects under `<pathPrefix>/` (D17) |
| CloudFront Function | `spa-router` | viewer-request, §5.4 |
| ECS service (atoll BFF) | 0.25 vCPU / 0.5 GB, 1 task, port 8090, on the **environment** cluster with the shared `taskRoleArn` | health check `GET /api/auth/me` → expect 401 (proves the app is up without a token). No IAM resource is created here (D48) |
| RDS (island stack) | `db.t4g.micro`, 20 GB gp3, single-AZ, `postgres 16` | deletion protection **off** in dev, `dev` skip-final-snapshot; prod flips both |
| SSM parameters | `/archipelago/<env>/<atoll-id>/<stack>/…` | the runtime config namespace from §6.2; atoll writes its own keys, each island writes its own subtree, and the shared environment role can read the whole `/archipelago/<env>` prefix |
| Secrets Manager | `seashell-island/<stack>/db` (managed, island stack) | DB URL assembled in the island stack from the RDS endpoint; consumed via the task definition `secrets` block (D21), not the SPI |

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

The seashell rows are the **template**, not hardcoded: the atoll stack generates
the `/seashell`, `/seashell/`, `/seashell/assets/*`, `/seashell/api/*` behaviors
from the `islands` entry (D18, §5.6.3), so island two produces
`/lagoon/api/*` from the same four-row pattern. The three atoll rows
(`/`, `/assets/*`, `/api/*`) are the fixed default-behavior set.

Two details that must not be lost in translation:

1. **Ordering.** CloudFront evaluates behaviors longest-pattern-first, matching
   nginx's longest-prefix rule. So `/seashell/api/*` beats `/seashell/*` and
   `/seashell/assets/*` beats `/seashell/*` without any explicit priority.
2. **`/api/*` is the atoll; `/seashell/api/*` is the island.** Getting these
   backwards silently 404s every island request, because the island BFF's
   controller paths are `/api/**` *inside* the `/seashell` context path. The
   verification step in M5 curls both.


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


### 5.6 Independent deployability (D17, D18, D22)

#### 5.6.1 Ownership and the command matrix

Independence is a property of the **state** and the **reference direction**, not
of the resource count. Each project has its own `Pulumi.<stack>.yaml`, its own
stack name, and its own state:

| Project | Owns | Reads | Destroyable alone |
|---|---|---|---|
| `archipelago-environment/<env>` | VPC + IGW + NAT, ECS cluster, KMS config + secrets CMKs, SSM root, one task role, environment log group | — | only after every atoll (so every island) is destroyed |
| `pacific-atoll` | its own subnets + route tables, its delegated sub-zone + certs, ALB + SGs, listeners, CloudFront + function, Route53 record, SPA bucket, atoll TG + service, log groups, atoll SSM subtree | environment: `vpcId`, `availabilityZones`, `publicRouteTableId`, `natGatewayIds`, `reservedCidrs`, `clusterName`, `taskRoleArn`, key ARNs, `hostedZoneId` | only after every island is destroyed |
| each island | TG, listener rule, ECS task def + service, SG ingress rule, RDS + SG, secret, log group, SPA objects under `<pathPrefix>/`, its SSM subtree | **only** the atoll (`StackReference`), which re-exports the environment values | always |

That direction is the design: each tier **reads upward and writes downward** — an
island reads atoll outputs and writes resources that hang off them (a listener
rule, an S3 prefix, an SG rule); an atoll reads environment outputs and writes the
edge. Nothing reads a lower tier's output, so there is no cycle and first-time
creation has one order (environment, atoll, islands). The atoll re-export is what
keeps the island tier ignorant of the environment tier (§5.1). No row creates IAM:
the task role is read from `taskRoleArn` (D48).

| Scenario | Command | Notes |
|---|---|---|
| first deploy | aggregator (§5.6.2), or environment → atoll → island, each with `-Penv=<env>` | each tier must exist first, by construction |
| update the environment | `:examples:environment:pulumi:pulumiUp -Pstack=<env>` (env tier keeps the `dev` default, D33) | atolls and islands untouched unless the change is destructive (R15) |
| add an atoll | that atoll's `pulumiUp -Penv=<env> -Pstack=<stack>` only — no environment change | the atoll carves its own subnets, sub-zone, certs (§5.7.2) |
| update an island | `:examples:seashell-island:pulumi:pulumiUp -Penv=<env> -Pstack=dev` | atoll and environment untouched |
| update the atoll | `:examples:pacific-atoll:pulumi:pulumiUp -Penv=<env> -Pstack=dev` | islands untouched; new behaviors are additive |
| destroy an island | `:examples:seashell-island:pulumi:pulumiDestroy -Penv=<env>` | TG, rule, RDS, objects removed; siblings, atoll and environment unaffected |
| destroy everything | aggregator destroy with `-Penv=<env>` | islands → atolls → environment (`mustRunAfter`) |
| omit the env | any atoll/island task without `-Penv` | fails in the task action before any Pulumi call (D52) |
| env ≠ stack config | `-Penv=prod` on a stack whose config says `dev` | fails the plugin's cross-check (D53) |
| another account | any row above with a different profile (§5.6.4) | no literals to edit |

#### 5.6.2 The aggregator task

Because the examples are subprojects of one Gradle build (§3), a root task can
order other projects' tasks directly — none of §4.9's composite-build
restrictions apply:

```groovy
// build.gradle (root)
def environment = ':examples:environment:pulumi'
def atolls      = [':examples:pacific-atoll:pulumi']      // grow per atoll / version
def islands     = [':examples:seashell-island:pulumi']   // grow per island

tasks.register('pulumiUpAll') {
    group = 'deployment'
    dependsOn "${environment}:pulumiUp"
    dependsOn atolls.collect { "${it}:pulumiUp" }
    dependsOn islands.collect { "${it}:pulumiUp" }
    // dependsOn gives no ordering; mustRunAfter does.
    atolls.each { a ->
        project(a).tasks.named('pulumiUp') { t -> t.mustRunAfter "${environment}:pulumiUp" }
    }
    islands.each { isl ->
        project(isl).tasks.named('pulumiUp') { t -> t.mustRunAfter atolls.collect { "${it}:pulumiUp" } }
    }
}

tasks.register('pulumiDestroyAll') {
    group = 'deployment'
    dependsOn "${environment}:pulumiDestroy"
    dependsOn atolls.collect { "${it}:pulumiDestroy" }
    dependsOn islands.collect { "${it}:pulumiDestroy" }
    atolls.each { a ->
        project(a).tasks.named('pulumiDestroy') { t ->
            islands.each { isl -> t.mustRunAfter "${isl}:pulumiDestroy" }
        }
    }
    project(environment).tasks.named('pulumiDestroy') { t ->
        atolls.each { a -> t.mustRunAfter "${a}:pulumiDestroy" }
    }
}
```

`atolls` and `islands` are the two lists a human maintains. `islands` is the same
list the atoll stack reads from `Pulumi.<stack>.yaml` (to generate behaviors) and
the same list the atoll BFF needs in `atoll.islands`. M9 asserts the islands lists
agree, and fails the build on a mismatch.

`-Penv=<env>` needs no plumbing through the aggregator: a project property is
global to the invocation, so all three tiers' task actions read the same label and
the same per-env backend (D33, D52). A missing env fails each tier's action before
any Pulumi call.

#### 5.6.3 The residual coupling — and why it is acceptable

There is exactly one, and it is an *additive* deploy rather than a hidden
dependency:

1. **A new island needs an atoll `pulumiUp`**, because a CloudFront distribution
   is one resource and CloudFront path patterns have no mid-path wildcard
   (`/*/api/*` is invalid), so a per-island API behavior cannot be expressed
   generically.

A new atoll needs **no** environment deploy: it carves its own subnets inside
the shared VPC and creates its own sub-zone, certs and role (§5.7.2). The one
coupling keeps its cost honest for the same three reasons:

- additive only — new behaviors / new subnets, no replace, no downtime — and
  generated from one config map (`islands`) instead of being hand-edited in
  three places (`nginx.conf`, `application.yml`, `docker-compose.yaml`) as it
  is today;
- **updating** an existing island, or an existing atoll, the overwhelmingly
  common operations, needs no deploy of the tier above it;
- it is one command in the aggregator, and R15 records the environment one.

Recorded, not planned, in case that ever bites: (a) serve island SPAs from the
default behavior, since object keys already mirror URL paths
(`/seashell/assets/x.js` → key `seashell/assets/x.js`), leaving only per-island
API behaviors; (b) one distribution + subdomain per island
(`seashell.app.<domain>`), fully independent at the edge but it changes the
iframe `baseUrl` contract and the OAuth JS-origin story. Both are OQ6.

#### 5.6.4 Account portability

No account-specific value is a literal: account id, region and profile are
**derived** from the ambient toolchain (D30), the domain comes from
`Pulumi.<stack>.yaml`, and every ARN is derived. A second-account deployment is
therefore one environment variable:

```
AWS_PROFILE=<account-b> ./gradlew pulumiUpAll -Pstack=dev
# optional belt-and-braces: -Parchipelago.aws.account-id=<b>
# (fails loudly if the profile resolves elsewhere; omitting it changes nothing)
```

Watch three things (M9): the Route53 hosted zone must already exist in that
account (M0's check) and be discoverable by `hostedZoneName`; the env label is
part of the stack name space, so a second account's `dev` is either a distinct env
label (`-Penv=dev-b` → `archipelago-environment/dev-b`, its own backend and DNS
label) or the same label in another account — there is no separate
`environment.stack` key to edit (D53); and Google OAuth origins/redirect URIs
change with the domain (M6's checklist).

### 5.7 The environment stack (D22, D46, §4.10)

#### 5.7.1 Why it is its own tier

An account has services that outlive any atoll and that an atoll must not own:
the VPC, the NAT, the ECS cluster and the keys. Splitting them out buys four
things that matter more than the extra stack:

- **one account holds many atolls and many versions of one atoll** (D24) without
  duplicating a VPC, a NAT or a cluster per atoll;
- **blast-radius separation**: `pulumiDestroy` on an atoll can no longer take the
  network down, and an environment change is deliberately the rarest, most-reviewed
  operation in the repo (R15);
- **provider swappability at the right boundary**: the per-cloud code is
  `core/pulumi/environment/<provider>`; atoll and island programs never import AWS
  types, so a GCP environment is a new module, not a rewrite of §5.3–§5.6;
- **cost**: NAT and the cluster are amortized across atolls, which is what makes
  "deploy a second version to try something" affordable at all.

The environment tier still contains **no stack-level resource** (§5.2.1) — the
moment something is per-atoll it belongs in the atoll stack.

#### 5.7.2 Reserved infra subnets (the environment) vs app subnets (the atoll)

The environment owns the VPC and carves only its own **reserved infra block** —
one public subnet per AZ, cut from the last `/24` of `network.vpcCidr` — to host
the shared NAT gateways. Everything else in the VPC is the atoll's:

| Config key | dev value | Derived |
|---|---|---|
| `network.vpcCidr` | `10.42.0.0/16` | last `/24` = `10.42.255.0/24`, carved into one `/25` per AZ |
| `network.azCount` | `2` | `us-east-2a`, `us-east-2b` |

The atoll stack reads `vpcId`, `availabilityZones`, `publicRouteTableId`,
`natGatewayIds` and `reservedCidrs` from the environment, then carves its own
public + private subnets (one pair per AZ) and its own route tables. A new atoll
is therefore **additive with no environment change** — the decouple removes the
second residual coupling (§5.6.3).

Rules the implementation enforces (fail the preview, not the deploy):

- the environment's infra block must fit inside `network.vpcCidr` (asserted in
  M3) — `InfraSubnets.carve` fails on a VPC smaller than `/24`;
- `network.natCount` gateways are created (1 in dev/qa, 2 in prod, D51) in the
  infra subnets; the atoll routes its private subnets to `natGatewayIds`
  (AZ-aligned);
- every subnet is tagged `archipelago:env=<env>`; the atoll tags its own with
  `archipelago:atoll=<atoll-id>` and reads *its* subnet ids back from its own
  outputs, never "the first two subnets";
- the atoll exports those ids unchanged to islands (§5.1.1), so an island's
  view is identical to what it would have seen if the atoll owned the VPC.

#### 5.7.3 Zone, keys, config root

| Export | What it is | Who uses it |
|---|---|---|
| `hostedZoneId` / `hostedZoneName` | the **apex** zone resolved by name — `hostedZone.create` is pinned **`false`** by D38 (MP8 created it) | atoll stack: writes its sub-zone's NS record and cert validation records into the apex |
| `kmsConfigKeyArn` | CMK for SSM SecureString | the environment's task role (`kms:Decrypt`), §6.5 policy |
| `kmsSecretsKeyArn` | CMK for Secrets Manager | island stack's DB secret (§5.5) |
| `taskRoleArn` | `archipelago-<env>-task` ARN (D48) | atoll/island stacks: `taskRoleArn` on the task definition; no IAM created there |
| `ssmRoot` | `/archipelago` | every tier's `ARCHIPELAGO_CONFIGURATION_SSM_PREFIX` (§6.2) |

The Pulumi **state-secrets key** is **not** in this table: it is a manual
pre-Pulumi bootstrap resource (`awskms://alias/archipelago/pulumi-state-<env>`,
D32/D34), kept separate from these Pulumi-managed runtime CMKs — merging them
would be a chicken-and-egg, since the environment stack needs a secrets provider
before it can create any key.

One certificate **per atoll per environment** is the deliberate choice (D49,
answering OQ8): `*.<atoll>.<env>.<domain>` covers every stack of that atoll —
including `seashell` hosts — so a new *stack* still costs no validation
round-trip, while a broken or retired atoll cannot invalidate a sibling's
certificate. The **atoll** creates both certs (two regions, D26), reading the
apex zone id from the environment; the `us-east-1` one goes through a pinned
provider alias, and both are issued only after the atoll delegates its sub-zone
from the apex, because DNS validation cannot succeed earlier (R20).

Both key policies delegate rather than enumerate: the `ViaService` conditions let
`ssm.us-east-2.amazonaws.com` and `secretsmanager.us-east-2.amazonaws.com` use
the key for this account, so the environment's one task role can decrypt without
a key-policy edit — that is what makes additive stack deploys actually additive
(R16).

#### 5.7.4 Several atolls, several versions, one environment

Atoll **identity** (`archipelago.atoll.id`) drives names; the atoll **stack** is
the instance, and its name is free-form (D50). Two atolls and two versions of one
atoll, all in one environment:

| atoll id | stack | hostname (dev) | SSM prefix | SPA bucket |
|---|---|---|---|---|
| `pacific-atoll` | `dev` | `dev.pacific-atoll.<env>.<domain>` | `/archipelago/<env>/pacific-atoll/dev` | `spa-<acct>-pacific-atoll-dev` |
| `pacific-atoll` | `v2` | `v2.pacific-atoll.<env>.<domain>` | `/archipelago/<env>/pacific-atoll/v2` | `spa-<acct>-pacific-atoll-v2` |
| `laguna-atoll` | `dev` | `dev.laguna-atoll.<env>.<domain>` | `/archipelago/<env>/laguna-atoll/dev` | `spa-<acct>-laguna-atoll-dev` |

All three reference the same `archipelago-environment/<env>`; the difference is
entirely `Pulumi.<stack>.yaml` plus `-Pstack`, which is what makes a blue/green
atoll upgrade (two stacks side by side, one environment) a config exercise rather
than a second deployment project. Shared: VPC, NAT, cluster, keys, sub-zone,
cert, task roles. Not shared: ALB, distribution, bucket, task definitions, SGs,
and — for islands — databases and secrets. The `atoll.dnsSubdomain` override
(D49) lets an environment drop the atoll segment entirely: with it empty in
`prod`, the first row becomes `dev.<env>.<domain>`. A new atoll requires **no**
environment change — it adds its own stack config and carves its own slice
(§5.7.2) — and M9 rehearses exactly that.

## 6. Cross-provider configuration and secrets (D19–D21)

The IaC layer already has a provider seam (`CloudProvider`, §4.2): one
provider-agnostic extension + bean, per-cloud adapters behind it. Configuration
and secrets need the same treatment on the **runtime** side, because that is
where a BFF would otherwise import `software.amazon.awssdk:ssm` directly and
couple itself to AWS permanently.

Two halves, one convention:

| Half | Lives in | Owns |
|---|---|---|
| Write | `archipelago.pulumi-stack` via `CloudProvider.config()` / `.secrets()` | creating the SSM parameters / secrets, and the task role's read policy |
| Read | `core/spring/configuration` + `core/spring/configuration/<provider>` | turning those values into Spring properties without the app knowing which cloud it runs on |
| Namespace | documented once in `core/spring/configuration/README.md` | `/archipelago/<env>/<atoll-id>/<stack>/<owner>/<spring.property.key>` (D20, D46) |

### 6.1 Module layout and dependency rules

```
core/spring/configuration/          aggregator — SPI + Spring attach point
  spi/ConfigurationSource.java      non-secret, property-shaped values
  spi/SecretSource.java             single secret value, fetched on demand
  exception/ConfigurationSourceException.java
  ConfigurationSourceEnvironmentPostProcessor.java
core/spring/configuration/aws/      SSM Parameter Store + Secrets Manager
core/spring/configuration/gcp/      future: Secret Manager + Parameter Manager
core/spring/configuration/azure/    future: App Configuration + Key Vault
```

Rules copied from the `core/spring/authentication` → `.../google` precedent,
which is the framework's canonical aggregator + provider-sibling shape:

- **The aggregator is a leaf.** `archipelago.spring-lib` only (Lombok +
  `spring-boot-starter` arrive from the parent `core/spring/build.gradle`
  `allprojects` block; never re-declared). No cloud SDK, no `spring-web`, no
  JPA, and no dependency on `core/spring/authentication` / `atoll` / `web` —
  which is why it defines its own `ConfigurationSourceException` instead of
  reusing the auth module's `ConfigurationException`. Horizontals do not import
  each other.
- **A provider sibling declares the aggregator `api`** (the SPI types are the
  contract it consumes) and **the cloud SDK `implementation`** — consumers must
  never compile against `software.amazon.awssdk.*`; that is the entire point of
  the seam.
- Both register through `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  (matching `core/spring/jpa`, `atoll`, `authentication`). The aggregator *also*
  ships a `META-INF/spring.factories` entry for its
  `EnvironmentPostProcessor` — see §6.4.
- Consumer-isolation holds: no `core/` file may name a path under `examples/`
  (acceptance: `grep -r 'examples/' core/` is empty).

### 6.2 The namespace convention (D20)

One parameter path per property, with `/` mapped to `.` so the value lands on a
real Spring key and **no application code changes**:

| SSM / secret path | Spring property it becomes |
|---|---|
| `/archipelago/dev/pacific-atoll/dev/pacific-atoll/archipelago/security/google/client-id` | `archipelago.security.google.client-id` |
| `/archipelago/dev/pacific-atoll/dev/pacific-atoll/atoll/islands/0/base-url` | `atoll.islands[0].base-url` |
| `/archipelago/dev/pacific-atoll/dev/seashell-island/spring/datasource/url` | `spring.datasource.url` |

Shape: `/archipelago/<env>/<atoll-id>/<stack>/<owner>/<dotted.property.path>`, where
`<env>` is the mandatory `-Penv` label (D52), `<stack>` the Pulumi stack, and
`<owner>` the deploying project's island id (`pacific-atoll` for the atoll).
Consequences worth stating:

- each owner writes only its own subtree — `config().put(name)` prefixes the
  deploying project's owner id — while **reading** is bounded only by the env
  prefix: the environment's one task role can read any `/archipelago/<env>/*`
  parameter (D48, accepted risk R22), so isolation here is a convention enforced
  by the SPI, not an IAM boundary;
- `<env>` and `<stack>` in the path are what make two envs, two stacks and two
  accounts coexist in one SSM namespace without name collisions (D46);
- the leading `/archipelago/<env>/<atoll-id>/<stack>/` prefix is the **only**
  bootstrap value the container needs, passed as a plain env var
  (`ARCHIPELAGO_CONFIGURATION_SSM_PREFIX`), because it cannot come from SSM
  itself. Region comes from the AWS default provider chain
  (`AWS_REGION`, set by the stack).
- the root `/archipelago/<env>` is owned by the **environment** stack (§5.7.3):
  it creates the root marker and its role policy covers that whole prefix, so
  every tier of the namespace tree has exactly one owner; the env var still
  carries only `<env>/<atoll-id>/<stack>/<owner>`.

Precedence, stated once: the SPI's property source is inserted **above**
`application.yml` but **below** `systemEnvironment`, so deploy-time SSM values
beat the committed dev defaults in the apps' YAML while a one-off
`-e FOO=bar`-style environment override still wins. Anything else (a
`PropertySource` above `systemEnvironment`) would make the container
un-debuggable; anything below `application.yml` would make the committed
`${POSTGRES_URL:…localhost…}` defaults shadow production forever.

### 6.3 The SPI

Two interfaces, deliberately small. Neither knows about HTTP, AWS, or Spring
Web:

```java
package com.archipelago.core.configuration.spi;

/** Non-secret, property-shaped values (client ids, base URLs, feature flags). */
public interface ConfigurationSource {
    String name();                 // "aws-ssm" — appears in logs, never in consumers
    int order();                   // lower first; 0 for a provider default
    Map<String, String> load();    // Spring property key -> value
    default boolean enabled() { return true; }
}

/** A single secret value, fetched only when a consumer asks for it. */
public interface SecretSource {
    String name();
    Optional<String> fetch(String key);   // must never log the value
}
```

Provider discovery mirrors how Spring's own `EnvironmentPostProcessor` extension
point works — the aggregator hardcodes **no** provider name:

```java
// core/spring/configuration/src/main/resources/META-INF/spring.factories
org.springframework.boot.env.EnvironmentPostProcessor=\
com.archipelago.core.configuration.ConfigurationSourceEnvironmentPostProcessor

// core/spring/configuration/aws/src/main/resources/META-INF/spring.factories
com.archipelago.core.configuration.spi.ConfigurationSource=\
com.archipelago.core.configuration.aws.AwsSsmConfigurationSource
com.archipelago.core.configuration.spi.SecretSource=\
com.archipelago.core.configuration.aws.AwsSecretsManagerSecretSource
```

The aggregator's post-processor does
`SpringFactoriesLoader.loadFactories(ConfigurationSource.class, classLoader)`,
filters by `enabled()`, sorts by `order()`, and merges the results (first source
wins on duplicate keys) into one `MapPropertySource` named `archipelagoConfiguration`.
`SecretSource` is exposed as a `@ConditionalOnMissingBean` bean from the
aggregator's auto-configuration so tests can stub it and a consumer can replace
it — the same guard pattern `AtollRemotesAutoConfiguration` already uses.

Failure policy: `load()` throwing wraps into `ConfigurationSourceException` and
fails startup, because a half-configured BFF serving 500s is worse than a task
that never becomes healthy and gets rolled back by ECS. Escape hatch:
`archipelago.configuration.fail-on-error=false` for local runs.

### 6.4 Where it attaches to Spring (and why not an `@AutoConfiguration`)

`@AutoConfiguration` runs **after** the `Environment` is built, which is too late
for anything the container reads during configuration: `spring.datasource.*`
(bound while `DataSourceAutoConfiguration` builds the pool), `logging.level.*`,
`management.endpoints.*`, and profile-specific overrides. So the property source
has to be installed by an `EnvironmentPostProcessor`:

- order it `Ordered.HIGHEST_PRECEDENCE + 20` so it runs **after**
  `ConfigDataEnvironmentPostProcessor` (`HIGHEST_PRECEDENCE + 10`), which is what
  loads `application.yml` — otherwise we would not know what we are overriding;
- insert with
  `environment.getPropertySources().addAfter(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, source)`,
  which yields exactly the precedence §6.2 states (above YAML, below env vars);
  fall back to `addLast` when that source is absent (unit tests).

The `SecretSource` bean is a plain `@AutoConfiguration`, since it is only pulled
by application beans. Secrets are **not** projected into the property source:
that would put them in `/actuator/env` and in any `configprops` dump. Consumers
that need one (a signing key, a future provider's client secret) inject
`SecretSource` and call `fetch` where the value is used. Belt and braces: the
aggregator registers a `SanitizingFunction` for keys under
`archipelagoConfiguration` so accidental exposure through actuator is masked
even for values that do not contain the word `secret`.

### 6.5 The AWS implementation (`core/spring/configuration/aws`)

```groovy
// core/spring/configuration/aws/build.gradle
plugins { id 'archipelago.spring-lib' }
description = 'core-spring-configuration-aws — SSM Parameter Store + Secrets Manager sources'

dependencies {
    api project(':core:spring:configuration')            // the SPI is the contract
    implementation "software.amazon.awssdk:ssm"          // implementation: consumers
    implementation "software.amazon.awssdk:secretsmanager" //  must not see the SDK
}
```

Verbs and their AWS calls:

| Path | Call | Notes |
|---|---|---|
| `ConfigurationSource.load()` | `ssm:GetParametersByPath` on `<prefix>/<owner>`, `recursive(true)`, `withDecryption(true)` | paginate (SSM returns ≤10 parameters/page); strip prefix, map `/`→`.`, drop empty values |
| `SecretSource.fetch(key)` | `secretsmanager:GetSecretValue` | key is the secret name from `archipelago.configuration.aws.secrets.*`; if the payload is JSON, `key#field` selects a field |

Limits to respect (they are why the convention uses one parameter per property,
not one JSON blob): **4 KB per parameter value**, **10 KB per response**, and no
`#`/`:`/`?` in a parameter name. Credentials come from the AWS default provider
chain — ECS task role in the cloud, `aws sso login` + `AWS_PROFILE` locally.
There is no static-key code path to misuse. Least-privilege policy, emitted by
the stack (§6.6) and mirrored in this module's README:

```json
{ "Effect": "Allow",
  "Action": ["ssm:GetParametersByPath", "ssm:GetParameters"],
  "Resource": "arn:aws:ssm:us-east-2:<account>:parameter/archipelago/<env>/pacific-atoll/dev/<owner>/*" },
{ "Effect": "Allow", "Action": ["secretsmanager:GetSecretValue"],
  "Resource": "arn:aws:secretsmanager:us-east-2:<account>:secret:<owner>/*" }
```

(plus `kms:Decrypt` on the environment's `kmsConfigKeyArn`, which the stack reads as
a pass-through export rather than hardcoding a key id — §5.7.3). The key policy is
deliberately **not** enumerated per task role: its `kms:ViaService` condition
already admits `ssm` for the whole account. Nor does a new atoll or island add any
IAM (D48): the document above is what `config().policyForEnv()` emits for the
environment stack, whose one role covers the whole `/archipelago/<env>/*` prefix.

### 6.6 The IaC half: `CloudProvider.config()` / `.secrets()`

The provider-agnostic extension from §4.2 grows two accessors, so a stack never
names an AWS resource type — the same reason `alb(...)`/`ecrRepo(...)` are on the
provider and not in the stack program:

| SPI operation | AWS realization (`AwsProvider`) |
|---|---|
| `config().put(name, value)` | `aws:ssm/Parameter` (String, standard tier, encrypted with the environment's `kmsConfigKeyArn`) |
| `config().policyForEnv()` | the IAM policy document in §6.5, scoped to `/archipelago/<env>/*` — attached to the environment's one role, never created here (D48) |
| `secrets().define(name, json)` | `aws:secretsmanager/Secret` + `SecretVersion`, `recoveryWindowInDays` from config |
| `secrets().arnOf(name)` | reference for the task definition's `secrets` block |

Each stack calls `config().put` for its own `<owner>` subtree only and creates
**no IAM at all** (D48): the environment's single task role already carries the
env-scoped policy from §6.5, so a stack only reads `taskRoleArn`. The "each island
writes only its own prefix" convention is enforced by the provider (`put`
prefixes the project's owner id), which is what keeps islands independently
deployable (§5.6) — reads are env-wide by design (R22).

The provider's KMS key ARN is **not** SPI state: the stack program holds the
environment `StackReference` and passes the ARN into `config().policyForEnv()`,
so `CloudProvider` stays environment-agnostic, the key id never becomes a config
literal, and the same provider code works against any environment stack
(§5.7.3).

### 6.7 What actually moves (D21)

| Value today | Today | After M7 |
|---|---|---|
| Google client id (atoll) | committed literal in `application.yml` | SSM `…/pacific-atoll/archipelago/security/google/client-id`, still with the committed value as the dev fallback |
| Island `baseUrl` (atoll registry) | `atoll.islands[].baseUrl` in `application.yml` | SSM `…/pacific-atoll/atoll/islands/0/base-url` — the property-source precedence in §6.2 makes it win, with **no change to `core/spring/atoll`** and no change to `AtollRemotesProperties`. List binding is index-based, so this overrides an existing entry rather than adding one (dynamic add/remove is OQ7) |
| DB URL / user / password (island) | `${POSTGRES_URL:…}` env placeholders | **unchanged** — stays in the task definition `secrets` block. Container-level secrets should not round-trip through Spring at all (D21) |
| Everything else | — | stays env/config until there is a reason; the SPI is a seam, not a mandate to move every property |

### 6.8 What a second provider costs

`core/spring/configuration/gcp` = two SPI implementations, one
`spring.factories` file, a `build.gradle` with the aggregator on `api` and the
GCP SDK on `implementation`, one README documenting its namespace mapping and its
IAM-equivalent. Nothing in the aggregator changes; no consumer changes; the IaC
side adds a `GcpProvider` implementing the same `CloudProvider` (§4.2) and
`ConfigStore`/`SecretStore`. That is the whole portability claim, and it is worth
stating plainly: the *contract* is the namespace convention in §6.2, not the
Java API — a GCP store keyed by the same paths is drop-in compatible even if its
call shape differs.

## 7. Build wiring

### 7.1 Container images vs static hosting (D4 clarification)

Four deployables, two artefacts kinds:

| Deployable | Artefact | Why |
|---|---|---|
| atoll BFF (`atoll-spring-service`) | ECR image, Fargate service on 8090 | It is a JVM process |
| seashell BFF (`seashell-island/spring-service`) | ECR image, Fargate service on 8080 | Same |
| atoll SPA (`atoll-react-ui`) | `dist-spa/` → S3 + CloudFront OAC | Static bundle; nginx served it as files locally. A container would add a nginx image, a task, and an ALB target for zero benefit |
| seashell SPA (`seashell-island/react-ui`) | `dist-spa/` → S3 + CloudFront OAC | Same |

So **two Dockerfiles**, not four. If you want SPA-in-container instead (e.g. to
keep a per-island nginx), the only change is: apply `archipelago.docker-image`
+ `archipelago.publish-container-ecr` to the `react-container` module — its tier
scaffolds a `nginx:1.27-alpine` Dockerfile + `nginx.conf` and stages the static
bundle (via `-Parchipelago.container.staticDir=dist-spa`) into
`build/docker/dist/` (D42, D43). The rest of this plan is unaffected.

The BFF Dockerfiles are **tier-scaffolded, not hand-written** (rev 18): applying
`archipelago.publish-container-ecr` to a `spring-service` module provisions a
stock Dockerfile (idempotent; `scaffoldContainerDockerfile -Poverwrite=true` to
regenerate) and registers `stageContainerContext`, which stages the bootJar as
`build/docker/app.jar`. The image declares no port — `application.yml`'s
`server.port` (8090/8080) binds, overridable by `SERVER_PORT` (D45).

```dockerfile
# examples/pacific-atoll/atoll-spring-service/Dockerfile (scaffolded)
# This image declares no port: the app binds `server.port` from
# application.yml (or the `SERVER_PORT` env var).
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY app.jar app.jar
ENTRYPOINT ["java","-jar","/app/app.jar"]
```

Deliberate choice: the jar is built by Gradle, never by Docker, so the image
step stays a `COPY`; the single-file `build/docker/` context (D43) replaces the
`build/libs` glob that stale version-scoped jars also matched. The alternative
(multi-stage, `COPY . .` + `./gradlew bootJar` inside the image) drags the whole
repo into the context; the staged single-artifact context makes that unnecessary
and needs no `.dockerignore`.

### 7.2 SPA base paths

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
`pathPrefix` from `Pulumi.<stack>.yaml` and M5 asserts the two agree.

### 7.3 Configuration matrix

| Where | Key | Value in dev | Source |
|---|---|---|---|
| (derived) | account id | `aws sts get-caller-identity --query Account` (authoritative) | D30 — no literal, no file to edit |
| (derived) | region / profile | `AWS_REGION` or `aws configure get region` / `AWS_PROFILE` or the CLI default chain | D30; `-Parchipelago.aws.region\|.profile` override |
| `gradle.properties` | `archipelago.aws.account-id` | **omit** — set only to *assert* the account (e.g. a shared CI runner) | D16/D30; a mismatch fails the build |
| `~/.gradle/gradle.properties` | `archipelago.pulumi.state-backend` | optional override; default is derived per environment (D33, default `dev`) with `${accountId}`/`${env}` substitution. No passphrase — KMS (D32). `pulumiLogin` runs `pulumi login` | D27/D30/D32/D33 |
| `-P` / `gradle.properties` | `archipelago.pulumi.autoProvision` | `false` — opt-in to create the bucket + KMS alias inline on `pulumiUp` (D36) | D36 |
| `Pulumi.<env>.yaml` (environment) | `network.vpcCidr`, `network.azCount`, `network.natCount` | `10.42.0.0/16`, `2`, `1` | §5.7.2, D51 |
| `Pulumi.<env>.yaml` (environment) | `domain`, `hostedZoneName` (+ pinned `hostedZone.create=false`) | `archipelago-architecture.com` | §5.7.3, D38 |
| `-Penv` / `pulumi { environment }` | environment label | **required** for atoll and island (D52); `dev` default only for the environment tier | one value drives the backend (D33), the `archipelago-environment/<env>` reference, the DNS label, the SSM prefix and the role lookup |
| `Pulumi.dev.yaml` (atoll/island) | `archipelago.environment` | `dev` | **required**, must equal the label (D53); the environment stack name is derived, so there is no `environment.stack` key |
| `Pulumi.dev.yaml` (island) | `archipelago.atoll.stack` | `dev` | **required** — the atoll stack this island references (D54) |
| `Pulumi.dev.yaml` (atoll) | `archipelago.atoll.id`, `archipelago.atoll.dnsSubdomain`, `domain`, `googleClientId` | `pacific-atoll`, default, apex domain, client id | identity + DNS label (D13, D24, D49) |
| `Pulumi.dev.yaml` (atoll) | `atollBff.desiredCount`, `cpu`, `memory` | `1`, `256`, `512` | stack config |
| `Pulumi.dev.yaml` (island) | `rds.instanceClass`, `rds.allocatedStorage` | `db.t4g.micro`, `20` | stack config |
| ECS task env (atoll BFF) | `ATOLL_ISLANDS_0_BASEURL` | `https://app.<domain>/seashell/` | island registry; must be the **public** URL or the iframe `src` and `allowedOrigins` are wrong |
| ECS task env (atoll BFF) | `ARCHIPELAGO_SECURITY_GOOGLE_CLIENTID` | same client id as stack config | relaxed binding for `archipelago.security.google.client-id` |
| ECS task secret (island) | `POSTGRES_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | from Secrets Manager | §5.5 |
| ECS task env (both BFFs) | `ARCHIPELAGO_CONFIGURATION_SSM_PREFIX` | `/archipelago/<env>/pacific-atoll/dev/<owner>` | **from M7** — the only config bootstrap value (§6.2) |
| Google console (manual) | Authorized JS origin + redirect URI | `https://app.<domain>` | outside Pulumi — M6 checklist item |

`-Penv=<env>` is mandatory for every atoll and island task (D52): an omitted or
mistyped label cannot silently land in `dev`'s backend, and the value is asserted
against `archipelago.environment` before Pulumi runs (D53).

M7 changes **where** two of these are read from, not what they contain: the atoll
`ATOLL_ISLANDS_0_BASEURL` / `ARCHIPELAGO_SECURITY_GOOGLE_CLIENTID` env vars
become SSM parameters under the atoll's own prefix (§6.7), while the island's
`POSTGRES_*` secrets stay in the task definition's `secrets` block (D21).

The atoll's `atoll.islands[0].baseUrl` lives in the **island's** public URL,
which creates a small ordering wrinkle: the atoll BFF needs the final domain
before the island exists. Because the domain is deterministic
(`app.<domain>` + `/seashell/`), the atoll stack can be deployed first with that
value and the island second — no circular dependency, just an ordering note in
M4/M5.


## 8. Milestones and verification

Each milestone is independently verifiable and independently revertible. Stop
for review after each (per `AGENTS.md` §5 "acting on steps defined in a markdown
file").

### M0 — Prerequisites (no repo changes)

Run the checklist in `dev-log/iac/aws-manual-prerequisites.md`; **M0 is done**
(MP1–MP9 done, MP10's certificate half waits for M3, MP11 belongs to M6).

1. MP4 — CLIs installed (done: `pulumi` 3.278.0, `awscli` 2.43.1).
2. MP3 — SSO profile `ArchipelagoAdmin` over the `archipelago-admin` session
   (done: account `273397486240`, `AdministratorAccess`, `us-east-2`).
3. MP5 — state bucket `archipelago-pulumi-state-273397486240` in `us-east-2`,
   versioned, public access blocked (done, D27; verified 2026-12-02).
4. MP6 — `./gradlew :examples:pulumi-smoke:pulumiBootstrapState -Penv=dev`
   (creates `s3://archipelago-pulumi-state-273397486240-dev` + the KMS alias,
   idempotent, D36), then `./gradlew :examples:pulumi-smoke:pulumiLogin -Penv=dev`.
   No passphrase and no properties file needed: the derived identity is the
   credential (D30/D32).
5. Route53 is **not** part of M0 and not automated: MP8 created the apex zone by
   hand (`Z0892798WLNH7DIJRVPH`) and MP9 delegated it at the registrar, so D38
   pins the environment to `hostedZone.create=false` + `delegated=true` and a single
   up issues both certs. The duplicate zone left by the earlier manual run was
   deleted 2026-12-08, so the by-name lookup is unambiguous.

**Verify:** `pulumi version` (≥ 3.100), `pulumi whoami --verbose` shows the S3 backend,
`aws sts get-caller-identity --profile ArchipelagoAdmin` returns
`assumed-role/AWSReservedSSO_AdministratorAccess_*` in `273397486240`, and
`aws s3api get-bucket-versioning --bucket archipelago-pulumi-state-273397486240`
returns `Enabled`.

### M1 — Plugin port + a smoke stack

Deliver §4.1–§4.4 plus a throwaway `examples/pulumi-smoke` module whose program
creates one S3 bucket named `smoke-<stack>-<suffix>`, where the suffix is the
first 8 hex chars of `sha256("<accountId>:<stack>")` — stable across commits, so
a replacement on every commit cannot mask a `no changes` result — and logs
`bean.gitBranch()`, `bean.stack()`, and `bean.image(...)` keys. The smoke stack
is deliberately **not** production code; it proves in-process bean injection, the
event formatter, and the task graph before any AWS resource exists.

**Verify:** `./gradlew :examples:pulumi-smoke:pulumiPreview -Pstack=dev` prints
the formatted tree and "1 to create" **with no account id anywhere in the
invocation**; `pulumiUp` then `aws s3 ls | grep smoke-dev`; `pulumiDestroy`;
`pulumiStackList`; no `InaccessibleObjectException` and no `--add-opens` needed
on Java 21.0.9.

**Done (2026-12-03)** on stack `mark` against the real S3 backend + KMS provider:
preview, `pulumiUp` (`1 replaced, 1 unchanged`, then `2 unchanged` on the repeat),
`pulumiDestroy` (`2 delete`, bucket gone) and `pulumiStackRm`; the tree is
rendered by our formatter, no account id appears in any command line, and no
`--add-opens` was needed. Details in
`dev-log/iac/aws-atoll-deployment-execution.md`.

**Negative checks (D30):** `-Parchipelago.aws.account-id=<other>` fails with a
mismatch error; an expired SSO session falls back to
`aws configure get sso_account_id` when only the account is needed and otherwise
fails with an `aws sso login --profile …` hint; a caller ARN ending in `:root`
is refused.

### M1.5 — Operator bootstrap scripts (2026-12-08)

Closes the gap between "MP1–MP10 exist as prose" and "one command can be re-run":
the account-level elements `pulumiBootstrapState` does **not** own are now
scripts, so running a step twice can no longer create a duplicate zone (the
`Z0574402E4MVK4P9SLYC` incident of 2026-12-08).

Delivers `scripts/lib/common.sh`, `scripts/aws-bootstrap.sh`,
`scripts/dev-setup.sh`, `scripts/README.md` — repo root, Bash 3.2 (macOS
`/bin/bash`), no `jq` (JSON read through `aws --query`).

- **Delegated, not duplicated (D36):** the per-env bucket + KMS alias stay owned by
  `<project>:pulumiBootstrapState`; `aws-bootstrap.sh` calls it.
- **Owned here (D38):** the apex zone — reuse by name, else create with the three
  tags; **hard stop** when two zones share the name (report both ids, delete nothing).
- **Check only:** live delegation vs. the zone's NS (MP9), the pre-D33 bucket, the
  MP10 DNS/ACM battery.
- **Machine-local (`dev-setup.sh`):** toolchain floor (pulumi ≥ 3.100), SSO profile
  keys, commented `~/.gradle/gradle.properties` seed at `chmod 600`, `pulumiLogin`
  + `pulumi whoami`. Identity stays derived (D30); no secret is written (D32).
- Every mutation needs `--yes` (or an interactive `y`); `--dry-run` executes none.

**Verify:** `bash -n scripts/*.sh scripts/lib/common.sh`;
`./scripts/aws-bootstrap.sh --dry-run` on the live account finds the zone, shows the
tag upsert as the only mutation, reports the live delegation matching and both ACM
lists empty; `--account-id <wrong>` exits 1 before any mutation;
`dev-setup.sh --dry-run` prints the properties block without writing it.

**Done (2026-12-08):** all of the above pass against account `273397486240`. The
pre-D33 bucket `archipelago-pulumi-state-273397486240` is **empty** (0 objects under
`.pulumi/`), so it is safe to retire by hand. Details in
`dev-log/iac/aws-bootstrap-scripts.md`.

### M2 — ECR publish path

Deliver §4.6, the two Dockerfiles, and `archipelago.publish-container-ecr` on both
BFF modules.

**Done (2026-12-08):** plugin + the `determineEcrRepoName` fix (D40), the new
step 5 in `scripts/aws-bootstrap.sh` fed by `scripts/lib/ecr-repos.txt` (D39), the
two Dockerfiles, and both consumers wired. Verified against account
`273397486240`: both repositories created `IMMUTABLE` + `scanOnPush=true` (second
script run reports `exists` for both); `dockerPublishImage` pushed
`…/examples/pacific-atoll/atoll-spring-service:feature-IaC-0954b706`
(`sha256:a9f2d35…`); `docker run -p 8090:8090 <ref>` +
`curl localhost:8090/api/auth/me` → `401`; a second publish is an immutability
no-op; a missing repository fails with the script command in the message. Note:
`bootJar { archiveFileName = 'app.jar' }` replaced the planned
`COPY build/libs/*.jar` glob — stale version-scoped jars in `build/libs` match the
glob too. The `archiveFileName` rename was itself **superseded in rev 18**: tiers
now scaffold the Dockerfile and stage the bootJar into a single-file
`build/docker/` context (D42/D43), so `build/libs` keeps its conventional names
and no jar is renamed.

**Verify (rerun):** `./gradlew :examples:pacific-atoll:atoll-spring-service:dockerPublishImage
-Parchipelago.aws.profile=<p>`; `aws ecr describe-images --repository-name
examples/pacific-atoll/atoll-spring-service --query 'imageDetails[].imageTags'`;
`docker run -p 8090:8090 <ref>` then
`curl -s -o /dev/null -w '%{http_code}' localhost:8090/api/auth/me` → `401`
(app up, gate working).

### M3 — Environment stack (§4.10, §5.7)

Deliver `core/pulumi/environment`, `core/pulumi/environment/aws`, and the thin
`examples/environment-stack` program, with the *smallest* useful environment: VPC
(`network.vpcCidr`), IGW + public route table, one reserved infra subnet per AZ,
`network.natCount` NAT gateways, cluster, both KMS keys, the apex zone looked up
by name (D38), the SSM root `/archipelago/<env>`, and one runtime task role
(D48). No atoll resources — the environment is atoll-agnostic; this milestone is
the one that proves `ComponentResource` reuse (§3) before M4 depends on it.
**One** up: D38 pins `hostedZone.create=false` (zone `Z0892798WLNH7DIJRVPH`,
delegated per MP9, duplicate deleted 2026-12-08).

**Verify:**
```
./gradlew :examples:environment-stack:pulumiUp -Pstack=dev  # net, cluster, keys, role
aws ec2 describe-vpcs --region us-east-2 --filters Name=tag:archipelago:env,Values=dev
aws ec2 describe-subnets --region us-east-2 --filters Name=tag:archipelago:env,Values=dev  # one infra subnet per AZ
aws ec2 describe-nat-gateways --region us-east-2 --filter Name=tag:archipelago:env,Values=dev  # count == natCount
aws ecs list-clusters --region us-east-2 | grep archipelago-dev
aws kms describe-key --region us-east-2 --key-id alias/archipelago/dev-config
aws iam get-role --role-name archipelago-dev-task
aws ssm get-parameter --region us-east-2 --name /archipelago/dev
```
Also: `pulumiDestroy` on it succeeds from clean and its **duration is recorded**
in `m3-environment-stack.md`, then one re-up proves the environment re-provisions;
`pulumiPreview` with a `network.vpcCidr` smaller than `/24` **fails before** the
deploy (§5.7.2); unit tests cover the infra-subnet carve and the
`DnsLabel` sanitizer (D50); a service-less `kms:ViaService` decrypt is impossible
from outside the account (key-policy sanity check).

**Rev 20 precondition for M4 (D53):** add the `env` output to `EnvironmentOutputs`
and the environment program (`bean.environment()`), then one
`pulumiUp -Pstack=dev` on the env stack — the preview must show **only**
`1 output updated`, no resource change.

### M4 — Atoll stack: edge, both SPAs, atoll BFF

**Step 1 (rev 20, D52–D53):** the `build-plugin` change — `PulumiStackExtension`
gains `requireEnvironment`; `PulumiStackPlugin.resolveEnvironment` throws from the
task action when it is true and neither `-Penv` nor `pulumi.environment` is set,
and `StackConfig` cross-checks `archipelago.environment` against the label before
any Pulumi call; unit tests for missing env, mismatch, and the env tier's `dev`
default. The atoll module sets the flag now; M5's island module inherits it.

Deliver §5.1 (atoll side), §5.2.2, §5.3, §5.4, and the seashell SPA upload path
(bucket + objects only; the island stack lands in M5). The atoll reads the
environment outputs of M3, asserts `env` (D53), and re-exports the pass-throughs
of §5.1.1 plus `environment`/`atollId` (D54). Every command carries `-Penv=dev`.

**Verify:**
```
./gradlew :examples:pacific-atoll:pulumi:pulumiPreview              # fails: no env (D52)
./gradlew :examples:pacific-atoll:pulumi:pulumiPreview -Penv=prod   # fails: config says dev (D53)
curl -sI https://app.<domain>/                       # 200, text/html
curl -sI https://app.<domain>/assets/<hashed>.js     # 200, immutable cache header
curl -sI https://app.<domain>/some/deep/link         # 200, text/html (function fallback)
curl -s  https://app.<domain>/api/auth/me -o /dev/null -w '%{http_code}\n'   # 401
curl -sI https://<alb-dns>                           # 403 (CloudFront-only SG + header check)
curl -sI https://app.<domain>/seashell/assets/nope.js # 404, NOT html
```


### M5 — Seashell-island stack

Deliver `examples/seashell-island/pulumi` (§5.1 island side, §5.5): the single
atoll `StackReference` built from `archipelago.atoll.stack`, with assertions on the
atoll's `environment`/`atollId` exports (D54), TG 8080, listener rule priority 100
on `/seashell/api/*`, ECS service, RDS, Secrets Manager, Flyway-at-boot. The
module sets `requireEnvironment` (D52) and every command carries `-Penv=dev`.

**Verify:**
```
./gradlew :examples:seashell-island:pulumi:pulumiPreview            # fails: no env (D52)
./gradlew :examples:seashell-island:pulumi:pulumiPreview -Penv=dev  # succeeds
curl -s  https://app.<domain>/seashell/api/v3/api-docs | head -c 200   # JSON
curl -sI https://app.<domain>/seashell/            # 200, text/html
curl -sI https://app.<domain>/seashell             # 301 -> /seashell/
curl -sI https://app.<domain>/seashell/api/nope    # 404 JSON from the BFF, not html
aws ecs execute-command ... --command "psql \$POSTGRES_URL -c '\dt'"  # beach/sea_shell tables
```

### M6 — Authentication and the atoll registry

- Google Cloud Console: add `https://app.<domain>` as an authorized JavaScript
  origin and redirect URI (manual, cannot be done from Pulumi).
- Atoll BFF task env: `ARCHIPELAGO_SECURITY_GOOGLE_CLIENTID`,
  `ATOLL_ISLANDS_0_BASEURL=https://app.<domain>/seashell/`. Env vars are the v1
  mechanism because they are the fastest to verify; M7 moves the registry entry
  to SSM (§6.7) without changing these verification steps.

**Verify:** `curl -H "Authorization: Bearer $TOKEN"
https://app.<domain>/api/atoll/remotes` → the manifest with the seashell
`baseUrl`; browser: sign in, the island iframe mounts, the bearer handshake
completes (the same end state as
`dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md`,
but over HTTPS at a real domain).

### M7 — Configuration and secrets SPI (§6)

New modules + the plugin's `config()`/`secrets()`, in this order:

1. `core/spring/configuration` — SPI, `EnvironmentPostProcessor`, `SecretSource`
   auto-config (§6.3, §6.4). Test first: an isolated `Environment` with a stub
   `ConfigurationSource` (registered through a test `spring.factories`) proves
   `foo.bar` lands above `application.yml` and below a system property/env var.
2. `core/spring/configuration/aws` — SSM Parameter Store + Secrets Manager
   sources (§6.5), plus the two `settings.gradle` `include` lines and a short
   README carrying the namespace table and the IAM policy.
3. `archipelago.pulumi-stack`: extend `CloudProvider` with `config()` /
   `secrets()`; implement both in `AwsProvider` (§6.6). The atoll and island
   stacks write their own `<owner>` subtree only and create no IAM (D48) — the
   environment role's policy already covers `/archipelago/<env>/*`.
4. Move exactly one value end-to-end: the atoll's island `baseUrl` (§6.7). The
   Google client id keeps its committed default in v1.

**Verify:** `aws ssm get-parameters-by-path --path
/archipelago/dev/pacific-atoll/dev/pacific-atoll --recursive` lists the params;
`curl https://app.<domain>/api/atoll/remotes` still returns the seashell entry,
now sourced from SSM rather than YAML; locally,
`ARCHIPELAGO_CONFIGURATION_SSM_PREFIX=/archipelago/dev/pacific-atoll/dev/pacific-atoll
AWS_PROFILE=<p> ./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun`
starts, logs `Configuration source aws-ssm loaded N properties` and logs **no**
values. Negative test: delete the parameter → boot fails with
`ConfigurationSourceException` only when `archipelago.configuration.fail-on-error=true`.

### M8 — Hardening pass

SG lockdown re-checked, no secret literals in task definitions, log retention
14 days, ECS deployment circuit breaker + rollback, CloudFront access logging,
AWS Budget alarm, `./gradlew :examples:pacific-atoll:pulumi:pulumiRefresh`
reports no drift, and one `destroy`/`up` cycle from empty.

### M9 — Whole-account orchestration and portability (§5.6)

Deliver the root `pulumiUpAll` / `pulumiDestroyAll` aggregator tasks, the single
`islands` list in `Pulumi.<stack>.yaml`, the `atolls` list for the aggregator, and
behavior generation from it (D18) so the atoll
stack stops hardcoding seashell. The aggregator takes `-Penv=<env>` once (a
project property reaches every tier) and fails fast if it is missing (D52).

**Verify:**
```
1. ./gradlew pulumiUpAll -Penv=dev -Pstack=dev        # from empty: all three tiers, one run
2. ./gradlew :examples:seashell-island:pulumi:pulumiDestroy -Penv=dev
   curl -sI https://app.<domain>/                     # still 200 — atoll untouched
3. ./gradlew pulumiUpAll -Penv=dev -Pstack=dev        # island restored, atoll no-op
4. ./gradlew :examples:pacific-atoll:pulumi:pulumiDestroy -Penv=dev
   aws ec2 describe-vpcs --filters Name=tag:archipelago:env,Values=dev
                                                      # still there — environment untouched
5. ./gradlew pulumiUpAll -Penv=dev -Pstack=dev        # atoll + island back, environment no-op
6. # a second atoll on the same environment (§5.7.4): add Pulumi.laguna.yaml
   #   (archipelago.atoll.id=laguna-atoll, its own hostname + CIDR slice), then
   ./gradlew :examples:pacific-atoll:pulumi:pulumiUp -Penv=dev -Pstack=laguna  # own bucket/SSM prefix
7. ./gradlew pulumiDestroyAll -Penv=dev               # aws ecs list-clusters / rds
                                                      # describe-db-instances / s3 ls all empty
8. AWS_PROFILE=<b> ./gradlew pulumiUpAll -Penv=dev -Pstack=dev \
       -Parchipelago.aws.account-id=<b> -Parchipelago.aws.profile=<b>
   # same end state, zero edits (-Penv=dev-b for a distinct env label); then
   # pulumiDestroyAll in account b
9. ./gradlew pulumiUpAll -Pstack=dev                  # fails: no env (D52)
```

Step 4 is the one D22 exists for: an atoll destroy that leaves the network, the
cluster, the keys and the certificate alone.

### M10 — Docs and ADR

- `examples/README.md`: replace "Examples are **not** deployed anywhere" with the
  IaC-is-part-of-the-example statement (D5) — AWS first, GCP/Azure planned.
- `documentation/architecture/patterns.md:38-39`: the plugin table now matches
  the source (`pulumi-lib` = library, `pulumi-stack` = lifecycle,
  `publish-container-ecr` = image publishing) — resolves the conflict found in
  §3.
- `core/pulumi/README.md`: new (the module has none today) — module purpose,
  bean/interface contract, "additive-only" binary-compat rule from §4.9.
- `core/pulumi/environment/README.md` + `.../aws/README.md`: new — a
  `Level: environment` line (see `documentation/architecture/deployment-levels.md`),
  the `EnvironmentSpec` surface, the slice rules (§5.7.2), the export contract
  (§5.1.1), the role-instance rule (D48), and the checklist for adding a provider
  (one module + one `META-INF/services` line).
- `examples/README.md`: also mention `examples/environment` as the thin program
  that consumes the library rather than a place where environment code lives (D23).
- `documentation/architecture/deployment-levels.md`: new — the
  account/environment/stack vocabulary, the bash→bootstrap→Pulumi boundary,
  one-stack-per-env, the role ladder with accepted risk R22, and the required
  `Level:` line. Add the rule that a stack's environment name is a **required**
  deploy input, never defaulted (D52), asserted against stack config (D53) and
  against each parent tier's `environment` export (D54).
- `documentation/architecture/README.md` + root `README.md`: index that page.
- `core/spring/configuration/README.md` + `.../aws/README.md`: new — namespace
  convention (§6.2), SPI contract, IAM policy, precedence rules.
- `core/spring/README.md`: add the `configuration` family to the aggregator's
  "what lives where" list (it enumerates every spring subproject, and the
  read-before-edit gate makes a stale list expensive).
- `examples/pacific-atoll/dev-proxy/README.md`: one line that nginx.conf mirrors
  the AWS behavior table in §5.3.
- `dev-log/iac/README.md`: append this session to the chronology.

## 9. Risks

| # | Risk | Mitigation |
|---|------|------------|
| R1 | **Composite-build type sharing** (§4.9): `build-plugin` cannot see `core/pulumi` as a project dependency | D31: reflective linkage inside the program's `URLClassLoader` — no artifact dependency, so a fresh clone builds; `PulumiBeanFactory` holds the names, `PulumiGradleBean.of(...)`/`setBean` stay additive |
| R2 | Pulumi + AWS CLIs are absent on this machine | M0, before any code |
| R3 | Google OAuth rejects the new origin / redirect URI | M6 checklist; the local flow already proved the shape via mkcert at `dev.archipelago-architecture.com` |
| R4 | `BASEURL`-driven `allowedOrigins` derived from `/api/atoll/remotes`: a wrong (internal ALB) URL silently breaks the postMessage handshake | Always the **public** CloudFront URL; M6 asserts it |
| R5 | CloudFront cannot do per-behavior HTML fallbacks via error responses | CloudFront Function (§5.4) attached to SPA behaviors only |
| R6 | `/api/*` vs `/seashell/api/*` mix-up | Both curled in M4/M5; path table in §5.3 copied from nginx.conf |
| R7 | Stale hashed assets accumulate in S3 | Accepted for v1; OQ3 |
| R8 | `pulumi-aws` v7 API drift vs. the v6 examples read from omega | Pin exactly; M1 smoke stack validates the SDK surface before M4 |
| R9 | Cost surprise (NAT, RDS, CloudFront egress) | Single NAT, `db.t4g.micro` single-AZ, 14-day log retention, budget alarm at M8 |
| R10 | The atoll stack owns the edge, so `pulumiDestroy` on it takes that atoll's whole edge down for its islands | Documented ordering: destroy islands first, then the atoll; `prod` gets deletion protection on RDS + the buckets; `pulumiDestroyAll` encodes it (§5.6.2). The network, cluster, keys and cert survive, because they are the environment's (§5.7.1) |
| R11 | A config SPI implemented as `@AutoConfiguration` silently misses early-bound properties (`spring.datasource.*`, `logging.*`) | `EnvironmentPostProcessor` is mandatory, ordered after `ConfigDataEnvironmentPostProcessor` (§6.4); M7's test asserts an `application.yml` value is beaten |
| R12 | An island deployed before the atoll knows about it → `404` on `/seashell/api/*` and a missing SPA behavior | Order is atoll-then-island (§5.6.1); `pulumiUpAll`'s `mustRunAfter` makes it structural, and M9 step 1 proves it from empty |
| R13 | Wrong destroy order leaves orphaned island resources or a half-torn edge | `pulumiDestroyAll` reverse-orders with `mustRunAfter`; the manual path is documented (§5.6.1) |
| R14 | SSM/Secrets sprawl (4 KB per parameter, one parameter per property, cost per API call) | Only Spring-shaped config moves (§6.7); env vars and the task-def `secrets` block stay the default for everything else |
| R15 | The environment is a shared blast radius — a bad environment change affects every atoll in the account | Environment changes are preview-reviewed, rare by design (§5.7.1); `pulumiDestroyAll` destroys atolls before the environment; it holds no `<stack>`-scoped config, so a typo cannot silently hit one atoll only |
| R16 | The task role cannot decrypt the environment's parameters because the key policy enumerates principals | Keys delegate through `kms:ViaService` conditions (§5.7.3) instead of principal lists, so the environment's one role can decrypt without a key-policy edit |
| R17 | CIDR overlap or exhaustion when a second atoll is added | Each atoll carves its own slice and validates it against `vpcCidr` + `reservedCidrs` (§5.7.2); cross-atoll overlap is the atoll's responsibility (a documented CIDR registry is the interim answer, IPAM the eventual one) |
| R18 | Certificate sprawl: a deployment in a region other than `us-east-2` needs a third cert, and a listener wired to the wrong one fails only at deploy time | The region is fixed by D26 and validated in config; the ALB listener takes `regionalCertArn`, CloudFront takes `wildcardCertArn` — M3/M4 verification asserts both |
| R19 | The S3 backend has **no locking**, so two concurrent `pulumiUp` runs can corrupt state | Single-writer rule (runbook MP5): CI never deploys while an operator does; bucket versioning is the recovery path; state secrets are KMS-encrypted per env (D32/D33), so there is no shared passphrase to lose |
| R21 | **Derived identity is ambient** (D30): a stale or misconfigured shell can deploy into the wrong account, and a derived value is invisible in the build file | `-Parchipelago.aws.account-id` is an assertion that fails on mismatch; every AWS task logs the resolved caller ARN and account; `:root`/`login_session` callers are refused; `AWS_PROFILE` is the only per-account switch, so a second account is one env var |
| R20 | ACM DNS validation cannot succeed before the registrar delegates, so a first up that includes certs blocks and then fails | The `hostedZone.delegated` gate (D25) makes cert creation opt-in: up → MP9 → up (M3). The zone is `protect: true`, so a bad `pulumiDestroy` cannot orphan the delegation |
| R22 | **(env, owner) task roles are shared inside an environment** (D48): two stacks of the same owner in one env can read each other's SSM subtree | Accepted for v1 — intra-env isolation is convention, not IAM. Cheap mitigations: per-stack SSM prefixes are still separate, CloudTrail records cross-reads, and the escalation path (per-stack roles + an environment-level permission boundary) needs no change to the stack contract, only an extra export |
| R23 | Per-atoll DNS sub-zones and certificates multiply the objects that must be destroyed and re-created (ACM rate limit, delegation state) | The sub-zone is created once per atoll per env and never per stack; certs are re-issued only when an atoll is added or removed; prod records use `CREATE`, so a stray collision fails the deploy; M3's destroy-verify records timings so a slow destroy is measured, not discovered in prod |


## 10. Open questions (need your call before M1)

- **OQ1 — Plugin id naming. ANSWERED (D29):** `archipelago.pulumi-lib` (library)
  + `archipelago.pulumi-stack` (lifecycle), with `archipelago.pulumi` kept as a
  deprecated alias to `pulumi-lib` until M10. §4 already uses exactly these ids,
  so nothing in §4 changes; `patterns.md:39` and `fundamentals.md` (which still
  describe `pulumi` as the library, and `pulumi-lib` as "aspirational") are
  corrected at M10. `atoll/atoll-pulumi-lib/build.gradle` and
  `core/pulumi/build.gradle` keep working through the alias, and M1 is what
  makes the ids real.
- **OQ2 — State backend default. ANSWERED (D27, amended by D32/D33):**
  self-managed **S3**, derived per environment —
  `s3://archipelago-pulumi-state-<account>-<env>?region=us-east-2` — with the
  `awskms` secrets provider and no locking (R19). The bucket + key are created by
  `pulumiBootstrapState` (D36, runbook MP6); `stateBackend` stays overridable per
  project for anyone who prefers Pulumi Cloud.
- **OQ3 — Stale asset cleanup.** v1 uploads without deleting. Want `--delete`
  semantics (tracked-object manifest in the program, or a `aws s3 sync`
  post-step in a `pulumiAfterUp` task) in v1 or v2?
- **OQ4 — SPA bucket ownership.** §5.1 has the atoll create **one** SPA bucket and
  each island write objects into its own `<pathPrefix>/` key prefix of it.
  Confirm that (vs. one bucket per island, which re-introduces a
  `StackReference` in the other direction and therefore an island-first deploy
  order for the atoll — i.e. it breaks G2's "atoll alone" row).
- **OQ5 — `prod` stack shape.** §5.2.1/§5.2.2 are dev-shaped (shared NAT,
  single-AZ RDS, deletion protection off, 1 task). Prod values are a data-only
  diff in `Pulumi.prod.yaml`; confirm that is enough for now, or whether prod
  should get its own milestone. Since rev 20 (D52) a `prod` run is reachable only
  by naming it (`-Penv=prod`), so an omitted env can no longer drift into `dev`'s
  backend, and a `Pulumi.prod.yaml` that still says `dev` is rejected (D53).
- **OQ6 — The edge-independence ceiling.** Adding a *new* island needs one
  additive atoll `pulumiUp` (§5.6.3), because CloudFront path patterns cannot
  express a per-island API behavior generically. Accept that (proposal: yes — it
  is additive, generated from one `islands` map, and never needed to *update* an
  island), or invest early in (a) island SPAs served by the default behavior
  using URL-mirrored object keys, or (b) one distribution + subdomain per island
  (which changes the iframe `baseUrl` contract)?
- **OQ7 — Registry autonomy.** v1 lets SSM override `atoll.islands[n]` by index
  (§6.7), which cannot add or remove an island without a YAML entry. Add an
  `IslandDescriptorSource` SPI to `core/spring/atoll` (the seam its
  `atollIslands` bean already hints at) so a registry can be dynamic, or defer
  until a second island exists?
- **OQ8 — How much does the environment share? ANSWERED (D49/D51):** one VPC
  (sliced per atoll), `natCount` NAT gateways (1 in dev/qa, 2 in prod) and one
  certificate **per atoll per environment** (`*.<atoll>.<env>.<domain>`). The
  per-atoll certificate won over a single wildcard because a new *stack* still
  needs no validation round-trip, and a broken atoll can no longer invalidate a
  sibling's cert. A VPC per atoll stays rejected — NAT and cluster are the cost
  that makes a second atoll cheap.
- **OQ9 — Standalone environment vs embedded.** §4.10 builds a `ComponentResource`,
  so a single-atoll account *could* instantiate it inside the atoll stack (one
  `pulumiUp`, no `StackReference`, no slice config). v1 does not: embedded mode
  hides the tier boundary that makes multi-atoll hosting cheap and makes destroy
  ordering ambiguous. Proposal: standalone only, documented as the supported
  shape; revisit if someone wants a one-command bootstrap.

## 11. Recommended next steps

1. Still open: OQ3–OQ7, OQ9 (OQ1 = D29, OQ2 = D27 and OQ8 = D49/D51 are
   answered); OQ3/OQ4/OQ6 are the ones that bite in M4/M9.
2. M0 and M1 are **done** — MP1–MP9 done (duplicate zone deleted 2026-12-08),
   MP10's certificate half waits for M3, MP11 belongs to M6.
3. Next: M2 is **done** (both BFFs publish to ECR); **M3 builds the environment
   tier** with `create=false` + `delegated=true` (D38; the D25 `create=true`
   bootstrap is gone) plus the account-level task-role template, M4–M6 build the
   deployment G2 describes, M7 adds the configuration/secrets half of G3, M9
   proves G2's matrix end-to-end (including a second atoll and a second account),
   M10 lands the docs edits.
4. **D32–D36 implemented 2026-12-02** (code + docs): `awskms` secrets provider via
   `LocalWorkspaceOptions.secretsProvider`, env-aware `stateBackend` /
   `secretsProvider` with default `dev`, the `StateBackendProvider` SPI +
   `AwsStateBackend`, the explicit idempotent `pulumiBootstrapState` task and
   opt-in `-Parchipelago.pulumi.autoProvision` (option C, D36); the rev-6
   passphrase property and the `pulumiLogin` passphrase are gone. **Remaining:**
   verify against the real account (`pulumiBootstrapState -Penv=jd-test` →
   `pulumiPreview` → `pulumiUp` → `pulumiDestroy` → `pulumiStackRm`, then delete
   that test env by hand — D36 never auto-deletes) and close out M1.
5. **D37 implemented 2026-12-03** (code + docs): `Pulumi.<stack>.yaml` is no
   longer committed. `PulumiRunner.restoreStackSettings` rewrites it from
   `checkpoint.latest.secrets_providers` (via `StackSettings` +
   `StateBackendProvider.stackSecretsSettings`) whenever the local file names no
   provider, so a fresh clone — or a second account — previews without a
   passphrase and without account-shaped content in the repo. Verified by deleting
   `examples/pulumi-smoke/Pulumi.dev.yaml` and re-running `pulumiPreview`.
6. **M1.5 done 2026-12-08:** `scripts/aws-bootstrap.sh` + `scripts/dev-setup.sh`
   automate the non-Pulumi half of M0 (state backend via `pulumiBootstrapState`,
   apex-zone reuse-or-create with a two-zone hard stop, delegation and legacy-bucket
   checks, the MP10 battery). Details in `dev-log/iac/aws-bootstrap-scripts.md`.
7. **Rev 20 planned 2026-12-14** (this edit): environment name mandatory for
   atoll/island stacks (D52), env-derived and asserted references (D53), island →
   atoll reference as config (D54). Next: the M3 `env`-export precondition, then
   M4 step 1 — the `build-plugin` `requireEnvironment` change with tests.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | New. Full AWS deployment + plugin-port plan (decisions D1–D16, §4 port design, §5 AWS architecture, §6 build wiring, §7 milestones M0–M7, §8 risks, §9 open questions). Planning only — no code, build, or config changes. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 2 — added **Goal 2 (independent deployability)** and **Goal 3 (cross-provider configuration & secrets)** to §1; decisions D17–D21; three verified-facts bullets in §3; bucket unified to one atoll-owned bucket with per-island prefixes in §5.1/§5.2; new **§5.6 Independent deployability** (ownership/destroy matrix, `pulumiUpAll`/`pulumiDestroyAll`, residual edge coupling, account portability); new **§6 Cross-provider configuration and secrets** (`core/spring/configuration` aggregator + `/aws`, namespace convention, SPI, `EnvironmentPostProcessor` attach point, `CloudProvider.config()/secrets()`); §6–§10 renumbered to §7–§11; milestones renumbered and extended (**M6** config SPI, **M8** orchestration/account rehearsal, docs → **M9**); risks R11–R14; open questions OQ4 rewritten, OQ6–OQ7 added. |
| `dev-log/iac/README.md` | 2026-12-02 | New subfolder index + chronology. |
| `dev-log/README.md` | 2026-12-02 | Added the `iac/` bullet to §Subfolders; rev 2 widened that bullet to cover independent deployability and the config/secrets SPI. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 3 — added a **platform tier**: Goal 4 + a platform row in Goal 2's matrix (§1); D22–D24, D14 marked superseded (§2); verified-facts bullets on the IaC-tier library shape and `ComponentResource` reuse (§3); new **§4.10 `archipelago.pulumi-platform`** library layout (`PlatformSpec`/`Platform`/`PlatformFactory` + `ServiceLoader`, `core/pulumi/platform/<provider>`); §5.1 rewritten as a three-tier decomposition with a **re-export** rule so islands still read only the atoll; new §5.1.1 export graph; §5.2 split into platform (§5.2.1) and atoll (§5.2.2) inventories; **§5.6** rewritten for three tiers (ownership + command matrices, `pulumiUpAll`/`pulumiDestroyAll` with platform ordering, the second residual coupling, per-account platform stack); new **§5.7 The platform stack** (why, per-atoll CIDR slices, zone/cert/KMS/SSM-root exports, several atolls and versions on one platform); §6.2/§6.5/§6.6 tie the config namespace and `policyForOwner` to the platform key; §7.3 platform config keys; milestones insert **M3 = platform** (M3–M9 → M4–M10) and M9 rehearses an atoll destroy plus a second atoll; risks R15–R17, R10 updated; OQ8–OQ9 added, OQ5 updated; §1 non-goals clarified. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 4 — M0 findings folded in. D3 amended (region `us-east-2`); D25 (zone lifecycle: lookup-or-create + `delegated` gate + `protect`), D26 (two certs: `us-east-1` CloudFront + `us-east-2` ALB, one provider alias), D27 (S3 state backend + passphrase, no locking), D28 (profile `ArchipelagoAdmin`) added; §3 tooling/account facts refreshed; region sweep (`us-east-1` → `us-east-2`) in §4/§5/§6/§7 including AZ names, `kms:ViaService` and IAM ARNs; §5.7.3 gains `hostedZoneNameServers` + `regionalCertArn` and the cert-ordering note; **M0 rewritten as a pointer to the runbook with the Route53 half deferred to M3**; M3 gains the three-step bootstrap and region-scoped verification; Goal 2's platform row notes MP9; risks R18–R20; OQ2 answered; §11 next steps updated. Companion files: `aws-manual-prerequisites.md` (runbook), `aws-atoll-deployment-execution.md` (execution log). |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 11:15 | Rev 4 continued after M0 step 3: **D29** added (plugin ids `archipelago.pulumi-lib` + `archipelago.pulumi-stack`, `pulumi` deprecated alias to `pulumi-lib` until M10 — OQ1 answered); §3 naming note points at D29; M0 item 3 marked done (state bucket verified); §11 records that M1 is unblocked. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 12:05 | Rev 5 — **D30** (no committed identity: account id/region/profile derived from `sts`/`configure get` inside the task action; `archipelago.aws.account-id` demoted to an optional assertion; `:root` callers refused) and **D31** (plugin builds the bean reflectively inside the program's `URLClassLoader`, superseding the rev-4 `publishToMavenLocal` loop). D7/D16 amended; §4.1 file list + new classes; §4.2 resolution table; §4.4 passphrase/back-end policy; §4.9 rewritten; §5.6.4 second-account command is one env var; §7.3 matrix drops every committed literal; M1 negative checks; R1 rewritten + R21 added. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 22:05 | M1 verification status recorded (no decision change): `pulumiPreview` green on a local `file://` backend, MP6 still blocking the S3 backend, `pulumiUp`/`pulumiDestroy` unverified, refresh/destroy transport question open. Details in `dev-log/iac/aws-atoll-deployment-execution.md`. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 18:57 | Rev 6 — MP6 moved into the plugin: `archipelago.pulumi.passphrase` (in `~/.gradle/gradle.properties`, env wins) injected as `PULUMI_CONFIG_PASSPHRASE`, new `pulumiLogin` task; D27/§4.4/§7.3/M0/R19/§11 updated; template `dev-log/iac/gradle.properties.template` added. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 7 — decisions D32–D35 recorded (no code change): `awskms` replaces `passphrase` (D32), state bucket + KMS alias per environment (D33), state key separate from runtime CMKs (D34), prod controls deferred (D35). D27 amended; §4.2 gains `secretsProvider()`; §4.4 rewritten to KMS; §5.7.3 state-key note; §7.3 row + §11 item 4 updated. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 8 — D36 added (automated state-backend provisioning, option C: explicit `pulumiBootstrapState` + opt-in `-Parchipelago.pulumi.autoProvision`); D33 amended (env label `-Penv` > `pulumi { environment }` > `dev`); new §4.4.1; §7.3 gains the `autoProvision` row; §11 item 4 expanded to D32–D36. No code change. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 19:57 | Rev 9 — D32–D36 implemented in `build-plugin` (no decision change): §4.2 DSL comment + SPI block now show the landed env-aware signatures, `StateBackendProvider` and `cliEnv()`; M0 step 4 rewritten around `pulumiBootstrapState`; R19 and OQ2 re-stated without a passphrase; §11 item 4 marked implemented with the remaining verification list. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 16:31 | Rev 11 — M1 bucket naming: the smoke bucket is `smoke-<stack>-<8 hex of sha256(accountId:stack)>` instead of embedding `gitSha`, because a forceNew name made every commit a replacement and hid the `no changes` idempotency proof. Companion notes in `aws-atoll-deployment-execution.md` (bucket replace + upstream gRPC channel noise). |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 18:26 | Rev 12 — **M1 done**: real-backend verification (preview, up ×2, destroy, stack rm) recorded under the M1 verify block; no decision change. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 21:55 | Rev 13 — **D38** (zone pre-created by manual bootstrap before M3; platform uses `create=false` + `delegated=true`, so M3 is a single up). Blocker recorded: the registrar publishes a foreign AWS delegation set, so another account's zone answers SOA for the apex. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 21:57 | Rev 14 — D38 correction: the mis-pointed set was an untagged **duplicate zone in this account**, not another account; MP9 verified (TLD-level), duplicate `Z0574402E4MVK4P9SLYC` must be deleted before M3. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 16:56 | Rev 15 — execution sync after the duplicate-zone cleanup: header status now says M0–M1 executed; §8 M0 item 5 and §8 M3 state D38's single-up shape (no `create=true` three-step bootstrap) and M3's verify block drops the interim ups; §5.7.3 flags `create` as pinned false; §11 items 1–3 reflect M0/M1 done. Duplicate `Z0574402E4MVK4P9SLYC` deleted (change `C0527537QPQ82YWRZCW5`); no decision change. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 17:49 | Rev 16 — **M1.5 added and done**: §8 gains "M1.5 — Operator bootstrap scripts" (delegation boundary vs. `pulumiBootstrapState`, the zone + two-zone hard stop, check-only items, verify block); header status and §11 item 6 updated. No decision change (D36/D38 unchanged, both now enforced in code). |

| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 18:58 | Rev 17 — **M2 done** (ECR publish path). New decisions **D39** (repositories are account-level; `scripts/aws-bootstrap.sh` creates them from `scripts/lib/ecr-repos.txt`, builds verify only), **D40** (repo name = Gradle project path minus the root project — fixes `determineEcrRepoName`, which had been emitting the root segment), **D41** (`IMMUTABLE` tags, existing tag = no-op, `extraTags` dropped). §4.6 rewritten to the shipped shape, §8 M2 marked done with verified evidence, header status + §11 item 3 updated. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 20:45 | Rev 18 — **container scaffolding + staged contexts**. New decisions **D42** (tiers scaffold the Dockerfile), **D43** (staged single-file `build/docker/` context), **D44** (one image per module), **D45** (image declares no port). §4.6 gains the runtime-agnostic contract, §7.1 rewritten to the tier-scaffolded shape, §8 M2 note supersedes the `archiveFileName` rename. Session log: `m2-ecr-container-staging.md`. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-09 | Rev 19 — **account → environment → stack**. D46 ("platform" → **environment**; levels), D47 (`EnvironmentSpec`/`Environment`/`EnvironmentFactory` in `core/pulumi/environment{,/aws}` + `examples/environment/pulumi`, one stack per env, bean not `Project`), D48 (task roles instantiated per (env, owner) from an account template; stacks own no IAM; `taskRoleArns`), D49 (three-level DNS, per-atoll certs, `dnsSubdomain` override, prod `CREATE`-only), D50 (`DnsLabel` sanitizer), D51 (`vpcCidr`/`natCount`, dev cost floor). §1 Goal 4, §4.10 layout + spec + factory, §5.1 diagram/exports, §5.2.1–§5.2.2 inventories, §5.7.2–§5.7.4, §6 namespace + `policyForOwner`, §7.3 matrix, M3 milestone + destroy-verify, §8 doc list, risks R22–R23, OQ8 answered. New page: `documentation/architecture/deployment-levels.md`. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-14 | Rev 20 — **environment name is a required input for atoll and island stacks**. New decisions **D52** (`pulumi { requireEnvironment = true }`; an env-less task throws from the action, env tier keeps the `dev` default), **D53** (`archipelago.environment` required and cross-checked against `-Penv`; `archipelago.environment.stack` deleted; env stack exports `env`; reference derives as `archipelago-environment/<env>`), **D54** (`archipelago.atoll.stack` replaces the hardcoded atoll reference; atoll exports `environment` + `atollId`, asserted by islands). §2 (D20/D33 amended), §4.1/§4.2/§4.3/§4.4.1/§4.10 extension surface, §5.1.1 exports + sketches, §5.2.1, §5.6.1 matrix (+2 failure rows), §5.6.2/§5.6.4, §7.3 matrix, §8 M3 precondition + M4 step 1 + M4/M5/M7/M9/M10, §10 OQ5, §11 item 7, header. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-14 | Rev 20 incidental fixes (same edit, no decision change): header records M3 done; §6.2 paths carry the `<env>` segment (D20/D46) and the owner-only boundary is restated as a write convention (D48/R22); §6.5 drops the env-less `Resource` line; §6.6 stacks create no IAM; M7 step 3 + verify paths match D48 and the env-scoped prefix. |
| `dev-log/iac/README.md` | 2026-12-14 | Chronology bullet for rev 20. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-14 | Rev-20 note + next-steps bullet (the `env` export precondition and M4 step 1). |


