# core/react/atoll

Shared React library that exposes the **atoll-shape
coupling-chrome type contracts** — the props of the
`<IslandMount>` iframe-mount (K.1), plus the slim-frontend
prop types for the shell chrome's data-driven components.

This library is the **atoll-shape horizontal concern**
home. Routing chrome is a framework-level horizontal
concern (lives in `core/react/routing/`); atoll-shape
coupling chrome lives here. The two libs are siblings,
not parent/child.

## Why this library exists

Per the Glossary in
[`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md),
horizontal concerns live under `core/<tier>/<pattern>/`
where `<pattern>` is the *pattern* (routing, form,
pagination, atoll-shape coupling), not the *deployment unit*
(atoll). The `core/react/atoll/` library is the
atoll-shape home for the coupling chrome; pacific-atoll is a
**consumer** that imports the lib and provides the
**concretions** (the concrete `RouteRegistry` populated
from the BFF's `GET /api/atoll/remotes` endpoint, the
`<IslandMount>` iframe-mount, the chrome's
`<AlertsStrip />` / `<ProfileBadge />` / `<TopNav />`
components).

The library is **types-only** by design for the prop
contracts (mirroring Session 2's
`core/react/routing/` deferral pattern).

The previously-exported `federationShared` runtime map
(per Q15, closed 2026-10-07) is **deprecated 2026-10-19**
by Session L — the atoll/island coupling now goes
through `<IslandMount>`'s iframe. See
[`dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md`](../../../../dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md).

## Public surface

| Export | Kind | Notes |

```ts
// pacific-atoll's per-atoll concretion. The lib exposes
// only the props shapes; pacific-atoll ships the
// <IslandMount> implementation (Session K.1).
import type { IslandMountProps } from 'archipelago-architecture-core-react-atoll';

export function IslandMount({ id, baseUrl, sandbox, loading, fallback, routeKey }: IslandMountProps) {
    // ...renders <iframe src={baseUrl}> wrapped in
    //    <ErrorBoundary> + <Suspense>. Coupling mechanism
    //    is iframe-mount (Session K.1), not federation-runtime.
}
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

> **Deprecated 2026-10-19** by Session L. The
> federation-shared map is no longer the canonical home
> for shared-dep coordination; each island owns its own
> dep pins (the framework value "Library version drift
> over central pinning"). This section is retained as a
> historical marker only.

Q15's close-out (see `dev-log/atoll/atoll-open-questions.md`
§15) used to require the `federationShared` map to live
in exactly one place. Any island that wanted to add a
singleton had to add it here, not in its own
`vite.config.ts`. The cost of duplicating the map was
silent: each island shipped its own React copy, and the
host rendered with one island's React while the islands
rendered with another, and hooks violations happened at
runtime in production.

## Why no tests yet

Same rationale as `core/react/routing/`: a types-only
library has no runtime behavior to test. The Session L
deprecation stub (`federationShared` → `undefined`) is a
type-safe replacement for the previous runtime object;
something replaced with `export {};` returns `undefined`
on import, which is what we want for any future
accidental referent. Tests will land in a future revision
that adds an implementation.

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide pin;
  same as `core/react/form` / `core/react/pagination` /
  `core/react/routing`).
- **No `react-router-dom` dep.** The coupling chrome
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
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](../../../../dev-log/atoll/atoll-fundamentals-revisited.md) §"The federation contract" — pre-Session L; historical reference only (the federation contract is no longer in effect post-K.1).
- [`dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md`](../../../../dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md) — the iframe-mount MVP spec.
- [`dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md`](../../../../dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md) — the host-side implementation swap.
- [`dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md`](../../../../dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md) — the seashell-side plugin removal (where this lib's `federation-shared.ts` was stubbed).
- [`dev-log/atoll/atoll-open-questions.md`](../../../../dev-log/atoll/atoll-open-questions.md) §15 — Q15 (closed 2026-10-07): `federationShared`'s canonical home (now deprecated 2026-10-19 by Session L).
- [`core/react/routing/README.md`](../routing/README.md) — the sibling library (routing chrome; framework-level horizontal concern).
- [`core/react/form/README.md`](../form/README.md) — the sibling library (form chrome).
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md) §"Glossary" — the horizontal-concern definition.

**Deprecated runtime export:**

- `federationShared` (formerly `core/react/atoll/src/federation-shared.ts`, replaced by the Session J deprecation stub 2026-10-19) — no current importer. The file is `export {};`; any future accidental `import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared'` resolves to `undefined`.

**Public surface (the type contracts):**

| Export | Kind | Notes |
|--------|------|-------|
| `IslandMountProps` | Type | The `<IslandMount>` iframe-mount's props (`{ id, baseUrl, sandbox?, loading?, fallback?, routeKey? }`). K.1. |
| `RemoteMountProps` | Type | **Deprecated 2026-10-19.** Legacy federation-runtime resolver's props. K.2 removes. |
| `RemoteEntry` | Type | **Deprecated 2026-10-19.** Legacy federation-era row shape. K.2 renames to `IslandEntry` (MVP shape from K.1: `{ id, baseUrl, label, pathPrefix }`). |
| `RemoteRegistry` | Type | **Deprecated 2026-10-19.** Legacy `ReadonlyArray<RemoteEntry>`. K.2 renames to `IslandRegistry`. |
| `AlertsStripProps` | Type | Slim-frontend prop type for the alerts list (`/api/atoll/configuration/alerts`). |
| `ProfileBadgeProps` | Type | Slim-frontend prop type for the current user (`/api/atoll/me`). |
| `TopNavProps` | Type | Slim-frontend prop type for the top-bar nav. |