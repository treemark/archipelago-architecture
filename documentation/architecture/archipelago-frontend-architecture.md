# Archipelago Architecture — Frontend Implementation Guide

## Overview

This document captures the frontend architecture decisions for the Archipelago framework, a modular, operationally independent, full-stack application architecture designed to unify independent "islands" of functionality under a single master SPA. It establishes the technology choices, integration patterns, and development workflow that implement Archipelago's core principles on the frontend.

---

## Core Principles (Frontend Context)

Archipelago's architectural philosophy applies directly to its frontend layer:

- **Modularity**: Each island of functionality is an independently developed, independently deployed React application.
- **Operational Independence**: No island depends on another island's runtime or build process. Failure or redeployment of one island does not affect others.
- **Avoiding the Distributed Monolith**: Islands do not share a build pipeline, a monolithic state store, or tightly coupled APIs. Communication flows through well-defined contracts.
- **Backend for Frontend (BFF) / Interface Segregation**: Each island owns its own BFF — a dedicated API gateway or aggregation layer that exposes only the data and operations that island requires. No island accesses another island's backend directly.
- **Generated Contracts**: All communication between the frontend and service tier is mediated through generated OpenAPI specifications and generated TypeScript client stubs, ensuring type safety and contract consistency.

---

## Architecture Decision: Module Federation (Vite)

### Why Module Federation

After evaluating candidate approaches — Radix Primitives (component primitive layer), Minimals/MUI (full application framework), Ariakit (accessibility toolkit), Headless UI, and single-spa — the Archipelago frontend layer is built on **Module Federation** (the modern `@module-federation/*` runtime family) as its micro-frontend orchestration mechanism. The shell and every island's `react-ui` module are built with **Vite + `@module-federation/vite`**; this matches the `ScaffoldIslandPlugin` output and the `atoll` reference island.

Module Federation allows each Archipelago island to be:

- A **separate Vite build**, deployed independently to its own origin or CDN path
- A **remote module provider**, exposing React components and utilities to the shell via a `remoteEntry.js` manifest
- **Runtime composable**, meaning the shell SPA loads island code at runtime without rebuilding

This maps directly to Archipelago's operational independence principle: an island can be updated, redeployed, or scaled independently without rebuilding or redeploying the master shell SPA.[cite:93][cite:92]

### Why Not single-spa

single-spa was considered as an alternative. While it provides framework-agnostic lifecycle orchestration (`bootstrap`, `mount`, `unmount`) and explicit route-based mounting, it introduces more runtime complexity and is better suited to environments where multiple frontend frameworks (React, Vue, Angular) must coexist.[cite:82][cite:88][cite:108] Archipelago is a React-homogeneous stack; Module Federation is the preferred choice for that context.[cite:108][cite:102]

### Module Federation vs. single-spa Summary

| Factor | Module Federation | single-spa |
|---|---|---|
| Integration model | Runtime module sharing via Vite builds (`@module-federation/vite`) | Framework-agnostic lifecycle orchestration[cite:94] |
| Independent deployment | Yes — each island deploys its own `remoteEntry.js` | Yes — each micro-app served separately[cite:94] |
| React-first ergonomics | Natural fit | Supported, higher ceremony[cite:88] |
| Multi-framework support | Possible, not primary use case | First-class feature[cite:82] |
| Shared dependency management | `shared` config in `@module-federation/vite` | SystemJS import maps[cite:94] |
| Storybook integration | Official `@module-federation/storybook-addon`[cite:99] | Manual wiring required[cite:97] |
| Complexity (React-only stack) | Lower[cite:108] | Higher[cite:94] |

---

## UI Primitive Layer: Radix Primitives

The shared UI component library for Archipelago is built on **Radix Primitives** — unstyled, accessible React primitives that provide behavior and keyboard interaction without imposing a visual design system.[cite:33][cite:78]

### Why Radix Over MUI/Minimals

- **Minimals** is a full application starter kit built on MUI. It introduces Material Design theming, layout conventions, and a large component catalog — appropriate for assembling a dashboard quickly, but too opinionated for a micro-UI foundation.[cite:43][cite:42]
- **MUI** is a comprehensive styled component framework. It can coexist with Radix but creates overlap and friction in focus handling, portal management, and keyboard behavior when used alongside Radix for the same interaction types.[cite:62][cite:64]
- **Radix** provides only the behavior contract. Each island team supplies its own styling, keeping visual identity fully under control.[cite:33][cite:74]

