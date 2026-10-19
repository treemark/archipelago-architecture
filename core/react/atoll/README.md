# core/react/atoll

Shared React library that exposes the **atoll-shape
coupling-chrome type contracts AND implementations**
— the `<IslandMount>` iframe-mount + the
`useIslands()` / `<AtollIslandsRouter>` data-driven
island registry + the slim-frontend prop types for
the shell chrome's data-driven components.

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

The library is **types + implementations** for the
atoll-shape coupling chrome (rolled back from the
prior "types-only" deferral by Pass B of the
[`atoll-data-driven-shell-extraction-plan.md`](../../../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md)
— see D1). The `<IslandMount>` + boundary + loader
have zero per-atoll state; the atoll-shape deferral
that was inherited from `core/react/routing/` is
narrowly reversed here. The routing-chrome deferral
(in `core/react/routing/`) is unchanged — `<RoutingShell />`
stays a per-consumer concretion.

The previously-exported `federationShared` runtime map
(per Q15, closed 2026-10-07) is **deprecated 2026-10-19**
by Session L — the atoll/island coupling now goes
through `<IslandMount>`'s iframe. See
[`dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md`](../../../../dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md).

## Public surface

The lib exposes types AND React implementations. The
component surface (PascalCase exports) is presentational
with no per-atoll state — drop-in usable from any atoll's
SPA. The hook surface (`useIslands*`) reads from a
module-scope cache that's keyed off the BFF endpoint
(`/api/atoll/remotes`); the cache is consumer-isolated.

```ts
import {
    // Component implementations (lifted from pac-atoll's
    // shell directory; per the data-driven shell
    // extraction plan's Pass B).
    IslandMount,
    IslandMountSandbox,
    DEFAULT_SANDBOX,
    type IframeSandboxToken,
    ErrorBoundary,
    ErrorSurface,
    IslandRegistryBoundary,
    AtollIslandsRouter,

    // Hooks + helpers (cached manifest subscription).
    useIslands,
    useIslandsState,
    findIsland,
    __resetIslandsCacheForTests,
    type IslandDescriptor,

    // Slim-frontend prop types.
    type IslandMountProps,
    type AlertsStripProps,
    type ProfileBadgeProps,
    type TopNavProps,
} from 'archipelago-architecture-core-react-atoll';
```

```tsx
// Atoll SPA wiring example (the catch-all layout child
// route replaces the per-island hand-coded entries).
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import {
    IslandRegistryBoundary,
    AtollIslandsRouter,
} from 'archipelago-architecture-core-react-atoll';

<BrowserRouter>
  <Routes>
    <Route element={<ShellFrame />}>
      <Route path="/" element={<Landing />} />
      <Route
        path="/*"
        element={
          <IslandRegistryBoundary>
            <AtollIslandsRouter />
          </IslandRegistryBoundary>
        }
      />
    </Route>
  </Routes>
</BrowserRouter>
```

`<AtollIslandsRouter>` reads the cached manifest via
`useIslands()` and feeds each row into
react-router-dom's `useRoutes(...)` (one
`<Route path="${pathPrefix}/*">` per hosted island).
The `<IslandRegistryBoundary>` is the gate: it shows
a loading skeleton until the manifest loads, an
`<ErrorSurface>` if the BFF call fails, and the
router's children once the cache is populated.

## Why implementations moved up (Pass B)

The pre-Pass-B doctrine was "ship types-only until a
second atoll appears" — uniformly applied across
`core/react/routing/` and `core/react/atoll/`. The
doctrine applies cleanly to **routing** chrome but
**not atoll-shape** chrome. The iframe-mount chrome
(`<IslandMount>`, `IframeSandboxToken`,
`<ErrorBoundary>`, `<ErrorSurface>`,
`<IslandRegistryBoundary>`, `useIslands()`) is:

- **Pure-presentational.** No router. No links. No
  per-consumer state — same code in every atoll.
- **No per-atoll data.** The component itself has
  no static fields tied to pacific-atoll; the
  brand / sign-in slot / landing content live in
  per-atoll concretions (`<ShellFrame>`, `<Landing>`).
- **BFF-driven source.** The data flows from a single
  endpoint URL, declared once per atoll's `vite.config.ts`
  `server.proxy['/api']`.

Per D1 of the
[`atoll-data-driven-shell-extraction-plan.md`](../../../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md),
the atoll-shape deferral was narrowly rolled back for
this lib alone. The routing-chrome deferral (in
`core/react/routing/`) is unchanged.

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

The lib now ships real JSX
(`<IslandMount>` / `<ErrorBoundary>` / `<ErrorSurface>`
/ `<IslandRegistryBoundary>` / `<AtollIslandsRouter>`
+ `useIslands`), so a vitest suite is the natural
follow-up. Per the
[`atoll-data-driven-shell-extraction-plan.md`](../../../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md)
§Resolutions (2026-10-19), **vitest lands in a
follow-up session once the lib surface stabilises**
— not on this round. The `archipelago.react-lib`
plugin's `pnpmTest` task is wired + empty so the
follow-up drops a suite in without re-architecting
the Gradle wiring.

