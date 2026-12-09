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
→ NS delegation at GoDaddy → `delegated=true`). *(Superseded: MP8 pre-created the
zone, so D38 pins `create=false` + `delegated=true`; MP6 is done and the duplicate
zone was deleted 2026-12-08.)*

**OQ1 answered (D29):** plugin ids are `archipelago.pulumi-lib` (library) and
`archipelago.pulumi-stack` (lifecycle), with `archipelago.pulumi` kept as a
deprecated alias to `pulumi-lib` until M10. §4 of the plan already assumes this
split, so no §4 rewrite is needed; `documentation/architecture/patterns.md` and
`fundamentals.md` (which still describe `pulumi` as the library and `pulumi-lib`
as aspirational) are corrected at M10, and `core/pulumi` +
`atoll/atoll-pulumi-lib` stay green through the alias. This unblocks M1.

**Later in the session** the plugin port landed and `pulumiPreview` went green
against the real backend (D32–D37); `pulumiUp` then ran on stack `mark`, which
exposed two console surprises — a bucket replacement caused by the sha in the
bucket name (now a stable suffix) and upstream gRPC "not shutdown properly"
stack traces (SDK-side, documented, not fixed). Each development has its own
section below, in order. **M1 is closed:** `preview`, `pulumiUp` (the second run
idempotent), `pulumiDestroy` and `pulumiStackRm` are all verified against the
real account; the next milestone is M2 (ECR publish).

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

## `pulumiUp` on the real backend, and two output surprises (2026-12-03)

`./gradlew :examples:pulumi-smoke:pulumiUp -Pstack=mark` is green against the
`dev` S3 backend + KMS secrets provider, with `Pulumi.mark.yaml` restored by D37
(the proof now covers a non-`dev` stack): `Resources: 1 replaced, 1 unchanged`,
outputs `bucketName`/`stack`/`gitBranch`/`imageTag`, and
`pulumi:providers:aws default_7_55_0` untouched, so the D12 pin holds.

**The bucket replacement was the old naming scheme, not drift.** `SmokeStack`
named the bucket `smoke-<stack>-<gitSha>`, and `aws:s3:Bucket.bucket` is
forceNew, so the `[diff: ~bucket,tags,tagsAll]` replaced it
(`smoke-mark-870c06e9` → `smoke-mark-5715407f`) the moment HEAD moved. Create
preceded delete (no downtime), which only works while the old bucket is empty —
S3 refuses to delete a non-empty bucket. The real cost: a sha in the *name* makes
every commit a replacement, so the stack could never report `no changes`, which
is the idempotency proof M1 is after. Fixed — the name is now
`smoke-<stack>-<8 hex of sha256(accountId:stack)>` (`SmokeStack.bucketSuffix`),
with the sha kept on the tags and in the `imageTag` export.

Verified afterwards (16:33 EST): `pulumiPreview -Pstack=mark` planned
`~ bucketName: "smoke-mark-5715407f" => "smoke-mark-75058887"` with
`[diff: ~bucket]` and nothing else; `pulumiUp` → `1 replaced, 1 unchanged`; a
second `pulumiUp` → `2 unchanged` in 6 s with no tree at all. `aws s3 ls` now
shows only `smoke-mark-75058887`, and its tags carry
`archipelago:git-sha = 5715407f`, so the commit is still stamped on the resource.
The orphan warnings behaved exactly as predicted: none in the preview, two in the
first `pulumiUp` citing that preview's ports (`55867`/`55873`, logIds 78/80), and
none in the second.

**The `~*~*~ … was not shutdown properly!!!` blocks are upstream SDK noise, not
ours.** They are emitted by grpc-java's `ManagedChannelOrphanWrapper` (`SEVERE`,
JUL logger `io.grpc.internal.ManagedChannelOrphanWrapper`):

- In `com.pulumi:pulumi:1.17.0`, `GrpcEngine` and `GrpcMonitor` each build a
  `ManagedChannel` and expose no shutdown; `LanguageRuntimeImpl.run` only calls
  `internalUnsafeDestroyInstance()` when the inline program returns, so the
  channels of every `preview`/`up`/`destroy`/`refresh` are dropped unclosed.
