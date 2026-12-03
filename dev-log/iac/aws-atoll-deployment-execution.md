# AWS atoll deployment — execution log

## Summary

Execution of `dev-log/iac/aws-atoll-deployment-plan.md` from M0 onward; the plan
is at rev 4 after this session's decisions. Manual bootstrap steps live in
`dev-log/iac/aws-manual-prerequisites.md`.

**M0 steps 1–2 done.** Homebrew provides `pulumi` 3.278.0 and `awscli` 2.43.1
under `/opt/homebrew/bin` (both symlinked into the Cellar, no shell changes).
AWS access is IAM Identity Center: session `archipelago-admin`, account
`273397486240`, role `AdministratorAccess`, region `us-east-2`, profile alias
`ArchipelagoAdmin` added and verified this session
(`aws sts get-caller-identity --profile ArchipelagoAdmin` →
`assumed-role/AWSReservedSSO_AdministratorAccess_fe78864.../treemark`). The
earlier `aws login` session resolved to `arn:aws:iam::273397486240:root` and is
not used for deployments.

Read-only account survey: **zero** Route53 hosted zones;
`archipelago-architecture.com` is registered at GoDaddy and parked (NS
`ns71/ns72.domaincontrol.com`, apex A `15.197.148.33` / `3.33.130.190`); Pulumi
has no backend yet (`pulumi whoami` → not logged in).

**Decisions taken, folded into the plan as D25–D28:** the platform stack owns the
zone lifecycle with lookup-or-create plus a `delegated` gate and `protect:true`
(option C); deploy region `us-east-2` with the CloudFront certificate pinned to
`us-east-1`, which means **two** wildcard certificates and one pinned provider
alias; state backend is **S3** with the `passphrase` secrets provider; the AWS
profile is `ArchipelagoAdmin`.

**M0 step 3 (MP5) done**, run by the operator on 2026-12-02:
`archipelago-pulumi-state-273397486240`, location `us-east-2`, ARN
`arn:aws:s3:::archipelago-pulumi-state-273397486240`. Verified read-only
afterwards: `get-bucket-versioning` → `Enabled`, `get-public-access-block` → all
four flags `true`, `get-bucket-location` → `us-east-2`.

**M0 step 4 (MP6) still open** and is now the only thing left in M0:
`PULUMI_CONFIG_PASSPHRASE` plus
`pulumi login "s3://archipelago-pulumi-state-273397486240?region=us-east-2&profile=ArchipelagoAdmin"`.
The DNS half of the old M0 defers to the M3 bootstrap (`hostedZone.create=true`
→ NS delegation at GoDaddy → `delegated=true`).

**OQ1 answered (D29):** plugin ids are `archipelago.pulumi-lib` (library) and
`archipelago.pulumi-stack` (lifecycle), with `archipelago.pulumi` kept as a
deprecated alias to `pulumi-lib` until M10. §4 of the plan already assumes this
split, so no §4 rewrite is needed; `documentation/architecture/patterns.md` and
`fundamentals.md` (which still describe `pulumi` as the library and `pulumi-lib`
as aspirational) are corrected at M10, and `core/pulumi` +
`atoll/atoll-pulumi-lib` stay green through the alias. This unblocks M1.

## M1 progress (plugin port + smoke stack)

**Landed:** plugin ids per D29 (`archipelago.pulumi-lib`, `archipelago.pulumi-stack`,
`archipelago.pulumi` alias); new `build-plugin` classes `PulumiRunner`,
`PulumiCliCommand`, `PulumiBeanFactory`, `PulumiEventFormatter`, `PulumiStackPlugin`,
`PulumiStackExtension`, `ArchipelagoExtension`, `cloud/aws/{AwsProvider,AwsIdentity}`;
`core/pulumi` gains `PulumiProject` + `PulumiGradleBean`; `examples/pulumi-smoke` added.
`PulumiCliCommand` reaches `LocalPulumiCommand` parity: version-gated event transport
(CLI ≥ 3.205 → in-process gRPC `EventsServer` on an ephemeral port + `--event-log
tcp://127.0.0.1:<port>`; older → JSONL file + drain thread), `--non-interactive`,
`PULUMI_AUTOMATION_API`/`PULUMI_DEBUG_COMMANDS`, stdout/stderr consumers, and
`createExceptionFromResult` mapping `no stack named` / `already exists` onto
`StackNotFoundException` / `StackAlreadyExistsException`. Stall monitor ported into
`PulumiRunner` (90-min SDK timeout, 90-min `waitFor`, 5 s poll; interrupts watcher
threads, kills a stuck CLI).

