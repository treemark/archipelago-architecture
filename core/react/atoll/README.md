# core/react/atoll

Shared React library that exposes the **atoll-shape
federation-chrome type contracts** — the shape of a
`RemoteRegistry` row, the props of the `<RemoteMount>`
runtime resolver, the slim-frontend prop types for the
shell chrome's data-driven components, and the canonical
`federationShared` map (per Q15, closed in this session).

This library is the **atoll-shape horizontal concern**
home. Routing chrome is a framework-level horizontal
concern (lives in `core/react/routing/`); federation
chrome is atoll-shape and lives here. The two libs are
siblings, not parent/child.

## Why this library exists

Per the Glossary in
[`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md),
horizontal concerns live under `core/<tier>/<pattern>/`
where `<pattern>` is the *pattern* (routing, form,
pagination, federation chrome), not the *deployment unit*
(atoll). The `core/react/atoll/` library is the
atoll-shape home for federation chrome; pacific-atoll is a
**consumer** that imports the lib and provides the
**concretions** (the concrete `RemoteRegistry` populated
from `remotes.json`, the `<RemoteMount>` runtime
resolver, the chrome's `<AlertsStrip />` /
`<ProfileBadge />` / `<TopNav />` components).

The library is **types-only** by design for the prop
contracts (mirroring Session 2's
`core/react/routing/` deferral pattern). The
`federationShared` map is a runtime export — it's a
plain-object value, not a type — but it is the **single
source of truth** for the federation-shared map (Q15
close-out).

## Public surface

| Export | Kind | Notes |

```ts
// pacific-atoll's per-atoll concretion (follow-up Session 3).
// Each component is pacific-atoll's; the lib only exposes
// the props shapes.
import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared';
import type { RemoteMountProps } from 'archipelago-architecture-core-react-atoll';

export function RemoteMount({ remoteName, exposedModule }: RemoteMountProps) {
    // ...uses @module-federation/runtime's loadRemote(...)
}
```

```ts
// pacific-atoll's vite.config.ts (Session 3). The host
// passes the canonical map to the federation runtime via
// its init({ shared: ... }) call (or to the Vite plugin
// for islands; the host side uses the runtime only).
import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared';
```

## Why types-only (the prop contracts)

The plan's "Open questions" section enumerates the
deferral:

> **Should `core/react/routing` ship a default
> `<RoutingShell />` implementation, or only the
> type-level contracts?** Today's plan (round-4) keeps
> the implementation in pacific-atoll until a second
> atoll appears.

The same deferral applies here. The
`<AlertsStrip />` / `<ProfileBadge />` / `<TopNav />`
*implementations* land in pacific-atoll (the only
consumer) and move to this lib when a second atoll
appears. The prop shapes are useful from the first
consumer: they let pacific-atoll's chrome concretions be
typed against the framework's atoll-shape contract instead
of inventing local types.

## Why `federationShared` is a runtime export (not just a type)

Q15's close-out (see `dev-log/atoll/atoll-open-questions.md`
§15) requires the `federationShared` map to live in
exactly one place. Any island that wants to add a
singleton MUST add it here, not in its own
`vite.config.ts`. The cost of duplicating the map is
silent: each island ships its own React copy, and the
host renders with one island's React while the islands
render with another, and hooks violations happen at
runtime in production. The runtime export makes the
canonical home a single import; the type export lets
consumers extend without forking.

## Why no tests yet

Same rationale as `core/react/routing/`: a types-only
library has no runtime behavior to test. The
`federationShared` map is a value, not a behavior. A
Vitest suite that asserts "the map contains react and
react-dom as singletons" is bookkeeping, not testing.
Tests land in a future revision that adds an
implementation.

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide pin;
  same as `core/react/form` / `core/react/pagination` /
  `core/react/routing`).
- **No `react-router-dom` dep.** The federation chrome
  is router-library-agnostic at the type level. The
  routing chrome lives in `core/react/routing/`, which
  is a sibling (not a dependency).

## Build

```bash
# `archipelago.react-lib` registers `buildReactLib` (not
# the `java`-world `build`); `assemble` chains
# `buildReactLib`. `pnpmBuild` runs `pnpm run build` (=
# `tsc --noEmit`).
./gradlew :core:react:atoll:buildReactLib
./gradlew :core:react:atoll:assemble

# Type-checking alias.
./gradlew :core:react:atoll:build
```

The first run provisions Node 22.13.0 + pnpm via the
`com.github.node-gradle.node` plugin (already wired by
`archipelago.react-lib`). Subsequent runs are incremental.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 6" — the master plan this lib implements.
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](../../../../dev-log/atoll/atoll-fundamentals-revisited.md) §"The federation contract" — the canonical federation contract (`federationShared` lives in exactly one place, `react`/`react-dom` are singletons, every island exposes a single named entry).
- [`dev-log/atoll/atoll-open-questions.md`](../../../../dev-log/atoll/atoll-open-questions.md) §15 — Q15 (closed in this session): `federationShared`'s canonical home is now `core/react/atoll/`.
- [`core/react/routing/README.md`](../routing/README.md) — the sibling library (routing chrome; framework-level horizontal concern).
- [`core/react/form/README.md`](../form/README.md) — the sibling library (form chrome).
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md) §"Glossary" — the horizontal-concern definition.
|--------|------|-------|
| `RemoteMountProps` | Type | `<RemoteMount>` runtime resolver's props. `{ remoteName, exposedModule }`. |
| `RemoteEntry` | Type | One row of the host's `RemoteRegistry`. `{ name, scope, url }`. |
| `RemoteRegistry` | Type | The host's `RemoteRegistry` — `ReadonlyArray<RemoteEntry>`. |
| `AlertsStripProps` | Type | Slim-frontend prop type. Renders the alerts list from `/api/atoll/configuration/alerts`. |
| `ProfileBadgeProps` | Type | Slim-frontend prop type. Renders the current user from `/api/atoll/me`. |
| `TopNavProps` | Type | Slim-frontend prop type. Renders the top-bar nav. |

Named export from `./federation-shared` (imported
directly, not via the index):

| Export | Kind | Notes |
|--------|------|-------|
| `federationShared` | Runtime object | The canonical `@module-federation/vite` `shared` map (Q15 close-out). |
| `FederationShared` | Type | The TypeScript type of `federationShared`. |