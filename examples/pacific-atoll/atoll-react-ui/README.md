# examples/pacific-atoll/atoll-react-ui

The atoll's master SPA — a Vite + React 18 + TypeScript app
that hosts islands behind an iframe-mount seam against the
BFF's `GET /api/atoll/remotes` manifest, wrapped inside a
`react-router-dom` v6 shell frame.

**Sessions 1, 2, 3, 4, 6, and C status:** the SPA
builds end-to-end. `tsc` compiles the chrome
concretions against the framework-level
routing chrome (`core/react/routing/`) and the
atoll-shape iframe-mount chrome (`core/react/atoll/`)
+ the atoll-shape BFF lib (`core/spring/atoll/`).
The mount wraps in `<BrowserRouter>` + `<Routes>` +
the `<ShellFrame />` layout. The concrete `RouteRegistry`
has one entry today (`Landing` at `/`); hosted islands
are NOT listed there — Pass A of the data-driven shell
extraction plan adds an unmatched `<Route path="/*">`
catch-all child of the layout that wraps
`<IslandRegistryBoundary><AtollIslandsRouter /></
IslandRegistryBoundary>`. The router walks the BFF's
`GET /api/atoll/remotes` manifest via `useIslands()`
and feeds the rows into react-router-dom's `useRoutes(...)`,
so adding a new hosted island requires only an artifact
rebuild — no SPA-side route-table edit.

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
├── package.json                    (deps include react-router-dom and the two link: core/react libs)
├── tsconfig.json
├── vite.config.ts                  (host SPA only — Vite + React + plain `react()` plugin; iframe-mount chrome is the coupling seam; /api proxied to BFF on :8090)
├── index.html
├── pnpm-workspace.yaml             (onlyBuiltDependencies allow-list)
├── .gitignore
└── src/
    ├── main.tsx                    (BrowserRouter + Routes + ShellFrame layout + RouteRegistry + <Route path="/*"> <AtollIslandsRouter> catch-all in <IslandRegistryBoundary>)
    ├── styles.css                  (chrome styling for .atoll-* classes)
    ├── shell/
    │   ├── ShellFrame.tsx          (header + top-bar nav + <Outlet />)
    │   ├── Landing.tsx             (landing page)
    │   ├── RouteRegistry.tsx       (concrete route table; Landing only — hosted islands wired via <AtollIslandsRouter> in main.tsx)
    │   └── AtollMenu.tsx           (top-bar nav; consumes useIslandsState() from the lib)
    └── api/generated/.gitkeep      (placeholder; Session 7 wires the spec consumer)
```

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
- [`examples/seashell-island/react-ui/`](../../seashell-island/react-ui/) — the reference island SPA; pacific-atoll hosts it via the iframe-mount seam (the `<IslandMount baseUrl="http://localhost:5173/">` in pac-atoll's atoll-side `RouteRegistry` points at seashell-island's standalone SPA origin).
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 1" — the master plan.