### Radix Primitives Used

The following primitives are foundational to Archipelago's micro-UI components:

- `@radix-ui/react-toolbar` — persistent action strips, button groups[cite:31]
- `@radix-ui/react-dropdown-menu` — contextual action menus[cite:11]
- `@radix-ui/react-menubar` — desktop-style top command surfaces[cite:36]
- Additional candidates: `@radix-ui/react-dialog`, `@radix-ui/react-popover`, `@radix-ui/react-tabs`, `@radix-ui/react-select`[cite:33]

### Radix and MUI Coexistence

Radix does not leverage MUI internally and is an independent library.[cite:78][cite:33] MUI may be used selectively for components outside Radix's scope (e.g., data grids, date pickers), but the two should not be used for the same interaction primitive within the same island. The `asChild` composition pattern in Radix allows attaching Radix behavior to custom-styled elements, including those styled with MUI's `sx` prop or emotion, as long as refs and props are forwarded correctly.[cite:80]

---

## OpenAPI and TypeScript Client Generation

### Principle

All communication between an island's frontend and its BFF is mediated through a **generated contract layer**:

1. Each BFF exposes an **OpenAPI 3.x specification** (YAML or JSON), either authored by hand or generated from server-side annotations (e.g., Java with Springdoc/OpenAPI, or similar).
2. A **TypeScript client** is generated from the OpenAPI spec inside the Gradle JVM by `archipelago.react-typescript-client`, a Velocity-templated `openapi-typescript` v7 clone that reads the BFF's `openapi.json` via `io.swagger.parser.v3:swagger-parser`. The output is the per-tag class-per-tag SDK layout (Session 3b++): a `paths` / `components` / `operations` `.d.ts`, a shared `types.gen.ts`, one `<Tag>Service` class file per unique OpenAPI `tags[0]` value under `services/<tag>.gen.ts`, a `services/index.ts` barrel, and a top-level `index.ts` barrel. The Node CLI is **not** invoked for the types step. The Hey API `@hey-api/openapi-ts` family is the documented alternative; the in-JVM generator is the framework's first-party choice.
3. The generated client is consumed directly by the island's React components and hooks — no handwritten `fetch` calls against service endpoints.

### Benefits

- **Type safety at the boundary**: API contracts are reflected in TypeScript types, catching mismatches at compile time rather than runtime.
- **Contract-first development**: Frontend and BFF teams can work in parallel once the OpenAPI spec is agreed upon.
- **Interface segregation enforced**: Each island generates a client only for its own BFF. No island imports or instantiates a client for another island's backend.
- **Regeneration on change**: When the BFF's API evolves, re-running the generator surfaces breaking changes immediately in the TypeScript layer.
- **No Node CLI dependency**: The types step runs entirely in the Gradle JVM. The pnpm install only needs the runtime packages (`openapi-fetch`, `openapi-react-query`, `@tanstack/react-query`); no `@hey-api/*` devDeps.

### Recommended Toolchain

| Tool | Role |
|---|---|
| `archipelago.react-typescript-client` (Gradle plugin) | First-party generator: in-JVM Velocity + `swagger-parser` produces a `paths` / `components` / `operations` `.d.ts`, a shared `types.gen.ts`, and per-tag `<Tag>Service` class files. |
| `openapi-typescript` (npm) or `@hey-api/openapi-ts` | Documented alternative generator; same `paths` / `components` / `operations` output shape. |
| `openapi-fetch` | Runtime Fetch client; the `client` singleton in the consumer's `src/api/client.ts` wraps this. |
| `openapi-react-query` | TanStack Query wrapper that uses the generated `paths` map for typed `useQuery` calls. |
| `openapi-generator` (Java CLI) | Alternative generator with more language targets; useful if BFF is Java-authored |
| `zod-openapi` or `typebox` | Optional runtime validation layer aligning with generated types |
| Nx `@nx/js` library generator | Hosts generated client stubs as a shared or island-scoped Nx library |

### Workflow per Island

```
BFF (Java / Spring / etc.)
  └── Exposes: build/openapi/openapi.json
        └── Gradle: archipelago.react-typescript-client generateTsClient
              └── Writes: src/api/generated/<spec>/{default.d.ts, types.gen.ts, services/<tag>.gen.ts, services/index.ts, index.ts}
                    └── Island React components construct <Tag>Service(client) and call methods on it
```

