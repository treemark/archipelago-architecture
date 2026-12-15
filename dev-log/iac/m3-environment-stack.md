# M3 — environment stack (account → environment → stack)

## Summary

Rev 19 of `dev-log/iac/aws-atoll-deployment-plan.md` fixed the deployment model
before any M3 code exists: three levels — **account → environment → stack** — with
the middle tier renamed from "platform" to **environment**. The canonical
vocabulary now lives in `documentation/architecture/deployment-levels.md`, which
the plan links rather than restates.

Decisions added by rev 19 (D46–D51): the rename and level model (D46);
`core/pulumi/environment{,/aws}` with `EnvironmentSpec` / `Environment` /
`EnvironmentFactory`, `create(PulumiGradleBean)` and one stack per env (D47);
task roles instantiated per (env, owner) from an account-level template, so
sub-stacks own no IAM and read `taskRoleArns` (D48); three-level DNS with
per-atoll delegated sub-zones and per-atoll certificates, `atoll.dnsSubdomain`
override, `CREATE`-only records in prod (D49, answers OQ8); a `DnsLabel`
sanitizer for free-form stack names (D50); `vpcCidr` / `natCount` as spec fields
plus a documented dev cost floor (D51).

Three calls taken as "your call" in this session, recorded so M3 has one shape:

1. **Owners config:** `identities.owners` is a flat list of owner ids in
   `Pulumi.<env>.yaml` (`[pacific-atoll, seashell-island]`); an optional
   `identities.owners.<id>.roleName` overrides the derived role name.
2. **Role naming:** the derived name is `archipelago-<env>-<owner>-task`
   (lowercased, ≤64 chars, IAM-safe); stacks never name a role, they read
   `taskRoleArns.<owner>` from the environment exports.
3. **Dev cost floor:** every dev stack carries ~$30–40/mo (ALB + CloudFront +
   island RDS), so the `spa-only` profile (static SPA, no RDS) is documented as
   the cheap path rather than invented later.

### M3 scope (implementation, not yet started)

- `core/pulumi/environment/` — `EnvironmentSpec` (record: `env`, `region`,
  `vpcCidr`, `azCount`, `natCount`, slices, `owners`, `domain`,
  `hostedZoneName`, DNS subdomains), `NetworkOutputs`, `IdentityOutputs`,
  `EnvironmentOutputs`, `Environment` SPI, `EnvironmentFactory` SPI.
- `core/pulumi/environment/aws/` — `AwsEnvironment` `ComponentResource` +
  `AwsEnvironmentFactory` + one `META-INF/services` line.
- `examples/environment/pulumi/` — the ~10-line program; `settings.gradle`
  includes for all three modules.
- Unit tests: CIDR slice validator (overlap, containment, exhaustion) and the
  `DnsLabel` sanitizer (including the failure case).
- READMEs for both new modules, each with a `Level: environment` line.
- Definition of done: one `pulumi up` on `dev` from clean, the verify block in
  the plan's §8 M3, then a **timed** `pulumiDestroy` + one re-up (records cert
  re-issue inside the ACM limit) logged back into this file.

Nothing is blocked on the operator: the apex zone is looked up by name (D38,
duplicate deleted 2026-12-08) and the sub-zone is created by this milestone.

### Step 0 — pre-M3 repairs (2026-12-10)

Two latent defects had to go before any environment code lands.

**1. Stack config was silently discarded.** `PulumiRunner.applyStackConfig` read
*either* `Pulumi.TEMPLATE.yaml` *or* `Pulumi.<stack>.yaml`, preferring the
per-stack file whenever it existed. But `restoreStackSettings()` (D37) writes that
file — with the restored secrets provider and nothing else — **before**
`applyStackConfig` runs, so on any machine that has to restore its key (fresh
clone, second laptop, CI) the committed template `config:` block was never
applied. M3 would have hit this immediately: its `network.*` / `identities.*`
spec lives in the template, and an unapplied spec either fails the program or
silently provisions defaults.

Fixed with a new pure helper, `cloud/StackConfig`, which reads just the `config:`
block of each settings file and merges **template first, per-stack second**
(provider keys never leak into the config map; unreadable/half-written YAML reads
as empty instead of failing the update). `applyStackConfig` now merges and then
layers the provider's derived stack config on top, which stays authoritative
(D30). `restoreStackSettings` uses the same `perStackFile(...)` name helper, so
the filename exists in one place. `StackConfigTest` (6 cases, JUnit 4 like its
neighbour `StackSettingsTest`) covers the regression directly: a
provider-only per-stack file no longer hides the template; per-stack values win;
a scalar/broken file yields no config.

