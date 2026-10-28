# Architectural Patterns

## Plugin Architecture Pattern

Archipelago uses **Gradle build plugins** (defined in `build-plugin/`) to enforce conventions across all island modules. These are build-time plugins — they are not a runtime plugin system and do not involve file-based discovery or application startup.

### Plugin Characteristics

| Aspect | Implementation |
|--------|---------------|
| **Language** | Groovy |
| **Discovery** | Gradle plugin ID resolution via composite build (local dev) or GitHub Packages (external consumers) |
| **Lifecycle** | Applied at Gradle configuration time via `plugins { id 'archipelago.*' }` in module `build.gradle` files |
| **Communication** | Gradle project model — plugins configure tasks, dependencies, and conventions |

### Composite Build (Local Development)

Within this repository, `build-plugin` is resolved from source via a Gradle composite build declared in `settings.gradle`:

```groovy
pluginManagement {
    includeBuild 'build-plugin'
}
```

This means plugin changes are picked up automatically on the next build — no `publishToMavenLocal` or `--refresh-dependencies` required. External consumer repositories reference a published release via GitHub Packages instead.

### Plugin Categories

| Plugin ID | Purpose |
|-----------|--------|
| `archipelago.island` | Island aggregator — coordinates builds across all submodules |
| `archipelago.react-lib` | Shared React component library conventions. Applies `archipelago.publish-github-packages-npm`. |
| `archipelago.react-container` | React Docker container build and packaging. Applies `archipelago.publish-github-packages-npm` (container-image publish is a separate, later task). |
| `archipelago.spring-lib` | Shared Spring library conventions. Applies `archipelago.publish-github-packages-maven`. |
| `archipelago.spring-container` | Spring Docker container build and packaging *(aspirational — not yet implemented)* |
| `archipelago.spring-service` | Deployable Spring Boot BFF/service. **No publish plugin** — service is a container, not a library. |
| `archipelago.pulumi-lib` | Shared Pulumi library conventions *(aspirational — `atoll-pulumi-lib` currently reuses `archipelago.pulumi`)* |
| `archipelago.pulumi` | Pulumi IaC stack lifecycle (deploy, destroy, update). Applies `archipelago.publish-github-packages-maven`. |
| `archipelago.scaffold` | Root-level scaffolding tasks for generating new islands |
| `archipelago.publish-github-packages-maven` | Java library publishing to GitHub Packages' Maven registry |
| `archipelago.publish-github-packages-npm` | Node library publishing to GitHub Packages' npm registry |

### Layer Responsibilities

| Layer | Responsibility | Location |
|-------|----------------|----------|
| **Controller** | HTTP request handling, input validation | `*.java` |
| **Service** | Business logic | Java (primary); Kotlin and Scala also supported |
| **Repository** | Data access | Spring Data repositories |

## Multi-Module Project Pattern

The project uses Gradle multi-module structure:

```
Root Project
├── settings.gradle        # Module definitions
├── build.gradle         # Root build config
├── core/              # Core island
│   ├── spring-lib/    # Spring libraries
│   ├── react-lib/     # React tier lib
│   └── pulumi/        # Pulumi tier
└── build-plugin/      # Build plugins
```

### Naming Convention

Names are derived from the Gradle project hierarchy:

| Module | Artifact Name | Maven coordinates (groupId:artifactId) |
|--------|--------------|--------------------------------------|
| `core/spring-lib` | `archipelago-architecture-core-spring-lib` | `com.archipelago:archipelago-architecture-core-spring-lib` |
| `core/react-lib` | `archipelago-architecture-core-react-lib` | `com.archipelago:archipelago-architecture-core-react-lib` |
| `core/pulumi` | `archipelago-architecture-core-pulumi` | `com.archipelago:archipelago-architecture-core-pulumi` |

**Atoll horizontal concerns.** The framework's atoll-vs-island
distinction (see `fundamentals.md` §"Glossary") means atoll-shape
horizontal concerns do not live under a per-atoll `*-lib/` placeholder.
`atoll/atoll-spring-lib` and `atoll/atoll-react-lib` were the
pre-terminology-shift (pre-2026-09-23) placeholders; the
2026-10-07 pacific-atoll sessions confirmed that atoll horizontal
concerns live under `core/<tier>/<horizontal-name>/` —
specifically `core/spring/atoll/` (non-auth BFF cross-cutting
concerns) and `core/react/atoll/` (atoll-shape iframe-mount +
data-driven BFF-manifest registry + slim-frontend prop types).
The pacific-atoll concrete atoll itself
is a consumer at `examples/pacific-atoll/` and provides
**concretions** (the concrete route table, the BFF manifest
relay, the `application.yml`, the atoll-specific `MeController`);
it does not redefine cross-cutting types.

