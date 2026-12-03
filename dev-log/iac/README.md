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