- `cleanQueue()` is called from the *constructor* of the next channel, so a
  leaked pair is reported one deployment later, and only once the GC has
  collected it. `~/.gradle/daemon/8.14/daemon-54093.out.log` shows exactly that:
  silent previews at lines 1089/1403/1574, then the `mark` up at 1709 complains
  about the ports of the 1574 preview; the 7925 preview is silent and the 8070 up
  cites its ports; the 8372 preview cites 8070's. Two ports per pair = the engine
  endpoint and the monitor endpoint.
- The newest SDK (1.40.5) has the same shape, so a version bump would not clear
  it. Harmless: the CLI engine process is already gone when the channels are
  collected, there is no state or socket risk, and it is bounded at two channels
  per deployment. Our own `EventsServer` *is* shut down (`PulumiCliCommand`
  `runWithGrpcEventLog`, `finally`).

Left in place and documented in `examples/pulumi-smoke/README.md`. A stack trace
in a user-facing log alarms people even when it is benign, so silencing it (or
upgrading once upstream fixes it) is a follow-up below rather than a fix now.

## M1 closed out — destroy + stack rm (2026-12-03)

The operator ran the last two tasks on `mark`; verified afterwards:

- `pulumiDestroy -Pstack=mark` (17:59) → `Destroying (mark):` tree rendered by
  the formatter, bucket `smoke-bucket` deleted in 0.84 s, `2 delete` /
  `- 2 deleted` in 6 s, `[pulumi] pulumi-smoke/mark destroyed (state until
  pulumiStackRm)`, `BUILD SUCCESSFUL in 33s`; that run also downloaded the
  engine's `java` language plugin, which is why it took longer than the ups.
- `pulumiStackRm -Pstack=mark` (18:21) → `[pulumi] removed stack
  pulumi-smoke/mark`, green in 7 s; the local `Pulumi.mark.yaml` is gone.
- Post-state: `aws s3 ls | grep smoke-` → nothing; the state bucket holds
  `dev.json` (+ `.bak`) and an orphan `mark.json.bak` (previous checkpoint copy,
  627 B, 0 resources — harmless, nothing reads it); `pulumiStackList -Penv=dev`
  → `dev resources=0`, and `dev.json` still names
  `awskms://alias/archipelago/pulumi-state-dev?region=us-east-2` (D32 intact).

**Transport question answered:** `destroy` rendered through our gRPC
`EventsServer` exactly like `preview`/`up`, so the file-log path stays reserved
for CLI < 3.205; only `refresh` is still unexercised.

**M1 is complete** — plugin port, in-process bean injection, event formatter,
task graph, S3 state backend, KMS secrets provider, D37 restore, an idempotent
second `up`, `destroy` and `stack rm`, all verified against account
`273397486240`.

## MP8 — apex zone pre-created by hand (2026-12-03 21:47 EDT)

Rather than wait for M3's platform stack, the zone was created directly with
`aws route53 create-hosted-zone` — the alternative MP8 already allowed under
D25. **D38** now pins the platform to `hostedZone.create=false` +
`hostedZone.delegated=true`: it looks the zone up by name and never owns it, so
`pulumiDestroy` cannot delete it and M3's three-step bootstrap collapses to one
up (both wildcard certs issue in that first update).

- Zone `Z0892798WLNH7DIJRVPH` (`archipelago-architecture.com.`, STANDARD, 2 record
  sets: SOA + NS), caller reference `archipelago-1796352423`; tags
  `archipelago:platform=archipelago-platform-dev`, `archipelago:domain=apex`,
  `archipelago:managed-by=manual-bootstrap`.
- Delegation set: `ns-786.awsdns-34.net`, `ns-1627.awsdns-11.co.uk`,
  `ns-1343.awsdns-39.org`, `ns-53.awsdns-06.com`.
- Gotcha: tagging uses `--resource-type hostedzone`; `hosted-zone` fails with
  `InvalidInput: Invalid resource type`. The `--hosted-zone-config` shorthand
  also rejects a comment containing `:` — pass JSON instead.