The Maven `groupId` is `com.archipelago` (set in the root `gradle.properties` via `project.group`). The `artifactId` is the full hierarchy name produced by `PublishUtils.determineArtifactName`, which walks the parent chain and joins names with `-` (e.g. `archipelago-architecture` + `core` + `spring` + `atoll`, producing `archipelago-architecture-core-spring-atoll`). For npm-registry publishes, the same artifact name is used as the package-name suffix after the scope (`archipelago.publish.github-packages.npm.scope`, e.g. `@archipelago/...`).

The full hierarchy-name convention is what makes the framework "framework, not an application" — a downstream consumer can apply the `archipelago.spring-lib` plugin to a module called `inventory-spring-lib` and the published Maven coordinates become `com.archipelago:archipelago-architecture-inventory-spring-lib` with zero framework code change. **The framework never hardcodes any consumer-specific value; every name comes from the Gradle project hierarchy.**

PublishUtils provides utilities:
- `determineArtifactName()` - Full hierarchy name (used as Maven `artifactId` and npm package-name suffix)
- `getModuleName()` - Short name (last path segment)
- `getIslandName()` - Island name (parent path segment)
- `getTierType()` - spring/react/pulumi
- `determineDockerImageName()` - Container names
- `determineVersion()` - Version with branch/qualifier

### Module Dependencies

`core` and `build-plugin` are independent modules — `core` does not depend on `build-plugin` at runtime or compile time.

`build-plugin` provides Gradle plugins that are applied to `core` submodules (and all other island modules) **at build time** via the Gradle plugin system. This is a build-tool relationship, not a code dependency:

```
              build-plugin
                   │
          applied at build time
                   │
         ┌─────────┼──────────┐
         ▼         ▼          ▼
      core/*   island-a/*  island-b/*
```

No island module — including `core` — has a compile or runtime dependency on `build-plugin`.

## Library Publishing

Every library tier module (`spring-lib`, `react-lib`, `react-container`, `pulumi`) applies exactly one publish plugin to publish its artifact to a registry. Currently GitHub Packages is the only supported registry; the plugin IDs are scoped to that registry (`archipelago.publish-github-packages-*`). Adding support for Maven Central, npmjs, or a private Artifactory is a matter of adding a new plugin in `build-plugin/src/main/groovy/com/archipelago/plugins/publish/<registry>/` and applying it from a tier plugin (or from a future `archipelago.publish-<registry>-<format>` plugin ID).

Two design rules govern the publish plugins:
1. **No tier module applies more than one publish plugin.** A Java-only library applies `archipelago.publish-github-packages-maven`; a Node-only library applies `archipelago.publish-github-packages-npm`. The `archipelago.spring-service` and `archipelago.react-container` (as a container image) apply **no** publish plugin because they produce no library artifact.
2. **No URLs, scopes, or credentials are hardcoded in plugin source.** Everything is read from `archipelago.publish.github-packages.*` Gradle properties. Consumers override the values in their own `gradle.properties`.

A third rule binds the published content, not just the publishing mechanism: **the consumer-isolation principle** (see [`fundamentals.md`](fundamentals.md) §"Functional Organization") requires that a library under `core/` does not reference any concrete instantiation in `examples/` from its shipped artifacts. The dependency direction between `core/` and `examples/` is one-way at the build level; the reference surface must respect that direction at the content level too.

See [`build-plugin/README.md`](../../build-plugin/README.md) §"Library Publishing Plugins" for the full property reference and commands.

## Convention Over Configuration

The project follows Gradle and Spring Boot conventions to reduce explicit configuration:

- Standard directory layouts
- Default naming conventions
- Auto-configuration where possible
- Sensible defaults in `application.yml`

## Test-Driven Development

Tests are colocated with source code:

```
src/
├── main/
│   ├── java/          # Production Java (primary)
│   ├── kotlin/        # Production Kotlin (supported)
│   ├── scala/        # Production Scala (supported)
│   └── resources/     # Resources
└── test/
    ├── java/          # Java tests (primary)
    ├── kotlin/        # Kotlin tests (supported)
    └── scala/         # Scala tests (supported)
```