Each island's generated client lives inside its own Nx library or `src/api/generated/` directory. It is **never shared across island boundaries** — sharing a client would couple islands to each other's BFF contracts, violating interface segregation.

The runtime `createClient` singleton is **not** generated. It lives in the consumer's hand-maintained `src/api/client.ts` so the base URL can be sourced from `import.meta.env.VITE_BFF_URL` (or a Storybook fixture) without the generator taking a runtime-config dependency.

---

## Monorepo and Project Structure

> **Status (2026-10-07).** The text in this section describes a
> proposed Nx-monorepo layout that the framework considered but
> did not adopt. The in-repo decision is documented in
> `dev-log/atoll/atoll-open-questions.md` §3: each React module
> is its own self-contained pnpm workspace (its own
> `package.json`, `pnpm-lock.yaml`, and `node_modules/`); cross-module
> dependencies use pnpm's `link:` protocol; Gradle orchestrates
> each module's pnpm build independently. There is no top-level
> pnpm-workspace aggregator. The framework's stance is
> **workspace-agnostic** — external implementors may use Nx,
> pnpm workspaces, yarn workspaces, npm workspaces, or no
> workspace aggregator at all; the `archipelago.*` plugins
> produce a self-contained module regardless.
>
> The body of this section is preserved for historical context
> and for downstream consumers who do choose an Nx-style layout.
> The "Recommended Structure" tree does not match the in-repo
> layout (`archipelago-architecture/`); see `README.md`
> §"Project Structure" for the actual layout.

An Nx monorepo is recommended to host the shell, all islands, the shared Radix primitive library, and Storybook under unified tooling without coupling their deployment pipelines.[cite:98][cite:100]

### Recommended Structure

```
archipelago/
├── apps/
│   ├── shell/                    # Master SPA (Module Federation host)
│   │   └── vite.config.ts        # @module-federation/vite host config; declares remotes
│   ├── island-[name]/            # One per Archipelago island (Module Federation remotes)
│   │   ├── src/
│   │   │   ├── components/       # Island-specific React components (Radix-based)
│   │   │   ├── api/
│   │   │   │   └── generated/    # OpenAPI-generated TypeScript stubs (BFF-specific)
│   │   │   └── module-entry.ts   # Exposes components to shell via Module Federation
│   │   └── vite.config.ts        # @module-federation/vite remote config; declares exposes
├── libs/
│   ├── ui-primitives/            # Shared Radix wrapper components, tokens, theme
│   │   └── .storybook/           # Storybook for shared primitive components
│   └── ui-tokens/                # Design tokens (CSS variables, spacing, color)
└── nx.json
```

### Key Rules

- `ui-primitives` is the **only** shared UI library. Islands may not share components with each other directly — they consume from `ui-primitives` only.
- Each island's `api/generated/` is **not exported** from the island. It is internal to that island's runtime boundary.
- `react`, `react-dom`, and `ui-primitives` must be declared as `singleton: true` in every island's Module Federation `shared` config to prevent duplicate React instances at runtime.[cite:93][cite:96]

---

## Storybook Integration

Storybook is used to develop and document all components in `ui-primitives` in isolation. The official `@module-federation/storybook-addon` enables Storybook to consume federated remote components for live cross-island documentation when needed.[cite:99][cite:97]

### Setup

- Storybook lives in `libs/ui-primitives/.storybook/`
- Uses the same Vite config as the primitive library to ensure parity between Storybook and production builds
- Each island may optionally maintain its own Storybook instance for island-specific component stories

### Component Development Workflow

1. Define the component API and Radix primitive composition in `ui-primitives`
2. Write a Story for each variant (default, focused, disabled, loading)
3. Validate accessibility (keyboard, focus ring, ARIA roles) in Storybook
4. Import the primitive into the target island and apply island-level styling

---

## Critical Implementation Notes

### Shared Singleton Guard

The single greatest operational risk in Module Federation is version mismatch on shared singletons. If two islands load different copies of React, the application will throw runtime errors. Every island's `vite.config.ts` `federation()` config must spread `federationShared`:

