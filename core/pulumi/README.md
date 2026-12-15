# core/pulumi

The deployment half of `core/`: the plain Java types that a stack program and
the Gradle plugin agree on. Applies `archipelago.pulumi-lib` (D29), which puts
`com.pulumi:pulumi` (SDK + automation API) on the consumer's compile classpath
as an `api` dependency.

**Level:** environment — as a *library*. Nothing here creates a resource or
reads a credential; the stack that consumes it does.

## What this module owns

| Type | Role |
|------|------|
| `PulumiProject` | The stack program's contract: `setBean(PulumiGradleBean)` then `accept(Context)`. `archipelago.pulumi-stack` instantiates it in-process and names it via `pulumi.className`. |
| `PulumiGradleBean` | The facts Gradle hands the program: `cloud`, `stack`, `environment`, git branch/sha, `containerImages`/`artifactDirs` keyed by Gradle project path (D8), reserved `params`, and provider `cloudConfig`. Built through `of(...)`, which the plugin calls reflectively (D31) — keep it stable. |
| `Pulumi` | Reserved marker class. Shared provider-neutral definitions belong here. |

## `core/pulumi/environment/`

The environment-level library (M3): provider-neutral `EnvironmentSpec`, the
`Environment` / `EnvironmentFactory` SPIs, the export records, and the
`Cidr` / `InfraSubnets` / `DnsLabel` validators. The AWS implementation —
`core/pulumi/environment/aws/` (`AwsEnvironment`, an `Environment` as a
`ComponentResource`, plus the ServiceLoader `AwsEnvironmentFactory`) — and the
thin `examples/environment-stack/` program land with it. Design and milestone:
[`dev-log/iac/m3-environment-stack.md`](../../dev-log/iac/m3-environment-stack.md).

## Dependency rules

- **Provider-neutral.** No `com.pulumi.aws.*` / `com.pulumi.gcp.*` import. Provider
  SDKs are declared by the provider submodule (`core/pulumi/environment/<provider>`),
  never by this module's `build.gradle`.
- **No Gradle API.** The plugin depends on these types, not the reverse; anything
  Gradle-shaped stays in `build-plugin`.
- **Additive only.** `PulumiGradleBean.of(...)` and `PulumiProject` are a
  reflection contract — new behaviour is new members, not changed signatures.

## See also

- [`core/README.md`](../README.md) — the tier map.
- [`examples/README.md`](../../examples/README.md) — how a stack module consumes this.