**2. The `Level:` rule had nowhere to land.** `core/` and `core/pulumi/` had no
`README.md`, so the two M3 modules could not declare `Level: environment` under a
chain that the read-before-edit gate can walk. Added `core/README.md`
(`Level: none` — the tier owns no resource; points at
`deployment-levels.md`) and `core/pulumi/README.md` (`Level: environment`, as a
*library*: no resources, no credentials, no provider SDK). Also reconciled
`documentation/modules/core/README.md`, which described a Kotlin/Spring-Boot
`ArchipelagoCoreApplication` + Kotlin controller + Kafka + VPC definitions that do
not exist; it now documents the real `core/{react,spring,pulumi}` library tree.
Source wins over docs per AGENTS.md §4.

Still open from the original M3 gap list: `stackConfig` exists only as
`AwsProvider.stackConfig` (→ `aws:region`), there is no DSL block in
`ArchipelagoExtension`, and `applyStackConfig` still has no *integration* test
against a live `WorkspaceStack` (only the pure merge is covered). Neither blocks
Step 1 (the bootstrap role template).

### Step 1 — account-level task-role template (2026-12-11)

The D48 precursor: the environment stack *instantiates* a role template the
account holds, so until now that template had no owner. `scripts/aws-bootstrap.sh`
gains **step 6** (create-only, idempotent, `--dry-run`) reading a new
`scripts/lib/task-roles.txt` manifest (today: `archipelago-task-template`). The
template is **trust-policy-only, no permissions** — its assume-role document is
`ecs-tasks.amazonaws.com` (the runtime consumer), inline in the step, so the
operator edits it in one place and every environment picks it up when it
instantiates `archipelago-<env>-<owner>-task` (permissions attached there, never
on the template).

Trailing steps renumbered (legacy 6→7, verification 7→8, wrap-up 8→9); new
`--task-roles-file` / `--skip-task-roles` flags. `scripts/README.md` documents the
manifest and the rule; `aws-manual-prerequisites.md` MP2 gains an `**Automated:**`
line (no manual console step for the template). `bash -n` clean.

This step settles the ownership question: **the bootstrap script owns the
template** (D48 + `deployment-levels.md`); the environment stack owns only the
per-(env, owner) instances. Decisions 1–3 at the head of this file are confirmed.

### Step 2 — `core/pulumi/environment/` contract (2026-12-11)

The provider-neutral environment library landed as a new module
(`core:pulumi:environment`, `archipelago.pulumi-lib` + `api project(':core:pulumi')`
+ JUnit 4.12). `core/pulumi` became the `allprojects` aggregator (mirroring
`core/spring`), and `settings.gradle` gained the include.

Types (`com.archipelago.core.pulumi.environment`): `EnvironmentSpec` (record +
builder, `ssmRoot()`, defensive copies), `NetworkOutputs`, `IdentityOutputs`,
`SecretStoreSpec`, `EnvironmentOutputs` (the §5.1.1/§5.7.3 export surface), the
`Environment` SPI (`provision(Context, EnvironmentSpec)`) and the
`EnvironmentFactory` SPI (`id()` + `create(PulumiGradleBean)`, the ServiceLoader
type). Validators: `Cidr` (parse/contain/overlap/broadcast) + `CidrSlices.validate`
(containment → overlap → per-slice 2×AZ subnet exhaustion, fail-preview per
§5.7.2) + `DnsLabel` (D50 sanitizer + `requireValid` bounds).

14 JUnit tests across 4 classes pass (`:core:pulumi:environment:test`). The
module README declares `Level: environment (aws)`; `core/pulumi/README.md`
flipped its "Planned" section to landed. No provider SDK anywhere — that is
Step 3's `core/pulumi/environment/aws/`.

### Step 3 — `core/pulumi/environment/aws/` + the program (2026-12-11)

The AWS implementation and the thin program landed and compile end to end.

