# Core Module Documentation

**Parent:** [modules/](../README.md)

**Type:** Foundational Island (aggregator of library tiers)

## Summary

`core/` is the framework's shared island: the libraries every other island
depends on. `core/build.gradle` applies `archipelago.island`, so this directory
is the aggregator — all the code lives in the tier subprojects.

Nothing here is deployable and nothing here creates cloud resources. Per
[`deployment-levels.md`](../../architecture/deployment-levels.md), `core/README.md`
declares `Level: none`; the environment-level Pulumi *libraries* land under
`core/pulumi/environment/` (M3) while the stack that consumes them owns the
resources.

## Structure

```
core/
├── build.gradle     # archipelago.island — aggregator, no sources
├── react/           # lib, atoll, routing, form, authentication, pagination
├── spring/          # base contracts, jpa, web, form, authentication, atoll,
│                    # pagination, logger, monitor, mockdata
└── pulumi/          # PulumiProject + PulumiGradleBean (the plugin's contract)
```

Each subproject owns its own `README.md`; those files are the source of truth for
its purpose and its dependency rules.

## What core owns

| Area | Owning subproject | Examples |
|------|-------------------|----------|
| React components, routing, forms, auth UI | `core:react:*` | `core:react:atoll` (`IslandMountProps`, `AtollIslandsRouter`) |
| Spring base contracts | `core:spring` | `Versioned`, `SpringLib` |
| JPA / web / form / auth persistence | `core:spring:jpa`, `:web`, `:form`, `:authentication` | `ArchipelagoEntity`, form service + optimistic locking |
| Atoll-shaped BFF plumbing | `core:spring:atoll` | `IslandDescriptor`, `GET /api/atoll/remotes` |
| Pulumi program contract | `core:pulumi` | `PulumiProject`, `PulumiGradleBean` |

Framework versions (Spring Boot, React, Pulumi, JUnit) are pinned in
`gradle.properties` and applied by the `archipelago.*` plugins in `build-plugin/`;
core modules carry no version literals of their own.

## Dependency rules

- **Downward only.** `examples/<island>` may depend on `core/`; `core/` never
  depends on an island, and no tier reaches across languages.
- **Libraries only.** A `pulumiUp` runs from an island's `pulumi/` module, never
  from `core/`.
- **One publish plugin per library**, applied through the tier plugin
  (`archipelago.react-lib`, `archipelago.spring-lib`, `archipelago.pulumi-lib`).

## Building

```bash
./gradlew :core:build                       # aggregator + every subproject
./gradlew :core:spring:jpa:test             # one subproject's tests
./gradlew :core:react:atoll:packReactLib    # a React tier's dist tarball
```

There is no `:core:bootRun` and no core application: this tier ships no
executable.

## See also

- [`core/README.md`](../../../core/README.md) — the same map, next to the code.
- [`build-plugin/README.md`](../../../build-plugin/README.md) — tier plugins and publish
  conventions.
- [`pulumi-smoke` example](../../../examples/pulumi-smoke/README.md) — the first
  consumer of the `core:pulumi` contract.