**Blocker found right after creation.** GoDaddy already publishes a *different*
AWS set — `ns-1531.awsdns-63.org`, `ns-1929.awsdns-49.co.uk`,
`ns-926.awsdns-51.net`, `ns-25.awsdns-03.com` — identically from 8.8.8.8 and
1.1.1.1. Those servers answer authoritatively (`dig SOA … @ns-1531.awsdns-63.org`
→ `ns-25.awsdns-03.com. awsdns-hostmaster.amazon.com. 1 …`, self-naming NS set),
so a second live Route53 zone for this apex exists **outside** account
`273397486240` — our hosted-zone list was empty before this session. Our zone is
therefore not the authority, and ACM DNS validation here cannot succeed until the
registrar lists our four nameservers. Recorded as the MP9 blocker in
`dev-log/iac/aws-manual-prerequisites.md`.

Nothing else was created: no ACM certificates, no record sets, and no Pulumi
stack was touched.

## MP9 — delegation verified; duplicate zone found (2026-12-03 21:57 EST)

The operator repointed GoDaddy at MP8's delegation set; verified within minutes:

- `dig +short NS archipelago-architecture.com` → `ns-786.awsdns-34.net`,
  `ns-1627.awsdns-11.co.uk`, `ns-1343.awsdns-39.org`, `ns-53.awsdns-06.com` from
  both 8.8.8.8 and 1.1.1.1, and **authoritatively from the `.com` TLD**
  (`dig +norecurse @a.gtld-servers.net`, same four, TTL 172800). Apex SOA is now
  `ns-786.awsdns-34.net. awsdns-hostmaster.amazon.com. 1 …`; apex A is NODATA
  (expected — `app.<domain>` arrives with M4); no DS at the TLD ⇒ DNSSEC off.
- **Corrected inference:** the old set was not a foreign account. It belonged to
  `Z0574402E4MVK4P9SLYC` — an untagged, empty (NS+SOA) **duplicate of the same
  name in this account**, caller reference `archipelago-1796349765`, i.e. a manual
  run of the same `create-hosted-zone` command ~44 min before MP8's, whose
  nameservers had been pasted into GoDaddy.
