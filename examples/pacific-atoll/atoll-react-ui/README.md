# examples/pacific-atoll/atoll-react-ui

The atoll's master SPA — a Vite + React 18 + TypeScript app
that, once Sessions 2-6 land, hosts islands as Module
Federation remotes behind a `react-router-dom` v6 shell
frame.

**Session 1 (skeleton) and Session 2
([`core/react/routing/`](../../../../dev-log/atoll/pacific-atoll-routing-session-2.md))
status:** the SPA builds and `tsc` compiles the
one-line `src/main.tsx` placeholder. No router, no
federation chrome, no `@RestController` consumer in
the SPA. The shape is the minimum needed for
`./gradlew :examples:pacific-atoll:build` to succeed
end-to-end on a fresh checkout. Session 2 has landed
the framework-level routing chrome as
`core/react/routing/`; Session 3 wraps this SPA's
mount in the chrome's `BrowserRouter` + typed
`RouteRegistry`.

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
├── package.json                    (versioned deps, no workspace:*)
├── tsconfig.json
├── vite.config.ts                  (no federation chrome yet)
├── index.html
├── pnpm-workspace.yaml             (onlyBuiltDependencies allow-list)
├── .gitignore
└── src/
    ├── main.tsx                    (Vite entry — one-line placeholder)
    └── api/generated/.gitkeep      (placeholder; Session 7 wires the spec consumer)
```

## Why no federation chrome yet

The plan's `dev-log/atoll/pacific-atoll-example.md` decomposes
the federation work across Sessions 3-6. The chrome
(`@module-federation/vite`, `RemoteMount`, the `federationShared`
map, the dev `remotes.json`, the production BFF-mediated
`/api/shell/remotes`) is the dependency of those sessions,
not Session 1. The framework-level routing chrome
(`RouteEntry` / `RouteRegistry` / `NavItem` / `NavDescriptor`)
is in `core/react/routing/` (Session 2, landed); Session 3
imports the lib and wires the concrete route table +
`BrowserRouter` mount.

## Running

```bash
# Vite dev server on :5173 (proxies /api to the BFF on :8080)
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev

# Production build (tsc + Vite output)
./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
```

`pnpmDev` requires the BFF to be running on :8080 (or a
port the SPA's `vite.config.ts` is configured to proxy to).
For Session 1 the placeholder page loads regardless — there's
no API call yet.

## See also

- [`examples/pacific-atoll/README.md`](../README.md) — the atoll-level overview.
- [`examples/seashell-island/react-ui/`](../../seashell-island/react-ui/) — the reference island SPA; pacific-atoll hosts it as a Module Federation remote in Session 4.
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 1" — the master plan.