**Verified green (local backend workaround):** `:examples:pulumi-smoke:pulumiPreview
-Pstack=dev -Parchipelago.pulumi.state-backend=file:///tmp/archipelago-pulumi-smoke-state`
with `AWS_PROFILE=ArchipelagoAdmin` + `PULUMI_CONFIG_PASSPHRASE=smoke-test` →
BUILD SUCCESSFUL: event tree, bean facts (account `273397486240`, `us-east-2`, tag
`feature-IaC-48bfc451`), outputs, "2 create", `[pulumi] preview: 2 create`.
`pulumiStackList` green on the same backend; `-Parchipelago.aws.account-id=000000000000`
fails fast with the D30 message; the acceptance command *without* the env fails in
1 s with the SSO/account-id hint (no hang, no `NoSummaryEventException`).

**Bugs fixed this session (do not regress):**

1. `containerProjects()` returned the `TreeSet` from `subprojects.findAll`; the
   `List<Project>` cast threw in `beanFacts` → `.toList()`.
2. A sibling project resolves to its **stale jar** in `runtimeClasspath`
   (`:core:pulumi`'s jar predated `PulumiGradleBean`), so the program's
   `URLClassLoader` threw `ClassNotFoundException` → the pulumi tasks now depend on
   `project.configurations.runtimeClasspath` in `prerequisites()`.
3. `executor.submit(closure)` bound to `submit(Runnable)`, so `Future.get()` was
   null → `Cannot invoke method changeSummary() on null object`; fixed with an
   explicit anonymous `Callable<T>`.
4. JDK resolves child executables against the **parent JVM's PATH** (the child env
   is ignored), so a custom `PulumiCommand` is the only in-process pin; and CLI
   3.278 accepts `--event-log <file>` but writes nothing, so gRPC is mandatory.

## MP6 moved into the plugin (`pulumiLogin` + passphrase property)

Operator feedback: `export PULUMI_CONFIG_PASSPHRASE` + `pulumi login`/`whoami` is
re-run per shell and easy to get wrong. MP6 is now owned by the plugin:
`archipelago.pulumi.passphrase` (in `~/.gradle/gradle.properties`, env wins) is
injected as `PULUMI_CONFIG_PASSPHRASE` on every run, and a new explicit
`pulumiLogin` task runs `pulumi login <backend>` + `pulumi whoami`. A template
lives at `dev-log/iac/gradle.properties.template`. Still never committed (D30).

## Decisions D32–D35 recorded (no code change)

KMS over passphrase (D32), per-environment bucket + KMS alias (D33), state key
kept separate from the platform's runtime CMKs (D34), and prod controls deferred
(D35). These supersede the rev-6 passphrase flow: the
`archipelago.pulumi.passphrase` property, the `PULUMI_CONFIG_PASSPHRASE`
injection and the passphrase half of `pulumiLogin` will be removed when the code
lands. No code changed this session.

## Option C + env default `dev` confirmed (no code change)

The user chose **option C**: an explicit idempotent `pulumiBootstrapState` task
plus opt-in `-Parchipelago.pulumi.autoProvision=true` (default off), and the
environment label defaults to `dev` when neither `-Penv` nor
`pulumi { environment }` is set (D33). Recorded as D36 and §4.4.1 in the plan
(rev 8). No code changed this session; implementation is §11 item 4.

## D32–D36 implemented (code landed 2026-12-02)

`build-plugin` now provisions and consumes the per-env backend (plan §4.4/§4.4.1,
rev 9):

