# examples/pacific-atoll

The reference concrete **atoll**. A deployment unit that hosts one
or more islands behind a single master SPA and BFF. The atoll
pattern (vs. the island pattern) is documented in
[`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md)
§"Glossary".

## What pacific-atoll is

A minimal atoll shell: a master SPA (Vite + React 18) plus its
BFF (Spring Boot 3.4). The BFF is non-data-owning (no JPA, no
Flyway, no per-island DB schema) — it serves the shell chrome
(current user, shell alerts, the cross-island remote-discovery
endpoint) and proxies per-island APIs.

## Layout

```
examples/pacific-atoll/
├── README.md                       (this file)
├── build.gradle                    (id 'archipelago.island')
├── atoll-react-ui/                 (master SPA — id 'archipelago.react-container')
│   ├── README.md
│   ├── build.gradle
│   ├── package.json
│   ├── tsconfig.json
│   ├── vite.config.ts
│   ├── index.html
│   ├── pnpm-workspace.yaml
│   ├── remotes.json                 (empty; Session 4 addendum deferred — chrome routes are now BFF-manifest driven)
│   └── src/
│       ├── main.tsx                 (BrowserRouter + Routes + ShellFrame + RouteRegistry + <AtollIslandsRouter> catch-all)
│       ├── styles.css               (chrome styling)
│       ├── shell/                   (chrome concretions — Session 3, refined through Sessions 3+6 → K.1 → L → M → N)
│       │   ├── ShellFrame.tsx
│       │   ├── Landing.tsx
│       │   ├── RouteRegistry.tsx
│       │   └── AtollMenu.tsx
│       └── api/generated/          (empty — Session 7 wires the spec consumer)
└── atoll-spring-service/           (atoll BFF — id 'archipelago.spring-service' + 'archipelago.spring-service-openapi')
    ├── README.md
    ├── build.gradle
    └── src/main/java/com/archipelago/pacific/atoll/example/
        └── PacificAtollExampleApplication.java
```

## Status

**Sessions 1 (skeleton), 2
([`core/react/routing/`](../../dev-log/atoll/pacific-atoll-routing-session-2.md)),
3, and 6
([combined Session 3+6 record](../../dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md))
of
[`dev-log/atoll/pacific-atoll-example.md`](../../dev-log/atoll/pacific-atoll-example.md).** The build wiring is
in place; the SPA's `src/main.tsx` wraps the mount in a
`BrowserRouter` + `ShellFrame` chrome; the BFF has no
controllers yet; the framework-level routing chrome is in
`core/react/routing/`; the atoll-shape iframe-mount + BFF-
manifest-driven shell extracts are in `core/react/atoll/`
(`<IslandMount>` + `<IslandRegistryBoundary>` +
`<AtollIslandsRouter>` + `useIslands()` + slim-frontend
prop types). Sessions I, K.1, L, M (Pass A + Pass B)
and N (Pass C) of the data-driven shell extraction plan
landed 2026-10-19; the iframe-mount + BFF-manifest
coupling is the result.

Subsequent sessions layer on the real concerns:

- ~~Session 2: `core/react/routing/` library~~ (landed)
- ~~Session 3: SPA wraps the mount in a router outlet (consumes `core/react/routing`)~~ (landed; combined with Session 6)
- ~~Session 6: `core/react/atoll/` library~~ (landed; combined with Session 3, then refined through Sessions K.1 → L → M → N)
- ~~Session C of the prior chain: BFF-discovery consolidation~~ (landed Sessions C → M → N)
- Session 5: `core/spring/atoll/` library
- Session 7: BFF consumes the BFF libraries
- Session 8: `core/spring/authentication` exposes `/api/auth/**`

## Running locally

```bash
# BFF — Tomcat on :8090 (one off seashell-island's 8080;
# see the port-allocation note below)
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'

# SPA — Vite dev server on :5174 (one off seashell-island's
# 5173; proxies /api to the BFF on :8090)
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev

# Full island build
./gradlew :examples:pacific-atoll:build
```

> **Note on port allocation.** Pacific-atoll uses
> **5174** (SPA) and **8090** (BFF) — one off
> seashell-island's **5173** (SPA) and **8080** (BFF) —
> so the two can run side-by-side. The allocation lives
> in `vite.config.ts` (`server.port: 5174`,
> `server.proxy['/api']: 'http://localhost:8090'`) and
> in the `PacificAtollAtollExampleApplication` IDEA run
> configuration (the `--server.port=8090`
> `PROGRAM_PARAMETERS`). The IDEA run configurations
> (`.run/PacificAtollReactUi.run.xml` +
> `.run/PacificAtollAtollExampleApplication.run.xml`)
> bake these ports in, so the developer clicks "Run" and
> the BFF starts on 8090 without typing the override.
>
> To run pacific-atoll on a different port (e.g. 9090 +
> 5175), update the `vite.config.ts` SPA port + BFF
> `--server.port` flag and the IDEA run config's
> `PROGRAM_PARAMETERS` together. Each is one line.

## Conventions

- **Module names keep the `atoll-` prefix.** The directory is
  `examples/pacific-atoll/`, but the submodules are
  `atoll-react-ui` and `atoll-spring-service` — pacific-atoll
  *is* the atoll, so `pacific-atoll-atoll-react-ui` would be
  silly. The Gradle includes are
  `examples:pacific-atoll:atoll-react-ui` /
  `examples:pacific-atoll:atoll-spring-service` (the island
  prefix in the Gradle path; the directory's own prefix in
  the file path).
- **Package naming.** The BFF main class is
  `com.archipelago.pacific.atoll.example.PacificAtollExampleApplication`.
  The `atoll` segment in the package signals "atoll-level BFF,
  not island BFF" — parallel to island BFFs at
  `com.archipelago.<island>.example.*`.
- **No `core/spring/atoll/` deps yet.** Sessions 5 and 7
  introduce them (the BFF-side counterpart to the
  atoll-shape horizontal concerns). The SPA-side deps
  (`core/react/routing/`, `core/react/atoll/`) landed in
  Sessions 2 and 6.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](../../dev-log/atoll/pacific-atoll-example.md) — the master plan; this island implements its Follow-up Session 1.
- [`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md) §"Glossary" — the atoll/island/horizontal-concern definitions.
- [`examples/seashell-island/`](../seashell-island/) — the reference **island**; pacific-atoll hosts it as its first remote in Session 4.