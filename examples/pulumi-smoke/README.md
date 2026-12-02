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
  region and profile are derived at task execution, and the state backend comes
  from whichever backend `pulumi login` established.

## Files

| File | Purpose |
|------|---------|
| `build.gradle` | Applies `archipelago.pulumi-stack`, pins `com.pulumi:aws` (7.x), sets `pulumi { className/stack/cloud }`. |
| `Pulumi.dev.yaml` | Empty on purpose — stack config only, never identity. |
| `src/main/java/com/archipelago/examples/pulumismoke/SmokeStack.java` | The program: logs the bean's facts, creates one S3 bucket named `smoke-<stack>-<gitSha>`, exports its name. |

## Running it

Runbook: `dev-log/iac/aws-manual-prerequisites.md` (MP4 CLIs, MP6 `pulumi login`).

```bash
export PULUMI_CONFIG_PASSPHRASE=...          # MP6; never committed
pulumi login "s3://<state-bucket>?region=<region>&profile=<profile>"

./gradlew :examples:pulumi-smoke:pulumiPreview -Pstack=dev   # no account id in the command
./gradlew :examples:pulumi-smoke:pulumiUp      -Pstack=dev
aws s3 ls | grep smoke-dev
./gradlew :examples:pulumi-smoke:pulumiDestroy -Pstack=dev
./gradlew :examples:pulumi-smoke:pulumiStackList
```

Optional overrides (all of them assertions/overrides, never requirements):
`-Parchipelago.aws.profile=<profile>`, `-Parchipelago.aws.region=<region>`,
`-Parchipelago.aws.account-id=<account>` (a mismatch fails the build).