- **New** `cloud/StateBackendProvider` (+ `cloud/BackendStatus`): `stateBackend`,
  `secretsProvider`, `inspect`, `provision`. `cloud/aws/AwsStateBackend` implements
  it — bucket `archipelago-pulumi-state-<account>-<env>` and alias
  `alias/archipelago/pulumi-state-<env>`; probe via `s3api head-bucket` (0/404/403)
  and `kms describe-key`; create via `create-bucket` (+ `LocationConstraint` outside
  `us-east-1`), `put-bucket-versioning`, `put-public-access-block`,
  `put-bucket-encryption` (AES256), `kms create-key` (tagged `archipelago:env`,
  `managed-by`, with a bounded `list-keys`/`list-resource-tags` recovery scan for a
  key orphaned by an interrupted run) and `create-alias`. Idempotent; **never
  deletes**.
- **New** `cloud/aws/AwsCli`: the single place that shells out to `aws` (extracted
  from `AwsIdentity`), with `scopeArgs()` supplying `--profile`/`--region`.
- `CloudProvider` is env-aware: `stateBackend(p, env)`, `secretsProvider(p, env)`,
  `stateBackendProvider()`, `cliEnv(p)` (feeds `AWS_PROFILE`/`AWS_REGION` to the
  CLI). `gcp`/`azure` throw as before.
- `PulumiStackPlugin`: new `pulumiBootstrapState` task (no `classes` dependency;
  probe → create → report), `-Penv` > `pulumi { environment }` > `dev`,
  `-Parchipelago.pulumi.autoProvision` > `pulumi { autoProvision }` > `false`;
  `pulumiLogin` needs no passphrase.
- `PulumiRunner`: `LocalWorkspaceOptions.secretsProvider(...)` when a secrets
  provider is configured (recorded at stack **create** only), the passphrase branch
  in `validateTooling()` deleted, and `explainFailure` now maps `NoSuchBucket` /
  "failed to create snapshot manager" onto the `pulumiBootstrapState` hint.
- Removed: `archipelago.pulumi.passphrase`, the `PULUMI_CONFIG_PASSPHRASE`
  injection, `resolvePassphrase`, `isPulumiCloud`.

**Verified:** `./gradlew -p build-plugin compileGroovy` green; new
`AwsStateBackendTest` (5 tests) green; `:examples:pulumi-smoke:tasks` lists
`pulumiBootstrapState`; `pulumiBootstrapState` fails **before any AWS write** with
the D30 root refusal (`arn:aws:iam::273397486240:root`) under `--no-daemon`, and
with the SSO/account-id hint under the stale daemon — both guards fire.

**Caveat recorded:** the legacy bucket `archipelago-pulumi-state-273397486240`
predates D33 and is *not* what `dev` now derives (`…-273397486240-dev`), so `dev`
either bootstraps the new bucket or passes
`-Parchipelago.pulumi.state-backend=s3://archipelago-pulumi-state-273397486240?region=us-east-2`.

## Bug found on the first real bootstrap run (fixed 2026-12-03)

MP6 moved from "planned" to "executed": `pulumiBootstrapState -Penv=dev` now runs
green and the `dev` backend exists (bucket
`archipelago-pulumi-state-273397486240-dev`, key
`2c0536b4-c7a3-4712-a522-1c1fda197763`, alias
`alias/archipelago/pulumi-state-dev`). Getting there needed one fix.

The first run failed with
`arraycopy: element type mismatch: can not cast one of the elements of java.lang.Object[] to the type of the destination array, java.lang.String`.
The stack trace pointed at `AwsCli.runCommand` ← `AwsStateBackend.findTaggedKey`:
the `--query` argument was a **GString**
(`"Tags[?TagKey=='${ENV_TAG}'].TagValue"`), and a Groovy interpolation is not a
`String`, so `ProcessBuilder`'s `command.toArray(new String[…])` threw
`ArrayStoreException`. Every other argument in that class was already
`.toString()`-ed; this one literal was the only one missed.

