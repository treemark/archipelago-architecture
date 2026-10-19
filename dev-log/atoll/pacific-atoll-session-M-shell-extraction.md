# Pacific-atoll Session M — shell extraction to `core/react/atoll/` — Pass B of the data-driven shell extraction plan

## Status

In progress. Pass B landed per
[`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md).
Build green; click-through deferred to Pass A (the
data-driven router only routes when manifest is
populated; the static `/seashell/*` entry remains
for now — Pass A deletes it).

## Summary

The plan's Pass B lifts the atoll-shape presentational
chrome from `examples/pacific-atoll/atoll-react-ui/
src/shell/` into `core/react/atoll/src/`, alongside
the existing `IslandMountProps` type contract. The
lib transitions from **types-only** to **types +
implementation** for atoll-shape. Per the plan's D1
decision, the atoll-shape deferral rolled back is
the right cadence — the iframe-mount + boundary +
loader have zero per-atoll state.

Two new modules land alongside the lifts:

- `useIslands()` — replaces the module-scope
  `loadIslands()` cache in `islands.ts` with a
  hook form. Module-scope cache + listener pattern
  preserves single-round-trip semantics across
  multiple consumers (mirrors the existing
  `loadIslands()` dedup invariant).
- `<AtollIslandsRouter>` — data-driven wrapper.
  Hooks `useIslands()` and feeds
  react-router-dom's `useRoutes(...)`. Pass A in
  the next session replaces pac-atoll's hand-coded
  `/seashell/*` entry with this router.

The seven `examples/.../shell/` files are deleted
and their consumers (`AtollMenu`, `RouteRegistry`)
are updated to import from the lib. The build stays
green because the static `/seashell/*` entry in
`RouteRegistry.tsx` keeps working — it imports
`<IslandMount>` and `<IslandRegistryBoundary>` from
`core/react/atoll/` instead of `./`. Per Pass A's
plan, that hand-coded entry is removed in the next
session.

## Act-mode steps (chronological)

### Step 1 — Created the new lib files

Created `core/react/atoll/src/{IslandMount.tsx,
IslandMountSandbox.ts, ErrorBoundary.tsx,
ErrorSurface.tsx, IslandRegistryBoundary.tsx}`.
The lifts are verbatim from `examples/.../shell/`
(except for `RemoteError.tsx` renamed to
`ErrorSurface.tsx` — the rename reflects its
actual role; the federation-era name was misleading
post-K.1). `IslandMount.tsx`'s imports updated to
point at the lib-internal `ErrorBoundary` +
`ErrorSurface` + `IslandMountSandbox`; the flat-
list of imports at the top mirrors the file's
pre-lift shape.

### Step 2 — Created `useIslands.ts`

Hook + module-scope cache + listener-set pattern.
`useIslands()` returns a nullable array; the
optional `useIslandsState()` exposes the full
loading/ready/error union for components that
need to render a skeleton-or-error surface (the
boundary). The cached-promise + cached-error
state mirrors `islands.ts`'s existing semantics:
multiple callers share one round-trip, the
in-flight promise dedupes parallel cold-loads,
and `__resetIslandsCacheForTests()` is preserved
for follow-on vitest wiring.

### Step 3 — Created `AtollIslandsRouter.tsx`

Walks `useIslands()` and feeds the manifest into
`useRoutes(...)` from react-router-dom v6. Each
`IslandDescriptor` becomes
`<Route path="${pathPrefix}/*" element={<IslandMount
  id={id} baseUrl={baseUrl} />}/>`. The boundary
above the router ensures islands is populated
when this renders.

### Step 4 — Updated `core/react/atoll/src/index.ts`

Added re-exports for the new modules:
`{ IslandMount, IslandMountSandbox,
   IframeSandboxToken, DEFAULT_SANDBOX,
   ErrorBoundary, ErrorSurface,
   IslandRegistryBoundary,
   AtollIslandsRouter,
   useIslands, useIslandsState,
   findIsland,
   __resetIslandsCacheForTests }`.
The deprecated types (`RemoteEntry`,
`RemoteRegistry`, `RemoteMountProps`,
`federationShared`) are unchanged — Pass C
removes them.

### Step 5 — Updated `core/react/atoll/README.md`

Dropped the "types-only" deferral paragraph
(D1's rolled-back deferral). Added a
`## Public surface` section that documents the
full lib surface (types + JSX). The
`## Why this library exists` block refers back to
the plan's D1 decision. The `federation-shared`
deprecation marker is retained until Pass C.

### Step 6 — Updated `examples/pacific-atoll/atoll-react-ui/src/shell/`

Deleted the seven files:
`IslandMount.tsx`,
`IslandMountSandbox.ts`,
`ErrorBoundary.tsx`,
`RemoteError.tsx`,
`IslandRegistryBoundary.tsx`,
`IslandRegistry.ts`,
`islands.ts`.

Updated:
- `AtollMenu.tsx` — replaced
  `import { loadIslands, type IslandDescriptor } from
  './islands';` with
  `import { useIslandsState, type IslandDescriptor }
  from 'archipelago-architecture-core-react-atoll';`.
  Switched from the manual `useState` +
  `useEffect` + `loadIslands()` to `useIslandsState()`
  (the
  `{kind: 'loading'|'ready'|'error'}` union). The
  `IslandDescriptor` import flows from the lib.
- `RouteRegistry.tsx` — replaced
  `import { IslandMount } from './IslandMount';`
  and `import { IslandRegistryBoundary } from
   './IslandRegistryBoundary';` with the lib
  equivalents. The static `'/seashell/*'` entry
  stays for now (Pass A deletes it).

### Step 7 — Verification

- `./gradlew :core:react:atoll:{pnpmInstall,
  buildReactLib, assemble}` — `BUILD SUCCESSFUL`.
- `./gradlew :examples:pacific-atoll:atoll-react-ui:
  {pnpmInstall, cleanViteDepsCache, pnpmBuild,
  buildReact}` — `BUILD SUCCESSFUL`. The
  click-through is deferred to Pass A (the static
  `/seashell/*` entry's lib import is verified by
  the build green).

## Recommended next steps

1. **Pass A** — drop the hand-coded `/seashell/*`
   entry from `RouteRegistry.tsx`; rewire
   `main.tsx` to use
   `<Route path="/*" element={<IslandRegistryBoundary>
   <AtollIslandsRouter />
   </IslandRegistryBoundary>}>` as the layout
   child-route catch-all. Click-through verifies
   the data-driven route registration.
2. **Pass C** — federation cleanup: drop
   `RemoteEntry` / `RemoteRegistry` /
   `RemoteMountProps` from `types.ts`; delete
   `federation-shared.ts`; drop the
   `./federation-shared` subpath from `package.json`;
   drop the `ScaffoldIslandPlugin.groovy`
   `@module-federation/vite` block; clean
   `core/react/atoll/README.md` deprecation-history.
3. **Vitest suite** — deferred per
   `atoll-data-driven-shell-extraction-plan.md`
   §Resolutions. Once the lib surface stabilises
   (after Pass C), add a vitest suite for
   `<IslandMount>`, `<ErrorFallback>` (=
   `<ErrorBoundary>` + `<ErrorSurface>`),
   `<IslandRegistryBoundary>`, and `useIslands`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-M-shell-extraction.md` | 2026-10-19 19:00 | New. Session-of-record for Pass B. |
| `dev-log/atoll/README.md` | 2026-10-19 19:00 | Append Session M chronology entry. |
| `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md` | 2026-10-19 19:00 | Status § flipped from "not yet executed" to "Pass B landed"; Pass A + C pending. |
| `core/react/atoll/src/IslandMount.tsx` | 2026-10-19 19:00 | New. Lifted from `examples/.../shell/IslandMount.tsx`. Imports point at the lib-internal `ErrorBoundary` / `ErrorSurface` / `IslandMountSandbox`. |
| `core/react/atoll/src/IslandMountSandbox.ts` | 2026-10-19 19:00 | New. Lifted verbatim. Exports `IframeSandboxToken` literal union + `DEFAULT_SANDBOX` array. |
| `core/react/atoll/src/ErrorBoundary.tsx` | 2026-10-19 19:00 | New. Lifted verbatim from `examples/.../shell/ErrorBoundary.tsx`. |
| `core/react/atoll/src/ErrorSurface.tsx` | 2026-10-19 19:00 | New. Lifted from `examples/.../shell/RemoteError.tsx` and renamed. ClassName `atoll-remote-error` stays for now (Pass A or a follow-up renames it). |
| `core/react/atoll/src/IslandRegistryBoundary.tsx` | 2026-10-19 19:00 | New. Switched `loadIslands()` import to `useIslandsState()` from the lib. Rest of file verbatim. |
| `core/react/atoll/src/useIslands.ts` | 2026-10-19 19:00 | New. Module-scope cache + listener-set pattern. Exports `useIslands`, `useIslandsState`, `findIsland`, `__resetIslandsCacheForTests`, `IslandDescriptor`. |
| `core/react/atoll/src/AtollIslandsRouter.tsx` | 2026-10-19 19:00 | New. Walks `useIslands()` and feeds `useRoutes(...)`. |
| `core/react/atoll/src/index.ts` | 2026-10-19 19:00 | Re-export the new modules. Deprecated federation exports unchanged (Pass C removes). |
| `core/react/atoll/README.md` | 2026-10-19 19:00 | Drop "types-only" deferral paragraph; rewrite `## Public surface` section to document the full lib JSX + types surface. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMountSandbox.ts` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ErrorBoundary.tsx` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteError.tsx` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandRegistryBoundary.tsx` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandRegistry.ts` | 2026-10-19 19:00 | Deleted (was a one-line re-export of `findIsland`). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts` | 2026-10-19 19:00 | Deleted. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` | 2026-10-19 19:00 | Import `useIslandsState` + `IslandDescriptor` from `archipelago-architecture-core-react-atoll`. Switch from `useEffect` + `useState` to `useIslandsState()`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-19 19:00 | Import `IslandMount` + `IslandRegistryBoundary` from `archipelago-architecture-core-react-atoll`. Hand-coded `/seashell/*` entry remains (Pass A deletes). |