**`core/pulumi/environment/aws/`** (`archipelago.pulumi-lib`,
`api project(':core:pulumi:environment')` + `implementation 'com.pulumi:aws:7.55.0'`):
`AwsEnvironment` (`ComponentResource` implementing `Environment`) provisions
VPC + IGW + public RT, per-atoll subnet slices (one public+private pair per AZ),
`natCount` NATs + private RTs, the `archipelago-<env>` ECS cluster, the two KMS
CMKs (`alias/archipelago/<env>-config` / `-secrets`), the SSM root marker
(`/archipelago/<env>`), one task role per owner from the account template
(`archipelago-task-template`, trust policy read via `IamFunctions.getRole`), and
per atoll the delegated sub-zone + NS record + both ACM certs (us-east-1
CloudFront + us-east-2 regional, DNS-validated). `AwsEnvironmentFactory`
(`id() = "aws"`) + the `META-INF/services` line. README declares
`Level: environment (aws)`.

**`examples/environment-stack/`** (`archipelago.pulumi-stack`): the ~30-line
program reads `EnvironmentSpec.fromConfig(...)` (new static: `Config` +
Jackson-friendly nested `network`/`identities` POJOs), resolves the factory by
`bean.cloud()`, provisions, exports. `Pulumi.TEMPLATE.yaml` carries the dev spec
(`vpcCidr: 10.42.0.0/16`, `pacific-atoll.cidr: 10.42.0.0/20`, `azCount: 2`,
`natCount: 1`, owners, domain, hostedZoneName). `projectName` =
`archipelago-environment`.