```typescript
shared: {
  react: { singleton: true, requiredVersion: deps['react'] },
  'react-dom': { singleton: true, requiredVersion: deps['react-dom'] },
  '@radix-ui/react-toolbar': { singleton: true },
  // ... other Radix primitives used across islands
}
```

### BFF Contract Versioning

OpenAPI specs should be versioned (e.g., `/api/v1/openapi.yaml`). A breaking BFF change requires a new spec version, regeneration of the TypeScript client, and a coordinated island release — but does not require touching any other island or the shell.

### No Cross-Island State Sharing

Islands must not share a Redux store, Zustand store, or React context across the Module Federation boundary. Inter-island communication, when necessary, should flow through:
- URL/router state (shallow, serializable)
- Custom browser events (`window.dispatchEvent`)
- A shell-level message bus (defined in the shell, injected into islands via Module Federation `shared`)

---

## Gradle Build Integration

The frontend build is orchestrated by Gradle using the **`com.github.node-gradle.node`** plugin (v7.1.0+). This allows Gradle to manage the full dependency chain between backend outputs (e.g., generated OpenAPI specs from Spring/Springdoc) and frontend build steps, ensuring correct ordering without manual coordination.

### Why `com.github.node-gradle.node`

- Provides a first-class `PnpmTask` type alongside `NpmTask` and `YarnTask`, making pnpm a direct citizen of the Gradle task graph.
- Supports `download = true` to provision Node.js and pnpm automatically — no local install required on CI runners.
- Allows `inputs`/`outputs` declarations on tasks, enabling Gradle's up-to-date checking so frontend builds are skipped when sources haven't changed.
- Offers full task-graph flexibility needed for a multi-island monorepo where each island may have its own OpenAPI generation step before its pnpm build.

### Archipelago Plugin Wrapper

`com.github.node-gradle.node` is **not applied directly** in island or library `build.gradle` files. Instead, it is applied and configured exclusively inside Archipelago convention plugins located at:

```
build-plugin/src/main/groovy/com/archipelago/plugins/react/
├── ReactContainerPlugin.groovy   # For deployable React apps (Module Federation remotes/shell)
└── ReactLibPlugin.groovy         # For shared React libraries (ui-primitives, ui-tokens, etc.)

build-plugin/src/main/groovy/com/archipelago/plugins/island/
└── ScaffoldIslandPlugin.groovy   # Bootstraps a new island; auto-provisions Node/pnpm
```

The `ScaffoldIslandPlugin` (which registers the `scaffoldIsland` task) also applies and configures `com.github.node-gradle.node` at the root project. This means contributors do **not** need a globally-installed `pnpm` to run `./gradlew scaffoldIsland`: the task depends on `pnpmSetup`, which downloads the pinned Node and pnpm versions on first invocation, and the scaffold logic then shells out to the absolute path of the provisioned pnpm executable. The same `node.version` / `pnpm.version` Gradle properties that govern `ReactLibPlugin` and `ReactContainerPlugin` are honoured here, so the entire fleet — including bootstrap — stays on a single Node/pnpm pair.

These convention plugins are the **single point of control** for the `com.github.node-gradle.node` dependency. Centralising the integration here provides three key benefits:

- **Version control in one place** — the version of `com.github.node-gradle.node` is pinned in `build-plugin`'s own dependency block and nowhere else. Upgrading requires a single change, not a sweep across every island or library module.
- **Enforced conventions** — Node version, pnpm version, standard task names, `inputs`/`outputs` patterns, and any other Archipelago-specific modifications to the plugin's behaviour are codified in the Groovy plugin class. No island can silently deviate.
- **Extensibility** — any future need to wrap, augment, or constrain `com.github.node-gradle.node` behaviour (e.g., enforcing frozen lockfiles in CI, registering additional lifecycle hooks, or integrating with custom Archipelago build reporting) is implemented once in these plugin files and automatically inherited by all consumers.

Island and library subprojects apply the Archipelago plugin instead of the upstream one directly:

```groovy
// island-name/build.gradle
plugins {
    id 'com.archipelago.react-container'   // applies & configures com.github.node-gradle.node internally
}
```

```groovy
// libs/ui-primitives/build.gradle
plugins {
    id 'com.archipelago.react-lib'         // applies & configures com.github.node-gradle.node internally
}
```

Inside each plugin, `com.github.node-gradle.node` is activated via:

