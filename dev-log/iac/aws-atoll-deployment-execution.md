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

## Recommended next steps

- MP6 (blocks real-backend verification): copy `dev-log/iac/gradle.properties.template`
  → `~/.gradle/gradle.properties` (chmod 600), fill in `archipelago.pulumi.passphrase`,
  then `./gradlew :examples:pulumi-smoke:pulumiLogin`; re-run the acceptance command
  against the S3 backend.
- Re-run `./gradlew --stop` after changing env: the daemon keeps the env of the
  process that started it, so a later `AWS_PROFILE` is invisible
  (`-Parchipelago.aws.profile=ArchipelagoAdmin` works around it).
- M1 close-out (needs operator approval — creates a real S3 bucket): `pulumiUp` →
  `aws s3 ls | grep smoke-dev` → `pulumiDestroy` → confirm no
  `InaccessibleObjectException`.
- Decide whether `refresh`/`destroy` should use the CLI file-log path (omega does)
  while `preview`/`up` keep gRPC.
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
