# examples/pacific-atoll/atoll-react-ui

The atoll's master SPA — a Vite + React 18 + TypeScript app
that, once Sessions 2-6 land, hosts islands as Module
Federation remotes behind a `react-router-dom` v6 shell
frame.

**Sessions 1, 2, 3, 4, 6, and C status:** the SPA
builds end-to-end. `tsc` compiles the chrome
concretions against the framework-level
routing chrome (`core/react/routing/`) and the
atoll-shape federation chrome (`core/react/atoll/`)
+ the atoll-shape BFF lib (`core/spring/atoll/`).
The mount wraps in `<BrowserRouter>` + `<Routes>` +
the `<ShellFrame />` layout. The concrete `RouteRegistry`
has two entries today: `Landing` at `/` and the
`/seashell/*` federation mount (a `<RemoteRegistryBoundary>`
awaiting the BFF manifest before rendering `<RemoteMount>`
which loads seashell-island's `<HomePage />` inside the
`<Outlet />`).

## Build wiring

- `archipelago.react-container` — Vite 5, Node 22, pnpm
  via the `com.github.node-gradle.node` plugin. Registers
  `pnpmInstall`, `pnpmBuild`, `buildReact`, and `assemble`
  tasks. Mirrors `examples/seashell-island/react-ui`.
- `pnpmInstall.ignoreExitValue = true` — works around
  pnpm 9.5's `[ERR_PNPM_IGNORED_BUILDS]` warning. pnpm
  10+ honors the `onlyBuiltDependencies` allow-list as
  exit-0; pnpm 9.5 still exits 1 even when the list is
  present. Same rationale as seashell-island.

## Layout

```
atoll-react-ui/
├── README.md                       (this file)
├── build.gradle                    (id 'archipelago.react-container')
├── package.json                    (deps include react-router-dom, @module-federation/runtime, and the two link: core/react libs)
├── tsconfig.json
├── vite.config.ts                  (host; no @module-federation/vite plugin; canonical federationShared is consumed by islands; /api proxied to BFF on :8090)
├── index.html
├── pnpm-workspace.yaml             (onlyBuiltDependencies allow-list)
├── .gitignore
└── src/
    ├── main.tsx                    (BrowserRouter + Routes + ShellFrame + RouteRegistry)
    ├── styles.css                  (chrome styling for .atoll-* classes)
    ├── shell/
    │   ├── ShellFrame.tsx          (header + top-bar nav + <Outlet />)
    │   ├── Landing.tsx             (landing page)
    │   ├── RouteRegistry.tsx       (concrete route table; Landing + /seashell/* federation mount)
    │   ├── islands.ts              (BFF manifest loader; module-scope cache; shared by menu + federation chrome; Session C)
    │   ├── RemoteRegistry.ts       (thin re-export of findRemote from islands.ts; was the dev-path populator from remotes.json until Session C)
    │   ├── RemoteRegistryBoundary.tsx (waits for manifest before rendering federation mount children; Session C)
    │   ├── AtollMenu.tsx           (top-bar nav; consumes islands.ts loadIslands())
    │   ├── RemoteMount.tsx         (federation host runtime resolver; wrapped by <RemoteRegistryBoundary>)
    │   ├── RemoteError.tsx         (federation-load error surface with retry)
    │   └── ErrorBoundary.tsx       (inline React error boundary)
    └── api/generated/.gitkeep      (placeholder; Session 7 wires the spec consumer)
```

## Why no federation mounts yet

The plan's `dev-log/atoll/pacific-atoll-example.md` decomposes
the federation work across Sessions 3-6 plus the production-
path arm (Session C of the prior chain). Sessions 3+6 land
the **chrome** (the `RemoteMount` runtime resolver, the
federation-shared map canonical home in `core/react/atoll/`,
the slim-frontend prop types, the initial dev `remotes.json`
source for the federation registry) but no **mounts** —
Session 4 adds the first remote route (`/seashell/*`).
Session C unifies the SPA's remote-discovery onto a single
BFF source: the dev `remotes.json` is removed, and both
`<AtollMenu />` and the federation chrome
(`<RemoteRegistryBoundary>` → `<RemoteMount>`) read from
the BFF's `GET /api/atoll/remotes` endpoint via the shared
`islands.ts` loader (the morning's
"Unknown remote `seashellIsland`" bug is the kind of
dev/prod drift this consolidation removes).
The framework-level routing chrome (`RouteEntry` / `RouteRegistry`
/ `NavItem` / `NavDescriptor`) is in `core/react/routing/`
(Session 2, landed); the atoll-shape federation chrome
(`RemoteMount` / `RemoteRegistry` / `federationShared` /
slim-frontend prop types) is in `core/react/atoll/` (Session
6, landed in the combined Session 3+6 pass).

## Running

```bash
# Vite dev server on :5174 (one off seashell-island's 5173;
# proxies /api to the BFF on :8090)
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev

# Production build (tsc + Vite output)
./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
```

> **Port allocation.** Pacific-atoll's SPA lives on
> `:5174`; the BFF lives on `:8090`. Seashell-island
> uses `:5173` (SPA) and `:8080` (BFF) — the +1 offset
> lets the two run side-by-side. The IDEA run
> configuration (`.run/PacificAtollReactUi.run.xml`)
> bakes `:5174` in; click "Run" and the SPA starts on
> 5174. The BFF's `.run/PacificAtollAtollExampleApplication.run.xml`
> passes `--server.port=8090` automatically. See
> [`../README.md`](../README.md) §"Running locally" for
> the full allocation.

`pnpmDev` requires the BFF to be running on :8080 (or a
port the SPA's `vite.config.ts` is configured to proxy to).
For Session 1 the placeholder page loads regardless — there's
no API call yet.

## See also

- [`examples/pacific-atoll/README.md`](../README.md) — the atoll-level overview.
- [`examples/seashell-island/react-ui/`](../../seashell-island/react-ui/) — the reference island SPA; pacific-atoll hosts it as a Module Federation remote in Session 4.
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 1" — the master plan.