The previous Session L deprecation stub
(`federationShared` → `undefined`) still resolves
to `undefined` on import; `export {};` is the right
shape for any future accidental referent.

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide
  pin; same as `core/react/form` /
  `core/react/pagination` / `core/react/routing`).
- **react-router-dom:** `^6.26.0` (added in Pass B
  for `<AtollIslandsRouter>`'s `useRoutes(...)`
  runtime dep). Matches pac-atoll's pin. The router
  abstraction at the **type** level is still
  agnostic — `IslandMountProps` doesn't reference
  `react-router-dom` — but the data-driven router
  ships as a react-router-dom implementation.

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

- [`dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`](../../../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md) — Pass B (and follow-up Pass A + Pass C) of the shell extraction plan.
- [`dev-log/atoll/pacific-atoll-session-M-shell-extraction.md`](../../../../dev-log/atoll/pacific-atoll-session-M-shell-extraction.md) — Pass B's session-of-record (what changed in this pass).
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 6" — the master plan this lib implements (predecessor of the data-driven shell extraction plan).
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](../../../../dev-log/atoll/atoll-fundamentals-revisited.md) §"The federation contract" — pre-Session L; historical reference only.
- [`dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md`](../../../../dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md) — the iframe-mount MVP spec.
- [`dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md`](../../../../dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md) — the host-side implementation swap.
- [`dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md`](../../../../dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md) — the seashell-side plugin removal; the `federation-shared.ts` stub lands here.
- [`dev-log/atoll/atoll-open-questions.md`](../../../../dev-log/atoll/atoll-open-questions.md) §15 — Q15 (closed 2026-10-07): `federationShared`'s canonical home.
- [`core/react/routing/README.md`](../routing/README.md) — the sibling library (routing chrome; still types-only).
- [`core/react/form/README.md`](../form/README.md) — the sibling library (form chrome).
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md) §"Glossary" — the horizontal-concern definition.

**Deprecated exports (slated for removal in Pass C):**

- `RemoteEntry` / `RemoteRegistry` / `RemoteMountProps`
  — the legacy federation-era types; the L-doc line
  "deliberately retained through K.2" is closed by
  Pass C (K.2 becomes a no-op for these re-exports).
- `federationShared` (formerly
  `core/react/atoll/src/federation-shared.ts`,
  replaced by the Session J deprecation stub
  2026-10-19) — no current importer. The file is
  `export {};`; any future accidental
  `import { federationShared } from
  'archipelago-architecture-core-react-atoll/
  federation-shared'` resolves to `undefined`.
  Pass C deletes the file + the `./federation-shared`
  subpath export from `package.json`.

**Public surface (Pass B):**

| Export | Kind | Notes |
|--------|------|-------|
| `IslandMount` | Component | The `<iframe>`-based atoll-shape coupling. Pure-presentational; no internal lookup. |
| `IslandMountSandbox` | Module | Re-exports `DEFAULT_SANDBOX` + `type IframeSandboxToken`. |
| `IframeSandboxToken` | Type | Literal union (`'allow-scripts' | 'allow-same-origin' | ...`). |
| `DEFAULT_SANDBOX` | Const | `['allow-scripts', 'allow-same-origin']`. Omits `allow-top-navigation` deliberately (Session J line 121). |
| `IslandMountProps` | Type | The `<IslandMount>` props shape (`{ id, baseUrl, sandbox?, loading?, fallback?, routeKey? }`). |
| `ErrorBoundary` | Component | React class error boundary; takes a `fallback` component prop. |
| `ErrorSurface` | Component | Atoll-shape error surface (`<div className="atoll-remote-error" role="alert">` + retry button). Formerly `RemoteError`. |
| `IslandRegistryBoundary` | Component | Loading | error | ready gate for `<AtollIslandsRouter>`. Subscribes via `useIslandsState()`. |
| `AtollIslandsRouter` | Component | The data-driven wrapper. Reads `useIslands()` and feeds manifest rows into react-router-dom's `useRoutes(...)`. |
| `useIslands` | Hook | Returns `ReadonlyArray<IslandDescriptor> | null`. The convenience hook. |
| `useIslandsState` | Hook | Returns the `{kind: 'loading' | 'ready' | 'error'}` union. For components that need to render a skeleton/error surface. |
| `findIsland` | Function | Synchronous lookup. Returns `undefined` until the manifest loads. |
| `IslandDescriptor` | Type | The BFF's `/api/atoll/remotes` row type. `(id, baseUrl, label, pathPrefix)`. |
| `__resetIslandsCacheForTests` | Function | Test escape hatch — clears the module-scope cache. |
| `AlertsStripProps` | Type | Slim-frontend prop type (per the master plan's slim-frontend rule). |
| `ProfileBadgeProps` | Type | Slim-frontend prop type. |
| `TopNavProps` | Type | Slim-frontend prop type. |