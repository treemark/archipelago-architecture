# examples/pacific-atoll/atoll-react-ui

The atoll's master SPA — a Vite + React 18 + TypeScript app
that, once Sessions 2-6 land, hosts islands as Module
Federation remotes behind a `react-router-dom` v6 shell
frame.

**Sessions 1, 2, 3, and 6 (the combined Session 3+6 pass;
see
[`pacific-atoll-session-3-and-6-spa-concretion.md`](../../../../dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md))
status:** the SPA builds end-to-end. `tsc` compiles
the chrome concretions against the framework-level
routing chrome (`core/react/routing/`) and the
atoll-shape federation chrome (`core/react/atoll/`).
The mount wraps in `<BrowserRouter>` + `<Routes>` +
the `<ShellFrame />` layout. The concrete `RouteRegistry`
has one entry today (`Landing` at `/`); the federation
chrome (`RemoteMount`, `RemoteRegistry`, `RemoteError`,
`ErrorBoundary`) is in place but **unused** until
Session 4 adds the seashell-island route. Session 4
plugs in the seashell-island remote and the chrome
lights up seashell-island's `<HomePage />` inside the
`<Outlet />`.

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
├── vite.config.ts                  (host; no @module-federation/vite plugin; canonical federationShared is consumed by islands)
├── index.html
├── pnpm-workspace.yaml             (onlyBuiltDependencies allow-list)
├── .gitignore
├── remotes.json                    (empty; Session 4 adds seashell-island)
└── src/
    ├── main.tsx                    (BrowserRouter + Routes + ShellFrame + RouteRegistry)
    ├── styles.css                  (chrome styling for .atoll-* classes)
    ├── shell/
    │   ├── ShellFrame.tsx          (header + top-bar nav + <Outlet />)
    │   ├── Landing.tsx             (landing page; walks RouteRegistry for label'd entries)
    │   ├── RouteRegistry.tsx       (concrete route table; one entry today)
    │   ├── RemoteRegistry.ts       (typed module reading remotes.json)
    │   ├── RemoteMount.tsx         (federation host runtime resolver; unused until Session 4)
    │   ├── RemoteError.tsx         (federation-load error surface with retry)
    │   └── ErrorBoundary.tsx       (inline React error boundary)
    └── api/generated/.gitkeep      (placeholder; Session 7 wires the spec consumer)
```

## Why no federation mounts yet

The plan's `dev-log/atoll/pacific-atoll-example.md` decomposes
the federation work across Sessions 3-6. Sessions 3+6 land
the **chrome** (the `RemoteMount` runtime resolver, the
`RemoteRegistry` typed module, the federation-shared map
canonical home in `core/react/atoll/`, the dev `remotes.json`,
the slim-frontend prop types) but no **mounts** — Session 4
adds the first remote entry to `remotes.json` and the
corresponding `/seashell/*` route to `RouteRegistry`. The
framework-level routing chrome (`RouteEntry` / `RouteRegistry`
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