Fix is at the funnel, not the call site: `AwsCli.asStrings(List)` coerces every
argument (and rejects nulls with a message) and `runCommand` passes the result to
`ProcessBuilder`, so no future call site can reintroduce the trap. The offending
literal also got an explicit `.toString()`. New `AwsCliTest` (4 tests) locks the
behaviour, including a test that asserts the raw GString really does fail the
`String[]` copy. `./gradlew -p build-plugin test` green (AwsCliTest 4/4,
AwsStateBackendTest 5/5); the bootstrap ran green twice, so idempotency holds.

Also learned on the way: the operator made `ArchipelagoAdmin` the default AWS
profile (`[default]` section in `~/.aws/config`), which removes the need for
`AWS_PROFILE`/`-Parchipelago.aws.profile` and with it the stale-daemon trap.

## M1 close-out against the real backend (2026-12-03)

MP6 is done and the acceptance path is green end to end, with no passphrase:

- `pulumiBootstrapState -Penv=dev` → bucket + key (run twice; the second reported
  every step `already present`).
- `pulumiLogin -Penv=dev` → `Logged in to Marks-Mac-mini.local as treemark
  (s3://archipelago-pulumi-state-273397486240-dev?region=us-east-2)`.
- `pulumiPreview -Penv=dev` → `BUILD SUCCESSFUL`, `[pulumi] preview: 2 create`,
  event tree, outputs and `imageTag feature-IaC-870c06e9`.
- Proof of D32: the checkpoint at
  `s3://…-273397486240-dev/.pulumi/stacks/pulumi-smoke/dev.json` records
  `secrets_providers: {type: cloud, state: {url:
  awskms://alias/archipelago/pulumi-state-dev?region=us-east-2, encryptedkey: …}}`
  — the stack's data key is wrapped by the per-env KMS key, not a passphrase.

Still open: `pulumiUp` → `pulumiDestroy` → `pulumiStackRm` (real AWS resources),
and the `refresh`/`destroy` transport decision.

## D37 — stack settings restored from the backend (2026-12-03)

`examples/pulumi-smoke/Pulumi.dev.yaml` carried an account-specific
`encryptedkey`, so it was untracked, git-ignored and replaced by a committed
`Pulumi.TEMPLATE.yaml` (stack config only). Deleting it is not enough on its own:
`pulumiPreview` then aborts in ~9 s with `get stack secrets manager: passphrase
must be set with PULUMI_CONFIG_PASSPHRASE` — the *local file*, not the backend
checkpoint, is what the CLI reads to pick a secrets manager. The same block is
recorded in the checkpoint
(`.pulumi/stacks/pulumi-smoke/dev.json` → `checkpoint.latest.secrets_providers`),
so the plugin now writes it back:

- `cloud/StackSettings` — pure helpers: bucket/prefix/checkpoint key parsing,
  `fromCheckpoint` (cloud `url` + `encryptedkey`, legacy `salt`), `needsProvider`,
  `write` (appends, keeps an existing `config:` block).
- `StateBackendProvider.stackSecretsSettings(...)` + the `AwsStateBackend`
  implementation — `aws s3 cp s3://<bucket>/.pulumi/stacks/<project>/<stack>.json -`
  through `AwsCli`. A missing object (new stack, new account) returns empty and
  `createOrSelect` writes the file itself with that account's key.
- `PulumiRunner.restoreStackSettings()` — runs first in `initStack`, and only when
  the local file names no provider, so nothing is ever clobbered.

Verification: `rm examples/pulumi-smoke/Pulumi.dev.yaml` →
`pulumiPreview -Pstack=dev` logged `[pulumi] restored Pulumi.dev.yaml from the
backend (awskms://alias/archipelago/pulumi-state-dev?region=us-east-2) (D37)` and
went on to the plan; a second run restores nothing and is green in 15 s. New
`StackSettingsTest` (8 tests) runs with the plugin suite.

## Recommended next steps

- `pulumiUp -Penv=dev` → `aws s3 ls` → `pulumiDestroy` → `pulumiStackRm` (the
  smoke stack creates real S3 objects) and record whether `refresh`/`destroy`
  need the CLI file-log path (omega does) while `preview`/`up` keep gRPC.
