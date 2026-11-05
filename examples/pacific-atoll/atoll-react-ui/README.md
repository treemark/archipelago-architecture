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

## Auth wiring (Session E)

- **`package.json`** — adds `link:` deps on
  `archipelago-architecture-core-react-authentication`
  (provider-agnostic framework aggregator: `<AuthProvider>`,
  `<Slot>`, `<MePanel>`, `useAuth`, `useBearerToken`) and
  `archipelago-architecture-core-react-authentication-google`
  (Google Identity Services provider sibling). The
  `:google` link transitively pulls the parent. No direct
  `@react-oauth/google` import — single chokepoint preserved.
- **`src/main.tsx`** — boot sequence: resolves the atoll's
  chrome config from the BFF (`GET /api/atoll/config`,
  reads `archipelago.security.google.client-id` from the
  consumer's `application.yml`) before mounting the SPA
  under `<GoogleAuthProvider clientId={resolved}>`. The BFF
  is the single source of truth for auth config; nothing
  string-typed reaches `application.yml` then to TypeScript
  per the user-stated preference.
- **`src/shell/ShellFrame.tsx`** — replaced the placeholder
  `<span className="atoll-signin-slot">Sign in</span>`
  with a real `<Slot authenticated={…} unauthenticated={…}>`
  driving `<GoogleSignInButton>` (signed-out branch) +
  `<MePanel>` (signed-in branch).
- **`src/shell/usePostMessageSender.tsx`** — atoll-side
  half of the Bearer-across-iframe protocol. Subscribes to
  Bearer changes via `useBearerToken()` and `postMessage`s
  the latest value (with `issuedAt`) to every hosted
  `<iframe>` whose origin is in the effective allow-list.
  The `BEARER_MESSAGE_TYPE` constant + `AuthBearerMessage`
  shape are imported from
  `archipelago-architecture-core-react-authentication`
  (single source of truth across both ends of the
  protocol; landed in Session F Phase 2).
  Default `allowedOrigins` is auto-derived from the BFF's
  `/api/atoll/remotes` manifest via `useIslands()` — no
  prop-drilling from `main.tsx`. An explicit `allowedOrigins`
  prop overrides the manifest. Companion `<BearerForwarder>`
  render-noop component lets `main.tsx` declare the hook at
  mount time with no props in normal use.
- **`src/main.tsx`** — boot sequence: resolves the atoll's
  chrome config via `getGoogleAuthConfig()` (the typed
  wrapper exported from
  `archipelago-architecture-core-react-authentication-google`;
  Session I replaced the previous hand-rolled
  `shell/getAtollConfig.ts` with this import — see the
  framework auth-google lib's README for the
  architecture decision). The wrapper calls `GET
  /api/auth/google/config` with injectable `path` +
  `fetchFn` for tests; production uses the defaults.
- **`src/styles.css`** — `.atoll-me-panel` block (header
  chrome positioning); `.atoll-signin-slot` re-enabled
  pointer-cursor (the placeholder carried `cursor: not-
  allowed`).
- **`vitest.config.ts`** — `resolve.dedupe: ['react',
  'react-dom']` is required because the linked framework
  libs each carry their own pinned `react` / `react-dom`
  in their `node_modules` trees; without dedupe,
  Vite/Vitest resolves React to two different copies and
  the framework auth hooks fail with "Cannot read
  properties of null (reading 'useState')". `build.gradle`
  registers `pnpmTest` + `test` alias tasks so
  `./gradlew …:atoll-react-ui:test` matches the auth libs'
  canonical recipe.

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
passes (tsc + Vite build clean). `./gradlew …:test` runs
9 Vitest cases for the atoll SPA itself (the 9
`usePostMessageSender` cases expanded in Session F
Phase 2 to cover manifest-driven derivation; Session I
deleted the previous 8 local `getAtollConfig.test.ts`
cases in favour of the framework lib's typed wrapper).
The framework auth-google lib's Vitest count grew from
20 to 28 cases (8 typed-wrapper cases added on
`src/test/getGoogleAuthConfig.test.ts`). The BFF's
`PacificAtollSecurityIT` continues to pass — now 8
cases (Session I added a `GET /api/auth/google/config`
anonymous-returns-200 case to round out the authlib's
permit-list coverage).

Cross-tier JSON contract: the BFF's
`GoogleAuthenticationConfigurationResponse.googleClientId`
is camelCase; the SPA-side lib wrapper type
`GoogleAuthenticationConfiguration.googleClientId` is
also camelCase and matches verbatim. Both layers
normalise empty → null so a missing property yields the
same shape on both sides.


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

### Real-hostname / real-HTTPS (Step 6)

For Google OAuth's modern Auth Platform to validate the
SPA's origin, the dev URL must be a real loopback-resolving
subdomain served over HTTPS. The sibling module
[`../dev-proxy/README.md`](../dev-proxy/README.md) owns the
TLS-terminating nginx + mkcert + `/etc/hosts` bring-up;
**one-time** setup is described there. After nginx is up,
this SPA is reachable at:

```
https://dev.archipelago-architecture.com:8443/
```

The atoll SPA's `<IslandMount>` (driven by
`application.yml`'s `atoll.islands[0].baseUrl`) iframe-mounts
seashell-island same-origin at:

```
https://dev.archipelago-architecture.com:8443/seashell/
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