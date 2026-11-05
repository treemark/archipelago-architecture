# examples/seashell-island/react-ui

The seashell-island example SPA — a Vite + React 18 +
TypeScript app that consumes the framework auth libs
(`core/react/authentication` + `…:google`) for sign-in UX
and reads its `googleClientId` at boot from the BFF
(via the framework lib's typed `getGoogleAuthConfig()`
wrapper — **library-owned TS contract**; library-side
generation is out of scope per
[`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../../dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md)).

**Sessions 1, 4, and G status:** the SPA builds end-to-end.
`tsc` compiles against:
- `core/react/authentication` (provider-agnostic SPI):
  `<AuthProvider>`, `<Slot>`, `<MePanel>`, `useAuth`,
  `useBearerToken`, `<BearerMessageReceiver>` + the
  Bearer-across-iframe wire-format pin (Session F).
- `core/react/authentication/google` (Path A Google
  Identity Services provider sibling):
  `<GoogleAuthProvider>`, `<GoogleSignInButton>`, the
  typed `getGoogleAuthConfig()` wrapper (Session I), and
  the `GoogleAuthenticationConfiguration` TS interface
  mirroring the JVM record's camelCase JSON shape.

The mount (Session G Act 2 §Phase 3)
`<GoogleAuthProvider>` → `<BearerMessageReceiver>` →
`<QueryClientProvider>` → `<HomePage>`. Vitest count on
this SPA: **0 → 18 cases** (`useStandaloneDetector` 2 +
`SignInShell` 4 + `HomePage` 7 + `main` 5).

## Build wiring

- `archipelago.react-container` — Vite 5, Node 22, pnpm
  via `com.github.node-gradle.node`. Registers
  `pnpmInstall`, `pnpmBuild`, `buildReact`, `assemble`.
  Mirrors `examples/pacific-atoll/atoll-react-ui`.
- `pnpmInstall.ignoreExitValue = true` — works around
  pnpm 9.5's `[ERR_PNPM_IGNORED_BUILDS]` warning; pnpm
  10+ honors the `onlyBuiltDependencies` allow-list as
  exit-0. Same rationale as pac-atoll.
- `pnpmTest` + `test` alias Gradle tasks (Session G
  Act 2 §Phase 1) gate
  `./gradlew :examples:seashell-island:react-ui:test`
  to the Vitest suite.

## Auth wiring (Session G Act 2)

- **`package.json`** — `link:` deps on
  `archipelago-architecture-core-react-authentication`
  + `…-google`. The `:google` link transitively pulls
  the parent. **No direct `@react-oauth/google` import** —
  single chokepoint preserved.
- **`src/main.tsx`** (Phase 3 + Session I) — pre-mount
  `getGoogleAuthConfig()` resolves `googleClientId` from
  the BFF's `GET /api/auth/google/config`. The tree
  mounts under
  `<GoogleAuthProvider clientId={resolved ?? ''}>` so
  `<SignInShell>`'s `<GoogleSignInButton>` (Step 5 Path
  A binding) is a GIS context descendant and `useAuth()`
  is wired. A `<BearerMessageReceiver>` always mounts —
  the allow-list is the apex origin per Step 6-B
  (`https://dev.archipelago-architecture.com:8443`)
  in iframe-mode; empty in standalone-mode per the
  Session F "safe no-op" semantics. On a `reject`, a
  static `<pre class="seashell-boot-error">` is rendered
  into `#root` (mirrors pac-atoll's boot-error surface).
- **`src/auth/useStandaloneDetector.ts`** — per-consumer
  helper; `isStandalone()` is
  `window.parent === window.self` (SSR-safe).
- **`src/auth/SignInShell.tsx`** — per-consumer (b2)
  chrome. Wraps `<GoogleSignInButton>` from the `:google`
  sibling; on `useAuth().user !== null` clears the hash
  back to `''` via a `useEffect`. Renders when
  `user === null && (isStandalone() || route === 'signin')`.
- **`src/HomePage.tsx`** — extends `useHashRoute` with
  the `'signin'` segment; the `showSignIn` branch
  delegates to `<SignInShell>`. Bonus fix: unknown-route
  paths now fall back to `<Landing />` (the documented
  behaviour; pre-Phase-2 the unknown-route branch
  rendered an empty `<main>`, an unaudited gap).
- **`vite.config.ts`** — carries Step 6-B
  `base: '/seashell/'` + Step 6-C
  `server.allowedHosts: ['dev.archipelago-architecture.com']`
  so the iframe-mounted path survives nginx's
  `Host: dev.archipelago-architecture.com` forwarding.
- **`vitest.config.ts`** — `resolve.dedupe: ['react',
  'react-dom']` is required because the `link:`-resolved
  framework libs each carry their own pinned React in
  their `node_modules` trees (pnpm `link:` isolation);
  without dedupe, the framework auth hooks fail with
  "Cannot read properties of null (reading 'useState')".

`./gradlew :examples:seashell-island:react-ui:assemble`
passes (`tsc` + Vite build clean).
`./gradlew …:test` runs the 18-case Vitest suite.

## Layout

```
examples/seashell-island/react-ui/
├── README.md                       (this file)
├── build.gradle                    (id 'archipelago.react-container'
│                                   + pnpmTest test-alias tasks)
├── package.json                    (link: deps on …-core-react-
│                                   authentication + -google)
├── tsconfig.json
├── vite.config.ts                  (base: '/seashell/' + Step 6-C
│                                   allowedHosts + /api reverse
│                                   proxy → BFF :8080)
├── vitest.config.ts                (root=pin + dedupe(react,
│                                   react-dom))
├── index.html
├── pnpm-workspace.yaml             (`onlyBuiltDependencies`
│                                   allow-list)
├── .gitignore
└── src/
    ├── main.tsx                    (boot sequence + receiver
    │                               + provider tree)
    ├── styles.css
    ├── HomePage.tsx                (useHashRoute + showSignIn
    │                               + Landing)
    ├── HomePage.test.tsx           (Vitest: 7 cases)
    ├── HelloPanel.tsx              (consumes BFF /api/hello
    │                               via the generated SDK)
    ├── PaginationPanel.tsx         (re-export of
    │                               PaginationTableDemo)
    ├── DeleteSeashellDialog.tsx    (form-edit modal)
    ├── EditSeashellDialog.tsx      (form-edit + form-create
    │                               modal)
    ├── PaginationTableDemo.tsx     (MUI X DataGrid session)
    ├── api/client.ts               (openapi-fetch runtime;
    │                               hand-maintained)
    ├── api/generated/              (archipelago.react-typescript-client
    │                               output)
    ├── auth/
    │   ├── useStandaloneDetector.ts        (window.parent
    │   │                                   === window.self)
    │   ├── useStandaloneDetector.test.ts   (Vitest: 2 cases)
    │   ├── SignInShell.tsx                 ((b2) standalone
    │   │                                   chrome)
    │   ├── SignInShell.test.tsx            (Vitest: 4 cases)
    │   └── main.test.tsx                   (Vitest: 5 cases on
    │                                       main.tsx boot
    │                                       sequence)
    └── test/
        └── setup.ts                 (Vitest setup: imports
                                    `@testing-library/jest-dom/vitest`)
```

## Running

Standalone dev:

```bash
./gradlew :examples:seashell-island:react-ui:pnpmDev
#   → http://127.0.0.1:5173/seashell/    (the Step 6-B `base`)
#   or http://127.0.0.1:5173/             (loopback-only)
```

Iframe-mounted under pac-atoll (Step 6-B nginx dev-proxy):

```bash
# terminal 1 — pac-atoll BFF + SPA
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev
# terminal 2 — seashell BFF + SPA
./gradlew :examples:seashell-island:spring-service:bootRun
./gradlew :examples:seashell-island:react-ui:pnpmDev
# terminal 3 — dev-proxy
./gradlew :examples:pacific-atoll:dev-proxy:nginx
#   → https://dev.archipelago-architecture.com:8443/      pac-atoll host
#   → https://dev.archipelago-architecture.com:8443/seashell/   seashell via iframe
#   → https://dev.archipelago-architecture.com:8443/api/...   pac-atoll BFF
#   → https://dev.archipelago-architecture.com:8443/seashell/api/...  seashell BFF
```

Test:

```bash
./gradlew :examples:seashell-island:react-ui:test
#   → 18 cases pass (vitest + jsdom)
```

## See also

- [`examples/seashell-island/README.md`](../README.md) —
  the island-level overview (the Status block now has an
  "Authentication wiring (Session G Act 2)" subsection).
- [`examples/pacific-atoll/atoll-react-ui/README.md`](../../pacific-atoll/atoll-react-ui/README.md) §"Auth wiring (Session E)" — pac-atoll's running reference (seashell is the near-clone pass per Session G).
- [`dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md`](../../../dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md) — the Session G Act 2 dev-log entry (Phase 1 + Phase 2 + Phase 3 + this hand-off to Act G.3).
- [`dev-log/authentication/authentication-atoll-integration-plan.md`](../../../dev-log/authentication/authentication-atoll-integration-plan.md) — master plan, §G "Seashell-island near-clone pass".