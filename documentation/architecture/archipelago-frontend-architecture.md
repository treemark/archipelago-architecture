# Archipelago Architecture — Frontend Implementation Guide

## Overview

This document captures the frontend architecture decisions for the
Archipelago framework: a modular, operationally independent, full-stack
application architecture designed to unify independent "islands" of
functionality behind a single master SPA. It establishes the technology
choices, integration patterns, and development workflow that put
Archipelago's atoll/island coupling into practice on the frontend.

The framework's atoll/island coupling is an **iframe-mount seam** plus
a **BFF-manifest-driven island registry**. The host SPA mounts each
hosted island in a `<iframe src={baseUrl}>` with a sandbox-token
allow-list; the BFF serves a manifest of hosted islands at
`GET /api/atoll/remotes` that `<AtollIslandsRouter>` reads to drive
`react-router-dom`'s `useRoutes(...)`. Each island pins its own
React / router / Radix versions independently; there is no shared
singleton map and no `remoteEntry.js` federation runtime.

> **Status.** The iframe-mount + BFF-manifest coupling landed in
> Sessions I → K.1 → L → M → N (2026-10-19). The predecessor Module
> Federation + Vite approach was retired mid-October 2026. The pivot
> rationale is the **Library version drift over central pinning**
> framework value in [`fundamentals.md`](fundamentals.md). See the
> [Status / history sidebar](#status--history) at the end of this
> document.

---

## Core Principles (Frontend Context)

- **Modularity**: Each island is an independently developed, independently
  deployed React application.
- **Operational Independence**: A hosted island can be updated,
  redeployed, or scaled independently without rebuilding or redeploying
  the atoll host SPA.
- **Avoiding the Distributed Monolith**: Islands do not share a build
  pipeline, a monolithic state store, or tightly coupled APIs.
  Communication flows through well-defined contracts (OpenAPI specs,
  the BFF manifest, the island's URL surface).
- **Backend for Frontend (BFF) / Interface Segregation**: Each island
  owns its own BFF; the atoll owns its own master BFF (the chrome +
  remote-discovery surface). No island accesses another island's
  backend directly.
- **Generated Contracts**: BFF ↔ SPA communication is mediated through
  generated OpenAPI specifications and generated TypeScript client
  stubs (`openapi-fetch` + `openapi-react-query`).
- **Version independence**: Each island / atoll pins its own React,
  `react-router-dom`, `@radix-ui/*`, MUI versions. There is no shared
  singleton map; each side bundles its own copies.

---

## Architecture Decision: iframe-mount + BFF-manifest

### Why iframe-mount

After evaluating candidate approaches — Radix Primitives, MUI / MUI X
DataGrid, single-spa, and Module Federation — the Archipelago
frontend layer is built on a **static `<iframe src={baseUrl}>` mount
plus a data-driven BFF-manifest island registry** as the atoll/island
coupling mechanism. The atoll host SPA is a plain Vite + React app
(no federation plugin); each hosted island is also a plain
Vite + React SPA. The atoll's BFF serves `GET /api/atoll/remotes`
listing the islands it hosts; the SPA's `<AtollIslandsRouter>`
reads the manifest and feeds the rows into react-router-dom's
`useRoutes(...)`.

The host SPA mounts each hosted island in an `<iframe>` with a
sandbox-token allow-list (default: `['allow-scripts',
'allow-same-origin']` — no top-navigation, no popups; see
`core/react/atoll/src/IslandMountSandbox.ts`). The iframe URL is
the island's standalone SPA origin (`baseUrl`); the island runs its
own hash router internally, so the island's URL space (hash-based)
is disjoint from the atoll host's pathname space. The two routers
coexist without conflict. Cross-island links (`<a href="..."` clicks
that need to navigate the atoll) are postMessage reserved for a
future session.

This pattern maps directly to the **Modularity** + **Operational
Independence** principles above. The framework's `Library version
drift over central pinning` value in [`fundamentals.md`](fundamentals.md)
§"Framework values" grounds the design: a federation runtime's
shared-singleton map or a monorepo's pinned React is a coordination
mechanism, not a deployment mechanism; coordinating every consumer's
versions for every library update becomes a multi-island coordinated
migration.

### Why not Module Federation

Module Federation was the original coupling choice (Sessions D, E, F
— 2026-09 through 2026-10) and was retired in Session N
(2026-10-19). Technical concerns:

| Concern | Module Federation (Vite) | iframe-mount + BFF-manifest |
|---|---|---|
| Version coupling | Single shared `singleton: true` map | Each island pins its own versions |
| Coupling mechanism | `loadRemote('scope/name')` at runtime; split runtime majors = empty exports without host-side guard | Static `<iframe src={baseUrl}>`; island runs its own SPA, no runtime handshake |
| Build complexity | Federation plugin + `module-entry.ts` + `exposes` map; ESM module-URL hack required | Plain Vite + React; no plugin hacking |
| Discovery | `remotes.json` at build time vs BFF-mediated SSM at deploy; both must agree on shape | BFF serves `GET /api/atoll/remotes`; SPA reads at runtime; SSM-prod future swap leaves the SPA contract unchanged |
| Cross-island nav | postMessage bridge from remote to host (originally the iframe was considered and rejected) | postMessage reserved for a future session; each iframe owns its URL space today |
| Failure mode | Empty exports map → click-through bug; split runtime majors undetectable at build time | Iframe failure surfaces as a hosted page error; sandbox boundaries isolate the rest |

### The atoll/island coupling contract

- `<IslandMount>` lives in `core/react/atoll/`. Props:
  `{ id, baseUrl, sandbox?, loading?, fallback?, routeKey? }`.
- `<AtollIslandsRouter>` reads `useIslands()` (the cached manifest)
  and feeds manifest rows into `react-router-dom`'s `useRoutes(...)`.
- `<IslandRegistryBoundary>` wraps the router in a
  loading | error | ready gate. The SPA renders a skeleton until the
  manifest resolves; `<ErrorSurface>` (formerly `RemoteError`) +
  retry button on fetch failure.
- The BFF exposes `GET /api/atoll/remotes` returning
  `List<IslandDescriptor>` where each descriptor is
  `(id, baseUrl, label, pathPrefix)`. The endpoint is owned by
  `core/spring/atoll/` (`AtollRemotesController` +
  `AtollRemotesProperties`); a consumer customizes the data source
  with `atoll.islands:` in `application.yml`.

### The slim-frontend rule

The iframe seam enforces a slim-frontend contract: chrome
components (`<AlertsStrip>`, `<ProfileBadge>`, `<TopNav>`) are
presentational wrappers around BFF endpoints. Per the master plan's
"Why pacific-atoll stays minimal" pattern, data, validation,
persistence, and business rules live in the BFF; the SPA's chrome
delegates to the generated SDK (`openapi-fetch` +
`openapi-react-query`). This keeps the iframe-mounted island
boundary cleanly owned: the island owns its domain; the atoll owns
its chrome.

### Version independence: how island apps pin their own versions

The iframe seam means **no shared singleton map** is needed. Each
island's `package.json` declares its own `react`, `react-dom`,
`react-router-dom`, `@radix-ui/*`, `mui` versions. Cross-island
version drift (e.g. atoll host on React 18.2 + seashell-island on
React 18.3) is allowed by construction: when the iframe loads the
island's HTML, the island's bundled React takes over inside the
iframe's document. Host-side React instances are unaffected.

The atoll host SPA's `package.json` declares its own versions too;
the framework's strong-typing + decoupled-code values keep the
host BFF (Spring) free of React concerns (the Spring tier never
imports anything from the React tier; the dependency direction is
one-way at the build level — see
`documentation/architecture/patterns.md` §"Multi-Module Project
Pattern").

---

## Technology Stack Summary

| Layer | Technology | Role |
|---|---|---|
| Atoll host SPA | React + Vite (no federation plugin) | Master shell. Mounts hosted islands via `<IslandMount>` (iframe) + drives routing via `<AtollIslandsRouter>` (BFF-manifest). The "shell" lives in a specific atoll (e.g. pacific-atoll's `atoll-react-ui/`), not as a project-wide shell. |
| Islands | React + Vite (plain SPA) | Standalone, independently deployed React applications. Hosted in the atoll via the iframe-mount seam. |
| UI primitives | Radix Primitives (`@radix-ui/*`) and/or MUI X (`@mui/x-data-grid`) | Accessible, unstyled behavior layer for chrome; data-grid layer for pagination/tables. |
| Component development | Storybook (per-module) | Isolated component authoring and documentation, per-tier library, not per-atoll. |
| API contracts | OpenAPI 3.x (per BFF) | Machine-readable service contracts per island. |
| API client layer | Generated TypeScript stubs (`archipelago.react-typescript-client` — JVM Velocity generator producing the `openapi-typescript` v7 `paths` / `components` / `operations` shape plus a per-operation `openapi-fetch` SDK function layer; runtime: `openapi-fetch` + `openapi-react-query`) | Type-safe, contract-bound service communication. |
| Frontend package management | pnpm-workspace (per-module) | Each React module is its own self-contained pnpm workspace — its own `package.json`, `pnpm-lock.yaml`, and `node_modules/`. Cross-module deps use pnpm's `link:` protocol. There is no top-level pnpm-workspace aggregator; Gradle orchestrates each module's pnpm build independently. See `dev-log/atoll/atoll-open-questions.md` §3 for the in-repo decision and the framework's workspace-agnostic stance. |
| Atoll/island coupling | Iframe-mount + BFF-manifest (`<IslandMount>` + `useIslands` + `<AtollIslandsRouter>`) | Static `<iframe src={baseUrl}>` seam; BFF serves the manifest of hosted islands. Codelines: `core/react/atoll/`. |
| Gradle–frontend bridge | `com.github.node-gradle.node` (v7.1.0+) | Orchestrates pnpm builds from Gradle, wires OpenAPI generation as task dependencies. |

---

## Status / history

This document was rewritten 2026-10-19 (Session O — see
[`pacific-atoll-session-O-documentation-cleanup.md`](../../dev-log/atoll/pacific-atoll-session-O-documentation-cleanup.md))
to reflect the iframe-mount + BFF-manifest pivot.

### Predecessor approach (Module Federation — retired)

The original frontend architecture (Sessions D → K.1, 2026-09 through
early 2026-10) used **Module Federation 2.9.x with `@module-federation/vite`**
as the atoll/island coupling. Each island was an MF remote; the atoll
host was an MF host; `federationShared` was the singleton-pinning
map; `remotes.json` was the dev-time discovery file; BFF-mediated
SSM was the production discovery path. The technical record is in
[`dev-log/atoll/atoll-open-questions.md`](../../dev-log/atoll/atoll-open-questions.md)
and the historical Session B / C / D / E / F / G / H dev-log entries.

### Pivot rationale

Three reasons drove the pivot:

1. **Version drift.** `federationShared` enforced one React version
   across the host + every hosted remote. A React minor-version bump
   by any island required coordinated testing on the host. The
   `Library version drift over central pinning` value in
   [`fundamentals.md`](fundamentals.md) §"Framework values" rejects
   this coordination cost; iframe-mount lets each side pin its own
   versions.
2. **Runtime version coupling.** Split MF runtime majors (host on
   `runtime@0.6.16`, island on `runtime@2.9.2`) caused
   `remoteHandler.loadRemote(...)` to return an empty exports map
   without host-side guard — see
   [`pacific-atoll-session-D-federation-runtime-debug.md`](../../dev-log/atoll/pacific-atoll-session-D-federation-runtime-debug.md).
   Iframe-mount has no dual-runtime.
3. **Vite plugin cost.** `@module-federation/vite@1.23.2` introduced
   ESM module-URL + jsx-runtime workarounds in Vite pre-bundle
   (Sessions F / G / H). Iframe-mount uses plain Vite + plain React;
   no plugin hacking on either side.

### Implementation history

| Session | Date | Outcome |
|---|---|---|
| Sessions D → K.1 | 2026-09 → 2026-10 | Federation runtime + `@module-federation/vite` + `federationShared`. |
| Session I | 2026-10-19 | First iframe-mount pivot. |
| Session K.1 | 2026-10-19 | Host-side implementation swap. |
| Session L | 2026-10-19 | Federation plugin removal. |
| Session M | 2026-10-19 | Pass B: lift atoll-shape presentational chrome into `core/react/atoll/`. |
| Session N | 2026-10-19 | Pass C: federation cleanup (drop `RemoteEntry` / `RemoteRegistry` / `RemoteMountProps`, etc). |
| Session O | 2026-10-19 | Doc sweep: rewrite enduring docs that still described the federation era. |

The historical Sessions B / C / D / E / F / G / H / I / J / K.1
dev-log files remain verbatim per the Session L precedent
("historical mentions dev-log-side stay verbatim").

## See also

- [`fundamentals.md`](fundamentals.md) — the framework's
  architectural values, including **Library version drift over
  central pinning** (the pivot's reason).
- [`core/react/atoll/README.md`](../../core/react/atoll/README.md)
  — the iframe-mount + BFF-manifest library's documentation.
- [`dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`](../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md)
  — the master plan whose Pass A / B / C landed the iframe-mount.
- [`dev-log/atoll/pacific-atoll-session-N-federation-cleanup.md`](../../dev-log/atoll/pacific-atoll-session-N-federation-cleanup.md)
  — Session N's session-of-record (code-side federation cleanup).
- [`dev-log/atoll/pacific-atoll-session-O-documentation-cleanup.md`](../../dev-log/atoll/pacific-atoll-session-O-documentation-cleanup.md)
  — Session O's session-of-record (this doc sweep).