- Decide the legacy bucket's fate (`archipelago-pulumi-state-273397486240`):
  migrate any state to the per-env bucket or confirm it is empty, then retire it
  by hand (nothing in the plugin deletes buckets or keys, D36).
- MP12 (second account): D37 means the settings file regenerates there from *that*
  account's checkpoint instead of carrying this account's key — prove it in the
  rehearsal.
- M3 bootstrap: zone → MP9 delegation → `delegated=true` → both certificates.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 10:52 | New. M0 steps 1–2 recorded (CLI versions, SSO principal, account survey, decisions D25–D28); M0 3–4 outstanding. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 10:52 | New. Manual bootstrap runbook MP1–MP12. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 10:52 | Rev 4: D3 amended, D25–D28 added, region sweep to us-east-2, zone lifecycle + two-cert exports, M0 rewritten, R18–R20, OQ2 closed. |
| `dev-log/iac/README.md` | 2026-12-02 10:52 | Chronology bullets for plan rev 4, the execution log, and the runbook. |
| `~/.aws/config` | 2026-12-02 10:52 | Added the `[profile ArchipelagoAdmin]` alias (outside the repo). |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 11:15 | MP5 (state bucket) recorded as done with the operator's output + read-only verification; OQ1 answer recorded as D29; next steps narrowed to MP6 then M1. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 11:15 | Rev 4 continued: D29 added (plugin ids — OQ1 answered), §3 naming note updated, M0 item 3 marked done, §11 notes M1 is unblocked. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 11:15 | MP5 flipped to done with the operator's bucket output plus the three read-only verification commands; status line and change log updated. |
| `dev-log/iac/README.md` | 2026-12-02 11:15 | Chronology: execution-log bullet now records M0 step 3 done, MP6 open, and the OQ1/OQ2 answers. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiCliCommand.groovy` | 2026-12-02 21:15 | New. `LocalPulumiCommand` parity: gRPC/file event transport (version-gated), `--non-interactive`, automation env, output consumers, `createExceptionFromResult`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-02 21:40 | Stall monitor ported (90-min timeout/waitFor, 5 s poll, watcher interrupt, CLI kill); `explainFailure` → `Throwable`; `submit(Callable)` wrapper so the future carries the result. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiStackPlugin.groovy` | 2026-12-02 21:55 | Bean facts + classloader resolved on the task thread; `containerProjects()` → `.toList()`; tasks depend on `configurations.runtimeClasspath` so sibling jars are rebuilt. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/shell/ShellUtils.groovy` | 2026-12-02 20:20 | `builder.environment().putAll(...)` instead of `ProcessBuilder.environment(map)`. |
| `build-plugin/build.gradle` | 2026-12-02 20:05 | `io.grpc:grpc-api:1.57.2` as `implementation` (Pulumi scopes gRPC runtime-only). |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 22:05 | New M1 progress section (landed classes, green preview/stack-list runs, four fixed bugs), rewritten next steps (MP6, daemon env, M1 close-out, refresh/destroy transport choice). |
| `dev-log/iac/README.md` | 2026-12-02 22:05 | Chronology: execution-log bullet extended with M1 preview-green + MP6 still open. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiStackPlugin.groovy` | 2026-12-02 18:57 | `archipelago.pulumi.passphrase` injected as `PULUMI_CONFIG_PASSPHRASE` (env wins); new explicit `pulumiLogin` task (+ `registerLogin`/`login`/`runCli`/`resolvePassphrase`). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-02 18:57 | `validateTooling` accepts an injected passphrase; login-failure hint points at `~/.gradle/gradle.properties` + `pulumiLogin`. |
| `dev-log/iac/gradle.properties.template` | 2026-12-02 18:57 | New. Machine-local AWS/Pulumi identity template (copy to `~/.gradle/gradle.properties`). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 18:57 | MP6 rewritten to `pulumiLogin` + passphrase in `~/.gradle/gradle.properties`. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 18:57 | Rev 6: D27/§4.4/§7.3/M0/R19/§11 updated for the in-plugin MP6. |
| `dev-log/iac/README.md` | 2026-12-02 18:57 | Chronology bullet for rev 6. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 7 — D32–D35 recorded (awskms, per-env bucket+key, state key vs runtime CMKs, prod deferred); D27 amended, §4.2/§4.4/§5.7.3/§7.3/§11 updated. No code change. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 | Summary notes D32–D35 pending; operational steps unchanged. |
| `dev-log/iac/README.md` | 2026-12-02 | Chronology bullet for rev 7. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 | Rev 8 — D36 (option C provisioning: `pulumiBootstrapState` + opt-in `autoProvision`), D33 env default `dev`, §4.4.1, §7.3 row, §11 item 4. No code change. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 | Planned note updated to D32–D36 (option C + env default `dev`); operational steps unchanged. |
| `dev-log/iac/README.md` | 2026-12-02 | Chronology bullet for rev 8. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/StateBackendProvider.groovy` | 2026-12-02 19:57 | New. SPI for per-env backend: `stateBackend`, `secretsProvider`, `inspect`, `provision` (D33/D36). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/BackendStatus.groovy` | 2026-12-02 19:57 | New. Probe result: `bucket`, `keyAlias`, `bucketExists`, `keyExists`, `provisioned()`, `describe()`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsStateBackend.groovy` | 2026-12-02 19:57 | New. Per-env S3 bucket + KMS alias: `head-bucket`/`describe-key` probe, `create-bucket` + versioning/PAB/SSE, `create-key` with tags and bounded orphan recovery, `create-alias`. Idempotent, never deletes. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsCli.groovy` | 2026-12-02 19:57 | New. Single `aws` CLI chokepoint (`run`, `runStrict`, `scopeArgs`), extracted from `AwsIdentity`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/CloudProvider.groovy` | 2026-12-02 19:57 | Env-aware `stateBackend(p, env)`; new `secretsProvider(p, env)`, `stateBackendProvider()`, `cliEnv()`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsProvider.groovy` | 2026-12-02 19:57 | Implements the new members; `${accountId}`/`${env}` substitution on the `state-backend` override. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsIdentity.groovy` | 2026-12-02 19:57 | `run()` delegates to `AwsCli`; unused `ShellUtils` import dropped. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/gcp/GcpProvider.groovy` | 2026-12-02 19:57 | New SPI members throw the existing planned-provider message. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/azure/AzureProvider.groovy` | 2026-12-02 19:57 | New SPI members throw the existing planned-provider message. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiStackExtension.groovy` | 2026-12-02 19:57 | `autoProvision` (default false, D36); `environment` documented as defaulting to `dev`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiStackPlugin.groovy` | 2026-12-02 19:57 | New `pulumiBootstrapState` task (`registerBootstrap`/`bootstrapState`); env default `dev`; `resolveAutoProvision`; passphrase property + `resolvePassphrase` deleted; `runCli` takes the CLI env; `login()` passphrase-free. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-02 19:57 | `secretsProvider`/`environment`/`autoProvision` fields + `ensureBackend()`; `LocalWorkspaceOptions.secretsProvider(...)`; passphrase branch and `isPulumiCloud` removed; `explainFailure` gains the backend hint; local map renamed `processEnvironment`/`cliEnvironment()` to stop shadowing the new field. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsStateBackendTest.groovy` | 2026-12-02 19:57 | New. 5 tests: `dev` default, label trimming, bucket/alias naming, `BackendStatus.provisioned()`. |
| `dev-log/iac/gradle.properties.template` | 2026-12-02 19:57 | Passphrase line removed; per-env `state-backend` override and `autoProvision` examples added. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 19:57 | MP5 marked automated; MP6 rewritten around `pulumiBootstrapState` + `pulumiLogin` (no passphrase, `awskms`); status, next steps and change log updated. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 19:57 | Rev 9 — §4.2 DSL comment + SPI block match the landed code (`env` params, `StateBackendProvider`, `cliEnv`); M0 step 4, R19, OQ2 and §11 item 4 updated. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 19:57 | New "D32–D36 implemented" section (files, verification, legacy-bucket caveat) and rewritten next steps. |
| `dev-log/iac/README.md` | 2026-12-02 19:57 | Chronology bullet for rev 9 + the D32–D36 implementation. |
| `examples/pulumi-smoke/README.md` | 2026-12-02 19:57 | Backend bullet and "Running it" rewritten: `pulumiBootstrapState`/`pulumiLogin`, no passphrase, `-Penv`/`autoProvision`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsCli.groovy` | 2026-12-03 19:30 | New `asStrings(List)` coerces every argument (and rejects nulls) before `ProcessBuilder`; fixes `ArrayStoreException` from a GString argument. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsStateBackend.groovy` | 2026-12-03 19:30 | `findTaggedKey`: the interpolated `--query` gets an explicit `.toString()`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsCliTest.groovy` | 2026-12-03 19:32 | New. 4 tests: GString coercion, raw-GString `String[]` copy failure, non-String stringification, null rejection. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-03 19:40 | Status line records the `dev` backend as provisioned; MP6 gains the bucket/key result block; legacy-bucket note corrected. |
| `dev-log/iac/README.md` | 2026-12-03 19:42 | Chronology bullet: `dev` backend provisioned + the GString/`ProcessBuilder` fix. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 19:42 | New "Bug found on the first real bootstrap run" section (GString → `ArrayStoreException`), next steps rewritten around `pulumiLogin`. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 20:05 | "M1 close-out against the real backend": bootstrap (×2), `pulumiLogin`, `pulumiPreview` green + the `awskms` secrets-provider proof from the stack checkpoint; next steps now start at `pulumiUp`. |
| `.gitignore` | 2026-12-03 15:54 | `examples/*/Pulumi.*.yaml` ignored — those files carry a per-account wrapped stack key (D37) — with `!examples/*/Pulumi.TEMPLATE.yaml` re-included; verified with `git check-ignore -v` (`Pulumi.yaml` stays tracked). |
| `examples/pulumi-smoke/Pulumi.TEMPLATE.yaml` | 2026-12-03 15:54 | New: committed stack-config fallback (`aws:region`) for a project whose per-stack settings file is generated. |
| `examples/pulumi-smoke/Pulumi.dev.yaml` | 2026-12-03 15:54 | Untracked (`git rm --cached`) and ignored, still on disk; the plugin now rebuilds it from the checkpoint (D37). |
| `examples/pulumi-smoke/Pulumi.mark.yaml` | 2026-12-03 15:54 | Deleted — carried a second wrapped key and was never in HEAD. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/StackSettings.groovy` | 2026-12-03 15:54 | New: backend bucket/prefix/checkpoint-key parsing, `fromCheckpoint`, `needsProvider`, `write` (append, keeps `config:`). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/StateBackendProvider.groovy` | 2026-12-03 15:54 | New `stackSecretsSettings(...)` (D37). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/cloud/aws/AwsStateBackend.groovy` | 2026-12-03 15:54 | Implements it: `aws s3 cp s3://<bucket>/…/stack.json -` via `AwsCli`, then `StackSettings.fromCheckpoint`; missing object = new stack. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/pulumi/PulumiRunner.groovy` | 2026-12-03 15:54 | `restoreStackSettings()` runs first in `initStack`, only when the local file names no provider; logs the restored provider URL. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/pulumi/cloud/StackSettingsTest.groovy` | 2026-12-03 15:54 | New: 8 tests — URL parsing, checkpoint key, cloud/passphrase extraction, junk payloads, `needsProvider`, append-preserving `write`. |
| `examples/pulumi-smoke/README.md` | 2026-12-03 15:54 | Files table, "What it proves" and "Running it": the settings file is generated, not committed (D37); `Pulumi.TEMPLATE.yaml` documented. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 15:54 | D37 decision row, `StateBackendProvider` SPI listing, §11 item 5. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 15:54 | New "D37 — stack settings restored from the backend" section, MP12 next step, these rows. |
| `dev-log/iac/README.md` | 2026-12-03 15:54 | Chronology bullet for D37. |