```groovy
// ReactContainerPlugin.groovy (excerpt)
project.plugins.apply('com.github.node-gradle.node')

project.node {
    version     = project.findProperty('node.version') ?: '22.4.1'
    pnpmVersion = project.findProperty('pnpm.version') ?: '9.5.0'
    download    = true
}
```

Node and pnpm versions are overridable per-project via `gradle.properties`, but default to the values pinned in the plugin, keeping the fleet consistent.

### Per-Island Task Pattern

Each island subproject applies the opt-in
`archipelago.react-typescript-client` plugin, which wires the
BFF's Gradle output directly into the frontend build chain:

```groovy
plugins {
    id "archipelago.react-container"  // or "archipelago.react-lib"
    id "archipelago.react-typescript-client"
}

tsClient {
    // Specs are explicit. The plugin does NOT auto-derive a
    // 'default' spec from a sibling BFF; consumers declare
    // every spec they consume + its upstream Gradle producer
    // so the plugin can wire generateTsClient.dependsOn
    // correctly. The base URL is consumer code in
    // src/api/client.ts.
    specs {
        spec('default') {
            specFile        = file('../spring-service/build/openapi/openapi.json')
            producerProject = ':examples:my-island:spring-service'
            producerTaskName = 'generateOpenApi'
        }
        // Add more specs here for multi-BFF consumers or
        // external / manually-authored specs (omit
        // producerProject / producerTaskName for those).
    }
    mode = 'types+fetch-client+react-query'
}
```

