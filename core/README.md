# core/

The foundational island: framework-wide libraries shared by every other island.
`core/build.gradle` applies `archipelago.island`, so this directory is the
aggregator; the code lives in the tier subprojects.

**Level:** none — this tier owns no cloud resource and holds no credentials.
The environment-level Pulumi *libraries* land under `core/pulumi/environment/`
(M3); the stack that consumes them owns the resources. See
[`documentation/architecture/deployment-levels.md`](../documentation/architecture/deployment-levels.md).

## Layout

| Subproject | Purpose |
|------------|---------|
| `core/react/` | Shared React tiers: `lib`, `atoll`, `routing`, `form`, `authentication`, `pagination`. |
| `core/spring/` | Shared Spring tiers: base contracts, `jpa`, `web`, `form`, `authentication`, `atoll`, `pagination`, `logger`, `monitor`, `mockdata`. |
| `core/pulumi/` | Shared Pulumi types (`PulumiProject`, `PulumiGradleBean`) + the environment library (M3). |

## Dependency rules

- **Downward only.** Islands under `examples/` depend on `core/`; `core/` never
  depends on an island. Tier libraries do not reach across languages (no Java
  module imports a React package).
- **Libraries, not deployments.** Everything here compiles and publishes; a
  stack module under `examples/<island>/pulumi/` is what creates infrastructure.
- **Publishing is the plugin's job.** Each library applies exactly one
  `archipelago.*-lib` plugin from `build-plugin`; no hand-wired `maven-publish`.
- **Rules live next to the code.** This file is a map — see `core/spring/README.md`
  and `core/pulumi/README.md` for tier-specific constraints.

## See also

- [`build-plugin/README.md`](../build-plugin/README.md) — the plugins that define each tier.
- [`documentation/modules/core/README.md`](../documentation/modules/core/README.md) — the same map in prose.