- Consequence for M3: `list-hosted-zones-by-name` now returns **two** zones, so
  the platform's `create=false` by-name lookup is ambiguous until
  `Z0574402E4MVK4P9SLYC` is deleted (empty and unreferenced — deletion needs the
  operator's go-ahead since the plugin never deletes zones).

## Duplicate zone deleted (2026-12-08 16:56 EST)

Operator approved removing `Z0574402E4MVK4P9SLYC` (the untagged duplicate from
MP9). Read-only checks first: `list-hosted-zones-by-name` returned exactly two
zones (duplicate caller ref `archipelago-1796349765`, keeper
`Z0892798WLNH7DIJRVPH` / `archipelago-1796352423`); the duplicate held NS+SOA
only, delegating `ns-25/ns-926/ns-1531/ns-1929` — the old, wrong set; and the live
delegation was proven to be the keeper's four both at 8.8.8.8 and at the `.com`
TLD (`dig +norecurse … @a.gtld-servers.net` → `ns-53/ns-786/ns-1627/ns-1343`).

`aws route53 delete-hosted-zone --id Z0574402E4MVK4P9SLYC` →
`/change/C0527537QPQ82YWRZCW5` (`PENDING`). Verified after: the by-name lookup
returns **one** zone (the keeper, 2 records) and `get-hosted-zone` on the old id
raises `NoSuchHostedZone`. D38's `create=false` lookup is therefore unambiguous and
M3 is unblocked on the DNS side. No records, certificates or Pulumi stacks touched.

## M2 — ECR publish path (2026-12-08)

Executed end-to-end against account `273397486240`. Decisions and the full session
narrative are in `dev-log/iac/m2-ecr-publish.md` (D39–D41).

- Repositories `examples/pacific-atoll/atoll-spring-service` and
  `examples/seashell-island/spring-service` created by
  `./scripts/aws-bootstrap.sh --yes --skip-state --skip-zone` (new step 5), both
  `IMMUTABLE` + `scanOnPush=true`; the second run reports `exists` for both.
- Pushes: atoll `…:feature-IaC-0954b706` (`sha256:a9f2d35…`), seashell
  `…:feature-IaC-0954b706` (`sha256:c1acefb…`); re-running the atoll publish is a
  logged immutability no-op, and a missing repository fails with the script
  command in the message.
- Runtime: `docker run -p 8090:8090 <atoll ref>` + `curl localhost:8090/api/auth/me`
  → `401` — the image boots and the auth gate answers.
- Deviation from §7.1: `bootJar { archiveFileName = 'app.jar' }` +
  `COPY build/libs/app.jar` instead of a `*.jar` glob, which stale version-scoped
  jars in `build/libs` also match. **Superseded in rev 18** (D42/D43): tiers now
  scaffold the Dockerfile and stage the bootJar into a single-file
  `build/docker/` context — no jar rename, no glob — see
  `m2-ecr-container-staging.md`.
- ECR lists untagged manifests beside the tagged image (BuildKit provenance
  attestations on `docker push`). Harmless; no lifecycle policy exists yet (D41
  postponed it).

## M2 accepted — ECR path closed (2026-12-08 21:22 EST)

The operator ran the publish path against the rev-18 staged `build/docker/`
contexts and is satisfied: tag-immutable re-pushes stay a logged no-op and both
images boot. **M2 is closed** — the rev-18 "re-confirm under the staged context"
item is resolved, so nothing on the ECR path is left unverified.

Operator decision (2026-12-08): the untagged-manifest lifecycle policy stays
postponed (D41) and moves to **M8** (orchestration); `scripts/README.md`'s
"nothing here deletes a repository or an image" promise therefore stands
unchanged. The plan's D41 row picks up this addendum in its next revision.

## Recommended next steps

- Answer the last transport question: `pulumiRefresh -Pstack=dev` (read-only in
  the account) and confirm it renders over gRPC too.
- M2 is **done** — see the section above. The image reference quoted below predates
  D40: the repository is `examples/pacific-atoll/atoll-spring-service`, with no
  `archipelago-architecture/` prefix.
- M2 follow-up (rev 18) landed the tier-scaffolded Dockerfile + staged
  `build/docker/` context (D42–D45); see `m2-ecr-container-staging.md`. The
  staged-context re-publish was re-confirmed by the operator (2026-12-08) and
  **M2 is accepted** — see "M2 accepted" above. The D41 lifecycle policy is
  deferred to M8.
- ~~M2 — the ECR publish path (`archipelago.docker-image`,
  `archipelago.publish-container-ecr`, the two Dockerfiles); the bean already
  resolves `…dkr.ecr.us-east-2.amazonaws.com/archipelago-architecture/…:feature-IaC-5715407f`.~~
- Revisit the gRPC channel noise in its own session: either bump pulumi-java once
  upstream closes the channels, or route
  `io.grpc.internal.ManagedChannelOrphanWrapper` to `FINE` in `PulumiRunner`
  (keeping the signal available behind a debug flag). Do not simply mute the
  logger — the same warning would flag a real leak in our own event server.
- Decide the legacy bucket's fate (`archipelago-pulumi-state-273397486240`):
  migrate any state to the per-env bucket or confirm it is empty, then retire it
  by hand (nothing in the plugin deletes buckets or keys, D36).
- MP12 (second account): D37 means the settings file regenerates there from *that*
  account's checkpoint instead of carrying this account's key — prove it in the
  rehearsal.
- M3 bootstrap (D38): the zone exists and the MP9 duplicate is deleted (2026-12-08),
  so **one** up with `create=false` + `delegated=true` issues both certificates.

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
| `examples/pulumi-smoke/src/main/java/com/archipelago/examples/pulumismoke/SmokeStack.java` | 2026-12-03 16:31 | Bucket name is now `smoke-<stack>-<8 hex of sha256(accountId:stack)>` (`bucketSuffix`) instead of embedding `gitSha`, so a commit updates tags in place instead of replacing the bucket. |
| `examples/pulumi-smoke/README.md` | 2026-12-03 16:31 | Files-table row for the stable bucket name; new "Known noise: was not shutdown properly" section pointing at the SDK analysis. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 16:31 | M1 text: bucket name uses the stable `sha256(accountId:stack)` suffix so replacement cannot mask `no changes`. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 16:31 | New section on the `mark` up: bucket replacement explained + the gRPC orphan-channel analysis (SDK `GrpcEngine`/`GrpcMonitor`, one-deployment lag); Summary pointer; next steps rewritten (twice-up idempotency, destroy, deferred gRPC-noise session). |
| `dev-log/iac/README.md` | 2026-12-03 16:31 | Chronology bullet: `mark` up green, stable bucket suffix, gRPC noise deferred. |
| `examples/pulumi-smoke/README.md` | 2026-12-03 16:41 | "What it proves" gains the idempotency bullet (`2 unchanged` on the second up, tags absorb the commit). |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 16:41 | Verification recorded: preview planned `smoke-mark-5715407f` → `smoke-mark-75058887`, up `1 replaced, 1 unchanged`, second up `2 unchanged` in 6 s, orphan warnings only in the first up; next steps drop the twice-up item. |
| `dev-log/iac/README.md` | 2026-12-03 16:41 | Chronology bullet records the end-to-end verification. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 18:26 | New "M1 closed out" section: `pulumiDestroy` (`2 delete`, 6 s) + `pulumiStackRm` (`removed stack pulumi-smoke/mark`) verified, post-state (no `smoke-*` buckets, `dev resources=0`, KMS provider intact), destroy confirmed to run over gRPC; Summary pointer says M1 is closed; next steps move to refresh + M2. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 18:26 | M1 marked done with the real-backend verification; change log rev 12. |
| `dev-log/iac/README.md` | 2026-12-03 18:26 | Chronology bullet: M1 closed (destroy + stack rm verified, gRPC destroy). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-03 21:55 | MP8 recorded as done by hand (zone, delegation set, tag gotcha, D38); MP9 rewritten as **blocked** (foreign delegation set answers SOA); MP10 status; MP6 reconciled; next steps reordered. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 21:55 | New "MP8 — apex zone pre-created by hand" section: zone id, delegation set, CLI gotchas, and the foreign-delegation-set blocker; M3 next step restated for D38. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 21:55 | Rev 13 — D38 decision row (zone pre-created, `create=false` + `delegated=true`, M3 = one up) plus the MP9 blocker note. |
| `dev-log/iac/README.md` | 2026-12-03 21:55 | Chronology bullet for MP8/D38 and the MP9 blocker. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-03 21:57 | New "MP9 — delegation verified; duplicate zone found" section: TLD-level NS/SOA proof, corrected inference (same-account duplicate `Z0574402E4MVK4P9SLYC`), and the by-name-lookup consequence for M3. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-03 21:57 | MP9 → done/verified; MP8 duplicate note; MP10 NS half done; next steps reorder. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-03 21:57 | Rev 14 — D38 correction + duplicate-zone action. |
| `dev-log/iac/README.md` | 2026-12-03 21:57 | Chronology bullet: MP9 verified, duplicate zone to delete before M3. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-08 16:56 | New "Duplicate zone deleted" section (pre-checks, delete change id `C0527537QPQ82YWRZCW5`, post-verification) + M3 next-step bullet updated. |
| `dev-log/iac/README.md` | 2026-12-08 16:56 | Chronology bullet: duplicate zone `Z0574402E4MVK4P9SLYC` deleted; D38 lookup unambiguous. |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-08 21:22 EST | New "M2 accepted — ECR path closed" section (staged-context re-publish re-confirmed by the operator; D41 lifecycle policy deferred to M8) + M2 next-step bullet updated. |
| `dev-log/iac/m2-ecr-container-staging.md` | 2026-12-08 21:22 EST | Operator-acceptance section replaces the open re-confirm item; M2 follow-up closed, D41 deferred to M8. |
| `dev-log/iac/README.md` | 2026-12-08 21:22 EST | Chronology bullet: M2 accepted and closed; ECR lifecycle policy deferred to M8. |

