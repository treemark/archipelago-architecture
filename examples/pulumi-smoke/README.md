# examples/pulumi-smoke

The **M1 smoke stack** for the `archipelago.pulumi-*` tier: a throwaway Pulumi
program that proves the port works before any real AWS architecture exists.

Unlike island examples, this module is not an island: it has no `react-ui` and
no `spring-service`. It exists to exercise the *deployment* tier.

## What it proves

- `archipelago.pulumi-stack` instantiates `SmokeStack` **in-process** from this
  module's own runtime classpath and injects `PulumiGradleBean` (git branch/sha,
  stack, cloud, derived cloud config, discovered image refs) — no
  `System.getenv` in the program.
- `PulumiEventFormatter` renders the update as Pulumi's native tree.
- The task graph runs `classes` (and, when configured, image/SPA builds) before
  the update.
- **Nothing account- or credential-shaped is committed** (D30): the account id,
  region and profile are derived at task execution, and the state backend is
  derived per environment (D33) — `s3://archipelago-pulumi-state-<account>-<env>`
  with a KMS secrets provider (D32). The settings file that names that provider is
  generated per account and rebuilt from the stack checkpoint on demand (D37).

## Files

| File | Purpose |
|------|---------|
| `build.gradle` | Applies `archipelago.pulumi-stack`, pins `com.pulumi:aws` (7.x), sets `pulumi { className/stack/cloud }`. |
| `Pulumi.dev.yaml` | Generated, **not committed** (D37): names the KMS secrets provider for this account. Restored automatically from the stack checkpoint when missing; `Pulumi.TEMPLATE.yaml` is the committed fallback for stack config. |
| `Pulumi.TEMPLATE.yaml` | Committed fallback: stack config (`aws:region`) only, no identity. Read by `PulumiRunner.applyStackConfig` when the per-stack file is absent. |
| `src/main/java/com/archipelago/examples/pulumismoke/SmokeStack.java` | The program: logs the bean's facts, creates one S3 bucket named `smoke-<stack>-<gitSha>`, exports its name. |

## Running it

Runbook: `dev-log/iac/aws-manual-prerequisites.md` (MP4 CLIs, MP6 backend).

```bash
./gradlew :examples:pulumi-smoke:pulumiBootstrapState -Penv=dev   # bucket + KMS key, idempotent
./gradlew :examples:pulumi-smoke:pulumiLogin          -Penv=dev

./gradlew :examples:pulumi-smoke:pulumiPreview -Pstack=dev   # no account id in the command
./gradlew :examples:pulumi-smoke:pulumiUp      -Pstack=dev
aws s3 ls | grep smoke-dev
./gradlew :examples:pulumi-smoke:pulumiDestroy -Pstack=dev
./gradlew :examples:pulumi-smoke:pulumiStackList
```

No passphrase: the stack is created with
`secretsProvider = awskms://alias/archipelago/pulumi-state-<env>?region=<region>`
(D32). `-Penv` (default `dev`) selects the bucket, the KMS alias and the `s3://`
backend (D33), and `-Parchipelago.pulumi.autoProvision=true` lets `pulumiUp`
create a missing backend inline instead of failing (D36). `Pulumi.<stack>.yaml` is
not committed: when it is missing or names no provider, the plugin restores it
from the stack checkpoint before the CLI runs (D37).

Optional overrides (all of them assertions/overrides, never requirements):
`-Parchipelago.aws.profile=<profile>`, `-Parchipelago.aws.region=<region>`,
`-Parchipelago.aws.account-id=<account>` (a mismatch fails the build).