The plugin registers a `generateTsClient` task with one input
file per spec (the BFF's `openapi.json`) and the per-tag
class-per-tag output tree (`<outputDir>/<specName>/{default.d.ts,
types.gen.ts, services/<tag>.gen.ts, services/index.ts,
index.ts}`). The task's `doLast` body invokes
the JVM-side Velocity generator; no Node process is started,
no `generate:api` script is needed.

The plugin also registers a `cleanTsClient` task that wipes
the generated SDK directory and re-creates the `.gitkeep`
placeholder so the directory remains tracked by git. It also
ensures a `clean` task exists on the consumer project (the
conventional name the root `./gradlew clean` aggregator picks
up): if `BasePlugin` is already on the project (hypothetical —
`archipelago.react-container` does not transitively apply it),
the existing `clean` is reused and made to depend on
`cleanTsClient`; if no `clean` task exists (the typical case),
the plugin registers its own `clean` task that mirrors the
conventional `BasePlugin.clean` behaviour (depends on
`cleanTsClient` AND deletes `project.buildDir` on `doLast`), so
`./gradlew clean` (root or local) removes the generated SDK in
one pass. The plugin does NOT apply `base` itself — doing so
would collide with `react-container`'s pre-existing `assemble`
task registration. `cleanTsClient` remains runnable directly via
`./gradlew cleanTsClient` for the per-task wipe.

The plugin additionally maintains the consumer's `.gitignore`
when one is present: it appends an idempotent addendum
(`src/api/generated/` ignored, `src/api/generated/.gitkeep`
preserved) keyed by a sentinel comment, so re-runs no-op. A
pre-existing consumer-authored rule for the same output dir is
preserved — only the sentinel is appended beside it, so future
runs of `ensureGitignore` detect the auto-managed marker and
short-circuit. Consumers that have no `.gitignore` (uncommon)
get only a `.gitkeep` placeholder created — the plugin never
auto-creates a `.gitignore`, treating its absence as opt-out.
See the
[`ensureGitignore`](../../build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientSupport.groovy)
idempotency contract (B1) for the full three-rule decision
table.

Gradle's dependency engine guarantees every spec's upstream
producer task has run before `generateTsClient`. Each spec
entry declares its upstream Gradle producer via
`producerProject` + `producerTaskName` (almost always
`'generateOpenApi'`, the
`archipelago.spring-service-openapi` plugin's task name).
The plugin reads the producer project path + task name from
each `SpecEntry` and wires
`generateTsClient.dependsOn '<producerProject>:<producerTaskName>'`
explicitly. Spec entries without those fields (e.g. an
external partner's manually-authored OpenAPI YAML) are
treated as static files — no `dependsOn` edge, but the
`inputs.file(specFile)` wiring still captures them for
UP-TO-DATE checks. When a BFF's API evolves, re-running
`generateTsClient` surfaces breaking changes immediately in
the TypeScript layer.

The pre-2026-10-07 implementation auto-derived a single
`'default'` spec from the sibling BFF when no `specs { }`
block was supplied; that behaviour had a chicken-and-egg
bug on fresh checkouts (the spec file didn't exist yet, so
the synthesis branch was skipped, and `generateTsClient`
ran as a no-op against the stale on-disk SDK). The
explicit-deps shape is a small ergonomic trade-off
(consumers declare their BFF binding instead of relying on
the project-name convention) for a much simpler dependency
model that works from the first build. See
`dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md`.

### Nx and Gradle Coexistence

Nx manages the JavaScript monorepo build graph (libraries, islands, affected-only rebuilds). Gradle is the outer orchestrator that sequences backend compilation, OpenAPI generation, and the Nx/pnpm frontend build. The recommended call pattern is:

```kotlin
tasks.register<PnpmTask>("nxBuildAffected") {
    dependsOn("generateTsClient")
    args = listOf("exec", "nx", "affected", "--target=build")
    inputs.dir("apps")
    inputs.dir("libs")
    outputs.dir("dist")
}
```

---

## Dependency Management Strategy: The `federation-shared-config` Library

### Mental Model: Maven BOM Applied to Module Federation

Java engineers familiar with Spring's approach to transitive dependency management will recognize the pattern here. In Maven, a BOM (Bill of Materials) — such as `spring-boot-starter-web` — centralises version declarations so that consuming modules never individually pin dependency versions. Module Federation requires an analogous discipline, but it operates across two distinct layers that must both be understood and respected.

**The two layers of dependency management in this architecture:**

| Layer | Tool | When it runs | Maven analog |
|---|---|---|---|
| **Install-time resolution** | pnpm workspace | `pnpm install` | `dependencyManagement` / BOM |
| **Runtime deduplication** | Module Federation `shared` config | Browser load time | Single JVM classpath |

These layers are complementary. pnpm workspace guarantees that only one physical version of `react` is installed in `node_modules` across all islands. Module Federation `shared` then guarantees that only one *runtime instance* of React is served to the browser regardless of which island loaded first. Both layers are required — neither alone is sufficient.

### The Version Mismatch Risk (No Maven Equivalent)

Maven resolves dependency conflicts at build time and produces a single classpath. A version conflict surfaces as a build error before any code runs.

Module Federation resolves shared dependencies at **browser load time**. If `island-A`'s `remoteEntry.js` advertises `react@18.2.0` and `island-B` advertises `react@18.3.0`, the runtime must pick one winner. The island that "lost" may throw cryptic errors at runtime — hooks violations, context mismatches, or silent rendering failures — that are far harder to diagnose than a Maven build failure.

Mitigation is a two-part convention enforced by this architecture:

1. **pnpm workspace root pins the version** — `react`, `react-dom`, and all `@radix-ui/*` packages are declared in the workspace root `package.json`. No island `package.json` overrides these versions. pnpm's workspace protocol ensures all islands resolve to the same installed copy.
2. **`singleton: true, requiredVersion`** in the `shared` config makes any mismatch throw loudly at load time rather than silently producing duplicate React instances.

### The `libs/federation-shared-config` Library

The architectural convention for Archipelago is to centralise the Module Federation `shared` object in a dedicated library — analogous to how `core/spring-lib` acts as the single dependency authority in a Java multi-module project.

This library is added to the monorepo structure:

```
libs/
├── ui-primitives/               # Radix wrapper components, design tokens
├── ui-tokens/                   # CSS variables, spacing, color
└── federation-shared-config/    # NEW: authoritative Module Federation shared config
    └── src/
        └── federation-shared.ts
```

The library exports a single object derived from the workspace root `package.json`, ensuring version references are never duplicated or hand-maintained:

```typescript
// libs/federation-shared-config/src/federation-shared.ts
import { dependencies } from '../../../package.json'; // workspace root

export const federationShared = {
  react: {
    singleton: true,
    requiredVersion: dependencies['react'],
  },
  'react-dom': {
    singleton: true,
    requiredVersion: dependencies['react-dom'],
  },
  '@radix-ui/react-dialog': { singleton: true },
  '@radix-ui/react-dropdown-menu': { singleton: true },
  '@radix-ui/react-tabs': { singleton: true },
  '@radix-ui/react-tooltip': { singleton: true },
  // Add each @radix-ui/* primitive used across islands
};
```

Every island and the shell spread this object into their `federation({ shared })` config — never declaring shared dependencies inline:

```typescript
// apps/island-name/vite.config.ts
import { defineConfig } from 'vite';
import { federation } from '@module-federation/vite';
import { federationShared } from '../../libs/federation-shared-config/src/federation-shared';

export default defineConfig({
  plugins: [
    federation({
      name: 'islandName',
      filename: 'remoteEntry.js',
      exposes: { './Widget': './src/components/Widget' },
      shared: federationShared,  // ← single source of truth
    }),
  ],
});
```

### Conventions Agents and Island Authors Must Follow

The following rules are non-negotiable for any agent or developer adding a new island or shared library to this monorepo:

1. **Never pin a shared dependency version in an island's own `package.json`.** Use `"*"` or the workspace protocol (`"workspace:*"`) for any package that is declared in `federationShared`. The workspace root is the version authority.
2. **Never add an entry to `shared` in an island's `vite.config.ts` directly.** All additions to the shared singleton list must be made in `libs/federation-shared-config/src/federation-shared.ts` and take effect for all islands simultaneously.
3. **When adding a new `@radix-ui/*` primitive**, add it to both `libs/ui-primitives` (wrapper component) and `federationShared` (singleton declaration). A primitive in `ui-primitives` that is absent from `federationShared` will be bundled independently by each island that imports it, defeating deduplication.
4. **`react`, `react-dom`, and all `@radix-ui/*` packages must always be `singleton: true`.** This is not optional. A single duplicate React instance will cause the entire application to throw hooks violations.
5. **The workspace root `package.json` is the BOM.** Treat version bumps there with the same discipline as bumping a Spring BOM version: test all islands, validate `federationShared` entries still resolve correctly, and release as a coordinated change.

### Analogy Map for Java Engineers

| Maven / Spring concept | Frontend equivalent |
|---|---|
| `spring-boot-starter-web` BOM | `libs/federation-shared-config` exporting `federationShared` |
| `dependencyManagement` block | Workspace root `package.json` `dependencies` |
| Transitive dependency resolution | pnpm workspace hoisting at install time |
| Single JVM classpath | `singleton: true` runtime deduplication in Module Federation |
| Build-time version conflict error | Runtime mismatch → load-time exception (stricter to debug) |
| Multi-module `pom.xml` inheritance | Nx `libs/` imported by all `apps/` |

---

## Technology Stack Summary

| Layer | Technology | Role |
|---|---|---|
| Atoll host SPA | React + Vite + `@module-federation/vite` (host) | Orchestrates island mounting and routing inside one concrete atoll. The "shell" lives in a specific atoll (e.g. pacific-atoll's `atoll-react-ui/`), not as a project-wide shell. |
| Islands | React + Vite + `@module-federation/vite` (remotes) | Independently deployed full-stack application slices |
| UI primitives | Radix Primitives (`@radix-ui/*`) | Accessible, unstyled behavior layer[cite:33][cite:78] |
| Component development | Storybook + `@module-federation/storybook-addon` | Isolated component authoring and documentation[cite:99][cite:100] |
| API contracts | OpenAPI 3.x (per BFF) | Machine-readable service contracts per island[cite:84] |
| API client layer | Generated TypeScript stubs (`archipelago.react-typescript-client` — in-JVM Velocity generator producing the `openapi-typescript` v7 `paths` / `components` / `operations` shape plus a per-operation `openapi-fetch` SDK function layer; runtime uses `openapi-fetch` + `openapi-react-query`) | Type-safe, contract-bound service communication |
| Frontend package management | pnpm-workspace (per-module) | Each React module is its own self-contained pnpm workspace — its own `package.json`, `pnpm-lock.yaml`, and `node_modules/`. Cross-module deps use pnpm's `link:` protocol. There is no top-level pnpm-workspace aggregator; Gradle orchestrates each module's pnpm build independently. See `dev-log/atoll/atoll-open-questions.md` §3 for the in-repo decision and the framework's **workspace-agnostic** stance. |
| Shared dependency control | Module Federation `shared` singleton config | Prevents duplicate React/Radix instances[cite:93][cite:96] |
| Gradle–frontend bridge | `com.github.node-gradle.node` (v7.1.0+) | Orchestrates pnpm builds from Gradle, wires OpenAPI generation as task dependencies |

