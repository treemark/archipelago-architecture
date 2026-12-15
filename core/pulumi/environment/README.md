# core/pulumi/environment

The provider-neutral environment contract (§4.10, D47): the data shape a
`Pulumi.<env>.yaml` maps into, the two SPIs a provider implements, and the
validators that make a bad spec fail `pulumiPreview` before any cloud call.

**Level: environment (aws)** — as a *library*. This module provisions nothing and
holds no credentials; the provider implementation
(`core/pulumi/environment/<provider>`) and the stack that runs it own the
resources.

The environment is **atoll-agnostic** (D46/D49): the spec and exports name no
atoll, island or stack. Per-atoll concerns — subnets, delegated sub-zones,
certificates, roles — belong to the atoll stack, which reads this environment's
exports.

## What's here

| Type | Role |
|------|------|
| `EnvironmentSpec` | The environment's whole public surface (record): `env`, `region`, `vpcCidr`, `azCount`, `natCount`, `domain`, `hostedZoneName`; `ssmRoot()` = `/archipelago/<env>`. |
| `NetworkOutputs` / `EnvironmentOutputs` / `SecretStoreSpec` | The export contract (§5.1.1, §5.7.3): VPC/route-table/NAT + the one task-role ARN + cluster/keys/zone + SSM root. |
| `Environment` | SPI: `EnvironmentOutputs provision(Context, EnvironmentSpec)`. |
| `EnvironmentFactory` | SPI (ServiceLoader): `String id()` + `Environment create(PulumiGradleBean)`. The program resolves by `bean.cloud()`, so it carries no cloud token. |
| `Cidr` + `InfraSubnets` | IPv4 CIDR math and the environment's reserved infra-subnet carve (§5.7.2). |
| `DnsLabel` | D50: maps a free-form stack name to `[a-z0-9-]{1,63}`; a name with no safe form fails loudly. |

## Dependency rules

- **Provider-neutral.** No `com.pulumi.aws.*` / `com.pulumi.gcp.*` import; a
  provider SDK belongs to `core/pulumi/environment/<provider>`, never here.
- **Depends on `:core:pulumi` only** (`api`, for `PulumiGradleBean` /
  `PulumiProject`); the Pulumi SDK arrives transitively. Nothing else in `core/`.
- **No Gradle API.** The program JVM has no Gradle types (D47); the bean is the
  only build-fact carrier.

## See also

- [`../README.md`](../README.md) — the Pulumi tier.
- [`dev-log/iac/aws-atoll-deployment-plan.md`](../../../dev-log/iac/aws-atoll-deployment-plan.md) §4.10, §5.7 — spec + infra-subnet rules.
- [`dev-log/iac/m3-environment-stack.md`](../../../dev-log/iac/m3-environment-stack.md) — the M3 milestone this ships under.
