# iac

Infrastructure-as-code for archipelago deployments: the `archipelago.pulumi*`
Gradle plugin family (ported from omega-build's `ShipwellPulumi`) and the
concrete cloud stacks that deploy the reference atoll with its islands mounted.
AWS first; GCP/Azure are extension points only.

## Chronology

- `aws-atoll-deployment-plan.md` — **plan-only** session (2026-12-02). Locked
  decisions D1–D16 (AWS shape, `us-east-1`, real ECR images, plugin split, bean =
  build facts, atoll stack owns the shared AWS layer); designed the
  `ShipwellPulumi` → `archipelago.pulumi-lib` / `archipelago.pulumi-stack` /
  `archipelago.publish-container-ecr` port; mapped `dev-proxy/nginx.conf` onto
  the CloudFront behavior table (default + six ordered behaviors); laid out
  milestones M0–M7 with verification commands. No code, build, or config
  changes made.
- `aws-atoll-deployment-plan.md` — **rev 2**, same session. Added two goals:
  (G2) the atoll and every island are independently deployable — individually or
  as a whole, into any single AWS account — captured as D17/D18 with the
  ownership + destroy-order matrix, the root `pulumiUpAll`/`pulumiDestroyAll`
  aggregator, one shared SPA bucket with per-island prefixes, and the residual
  CloudFront behavior coupling stated openly (§5.6); and (G3) cross-provider
  configuration and secrets — D19–D21 plus a new §6 defining the
  `core/spring/configuration` aggregator, `core/spring/configuration/<provider>`
  siblings (AWS first: SSM Parameter Store + Secrets Manager), the
  `/archipelago/<atoll>/<stack>/<owner>/…` property-name namespace, the
  `EnvironmentPostProcessor` attach point, and the matching
  `CloudProvider.config()` / `.secrets()` seam. Milestones became M0–M9
  (M6 = config/secrets SPI, M8 = orchestration + second-account rehearsal, M9 =
  docs); risks R11–R14 and open questions OQ6–OQ7 added.
- `aws-atoll-deployment-plan.md` — **rev 3**, same session. Added a **platform
  tier** (D22–D24, Goal 4): one stack per account+region owns the VPC + shared
  NAT, ECS cluster, KMS config/secrets CMKs, hosted zone + wildcard cert and the
  SSM root, carving a CIDR slice per atoll; the atoll **re-exports** those values
  so islands still read only the atoll. The tier ships as a library —
  `core/pulumi/platform` + `core/pulumi/platform/aws` (`PlatformSpec`, `Platform`,
  a `ServiceLoader` `PlatformFactory`, `ComponentResource`) — with
  `examples/platform/pulumi` as a thin program (§4.10, §5.7). Also: §5.1/§5.2
  rewritten for three tiers, §5.6 matrices extended (destroy order islands →
  atolls → platform; second residual coupling = a new atoll's CIDR slice), a new
  milestone **M3 = platform** (M3–M9 → M4–M10), risks R15–R17, open questions
  OQ8–OQ9 (OQ5 updated).
- `aws-atoll-deployment-plan.md` — **rev 4**, execution session. M0 findings folded
  in: D3 amended to `us-east-2` plus D25 (zone create/lookup + `delegated` gate +
  `protect`), D26 (two certs — `us-east-1` CloudFront, `us-east-2` ALB — via one
  provider alias), D27 (S3 state backend, passphrase, no locking), D28 (profile
  `ArchipelagoAdmin`); region sweep through §4–§7; §5.7.3 gains
  `hostedZoneNameServers` + `regionalCertArn`; **M0 replaced by a runbook
  pointer** and its Route53 half deferred to M3; M3 gains the three-step bootstrap;
  risks R18–R20; OQ2 answered.
- `aws-atoll-deployment-execution.md` — **execution log** (2026-12-02). M0 steps
  1–2 done: Homebrew `pulumi` 3.278.0 + `awscli` 2.43.1, Identity Center SSO
  profile `ArchipelagoAdmin` (account `273397486240`, `us-east-2`). Step 3 done:
  state bucket `archipelago-pulumi-state-273397486240` created and verified
  (versioning on, public access blocked, `us-east-2`). M0 step 4 open
  (`pulumi login`). OQ1 answered as D29 (`pulumi-lib` + `pulumi-stack`), OQ2 as
  D27 (S3), so M1 is unblocked. Account has no hosted zone and the domain is
  parked at GoDaddy. **M1 update (2026-12-02 22:05):** the plugin port and
  `examples/pulumi-smoke` exist and `pulumiPreview` is green against a local
  `file://` backend (gRPC event transport, bean facts, stall monitor); MP6 is the
  only remaining blocker for the real S3 backend, `pulumiUp`/`pulumiDestroy` are
  unverified, and the refresh/destroy transport choice is still open.
- `aws-manual-prerequisites.md` — **runbook** (2026-12-02). MP1–MP12 checklist
  for everything Pulumi cannot own: account/root hygiene, Identity Center, SSO
  alias, CLIs, S3 state bucket, Pulumi login + passphrase, domain, hosted zone,
  registrar NS delegation (the one irreducible manual step), DNS/cert
  verification, Google OAuth, second-account rehearsal.
- `aws-atoll-deployment-plan.md` — **rev 6** (2026-12-02). MP6 moved into the
  plugin: `archipelago.pulumi.passphrase` + `pulumiLogin` task; template
  `gradle.properties.template`.
- `aws-atoll-deployment-plan.md` — **rev 7** (2026-12-02). Decisions D32–D35
  recorded (no code change): `awskms` replaces `passphrase`, state bucket + KMS
  alias per environment, state key separate from runtime CMKs, prod controls
  deferred.
- `aws-atoll-deployment-plan.md` — **rev 8** (2026-12-02). D36: automated
  state-backend provisioning (option C — explicit `pulumiBootstrapState` + opt-in
  `-Parchipelago.pulumi.autoProvision`), env label defaults to `dev` (D33).
  No code change.
- `aws-atoll-deployment-plan.md` — **rev 9** (2026-12-02 19:57) + **code landed**.
  D32–D36 implemented in `build-plugin`: `cloud/StateBackendProvider` +
  `cloud/aws/AwsStateBackend` (per-env bucket + KMS alias, idempotent, never
  deletes), `AwsCli`, env-aware `CloudProvider` (`stateBackend`/`secretsProvider`/
  `cliEnv`), `pulumiBootstrapState`, `-Penv` default `dev`, and the passphrase flow
  removed. §4.2/M0/R19/OQ2/§11 and MP5/MP6 now describe the landed behaviour.
  Verification against the real account is the open item (see the execution log).
- **`dev` backend provisioned** (2026-12-03). `pulumiBootstrapState -Penv=dev` ran
  green twice: bucket `archipelago-pulumi-state-273397486240-dev` (versioning,
  public-access-block, SSE AES256) and KMS key `…-a522-1c1fda197763` behind
  `alias/archipelago/pulumi-state-dev`. The first run exposed a Groovy GString
  reaching `ProcessBuilder` (`ArrayStoreException`); fixed at the funnel via
  `AwsCli.asStrings` + new `AwsCliTest`. Only `pulumiLogin` remains (MP6).
- **D37 — stack settings are generated, never committed** (2026-12-03).
  `examples/pulumi-smoke/Pulumi.dev.yaml` carried an account-specific
  `encryptedkey`, so it was untracked and git-ignored (`examples/*/Pulumi.*.yaml`,
  with `Pulumi.TEMPLATE.yaml` re-included) and replaced by a committed
  `Pulumi.TEMPLATE.yaml`. Because the CLI resolves the secrets provider from that
  file *before* reading state — deleting it fails in ~9 s with "passphrase must be
  set" — the plugin now restores it: `PulumiRunner.restoreStackSettings` reads
  `checkpoint.latest.secrets_providers` from the backend (new
  `cloud/StackSettings` + `StateBackendProvider.stackSecretsSettings`, 8 unit
  tests). Proven by deleting the file and re-running `pulumiPreview` (green).
- **`pulumiUp` on stack `mark`, and stable bucket names** (2026-12-03). The up is
  green on the real backend (`1 replaced, 1 unchanged`, D37 restored
  `Pulumi.mark.yaml`, provider pinned at `default_7_55_0`), but the replacement
  came from `smoke-<stack>-<gitSha>`: `bucket` is forceNew, so any commit replaced
  the bucket and the stack could never report `no changes`. `SmokeStack` now uses
  `smoke-<stack>-<8 hex of sha256(accountId:stack)>` with the sha kept on tags.
  The `~*~*~ … was not shutdown properly!!!` blocks were traced to the Pulumi
  Java SDK leaking its gRPC engine/monitor channels (reported one deployment
  late, harmless, still present in pulumi-java 1.40.5); documented as known noise
  and left for its own session. Verified end to end: the preview planned one
  replace, `pulumiUp` did it (`1 replaced, 1 unchanged`) and the next `pulumiUp`
  reported `2 unchanged` — idempotent at last.
- **M1 closed** (2026-12-03 18:26). The operator ran the remaining tasks on
  `mark`: `pulumiDestroy` (`2 delete`, bucket gone in 6 s) and `pulumiStackRm`
  (`[pulumi] removed stack pulumi-smoke/mark`). Verified after: no `smoke-*`
  buckets, `pulumiStackList -Penv=dev` → `dev resources=0`, and `dev.json` still
  names the `awskms` provider, so M0–M1 are green end to end on the real account.
  Destroy rendered through the gRPC event path like preview/up, which answers the
  old "does destroy need the file-log path?" question (no; only pre-3.205 CLIs
  do). Left in the account: the legacy `archipelago-pulumi-state-273397486240`
  bucket and an orphan `mark.json.bak` in the dev state bucket. Next: M2 (ECR
  publish) after a `pulumiRefresh` transport check.
- **MP8 done ahead of M3** (2026-12-03 21:47). Manual `aws route53
  create-hosted-zone` → zone `Z0892798WLNH7DIJRVPH`, tagged
  `archipelago:platform=archipelago-platform-dev`; **D38** pins the platform to
  `hostedZone.create=false` + `delegated=true` (one M3 up issues both certs).
  **Blocked at MP9:** GoDaddy publishes a *different* AWS delegation set
  (`ns-1531/1929/926/25.awsdns-*`) that answers SOA with a self-naming NS set, so
  a second live zone exists outside this account; the registrar must be repointed
  at MP8's four and that foreign zone retired.
- **MP9 verified** (2026-12-03 21:57 EST). GoDaddy now serves MP8's four from
  8.8.8.8, 1.1.1.1 and the `.com` TLD; the apex SOA comes from `ns-786`, no DS is
  published (DNSSEC off), and apex A is NODATA until M4. The earlier set belonged
  to an untagged **duplicate zone in this account** (`Z0574402E4MVK4P9SLYC`,
  caller ref `archipelago-1796349765`) — delete it before M3, or the
  `create=false` by-name lookup is ambiguous.
- **Duplicate zone deleted** (2026-12-08 16:56 EST). Read-only checks proved the
  live delegation was the keeper's four (8.8.8.8 and the `.com` TLD), then
  `aws route53 delete-hosted-zone --id Z0574402E4MVK4P9SLYC` →
  `/change/C0527537QPQ82YWRZCW5`. The by-name lookup now returns exactly one zone
  and `get-hosted-zone` on the old id raises `NoSuchHostedZone`, so D38's
  `create=false` lookup is unambiguous and **M3 is unblocked on the DNS side**.
- `aws-atoll-deployment-plan.md` — **rev 15** (2026-12-08 16:56). Stale-text repair
  after D38: header status (M0–M1 executed), §8 M0 item 5, §8 M3 (one up, not the
  three-step `create=true` bootstrap) and its verify block, §5.7.3 `create=false`
  pin, §11 items 1–3. No decision change.
- **M1.5 — bootstrap scripts, done** (2026-12-08, plan rev 16). `scripts/aws-bootstrap.sh`
  + `scripts/dev-setup.sh` automate the non-Pulumi half of M0: the state backend stays
  delegated to `pulumiBootstrapState` (D36), the apex zone is reused-or-created with a
  **hard stop on two same-named zones** and an idempotent tag upsert (D38), and the
  delegation, legacy-bucket and MP10 checks are read-only. Wired into
  `scripts/README.md`, the root `README.md`, `documentation/development/setup.md` and
  every matching MP in `aws-manual-prerequisites.md`. Session log:
  `aws-bootstrap-scripts.md`.
- **M2 — ECR publish path.** `archipelago.publish-container-ecr` (D39–D41): repo
  name = Gradle project path minus the root project, `IMMUTABLE` tags, verify-only
  ensure task; repositories created by a new step 5 in `scripts/aws-bootstrap.sh`
  from `scripts/lib/ecr-repos.txt`. Two Dockerfiles + both BFFs wired; both images
  pushed and run. Session log: `m2-ecr-publish.md`.
- **M2 follow-up — container scaffolding + staged contexts** (rev 18, D42–D45).
  `ContainerScaffoldingSupport` scaffolds a stock Dockerfile (+ `nginx.conf` for
  react) and each tier stages the payload into a single-file `build/docker/`
  context, so `publish-container-ecr` is source-agnostic and the `archiveFileName`
  rename / `build/libs` glob is gone. Session log: `m2-ecr-container-staging.md`.
- **M2 accepted — closed** (2026-12-08 21:22 EST). The operator re-ran the
  publish path against the staged `build/docker/` contexts and signed off:
  tag-immutable re-pushes stay a logged no-op, both images boot. Nothing on the
  ECR path is left unverified. The untagged-manifest lifecycle policy stays
  postponed (D41) and moves to **M8**. Next: **M3** (platform stack).
- **Rev 19 — account → environment → stack** (2026-12-09, plan + docs). The middle
  tier is renamed: **environment**, not "platform" (D46); `core/pulumi/environment{,/aws}`
  with `EnvironmentFactory.create(PulumiGradleBean)` and one stack per env (`archipelago-environment/<env>`,
  D47); task roles instantiated per (env, owner) from an account-level template, so
  atoll/island stacks own no IAM (D48, accepted risk R22); three-level DNS
  `<domain>` → `<atoll>.<env>.<domain>` → `*.<atoll>.<env>.<domain>` with an
  `atoll.dnsSubdomain` override and per-atoll certs (D49, answers OQ8); a `DnsLabel`
  sanitizer for free-form stack names (D50); `vpcCidr`/`natCount` spec fields and the
  dev cost floor (D51). New page `documentation/architecture/deployment-levels.md`;
  M3 renamed and now ends with a timed destroy-verify. Session log:
  `m3-environment-stack.md`.
- **M3 Step 0 — pre-M3 repairs** (2026-12-10 13:12 EST). Two latent defects fixed
  before any environment code lands: `PulumiRunner.applyStackConfig` preferred
  `Pulumi.<stack>.yaml` over `Pulumi.TEMPLATE.yaml`, so a D37-restored
  provider-only file silently discarded the committed spec on every fresh clone —
  now merged template-first via the new `cloud/StackConfig` (+ `StackConfigTest`);
  and `core/` + `core/pulumi/` gained READMEs so the `Level:` rule has a home
  (`none` for the tier, `environment` for the Pulumi library), with
  `documentation/modules/core/README.md` reconciled to the real library tree.
  Session log: `m3-environment-stack.md`.
- **M3 Step 1 — account-level task-role template** (2026-12-11 10:21 EST). The D48
  precursor landed: `scripts/aws-bootstrap.sh` step 6 creates
  `archipelago-task-template` (trust policy only, no permissions,
  `ecs-tasks.amazonaws.com`) from a new `scripts/lib/task-roles.txt` manifest,
  create-only and idempotent, with `--task-roles-file` / `--skip-task-roles` and
  the trailing steps renumbered; `scripts/README.md` + MP2 document it. Ownership
  settled: bootstrap owns the template, the environment stack owns the
  per-(env, owner) instances. Session log: `m3-environment-stack.md`.
- **M3 Step 2 — `core/pulumi/environment/` contract** (2026-12-11 10:30 EST). The
  provider-neutral environment library landed as `core:pulumi:environment`
  (`archipelago.pulumi-lib` + `api project(':core:pulumi')`); `core/pulumi` became
  the `allprojects` aggregator. `EnvironmentSpec` / `Environment` /
  `EnvironmentFactory` SPIs, the export records, and `Cidr` / `CidrSlices` /
  `DnsLabel` validators with 14 passing JUnit cases. README declares
  `Level: environment (aws)`. Session log: `m3-environment-stack.md`.
- **M3 Step 3 — AWS implementation + program** (2026-12-11 11:19 EST).
  `core:pulumi:environment:aws` (`AwsEnvironment` `ComponentResource` + the
  ServiceLoader `AwsEnvironmentFactory`, `id()="aws"`) and the thin
  `examples:environment-stack` program landed and compile end to end. Three
  build-graph fixes surfaced: the module was renamed `examples/environment-stack`
  (flat) because `environment`/`pulumi` directory names collide with
  `core:pulumi:environment`/`core:pulumi` (group:name substitution → `compileJava
  → jar` cycle); `PulumiLibPlugin` dropped a redundant `sourceSets` block that
  double-copied `META-INF/services/*`; and the export records now hold resolved
  `Output<Map<…>>`. Session log: `m3-environment-stack.md`.
- **M3 Step 4 — decouple the environment from atolls** (2026-12-14 11:00 EST).
  The environment tier became atoll-agnostic: `EnvironmentSpec` dropped
  `slices`/`owners`/`dnsSubdomains`; `IdentityOutputs` deleted; a single
  `taskRoleArn` (one role `archipelago-<env>-task` per environment, D48);
  `NetworkOutputs` now exports `vpcId`/`vpcCidr`/`availabilityZones`/
  `publicRouteTableId`/`natGatewayIds`/`reservedCidrs`; `AwsEnvironment`
  provisions only the shared core (VPC + IGW + infra subnets + NAT + cluster +
  KMS + SSM + one role + apex lookup) with per-atoll subnets/zones/certs/roles
  moved to the atoll (M4+); `CidrSlices` → `InfraSubnets`. Docs reconciled
  (`deployment-levels.md`, plan D22/D46/D48/D49 + §4.10/§5.1.1/§5.2.1/§5.6.3/
  §5.7.2/§5.7.3/§7.3 + M3 verify, three READMEs). Session log:
  `m3-environment-stack.md`.
- **M3 Step 5 — preview green; stack-config pipeline fixed** (2026-12-14 13:33 EST).
  `:examples:environment-stack:pulumiPreview -Pstack=dev` reports `19 to create`.
  Three `build-plugin` fixes: nested config maps now reach Pulumi as JSON instead
  of `""` (`StackConfig.toConfigValue`), bare template keys are qualified with the
  project name before the merge (`StackConfig.qualified`), and `error` diagnostics
  now fail the task (`PulumiEventFormatter.errorCount` +
  `PulumiRunner.failOnDiagnostics`). Also `PulumiStackPlugin` sets the module
  classloader as the program's TCCL so `ServiceLoader` finds
  `AwsEnvironmentFactory`. Session log: `m3-environment-stack.md`.
- **M3 Step 6 — first `pulumiUp` green** (2026-12-14 15:23 EST). 19 resources
  created in 2m11s (VPC, 2 infra subnets, NAT, cluster, both KMS keys, task role,
  SSM root, apex zone lookup). The update succeeded but the task failed after it:
  pulumi-java 1.17.0 `getStackOutputs` parses outputs as `Map<String,String>` and
  throws on our list outputs. `PulumiRunner.up()` now recovers when the summary
  event was seen and the cause is a Gson parse error, re-reading them via
  `pulumi stack output --json` (masked + `--show-secrets`). Re-run: `19 unchanged`,
  green; M3 §8 verify block passes. Timed `pulumiDestroy` (19 deleted, 99s engine /
  1m56s wall) followed by a re-up (19 created, 130s engine / 2m26s wall) proves
  re-provisioning — **M3 complete**. Session log: `m3-environment-stack.md`.
- **Rev 20 of the plan — the env name is a required input** (2026-12-14). Atoll and
  island stacks get `pulumi { requireEnvironment = true }` (D52: no `dev` default,
  throw from the task action); `archipelago.environment` is required and
  cross-checked against `-Penv`, `archipelago.environment.stack` is deleted and
  the reference derives as `archipelago-environment/<env>` (D53); the island →
  atoll reference moves to `archipelago.atoll.stack` with `environment`/`atollId`
  assertions (D54). Incidental: §6.2/§6.5 SSM paths gained the `<env>` segment,
  M7's "stacks own IAM" wording aligned with D48, header M3 status.
  Session log: `m3-environment-stack.md`.
- **Mid-design review — DNS naming + layered config** (2026-12-17 12:04 EST). Plan-only
  session, no code changes. Reviewed how account → environment → atoll → stack
  compose hostnames and how defaults can be overridden per environment. Decided:
  default `<stack>.<atoll>.<env>.<domain>` with `app.<domain>` as the prod
  override (Q1); literal atoll segments, dropping "empty omits" (Q3); islands get
  no DNS name (Q4). Open points recorded as DP1–DP6: a layered YAML config
  framework (DP1), internal service DNS (DP2), `CREATE`-only record lifecycle
  (DP3), multiple domains per account (DP4), sub-zone/cert ownership across an
  atoll's stacks (DP5), FQDN-level validation (DP6). Findings: no committed
  per-env config exists (`Pulumi.<stack>.yaml` is gitignored), the config merge
  is shallow, and `app.<domain>` drifts from D49 in 20+ plan lines.
  Session log: `mid-design-review-session.md`.
  - **Follow-up (13:00 EST)** — operator set the **DP1 direction**: the
    environment lives in the consuming project alongside its islands and
    atolls; committed layered YAML (Spring property-source analogue at deploy
    time) is injected into the stack program with `Pulumi.<stack>.yaml` left
    machine-owned; closed `archipelago.*` keys plus open
    `overrides.<owner>.*` namespaces so environments need no compile dependency
    on islands; two-phase validation; stack layer dropped. Proposed mechanics
    (single-key injection, merge rules, provenance, identity/tunable) are
    recorded separately as not yet called.

