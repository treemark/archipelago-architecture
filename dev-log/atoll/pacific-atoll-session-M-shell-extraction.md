# Pacific-atoll Session M — shell extraction to `core/react/atoll/` — Pass A + Pass B of the data-driven shell extraction plan

## Status

Pass A + Pass B landed per
[`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md).
Build green; browser click-through deferred (the
data-driven router only routes when the BFF manifest
is populated; the static `/seashell/*` entry is
gone — Pass A deletes it. Pass C is the only
remaining pass).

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

Pass A lands in this same session-of-record. The
hand-coded `/seashell/*` row in pac-atoll's
`RouteRegistry` is dropped; per-island routing is
now 100% BFF-manifest-driven. The SPA's `main.tsx`
adds an unmatched catch-all child
`<Route path="/*">` to the layout, wrapping
`<IslandRegistryBoundary><AtollIslandsRouter /></
IslandRegistryBoundary>`. The boundary ensures
the manifest is populated before the iframe mounts;
on a cold direct nav to `/seashell/...`, the
`.atoll-remote-skeleton` "Loading islands…" surface
shows until the cache resolves, then the matching
manifest row's `<IslandMount id={...} baseUrl={...} />`
renders inside the chrome. The build is green at
each layer:

- `:core:react:atoll:buildReactLib` + `:assemble` —
  BUILD SUCCESSFUL (the lib changes didn't change;
  Pass B is still the surface contract for Pass A).
- `:core:react:routing:assemble` — BUILD SUCCESSFUL
  (the sibling lib the plan does not touch).
- `:examples:pacific-atoll:atoll-react-ui:pnpmBuild`
  (`tsc`) + `:buildReact` (Vite production) +
  `:assemble` — BUILD SUCCESSFUL (Pass A's only
  consumer-side changes; the catch-all + the
  RouteRegistry trim type-check + bundle cleanly).
- `:examples:pacific-atoll:atoll-spring-service:
  assemble` — BUILD SUCCESSFUL (no BFF changes for
  Pass A; sanity-rebuilt).

Adding a new hosted island now requires ONLY an
artifact rebuild — no SPA-side `RouteRegistry.tsx`
edit, no `main.tsx` edit. The BFF's
`GET /api/atoll/remotes` is the single source of
truth for the runtime route table, the menu, and
the iframe-mount base-URL parameter.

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

### Step 7 — Verification (Pass B)

- `./gradlew :core:react:atoll:{pnpmInstall,
  buildReactLib, assemble}` — `BUILD SUCCESSFUL`.
- `./gradlew :examples:pacific-atoll:atoll-react-ui:
  {pnpmInstall, cleanViteDepsCache, pnpmBuild,
  buildReact}` — `BUILD SUCCESSFUL`. The
  click-through is deferred to Pass A (the static
  `/seashell/*` entry's lib import is verified by
  the build green).

### Step 8 — Pass A: data-driven routing rewire in pac-atoll

Drop the static `/seashell/*` row from
`RouteRegistry.tsx`. The pre-Pass-A entry imported
`<IslandMount>` and `<IslandRegistryBoundary>` from
the lib (per Pass B); post-Pass-A the file imports
only `RouteEntry` from the routing lib + `Landing`
from `./Landing`. The new
`<IslandRegistryBoundary><AtollIslandsRouter /></
IslandRegistryBoundary>` lives in `main.tsx` as the
LAST child of the layout `<Route>`, with `path="/*"`
so it matches every URL that does NOT match
`RouteRegistry`'s `Landing`-at-`/` row.

Rewrite `main.tsx`:

- Add imports for `AtollIslandsRouter` +
  `IslandRegistryBoundary` from
  `archipelago-architecture-core-react-atoll`.
- Add a `<Route path="/*" element={...}>` as the
  LAST child of the layout `<Route>`. The
  `RouteRegistry.map(...)` loop stays for the
  static `Landing` entry; the catch-all comes after.

Order matters in react-router-dom v6: a more-specific
match wins. Landing matches `/` exactly (no `/*`
suffix); the catch-all matches everything else. The
two coexist as siblings of the layout.

The atoll-react-ui `README.md` `## Layout` block
gets a structural rewrite: the seven stale
federation-era file references (`islands.ts`,
`RemoteRegistry.ts`, `RemoteRegistryBoundary.tsx`,
`RemoteMount.tsx`, `RemoteError.tsx`,
`ErrorBoundary.tsx`, `IslandRegistry.ts` — all
seven deleted by Pass B) are dropped; only the four
remaining shell files (`ShellFrame.tsx`,
`Landing.tsx`, `RouteRegistry.tsx`, `AtollMenu.tsx`)
are listed. `main.tsx`'s line description gains the
`<AtollIslandsRouter>` catch-all mention; the
`package.json` line drops its now-stale
`@module-federation/runtime` mention; the
`vite.config.ts` line drops its "canonical
federationShared is consumed by islands" mention
(replaced by "iframe-mount chrome is the coupling
seam"). The "Sessions 1, 2, 3, 4, 6, and C status"
blurb at the top of the README rewrites the "two
entries today" sentence to reflect the catch-all
wiring. Other stale paragraphs (`## Why no
federation mounts yet`, the "See also" lineage
references) are left for Pass C / a follow-up doc-
housekeeping session — out of strict Layout-block
scope.

### Step 9 — Verification (Pass A)

- `./gradlew :examples:pacific-atoll:atoll-react-ui:
  {pnpmInstall, pnpmBuild, buildReact, assemble}` —
  `BUILD SUCCESSFUL`. `pnpmBuild` (= `tsc`)
  validates the `main.tsx` rewire + the
  `RouteRegistry.tsx` trim type-check cleanly;
  `buildReact` (= `vite build`) bundles the
  catch-all + boundary + router JSX without a
  missing-export error.
- `./gradlew :core:react:atoll:{buildReactLib,
  assemble}` — `BUILD SUCCESSFUL`. The lib's
  Pass-A-facing exports (`AtollIslandsRouter`,
  `IslandRegistryBoundary`) are unchanged from
  Pass B; the consumer now reaches them.
- `./gradlew :core:react:routing:assemble` —
  `BUILD SUCCESSFUL` (sibling lib the plan does
  not touch).
- `./gradlew :examples:pacific-atoll:atoll-spring-
  service:assemble` — `BUILD SUCCESSFUL` (no BFF
  changes for Pass A; sanity-rebuilt).
- `grep -rn 'loadIslands' core/react/atoll/src/
  examples/` — zero source-side hits. Three
  historical-comment mentions remain
  (`useIslands.ts`'s file header, `IslandRegistry-
  Boundary.tsx`'s header, `AtollMenu.tsx`'s header)
  — those describe the rename for future readers,
  not actual declarations; in-scope to keep.
  `examples/pacific-atoll/atoll-react-ui/dist/`
  has stale build artifacts from prior
  build cycles; they get regenerated on the next
  build and are not source.
- `grep -n '/seashell/\*' examples/pacific-atoll/
  atoll-react-ui/src/shell/RouteRegistry.tsx` —
  zero hits (Pass A rewires correct).
- `grep -n 'AtollIslandsRouter\|IslandRegistry-
  Boundary' examples/pacific-atoll/atoll-react-ui/
  src/main.tsx` — six hits (line 16–17 in header,
  27–28 in header, 40–41 import, 69–71 JSX).
  Confirmed.

Browser click-through (Vite `:5174` + BFF `:8090` +
seashell-island `:5173`) is **deferred** pending
user wanting to dev-run three services. The build-
green + grep checks are the testable surface for
this act-mode session; the click-through is the
Session M-style end-of-session smoke test the user
runs before declaring the lock-in complete.

## Recommended next steps

1. **Pass C** — federation cleanup: drop
   `RemoteEntry` / `RemoteRegistry` /
   `RemoteMountProps` from `types.ts`; delete
   `federation-shared.ts`; drop the
   `./federation-shared` subpath from `package.json`;
   drop the `ScaffoldIslandPlugin.groovy`
   `@module-federation/vite` block; clean
   `core/react/atoll/README.md` deprecation-history.
2. **README sync** — `examples/pacific-atoll/atoll-
   react-ui/README.md` `## Why no federation mounts
   yet` section is now stale (Pass A + Pass B did
   the federation plumbing that section described
   as "future work"). Pass C's deprecation-history
   sweep is the natural moment to rewrite it.
3. **Vitest suite** — deferred per
   `atoll-data-driven-shell-extraction-plan.md`
   §Resolutions. Once the lib surface stabilises
   (after Pass C), add a vitest suite for
   `<IslandMount>`, `<ErrorFallback>` (=
   `<ErrorBoundary>` + `<ErrorSurface>`),
   `<IslandRegistryBoundary>`, `<AtollIslandsRouter>`,
   and `useIslands`.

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
| `dev-log/atoll/pacific-atoll-session-M-shell-extraction.md` | 2026-10-19 18:55 | Pass A landed. Status § flipped from "Pass B landed; Pass A + C pending" to "Pass A + Pass B landed; Pass C pending". Summary appends Pass A narrative (route-table trim + main.tsx catch-all + README Layout block rewrite + build-green verification). Step 8 (Pass A source edits) + Step 9 (Pass A verification) added to "Act-mode steps (chronological)". Recommended next steps flipped: Pass A removed; Pass C becomes #1; README sync (for the now-stale `## Why no federation mounts yet` paragraph) becomes #2; Vitest suite is #3. Change-log gains Pass A rows below. |
| `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md` | 2026-10-19 18:55 | Status § flipped from "Pass B landed; Pass A + C pending" to "Pass B + Pass A landed; Pass C pending". |
| `dev-log/atoll/README.md` | 2026-10-19 18:55 | Session M chronology entry extended with the Pass A landing line (Pass A in the same session-of-record; Pass C is the next act-mode pass). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-19 18:55 | Pass A: drop `/seashell/*` entry. Drop the `IslandMount` + `IslandRegistryBoundary` lib imports (no longer needed; the boundary + router now live in main.tsx). The file is now 25 lines (was 41 lines); comment-block updated to reflect the new "one entry: Landing at /, hosted islands routed by AtollIslandsRouter in main.tsx" reality. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-19 18:55 | Pass A: import `AtollIslandsRouter` + `IslandRegistryBoundary` from `archipelago-architecture-core-react-atoll`. Add a `<Route path="/*" element={<IslandRegistryBoundary><AtollIslandsRouter /></IslandRegistryBoundary>} />` as the LAST child of the layout `<Route>`. Header comment block updated to describe Pass A's role. File is now ~73 lines (was 54). |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-19 18:55 | Pass A: rewrite `## Layout` block to drop the seven stale federation-era file references (`islands.ts`, `RemoteRegistry.ts`, `RemoteRegistryBoundary.tsx`, `RemoteMount.tsx`, `RemoteError.tsx`, `ErrorBoundary.tsx`, `IslandRegistry.ts` — all deleted by Pass B). Only the four surviving shell files (`ShellFrame.tsx`, `Landing.tsx`, `RouteRegistry.tsx`, `AtollMenu.tsx`) are listed. `main.tsx` line description gains the catch-all `<AtollIslandsRouter>` mention. `package.json` line drops `@module-federation/runtime` mention. `vite.config.ts` line drops "canonical federationShared is consumed by islands" (replaced by "iframe-mount chrome is the coupling seam"). "Sessions" status blurb rewrites "two entries today" → "one entry today (Landing at /) … wired through <AtollIslandsRouter>" reflecting the new runtime route-table source. |