**Three build-graph fixes surfaced by this step** (each recorded because they
changed shared code or the plan's layout):

1. **Module renamed** `examples/environment/pulumi` → `examples/environment-stack`
   (flat, like `examples/pulumi-smoke`). The directory names `environment` and
   `pulumi` collide with `core:pulumi:environment` and `core:pulumi` (same
   `group:name`), which made Gradle substitute one project for the other during
   maven-publish-based resolution (`compileJava → jar` cycle). The plan's §8
   command is now `:examples:environment-stack:pulumiUp`.
2. **`PulumiLibPlugin` redundant `sourceSets` block removed.** It re-added the
   default `src/main/java` / `src/main/resources` dirs, so `processResources`
   copied `META-INF/services/*` twice (the aws module is the first pulumi-lib
   module with resources). `java-library` already sets these defaults.
3. **Output records hold resolved `Output<…>`**, not `Map<String, Output<…>>`
   (corrected from Step 2's first draft): `NetworkOutputs` / `IdentityOutputs` /
   `EnvironmentOutputs` expose `Output<Map<String,…>>` so the program can
   `ctx.export(...)` each field directly and dependency edges survive.

**Plan reconciliations noted (source wins):** cert/zone/subnet exports are
per-atoll *maps* (`wildcardCertArns`, `regionalCertArns`, `atollZoneIds`,
`publicSubnetIds`, `privateSubnetIds`) — §5.1.1's singular names are the atoll's
view, not the environment's; `ssmRoot` is `/archipelago/<env>` (§4.10/§6.2), not
§5.7.3's `/archipelago`; the KMS keys use the default key policy for M3 — the
`kms:ViaService` delegation (§5.7.3, R16) is deferred to when SSM/Secrets wiring
lands (M6/M7).

### Step 4 — decouple the environment from atolls (2026-12-14)

The environment tier is now **atoll-agnostic**: `EnvironmentSpec` and every
export name no atoll, island or stack. `dev` can be provisioned without knowing
which atolls will deploy into it; a new atoll needs **no** environment
`pulumiUp`.

- `EnvironmentSpec` dropped `slices`, `owners`, `dnsSubdomains` (now `env`,
  `region`, `vpcCidr`, `azCount`, `natCount`, `domain`, `hostedZoneName`).
- `IdentityOutputs` deleted; `EnvironmentOutputs` carries a single `taskRoleArn`
  (one role `archipelago-<env>-task` per environment, D48) and dropped the
  per-atoll sub-zone/cert maps.
- `NetworkOutputs` exports `vpcId`/`vpcCidr`/`availabilityZones`/
  `publicRouteTableId`/`natGatewayIds`/`reservedCidrs`.
- `AwsEnvironment` provisions only the shared core — VPC + IGW + public RT, one
  reserved infra subnet per AZ (via the renamed `InfraSubnets`), `natCount` NATs,
  cluster, both KMS CMKs, SSM root, one task role, apex-zone lookup. Per-atoll
  subnets, sub-zones, certs and roles move to the atoll stack (M4+).
- `CidrSlices` → `InfraSubnets` (`CidrSlicesTest` → `InfraSubnetsTest`);
  `EnvironmentSpecTest` updated; `:core:pulumi:environment:test` green, aws +
  example modules compile.

Docs reconciled: `deployment-levels.md` (environment row, DNS tree, identity
ladder), the plan's D22/D46/D48/D49 + §4.10/§5.1.1/§5.2.1/§5.6.3/§5.7.2/§5.7.3/§7.3
+ M3 verify block, and the three module READMEs.

### Step 5 — preview green; stack-config pipeline fixed (2026-12-14)

`:examples:environment-stack:pulumiPreview -Pstack=dev` reports **`19 to create`**
(17 AWS resources + the stack, the `Environment` component and the aws provider).
Three defects surfaced on the way and were fixed in `build-plugin`:

1. **Nested config became `""`.** `PulumiRunner.toConfigValue` treated every
   `Map` as Pulumi's `{value}`/`{secure}` envelope; `{vpcCidr,azCount,natCount}`
   matched neither and wrote `""`, which `Config.requireObject` reads as missing
   (`Missing required configuration variable 'archipelago-environment:network'`).
   Now `StackConfig.toConfigValue`: only a `{secure}` map (or a `value`-only map)
   is an envelope, any other map is a Jackson JSON string.
2. **Bare template keys collided with qualified per-stack keys.** The template
   writes `network`; the CLI had also written `archipelago-environment:network: ""`
   (merged second → won). `StackConfig.qualified(config, projectName)` prefixes
   bare keys so both name one key; `StackConfigTest` gained nested-object,
   override and envelope cases. The stale line was deleted from the local
   (gitignored) `Pulumi.dev.yaml`.
3. **A failed preview exited green.** `pulumi-java` returns normally on error
   diagnostics; `PulumiEventFormatter.errorCount()` now counts `error` severity
   and `PulumiRunner` throws `GradleException` after the summary
   (`preview`/`up`/`destroy`/`refresh`).

Runtime follow-up: `ServiceLoader.load(EnvironmentFactory.class)` read the thread
context classloader (Gradle's), so `AwsEnvironmentFactory` was invisible
(`no EnvironmentFactory for cloud 'aws'`). `PulumiStackPlugin.programConsumer`
now sets the module's classloader as TCCL around the program (restored in
`finally`).

### Step 6 — first `pulumiUp`: 19 created; output-parse recovery (2026-12-14 15:23 EST)

`pulumiUp -Pstack=dev -Parchipelago.aws.profile=ArchipelagoAdmin` created all **19**
resources in 2m11s and saved state (VPC `vpc-02198e280050d7aa5`, two infra
subnets `10.42.255.0/25` + `.128/25` in `us-east-2a/b`, one NAT, cluster
`archipelago-dev`, both KMS keys, role `archipelago-dev-task`, SSM root, apex
zone reused). The task then **failed after** the successful update:
`AutomationException: … Expected a string but was BEGIN_ARRAY at line 2 column 25 path $.`

Cause: pulumi-java 1.17.0 `WorkspaceStack.up()` calls `getOutputs()` after the
update, and `LocalWorkspace.getStackOutputs` Gson-parses `pulumi stack output
--json` as `Map<String,String>`; any list/object output (`availabilityZones`,
`natGatewayIds`, `reservedCidrs`) breaks it. Still unchanged on pulumi-java
`main` (1.40.7), so a version bump does not help. Fix in `PulumiRunner.up()`:
`PulumiEventFormatter.sawSummary()` tracks the summary event; when the caught
failure is a Gson parse error, the summary was seen and there are no error
diagnostics, the runner warns and re-reads the outputs with `pulumi stack output
--json` (masked + `--show-secrets`), printing non-strings as compact JSON.
Everything else still propagates. `PulumiRunnerTest` (4 cases) + a summary case
in `PulumiEventFormatterTest`; `:build-plugin:test` green.

Re-run: `19 unchanged`, Duration 9s, BUILD SUCCESSFUL, the recovery warning once
and the full `Outputs:` block (arrays as JSON). §8 verify block (profile
`ArchipelagoAdmin`): VPC `10.42.0.0/16`; 2 subnets, one per AZ; 1 NAT `available`
== `natCount`; cluster `archipelago-dev` listed; `alias/archipelago/dev-config`
resolves; role `archipelago-dev-task` exists; `/archipelago/dev` = `dev`.

Non-fatal noise: `ManagedChannelImpl … was not shutdown properly` gRPC warnings
in the program output — ignorable.

**Timed destroy + re-up** (same profile):

| Run | Engine Duration | Wall | Result |
|-----|-----------------|------|--------|
| `pulumiDestroy -Pstack=dev` | 99s (1m39s) | 1m56s | `19 deleted`, green; VPC/subnets/cluster gone, `nat-0fa1538f352cd5aa1` shows `deleted` in `describe-nat-gateways` (AWS keeps deleted NAT records visible for a while) |
| `pulumiUp -Pstack=dev` (re-provision) | 130s (2m10s) | 2m26s | `19 created`, green; recovery warning once, full `Outputs:` block |

Re-up verify: VPC `vpc-03b567bd9e6fb44b1` / `10.42.0.0/16`; subnets
`10.42.255.0/25` (`us-east-2a`) + `10.42.255.128/25` (`us-east-2b`); NAT
`nat-060f2feb82b012ac0` `available`; cluster `archipelago-dev`; SSM
`/archipelago/dev` = `dev`; new KMS key ARNs in the outputs (expected on
re-create).

**Rev 20 planning pass (2026-12-14).** The M4+ plan now makes the environment
name mandatory for atoll and island stacks and wires them to their environment:
`pulumi { requireEnvironment = true }` (D52), `archipelago.environment` required
and cross-checked while `archipelago.environment.stack` is deleted (D53), and the
island → atoll reference as `archipelago.atoll.stack` (D54). Consequence here:
`EnvironmentOutputs` gains an `env` output — an output-only change.

## Recommended next steps

- **M3 done.** Next: the atoll stack (M4) consumes the environment exports (`env`,
  `vpcId`, `availabilityZones`, `publicRouteTableId`, `natGatewayIds`,
  `reservedCidrs`, `taskRoleArn`, `hostedZoneId`) and owns its subnets, sub-zone,
  certs and role.
- **Rev 20 precondition (D53):** add the `env` output to `EnvironmentOutputs` + the
  environment program; one `pulumiUp -Pstack=dev` must report `1 output updated`
  and no resource change. Then M4 step 1 (`requireEnvironment` in `build-plugin`).
- Atoll and island stacks must be run with `-Penv=<env>`; there is no default
  (D52). `archipelago.environment.stack` no longer exists (D53).
- Afterwards: the widened ignore (`examples/**/Pulumi.*.yaml` + negation for the
  template), if not already covered.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `documentation/architecture/deployment-levels.md` | 2026-12-09 | New page: the account → environment → stack model, tool boundary, one-stack-per-env, naming, DNS hierarchy, identity ladder + accepted role-sharing risk, dev cost floor, required `Level:` line. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-09 | Rev 19 — D46–D51; Goal 4, §4.10, §5.1/§5.1.1, §5.2.1–§5.2.2, §5.7.2–§5.7.4, §6 namespace + `policyForOwner`, §7.3 matrix, M3 milestone + destroy-verify, §8 doc list, §11 next steps, risks R22–R23, OQ8 answered, header status. |
| `documentation/architecture/README.md` | 2026-12-09 | Indexed `deployment-levels.md` in the contents table. |
| `README.md` | 2026-12-09 | Root doc index row for `deployment-levels.md`. |
| `dev-log/README.md` | 2026-12-09 | `iac/` bullet: platform tier → environment tier, with the rev 19 rename noted. |
| `dev-log/iac/README.md` | 2026-12-09 | Chronology entry for rev 19 + this session log. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-09 | New session log (this file). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/StackConfig.groovy` | 2026-12-10 13:12 | New helper: reads a settings file's `config:` block, merges `Pulumi.TEMPLATE.yaml` → `Pulumi.<stack>.yaml` (per-stack wins), plus `perStackFile(...)` name helper. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/cloud/StackConfigTest.groovy` | 2026-12-10 13:12 | New JUnit 4 test (6 cases): restored provider-only file no longer hides the template, per-stack override, absent/scalar/broken files, provider keys stay out of `config`. Full `:build-plugin` suite green. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-10 13:12 | `applyStackConfig` merges template + per-stack (D37 regression fix); `restoreStackSettings` uses `StackConfig.perStackFile`; dropped the now-unused snakeyaml import. |
| `core/README.md` | 2026-12-10 13:12 | New: tier map (`react`/`spring`/`pulumi`), dependency rules, `Level: none` (the tier owns no resource). |
| `core/pulumi/README.md` | 2026-12-10 13:12 | New: `PulumiProject` / `PulumiGradleBean` / `Pulumi` roles, planned `core/pulumi/environment{,/aws}`, provider-SDK and Gradle-API rules, `Level: environment` (library). |
| `documentation/modules/core/README.md` | 2026-12-10 13:12 | Reconciled with source: real `core/{react,spring,pulumi}` tree; removed the non-existent Kotlin app, `:core:bootRun`, Kafka and VPC claims. |
| `examples/pulumi-smoke/README.md` | 2026-12-10 13:12 | Template row now documents the merge precedence instead of "read only when the per-stack file is absent". |
| `documentation/modules/README.md` | 2026-12-10 13:12 | `core/` row → shared library tiers; `build-plugin/` Contents link pointed at a non-existent directory, now `../../build-plugin/README.md`. |
| `dev-log/iac/README.md` | 2026-12-10 13:12 | Chronology entry for the Step 0 repairs. |
| `scripts/aws-bootstrap.sh` | 2026-12-11 10:21 | Step 6: create-only, idempotent IAM task-role template (`archipelago-task-template`, trust policy only, `ecs-tasks.amazonaws.com`) from `lib/task-roles.txt`; legacy/verification/wrap-up renumbered 6→9; `--task-roles-file` / `--skip-task-roles` flags + usage/header text. |
| `scripts/lib/task-roles.txt` | 2026-12-11 10:21 | New manifest: account-level task-role templates (D48), trust-policy-only, one name per line. |
| `scripts/README.md` | 2026-12-11 10:21 | `aws-bootstrap.sh` row + new `lib/task-roles.txt` row + `--task-roles-file`/`--skip-task-roles` flags + task-role-template rule. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-11 10:21 | Summary "Automated since" names the role template (D48); MP2 `**Automated:**` line. |
| `dev-log/iac/README.md` | 2026-12-11 10:21 | Chronology entry for the Step 1 role-template step. |
| `settings.gradle` | 2026-12-11 10:30 | `include("core:pulumi:environment")` after `:core:pulumi`. |
| `core/pulumi/build.gradle` | 2026-12-11 10:30 | Became the `allprojects { apply plugin: 'archipelago.pulumi-lib' }` aggregator (mirrors `core/spring`); provider-SDK guidance preserved in the comment. |
| `core/pulumi/environment/build.gradle` | 2026-12-11 10:30 | New module: `archipelago.pulumi-lib` + `api project(':core:pulumi')` + JUnit 4.12. |
| `core/pulumi/environment/src/main/java/…/environment/*.java` | 2026-12-11 10:30 | `EnvironmentSpec`, `NetworkOutputs`, `IdentityOutputs`, `SecretStoreSpec`, `EnvironmentOutputs`, `Environment`, `EnvironmentFactory`, `Cidr`, `CidrSlices`, `DnsLabel` — the provider-neutral contract + validators. |
| `core/pulumi/environment/src/test/java/…/environment/*.java` | 2026-12-11 10:30 | `CidrTest`, `CidrSlicesTest`, `DnsLabelTest`, `EnvironmentSpecTest` — 14 cases, all green. |
| `core/pulumi/environment/README.md` | 2026-12-11 10:30 | New: `Level: environment (aws)`, contract map, dependency rules. |
| `core/pulumi/README.md` | 2026-12-11 10:30 | "Planned" environment section → landed. |
| `dev-log/iac/README.md` | 2026-12-11 10:30 | Chronology entry for the Step 2 environment contract. |
| `settings.gradle` | 2026-12-11 11:19 | `include("core:pulumi:environment:aws")`; `include("examples:environment-stack")` (flat — `examples/environment/pulumi` collides with `core:pulumi`/`core:pulumi:environment` by group:name). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiLibPlugin.groovy` | 2026-12-11 11:19 | Removed the redundant `sourceSets` block that re-added `src/main/resources` and made `processResources` copy `META-INF/services/*` twice. |
| `core/pulumi/environment/src/main/java/…/NetworkOutputs.java` / `IdentityOutputs.java` / `EnvironmentOutputs.java` | 2026-12-11 11:19 | Exports are resolved `Output<Map<String,…>>` (not `Map<String, Output<…>>`) so the program can `ctx.export` each field with intact dependency edges. |
| `core/pulumi/environment/src/main/java/…/EnvironmentSpec.java` | 2026-12-11 11:19 | `fromConfig(Config, env, region)` + Jackson-friendly `NetworkConfig`/`AtollConfig`/`IdentitiesConfig` POJOs. |
| `core/pulumi/environment/src/main/java/…/Cidr.java` | 2026-12-11 11:19 | `subnet(newPrefix, index)` for slice carving. |
| `core/pulumi/environment/aws/build.gradle` | 2026-12-11 11:19 | New module: `archipelago.pulumi-lib` + `api project(':core:pulumi:environment')` + `implementation 'com.pulumi:aws:7.55.0'`. |
| `core/pulumi/environment/aws/src/main/java/…/AwsEnvironment.java` | 2026-12-11 11:19 | `ComponentResource` implementing `Environment` — VPC/NAT/subnets/cluster/KMS/SSM/roles/sub-zones/certs. |
| `core/pulumi/environment/aws/src/main/java/…/AwsEnvironmentFactory.java` + `META-INF/services/…EnvironmentFactory` | 2026-12-11 11:19 | `id() = "aws"` ServiceLoader entry. |
| `core/pulumi/environment/aws/README.md` | 2026-12-11 11:19 | `Level: environment (aws)`; provisions + dependency rules. |
| `examples/environment-stack/build.gradle`, `Pulumi.yaml`, `Pulumi.TEMPLATE.yaml`, `src/…/EnvironmentStack.java` | 2026-12-11 11:19 | The thin environment program + dev spec (structured config). |
| `examples/README.md` | 2026-12-11 11:19 | Documented `environment-stack` (name-collision rationale). |
| `core/pulumi/README.md` | 2026-12-11 11:19 | Environment section now includes the AWS implementation + program. |
| `dev-log/iac/README.md` | 2026-12-11 11:19 | Chronology entry for the Step 3 AWS implementation + program. |
| `core/pulumi/environment/src/main/java/…/EnvironmentSpec.java` | 2026-12-14 11:00 | Dropped `slices`/`owners`/`dnsSubdomains` + `AtollConfig`/`IdentitiesConfig`; the spec is now atoll-agnostic (`env`, `region`, `vpcCidr`, `azCount`, `natCount`, `domain`, `hostedZoneName`). |
| `core/pulumi/environment/src/main/java/…/NetworkOutputs.java` | 2026-12-14 11:00 | Replaced per-atoll subnet maps with `vpcId`/`vpcCidr`/`availabilityZones`/`publicRouteTableId`/`natGatewayIds`/`reservedCidrs`. |
| `core/pulumi/environment/src/main/java/…/EnvironmentOutputs.java` | 2026-12-14 11:00 | Single `taskRoleArn` (one role per env, D48); dropped `IdentityOutputs` + per-atoll sub-zone/cert maps. |
| `core/pulumi/environment/src/main/java/…/SecretStoreSpec.java` | 2026-12-14 11:00 | `ownerPolicyTemplate` → `envPolicyTemplate` (one role per env, no `{owner}`). |
| `core/pulumi/environment/src/main/java/…/IdentityOutputs.java` | 2026-12-14 11:00 | Deleted — folded into `EnvironmentOutputs.taskRoleArn`. |
| `core/pulumi/environment/src/main/java/…/CidrSlices.java` | 2026-12-14 11:00 | Deleted — superseded by `InfraSubnets`. |
| `core/pulumi/environment/src/main/java/…/InfraSubnets.java` | 2026-12-14 11:00 | New: carves the reserved infra subnets (one per AZ) from the last `/24` of `vpcCidr`. |
| `core/pulumi/environment/aws/src/main/java/…/AwsEnvironment.java` | 2026-12-14 11:00 | Rewritten: VPC/IGW/public RT + infra subnets + NATs + cluster + KMS + SSM + one task role + apex lookup; per-atoll resources removed. |
| `examples/environment-stack/src/…/EnvironmentStack.java` | 2026-12-14 11:00 | Exports the new contract (`vpcCidr`, `availabilityZones`, `publicRouteTableId`, `natGatewayIds`, `reservedCidrs`, `taskRoleArn`, …). |
| `examples/environment-stack/Pulumi.TEMPLATE.yaml` | 2026-12-14 11:00 | Removed `network.atolls.*` and `identities.owners`. |
| `core/pulumi/environment/src/test/…/CidrSlicesTest.java` | 2026-12-14 11:00 | Deleted — superseded by `InfraSubnetsTest`. |
| `core/pulumi/environment/src/test/…/InfraSubnetsTest.java` | 2026-12-14 11:00 | New: 5 carve/validation cases. |
| `core/pulumi/environment/src/test/…/EnvironmentSpecTest.java` | 2026-12-14 11:00 | Updated for the shrunken spec (dropped `slices`/`owners` assertions). |
| `core/pulumi/environment/README.md` | 2026-12-14 11:00 | Atoll-agnostic spec + export table; `InfraSubnets` row. |
| `core/pulumi/environment/aws/README.md` | 2026-12-14 11:00 | Atoll-agnostic provisions + `## Exports` list. |
| `core/pulumi/README.md` | 2026-12-14 11:00 | `CidrSlices` → `InfraSubnets`. |
| `documentation/architecture/deployment-levels.md` | 2026-12-14 11:00 | Environment/stack rows, DNS tree, identity ladder → atoll-agnostic model. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-14 11:00 | Amended D22/D46/D48/D49 + §4.10/§5.1.1/§5.2.1/§5.6.3/§5.7.2/§5.7.3/§7.3 + M3 verify for the decouple. |
| `dev-log/iac/README.md` | 2026-12-14 11:00 | Chronology entry for the Step 4 decouple. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/StackConfig.groovy` | 2026-12-14 13:33 | Added `qualified()` (bare keys → `project:key`) and `toConfigValue()` (non-envelope maps → JSON). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-14 13:33 | `applyStackConfig` qualifies + JSON-encodes; `failOnDiagnostics` fails preview/up/destroy/refresh on error diagnostics; private `toConfigValue` removed. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiEventFormatter.groovy` | 2026-12-14 13:33 | Counts `error`-severity diagnostics; `errorCount()`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiStackPlugin.groovy` | 2026-12-14 13:33 | Inline program runs with the module classloader as TCCL (`ServiceLoader` fix). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/cloud/StackConfigTest.groovy` | 2026-12-14 13:33 | 3 new tests: nested object → JSON, qualified override, envelopes. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/PulumiEventFormatterTest.groovy` | 2026-12-14 13:33 | New: error severity counted, warnings/info not. |
| `build-plugin/README.md` | 2026-12-14 13:33 | New "Pulumi Stack Config" section (qualifying, JSON objects, diagnostics, TCCL). |
| `examples/environment-stack/Pulumi.dev.yaml` | 2026-12-14 13:33 | Local (gitignored): dropped stale `archipelago-environment:network: ""`. |
| `examples/pulumi-smoke/README.md` | 2026-12-14 13:33 | Note that nested config objects reach Pulumi as JSON strings and bare keys are qualified. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-14 13:33 | `pulumi whoami --verbose` (plain `whoami` prints the user). |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-14 13:33 | M3 verify: `pulumi whoami --verbose` shows the S3 backend. |
| `dev-log/iac/README.md` | 2026-12-14 13:33 | Chronology entry for the Step 5 config fix. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiEventFormatter.groovy` | 2026-12-14 15:23 | `summarySeen` flag + `sawSummary()`. |
| `dev-log/iac/README.md` | 2026-12-14 15:38 | Step 6 chronology: destroy/re-up timings + M3 complete. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-14 15:23 | `up()` recovers from pulumi-java's post-up non-string output parse error (summary seen + Gson cause) by re-reading outputs via `pulumi stack output --json`; `isOutputParseFailure`, `displayOutputs`, `asDisplayOutputs`; `printOutputs` takes display strings. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/PulumiEventFormatterTest.groovy` | 2026-12-14 15:23 | Summary-event case for `sawSummary()`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/PulumiRunnerTest.groovy` | 2026-12-14 15:23 | New: 4 cases (masking/JSON rendering, blank JSON, Gson cause chain, unrelated failure). |
| `build-plugin/README.md` | 2026-12-14 15:23 | Pulumi Stack Config bullet for the output-parse recovery. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-14 15:23 | Step 6 entry (first up 19 created, output-parse fix, §8 verify results) + change-log rows. |
| `dev-log/iac/README.md` | 2026-12-14 15:23 | Chronology entry for the Step 6 first up. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-14 15:38 | Step 6 timed destroy (99s) + re-up (130s) results, re-up verify, next steps → M3 done. |
| `dev-log/iac/README.md` | 2026-12-14 15:38 | Step 6 chronology: destroy/re-up timings + M3 complete. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-14 | Rev 20 — D52–D54 (mandatory env, derived + asserted references), plus incidental M3-status / §6.2 / §6.5 / M7 fixes. |
| `dev-log/iac/README.md` | 2026-12-14 | Chronology bullet for rev 20. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-14 | Rev-20 summary note, next-steps bullets (the `env` export precondition), change-log rows. |

