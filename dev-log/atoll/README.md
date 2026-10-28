# atoll

Shell island: master SPA + BFF + IaC. Records from the early
scaffolding phase through samples planning.

## Chronology (abbreviated)

- `pacific-atoll-session-O-documentation-cleanup.md` —
  Session O (Executed 2026-10-19 19:30): markdown-only
  federation-pivot doc sweep. Rewrites
  `documentation/architecture/archipelago-frontend-architecture.md`
  end-to-end (was structurally about Module Federation);
  updates `documentation/architecture/fundamentals.md`
  Glossary rows (`Atoll`, `Horizontal concern`); drops
  stale MF references in `core/react/{routing,atoll,pagination}/README.md`,
  `core/spring/atoll/README.md`'s deprecated YAML shape,
  `examples/seashell-island/README.md` §"Consumed as a federated remote",
  the root `README.md` project tree, and the
  pacific-atoll / pacific-atoll/atoll-react-ui READMEs.
  Acceptance: `grep -rn -E '(federation|Federation|federated|RemoteMount|RemoteRegistry|RemoteError|federationShared|@module-federation|RemoteEntry)' documentation/ examples/*/README.md core/react/*/README.md core/spring/atoll/README.md README.md`
  returns zero hits. Historical Sessions B/C/D/E/F/G/H/
  I/J/K.1/L/M/N remain verbatim.
- `atoll-scaffolding.md` — initial scaffolding
- `atoll-open-questions.md` — open questions / decisions log
- `plan-atoll-samples-split.md` — plan to split out the samples island
- `atoll-fundamentals-revisited.md` — pre-implementation
  reconciliation: re-grounds atoll in the post-auth-foundation
  foundation, defines the router/federation/mount/remote-
  discovery contracts, closes Open Question #2 (cross-island
  remote discovery: dev `remotes.json` + production BFF-mediated
  SSM lookup).
- `atoll-host-shell-mvp-plan.md` — Session A plan: atoll SPA
  becomes a real MF host with `react-router-dom` v6, a
  `RemoteMount`, a placeholder BFF `MeController`, and a
  `remotes.json`. Atoll README's rotted "via Webpack Module
  Federation" line is corrected.
- `atoll-pagination-federation-plan.md` — Session B plan: the
  pagination example becomes an MF remote, exposes
  `./HomePage`, keeps its hash router scoped inside the
  federation boundary.
- `atoll-terminology-and-restructure-plan.md` — Session 0
  plan: defines the canonical atoll/island/horizontal-concern
  terminology in `documentation/architecture/fundamentals.md`,
  lifts the consumer-isolation principle into a documented
  framework value, rewrites the four files above with new
  terms, documents the three follow-up sessions (1, 2, 3)
  that prepare the ground for Sessions A–C of the federation
  work.
- `atoll-library-isolation-plan.md` — Session 1 plan (stub):
  strips `examples/` references from `core/` source per the
  consumer-isolation principle. Acceptance criterion:
  `grep -r 'examples/' core/` returns zero hits.
- `atoll-seashell-island-rename-plan.md` — Session 2
  (Executed 2026-09-23): renames `examples/pagination/`
  to `examples/seashell-island/`, migrates Java packages
  (`com.archipelago.pagination.example.*` →
  `com.archipelago.seashell.example.*`), updates Gradle
  coordinates (`examples:pagination:*` →
  `examples:seashell-island:{spring-service,react-ui}`),
  fixes the `build-plugin/` test paths, renames compose
  runtime names, and regenerates the OpenAPI + React
  client. Build (compileJava + Testcontainers IT) and
  `build-plugin:test` (119 tests) pass. The 2026-10-07
  follow-up
  (`typescript-client-plugin-explicit-bff-deps.md`,
  in `dev-log/pagination/`) fixed the pre-existing
  fresh-checkout `pnpmBuild` regression that the Session 2
  commit's "regenerates the React UI client" claim did
  not actually address.
- `atoll-pacific-atoll-restructure-plan.md` — Session 3 plan
  (stub): moves the `atoll/` root directory to
  `examples/pacific-atoll/`, deletes empty `*-lib/`
  placeholders, creates the `core/react/atoll/` placeholder
  for atoll horizontal concerns.
- `pacific-atoll-example.md` — replaces the Session 3
  stub for the "create `examples/pacific-atoll/`" half.
  v1 (2026-10-07 13:00) decomposed the act-mode work
  into four follow-up sessions (skeleton → routing
  chrome → mount seashell-island → extract shared
  concerns to `core/react/atoll/`), threaded the
  consumer-isolation principle (shared concerns →
  `core/<tier>/atoll/`; concrete wiring → pacific-atoll),
  and explicitly scoped out the atoll-side `AuthProvider`
  (a separate `dev-log/authentication/` plan that depends
  on the routing piece this plan delivers). v2 (2026-10-07
  13:30) revised per user clarification: sharpened the
  JPA-free bullet (pacific-atoll is one example of a
  non-data-owning atoll; the framework's optionality is
  per-atoll); added the slim-frontend rule (presentational
  + state hand-off; data, validation, persistence, and
  business rules live in the BFF); promoted
  `core/spring/atoll/` from a deferred placeholder to a
  real library from the start (auth + configuration as
  initial cross-cutting concerns, consumer pattern
  mirrors `core/spring/authentication/google/`); and
  restructured the four-session decomposition into six
  (skeleton → routing → mount seashell-island →
  `core/spring/atoll/` library → `core/react/atoll/`
  library → pacific-atoll consumes both). v3 (2026-10-07
  14:00) revised per round-4 user clarification: moved
  auth endpoints out of `core/spring/atoll/` into
  `core/spring/authentication` (the existing auth lib
  is extended to expose the `/api/auth/**` URL surface
  via auto-config); introduced **`core/react/routing`**
  as a new tier-sibling for the cross-cutting routing
  chrome (the `RouteRegistry` interface, the mountable
  shell, `<Outlet />` + `<NavLink />` patterns — a
  framework-level horizontal concern, not atoll-specific);
  restated pacific-atoll's role as **concretion-not-
  library** (pacific-atoll imports libs and provides
  concretions); and restructured the six-session
  decomposition into eight (skeleton → routing library
  → SPA concretion → mount seashell-island → spring/atoll
  library → react/atoll library → BFF concretion →
  auth extension). The on-disk section order is the
  physical layout; the §"What the act-mode work looks
  like" intro explicitly notes the topological-order
  vs physical-order distinction.

- `pacific-atoll-skeleton-session-1.md` — Session 1
  (Executed 2026-10-07): the pacific-atoll directory
  skeleton. `examples/pacific-atoll/{build.gradle,atoll-react-ui/,atoll-spring-service/}` and three
  READMEs. `settings.gradle` updated. Manual scaffold
  (not `ScaffoldIslandPlugin` — the user opted to
  revisit the plugin once pacific-atoll's needs are
  clearer). Whole island builds end-to-end; BFF
  `bootRun` starts in 1.055s. Recommended next step:
  Session 2 (`core/react/routing/` library).
- `pacific-atoll-routing-session-2.md` — Session 2
  (Executed 2026-10-07): the `core/react/routing/`
  library. New Gradle module
  (`include("core:react:routing")` in
  `settings.gradle`), `build.gradle` (mirrors
  `core/react/form/build.gradle`'s pnpm wiring),
  `package.json` (named
  `archipelago-architecture-core-react-routing`,
  `react-router-dom@^6.26.0` peer dep),
  `tsconfig.json`, `pnpm-workspace.yaml`, `.gitignore`,
  `src/types.ts` (the `RouteEntry` / `RouteRegistry` /
  `NavItem` / `NavDescriptor` type contracts), and a
  README. Library is **types-only** — the plan's
  "Open questions" defers the implementation move
  until a second atoll appears. `./gradlew
  :core:react:routing:assemble` and
  `:core:react:routing:buildReactLib` both pass; the
  sibling `:core:react:form` and
  `:core:react:pagination` builds still pass (no
  regression). Recommended next step: Session 3
  (pacific-atoll consumes `core/react/routing` and
  `core/react/atoll/` — SPA concretion).
- `pacific-atoll-session-3-and-6-spa-concretion.md` —
  Sessions 3+6 (Executed 2026-10-07): the SPA-side
  concretion. `core/react/atoll/` library lands
  (Session 6 — types-only federation chrome +
  `federationShared` runtime export per Q15
  close-out). Pacific-atoll consumes both
  `core/react/routing/` and `core/react/atoll/`;
  `package.json` adds `react-router-dom`,
  `@module-federation/runtime`, and the two `link:`
  references; `src/main.tsx` wraps the mount in
  `<BrowserRouter>` + `<Routes>` + `ShellFrame`
  layout; the seven chrome tsx files land
  (`RouteRegistry.tsx`, `RemoteRegistry.ts`,
  `RemoteMount.tsx`, `RemoteError.tsx`,
  `ErrorBoundary.tsx`, `Landing.tsx`, `ShellFrame.tsx`),
  plus `styles.css` and `remotes.json`. Both
  `assemble` and `buildReact` (Vite) pass; the
  sibling libs all still pass. Recommended next
  step: Session 4 (mount seashell-island; gated on
  Session B of the prior chain).
- `pacific-atoll-port-allocation-and-run-configs.md`
  — Follow-up to Sessions 3+6 (Executed 2026-10-07):
  the IDEA run configurations (`.run/PacificAtollReactUi.run.xml`
  + `.run/PacificAtollAtollExampleApplication.run.xml`)
  + the +1 port offset (pacific-atoll = SPA `:5174` +
  BFF `:8090`, one off seashell-island's `:5173` +
  `:8080`). The allocation is baked into
  `vite.config.ts` + the BFF run config's
  `PROGRAM_PARAMETERS="--server.port=8090"`. Both
  islands can now run side-by-side without port
  collisions; Session 4 (mount seashell-island) is
  the next dependency-gated session.
- `pacific-atoll-example.md` (renamed from
  `pacific-atol-example.md` 2026-10-07, typo fix) —
  v3 master plan; Sessions 1, 2, 3+6, and the
  port-allocation follow-up have landed against it.
- `pacific-atoll-doc-housekeeping-session.md` —
  this session (Executed 2026-10-07): the
  markdown-only housekeeping pass (typo fixes,
  repo-doc sweep, Q3 close-out, aggregator
  cleanup).
- `pacific-atoll-session-B-seashell-island-federation.md` —
  Session B of the atoll-federation work
  (Executed 2026-10-07): seashell-island becomes
  an MF remote. New `src/module-entry.ts`
  (re-export of `HomePage`), `vite.config.ts`
  wires `@module-federation/vite`'s
  `federation()` plugin (`name: 'seashell'`,
  `exposes: { './HomePage': './src/HomePage.tsx' }`,
  `shared: federationShared` imported from
  `core/react/atoll`), `package.json` adds
  `@module-federation/{vite,enhanced}` and the
  `link:` to `core/react/atoll`, `src/index.ts`
  re-exports `./module-entry`, parent README gets
  a "Consumed as a federated remote" section.
  `pnpmInstall` + `:assemble` (both `pnpmBuild`
  tsc and `buildReact` Vite) + `vite build`
  production (`remoteEntry.js` = 21.33 kB;
  `grep` confirms `./HomePage` exposed) +
  `vite` dev server (`:5173/remoteEntry.js`
  HTTP 200, `:5173/` HTTP 200) all pass.
  Pacific-atoll's `:examples:pacific-atoll:build`
  is unaffected. Recommended next step: Session
  4 (mount seashell-island; now unblocked).
- `pacific-atoll-session-4-mount-seashell-island.md`
  — this session (Executed 2026-10-07; wrapper pass
  22:00 closes the `core/spring/atoll/README.md`
  binder-prefix doc/source drift, flips the
  master-plan status row, captures Q-17 + Q-18 in
  `atoll-open-questions.md`, and reorders the
  Recommended-next-steps block by build-time
  dependency). The combined v3 Sessions 4 + 5
  pass. The `core/spring/atoll/` library lands
  (`IslandDescriptor` record +
  `AtollRemotesProperties` binder +
  `AtollRemotesAutoConfiguration` +
  `GET /api/atoll/remotes` endpoint).
  Pacific-atoll's BFF consumes the lib and
  declares one seashell-island entry in
  `application.yml`. Pacific-atoll's SPA gains
  `<AtollMenu />` (fetches `/api/atoll/remotes`,
  renders `<NavLink>`s per hosted island) and
  the `/seashell/*` route in `RouteRegistry.tsx`.
  The ShellFrame menu swap is in place. Both
  BFFs and both SPA dev servers confirmed
  running side-by-side; the browser-side
  federation click-through is the next-session
  pickup. The session-of-record also captures
  the `@ConfigurationProperties` binder trap
  (fix: `atoll` not `atoll.islands`) and the
  `/api/atoll/remotes` vs `/api/shell/remotes`
  URL-choice open-question tracking.
- [`pacific-atoll-session-C-bff-remote-discovery.md`](pacific-atoll-session-C-bff-remote-discovery.md)
  — this session (Executed 2026-10-07 22:30):
  collapses the SPA's federation-chrome remote-
  discovery onto the BFF manifest. Single loader
  in [`islands.ts`](../../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts);
  the previously-separate dev `remotes.json`
  source is deleted; the `<RemoteRegistryBoundary>`
  wraps federation-mount call sites so cold-load
  `/seashell/*` works without a race. The morning's
  "Unknown remote `seashellIsland`" bug is fixed
  (root cause was the empty `remotes.json` drift
  between the federation chrome's source and the
  menu's source). This session also closes Q-18
  (`/api/atoll/*` vs `/api/shell/*`); the BFF
  runtime uses `/api/atoll/*` operationally and
  Vite's `/api` proxy makes dev/prod symmetric.
  `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
  passes. Browser end-to-end verification is the
  Session 4 acceptance checklist updated to point
  at this loader (no code change required).
- [`pacific-atoll-session-D-federation-runtime-debug.md`](pacific-atoll-session-D-federation-runtime-debug.md)
  — this session (Executed 2026-10-19 15:00): Q-19's
  RUNTIME-001 click-through bug is closed. Root cause
  was a **split MF runtime major version** between
  the host (`runtime@0.6.16`) and the island
  (`runtime@2.9.2`, forced by `@module-federation/vite@1.23.2`'s
  transitive dependencies). The seashell-island's
  declared but unused `@module-federation/enhanced@^0.6.0`
  devDep pulled a parallel 0.6.x tree into the pnpm
  store; Vite's per-side pre-bundle optimizer picked
  the two different versions and the two sides'
  `__FEDERATION__` instances never reconciled → host's
  `remoteHandler.loadRemote(...)` returned an empty
  exports map → RUNTIME-001. Fix: drop
  `@module-federation/enhanced@^0.6.0` from
  seashell-island's `devDependencies` (it's a
  webpack/rspack driver, no role in a Vite project),
  bump host's `@module-federation/runtime` from
  `^0.6.0` to `^2.9.0`, run `pnpmInstall`,
  restart Vite. Both `_metadata.json`s confirm
  `runtime@2.9.2` on both sides; `pnpmBuild` tsc + Vite
  production build green for both atoll-react-ui and
  seashell-island/react-ui; the
  `federationSharedForRuntime` shape unchanged (the
  nested `shareConfig: { singleton, requiredVersion }`
  form is canonical across both MF 0.6.x and 2.9.x;
  verified by reading the installed runtime source).
  Browser click-through is the user-side close-out.
- [`pacific-atoll-session-E-type-module-mismatch.md`](pacific-atoll-session-E-type-module-mismatch.md)
  — follow-up (Executed 2026-10-19 17:30): the
  Session D bgfix surfaced a new symptom on the
  user-side click-through. Chrome console showed
  `localhost:5173/remoteEntry.js:10 Uncaught SyntaxError:
  Cannot use import statement outside a module`
  followed by the same RUNTIME-001 error — but with
  the runtime-version split closed by Session D,
  the bug surface moves up one layer: the host's
  `init({ remotes: [...] })` did not declare a
  `type`, so the MF 2.9.2 runtime defaulted to
  `type: 'global'` (legacy var-style script — see
  `runtime-core/dist/constant.js`'s
  `DEFAULT_REMOTE_TYPE = "global"` and
  `runtime-core/dist/remote/index.js`'s application
  line `if (!remote.type) remote.type = DEFAULT_REMOTE_TYPE`)
  and routed the load through `loadEntryScript(...)`,
  injecting a classic `<script>` and reading
  `globalThis.seashell` (the legacy webpack-style
  global — never populated by Vite's ESM emission).
  Fix: one line in
  [`RemoteMount.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx) line 117:
  add `type: 'module'` to the `remotes[]` element.
  `pnpmBuild` tsc accepts the literal against
  `@module-federation/sdk`'s `RemoteEntryType` union
  (`'var' | 'module' | ... | string`). `assemble`
  green for both modules. Session D's signature is
  preserved: the runtime-version split is still right
  and necessary (without it, the `'module'` literal
  in the host's `init()` would type-error against
  0.6.x's narrower `RemoteEntryType`); Session E is
  the layer above. Q-20 in
  [`atoll-open-questions.md`](../atoll-open-questions.md)
  §20 captures this for the open-questions log.
- [`pacific-atoll-session-F-exposed-module-shape.md`](pacific-atoll-session-F-exposed-module-shape.md)
  — follow-up (Executed 2026-10-19 18:00): the
  Session E bgfix surfaced a NEW symptom on the
  user-side click-through. The SyntaxError and
  RUNTIME-001 are gone (E's two layers confirmed
  closed), but the container-side `Module.get()`
  now throws `[Module Federation] Module
  ././HomePage does not exist in container` — the
  **layer-3 RUNTIME-001 surface**. Root cause: the
  MF 2.9.2 runtime's `matchRemoteWithNameAndExpose`
  (in
  [`runtime-core/dist/utils/manifest.js:6-23`](../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/manifest.js))
  unconditionally prepends one `'.'` to the
  post-`/` segment when computing the container's
  look-up key. The host was passing
  `exposedModule="./HomePage"` (the
  federation-manifest-key form), so the compose
  site `loadRemote('${scope}/${exposedModule}')`
  produced `'seashell/./HomePage'`, then the
  runtime's prepend produced `././HomePage` —
  absent from the container's exposed-map (which
  has only `./HomePage`). Fix: drop the leading
  `./` from the host-side `exposedModule` value at
  TWO atomic-edit sites —
  [`RouteRegistry.tsx:51`](../../examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx)
  (TSX, hot-reloads via Vite HMR) +
  [`application.yml:9`](../../examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml)
  (YAML, requires `bootRun` restart because
  @ConfigurationProperties is bound at startup) —
  plus doc/JSDoc side-changes
  ([`RemoteMountProps`](../../core/react/atoll/src/types.ts) + Java
  [`IslandDescriptor`](../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java)
  + two README example blocks) so the next author
  doesn't reintroduce the broken shape. Q-21 in
  [`atoll-open-questions.md`](../atoll-open-questions.md)
  §21 captures this for the open-questions log;
  chain Session C → D → E → F preserved via
  cross-reference rows in each session's change
  log.
- [`pacific-atoll-session-G-mui-data-grid-jsx-runtime.md`](pacific-atoll-session-G-mui-data-grid-jsx-runtime.md)
  — follow-up (2026-10-19, in progress): the
  Session F bgfix surfaced a NEW symptom on the
  user-side click-through. The layer-3 RUNTIME-001
  is gone (F confirmed closed), but Vite's
  pre-bundle now holds **stale slot assignments**
  like `_jsx37` (from a `react_jsx-runtime` import
  with an out-of-date `?v=<browserHash>` pin in
  the chunk source — `chunk-B7VAMJ3U.js?v=04b6055f`
  binding no longer resolves after a
  `pnpm-lock.yaml` rotation) — the **layer-4
  RUNTIME-001 surface**, surfaced as
  `TypeError: _jsx37 is not a function` at the
  first render through a Module Federation
  boundary. Step 0 of Session G: the user
  requested `./gradlew clean` also wipe Vite's
  pre-bundle cache, so the cold-start refresh is
  a single command rather than a manual
  `rm -rf node_modules/.vite/deps`. Fix landed in
  the build-plugin chain — new
  `com.archipelago.plugins.react.ReactViteDepsCacheSupport`
  (static helper mirroring
  `TypescriptClientSupport.wipeOutputDir(File)`)
  + `cleanViteDepsCache` task eagerly registered by
  `archipelago.react-container` and
  `archipelago.react-lib`. In `afterEvaluate`, both
  plugins find-or-register `clean` (same two-case
  logic as `TypescriptClientPlugin`'s `cleanTsClient`).
  Verified by `./gradlew :examples:seashell-island:react-ui:clean --dry-run`
  — `clean` depends on BOTH
  `cleanViteDepsCache` (session G) and
  `cleanTsClient` (prior session). 18 new tests
  pin the helper's contract + the plugin's
  task-registration + wiring (10 support + 4
  container + 4 lib; the BasePlugin-compatibility
  test in `TypescriptClientPluginTest` is NOT
  mirrored because react-container's own
  `assemble` registration collides with `base`'s).
  Step 1 — durable `optimizeDeps.exclude` on the
  host's `vite.config.ts` to close the root cause
  at the source — is deferred per the user's
  "return control" instruction. Q-22 in
  [`atoll-open-questions.md`](../atoll-open-questions.md)
  §22 captures this for the open-questions log;
  chain Session C → D → E → F → G preserved via
  cross-reference rows in each session's change
  log.

- [`pacific-atoll-session-H-react-dom-client-esm.md`](pacific-atoll-session-H-react-dom-client-esm.md)
  — follow-up (2026-10-19, in progress): Session G
  Step 1 (`noDiscovery + include`) closed the
  layer-4 RUNTIME-001 surface but left a sibling
  regression at a NEW layer — `noDiscovery`
  disabled Vite's automatic source-scan, so the
  host's existing `main.tsx:26` (`import { createRoot }
  from 'react-dom/client'`) was no longer being
  added to the optimizeDeps list. Because
  `react-dom/client` was missing from `include`,
  Vite served the raw source file `react-dom@18.3.1/client.js`
  (a CJS file with `exports.createRoot = …` and no
  ESM `export` statement) under a `?v=<browserHash>`
  pin, and the browser's strict ESM loader rejected
  the named binding as `SyntaxError: 'createRoot' is
  not exported from 'react-dom/client.js'` — the
  **layer-5 RUNTIME-001 surface**. Fix: add
  `'react-dom/client'` to `include` (the canonical
  Vite convention is single-package-include +
  per-entry CJS include under `noDiscovery`; the
  companion `'react-dom'` entry remains because
  `client.js` does `require('react-dom')`). Q-23
  in [`atoll-open-questions.md`](../atoll-open-questions.md)
  §23 (TBD on user click-through verification)
  captures the close-out; chain
  Session C → D → E → F → G → H preserved via
  cross-reference rows in each session's change
  log.
- [`pacific-atoll-session-I-atoll-iframe-migration.md`](pacific-atoll-session-I-atoll-iframe-migration.md)
  — follow-up (2026-10-19, in progress): course change
  on the coupling mechanism (Module Federation → iframe/
  web-component) and a new framework value "Library
  version drift over central pinning" added to
  [`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md)
  §"Framework values" (formalizes the principle that
  islands own their library pins independently, at both
  the SPA and BFF tiers). Both-direction: clarifies the
  why (the optimizer-crawl pattern in Sessions C–H had
  no natural termination and was actively suppressing the
  drift property the user wanted), and lists the
  deletable/retained/new-artifact matrix that the
  follow-on Session J/K will execute. Q-23 (Session H
  close-out) and Q-24 (coupling-mechanism migration) are
  placeholders here; the actual entries in
  `dev-log/atoll/atoll-open-questions.md` are TBD in a
  follow-up session per AGENTS.md §5.
  - **Same-file 23:00 follow-on:** second framework
    value **"Generator-mediated cross-tier coupling
    (single language per tier module)"** added to
    `documentation/architecture/fundamentals.md` §"Framework
    values" (immediately after the 21:30 "Library version
    drift" value). Codifies the user's rules "tier
    boundaries are language boundaries; cross-tier
    coupling goes through generators" and "no mixed
    languages in a module; backend is the authority;
    frontend uses code generation for native objects".
    Effect on MVP Session J scope: cross-island postMessage
    envelopes and the `core/react/{authentication,
    notifications, navigation}` libraries move out of MVP
    and into follow-on sessions. Session J is now a thin
    design doc covering `<IslandMount>` props,
    `IframeSandboxSpec`, the BFF URL-shape change, and
    the `federation-shared.ts` deprecation note. Full
    "Second follow-on" paragraph in the dev-log file's
    Status §.
- [`pacific-atoll-session-J-iframe-mount-mvp.md`](pacific-atoll-session-J-iframe-mount-mvp.md)
  — follow-up (2026-10-19, drafted): plan-of-record
  for the iframe-mount MVP scope. Sessions K (act-mode
  execution) and L (seashell-side audit) implement this
  plan. Covers `<IslandMount>` props + `IframeSandboxSpec`
  + BFF `GET /api/atoll/remotes` URL-shape change
  (`{ id, baseUrl }` instead of `{ scope, url: <remoteEntry.js> }`)
  + `federation-shared.ts` deprecation note. MVP
  narrowed per Session I: cross-island postMessage
  envelopes, the auth/notifications/navigate libraries,
  and the cookie-domain spec are all future sessions
  (the *only* cross-tier coupling introduced by MVP J
  is the BFF URL-shape change, which uses the OpenAPI
  codegen path required by the Generator-mediated
  value). Recommends rename (not keep) of `RemoteMount` →
  `IslandMount` per the Generator-mediated cross-tier
  coupling value's spirit. Suggests a two-pass Session
  K.1/K.2 sequencing (K.1 implementation swap; K.2
  public API rename) to maximize green-browser-
  verification isolation between the implementation
  swap and the API rename. Q-23 (Session H click-through)
  remains independent; Q-24 (coupling-mechanism
  migration) is partially closed by this plan and fully
  closes on Session L.

- [`pacific-atoll-session-K1-iframe-mount-swap.md`](pacific-atoll-session-K1-iframe-mount-swap.md)
  — follow-up (2026-10-19, drafted + green-light decisions
  locked 2026-10-19 23:55): **plan-of-record** for Session K.1
  (the first of J's two-pass sequencing; one of two passes —
  K.2 = JS-side lib-export rename + `RouteRegistry.tsx` consolidation,
  L = seashell-side audit + plugin removal). The plan records
  the seven user-side decisions (component location =
  pacific-atoll's shell directory; caller-side lookup;
  `routeKey` = React-key-only; `baseUrl` hardcoded in K.1 with
  future BFF-driven consolidation; hand-written TS mirror K.1
  with future codegen enhancement; minor bump on
  `core/react/atoll/`, major bump on `core/spring/atoll/`;
  `RemoteRegistryBoundary.tsx` → `IslandRegistryBoundary.tsx`
  in K.1). The user's "this repo is the only consumer" comment
  collapsed the K.1↔K.2 split on the BFF record's MF-shaped
  fields (`name`, `scope`, `url`, `exposedModule` drop in K.1
  itself, not K.2). Fourteen steps grouped into a BFF-side pass
  (record + YAML), a lib-side pass (additive `IslandMountProps`
  export), a pacific-atoll shell-directory pass (new
  `IslandMount.tsx` + `IslandMountSandbox.ts`,
  `RemoteMount.tsx` delete, `RemoteRegistry.ts` →
  `IslandRegistry.ts`, `RemoteRegistryBoundary.tsx` →
  `IslandRegistryBoundary.tsx`, `findRemote` removed, `<RouteRegistry>`
  callsite swap), and a SPA-side deps pass (drop
  `@module-federation/runtime` + the `optimizeDeps.include`
  entry; keep `'react-dom/client'`). Verifies via build +
  pnpmBuild + curl `/api/atoll/remotes` four-key shape + grep
  on `RemoteMount|RemoteRegistryBoundary|RemoteRegistry|findRemote`
  returning zero outside excluded paths + browser click-through
  on dev path (`:5173` seashell-island + `:8090` BFF + `:5174`
  pacific-atoll SPA).

- [`pacific-atoll-session-L-federation-plugin-removal.md`](pacific-atoll-session-L-federation-plugin-removal.md)
  — follow-up (2026-10-19, executed): closing pass of the
  iframe-mount pivot. K.1 left the seashell-island side with
  `@module-federation/vite` + `federationShared` in place for
  "any external MF consumer" (Session I). After K.1 the atoll
  renders `<iframe src="http://localhost:5173/">`, and the
  seashell SPA inside that iframe has *no federation runtime in
  scope* — the plugin's source rewrite (`react/jsx-runtime` →
  `virtual:mf:…__loadShare__…`) leaked into the seashell's
  Vite pre-bundle chunks as `_jsx37: undefined`, throwing
  `TypeError: _jsx37 is not a function` on the first MUI render
  (the layer-5 RUNTIME-001 surface on the seashell side).
  Session L's fix: drop the federation plugin from
  `examples/seashell-island/react-ui/vite.config.ts`; drop
  `"@module-federation/vite"` from `devDependencies`;
  regenerate the lockfile (`pnpmInstall` cascaded 12 unique
  packages out — including `@module-federation/runtime`,
  `@module-federation/sdk`, `@module-federation/runtime-core`,
  `@module-federation/error-codes`, `@module-federation/webpack-bundler-runtime`,
  `@module-federation/dts-plugin`); replace the body of
  `core/react/atoll/src/federation-shared.ts` with the Session J
  deprecation stub (10 lines ending in `export {};`); update
  `core/react/atoll/src/index.ts` JSDoc; rewrite
  `core/react/atoll/README.md` (`federationShared` reference +
  tables + sections all updated; deprecated exports retained for
  K.2); append Q-23 / Q-24 to `atoll-open-questions.md` (Q-24
  closed by L). Verification:
  `./gradlew :examples:seashell-island:react-ui:{pnpmInstall, cleanViteDepsCache, pnpmBuild, buildReact}`
  + `./gradlew :examples:pacific-atoll:atoll-react-ui:{pnpmBuild, buildReact}`
  all `BUILD SUCCESSFUL`. Click-through confirmed by user
  2026-10-19 ("the example is working, I can see seashell
  island inside of pacific atoll"). The archival
  `core/react/atoll/src/types.ts` `RemoteEntry` /
  `RemoteRegistry` / `RemoteMountProps` exports are
  **deliberately retained** through K.2 (the rename + MF-shaped
  field drop is K.2's work in one commit). The
  `ScaffoldIslandPlugin.groovy` template strings still emit the
  federation plugin block for new islands (lines 335, 343, 524,
  534); retemplating the scaffold is a deferred follow-up
  session. Per AGENTS.md §git, no `git add` / `git commit` ran
  in this session — K.1's stagings + Session L's unstaged /
  untracked files remain in the working tree for the user's
  commit-shape decision in a future session.
- [`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md)
  — Plan (2026-10-19, not yet executed): the
  post-L consolidation. Four locked decisions: **D1**
  — roll back the atoll-shape types-only deferral;
  lift `<IslandMount>` / `<ErrorFallback>` /
  `<IslandRegistryBoundary>` / `useIslands()` into
  `core/react/atoll/` now. `<RoutingShell />` deferral
  in `core/react/routing/` is unchanged. **D2** —
  data-driven island registry, no codegen: delete the
  hand-coded `/seashell/*` entry from pac-atoll's
  `RouteRegistry.tsx`; build hosted-island routes from
  the BFF's `/api/atoll/remotes` manifest at runtime
  via a new lib-side `<AtollIslandsRouter>`
  (`AtollShellCodegenTask` is rejected). **D3** —
  remove all federation block references from code:
  drop `RemoteEntry` / `RemoteRegistry` /
  `RemoteMountProps` + `federation-shared.ts` +
  `ScaffoldIslandPlugin.groovy`'s
  `@module-federation/vite` block. **D4** — this MD
  is the plan-of-record. Three act-mode passes (A,
  B, C) hold D2 + D1 + D3 respectively. Acceptance:
  builds green + click-through on dev:5174/8090/5173 +
  greps for federation refs return zero hits.
  Closes L's deferred tails (the deliberately-
  retained archival types + the scaffold-plugin
  retemplating) in one consolidated pass.

- [`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md) — resolutions (2026-10-19, this session): user deferred all four open questions (version cadence, vitest, `<AtollShell>`, "second atoll" trigger). Plan now locks; execution order set to **B → A → C** because Pass A's `main.tsx` rewrite imports `<IslandRegistryBoundary>` and `<AtollIslandsRouter>` from `core/react/atoll/`, both created or lifted in Pass B.

- [`pacific-atoll-session-M-shell-extraction.md`](pacific-atoll-session-M-shell-extraction.md) — executed 2026-10-19 (Pass B at 19:00 + Pass A at 18:55 same session-of-record). **Pass B** lifts the atoll-shape presentational chrome (`<IslandMount>`, `<ErrorBoundary>`, `<ErrorSurface>` (renamed from `RemoteError`), `<IslandRegistryBoundary>`, `<IslandMountSandbox>`) from `examples/pacific-atoll/atoll-react-ui/src/shell/` into `core/react/atoll/src/`. Two new modules land: `useIslands.ts` (the cached manifest hook) and `AtollIslandsRouter.tsx` (the data-driven wrapper). The lib transitions from **types-only** to **types + implementations** for atoll-shape (rolls back the routing-chrome deferral pattern for the iframe-mount case only). `examples/.../shell/` drops the 7 lifted files; `AtollMenu.tsx` and `RouteRegistry.tsx` import from the lib. `package.json` adds `react-router-dom: ^6.26.0` as a dep. `core/react/atoll/README.md` rewritten: drops the "types-only" paragraph, expands `## Public surface` (now lists components + hooks + helpers), updates `## Why no tests yet` to "deferred per plan resolutions", adds a Pass-B dead-export list (the `RemoteEntry`/`RemoteRegistry`/`RemoteMountProps`/`federationShared` deprecated until Pass C). **Pass A** rewires pac-atoll's runtime route table: drops the hand-coded `/seashell/*` row from `RouteRegistry.tsx`; adds a `<Route path="/*">` catch-all (LAST child of the layout `<Route>`) wrapping `<IslandRegistryBoundary><AtollIslandsRouter /></IslandRegistryBoundary>` to `main.tsx`; updates `examples/pacific-atoll/atoll-react-ui/README.md` `## Layout` block to drop the seven stale federation-era file references that Pass B had deleted (only the four surviving shell files now listed). Verification (Pass A): `./gradlew :examples:pacific-atoll:atoll-react-ui:{pnpmBuild, buildReact, assemble}` + `:core:react:atoll:{buildReactLib, assemble}` + `:core:react:routing:assemble` + `:examples:pacific-atoll:atoll-spring-service:assemble` all `BUILD SUCCESSFUL`.

- [`pacific-atoll-session-N-federation-cleanup.md`](pacific-atoll-session-N-federation-cleanup.md) — executed 2026-10-19 19:30. **Pass C** closes the data-driven shell extraction plan (D3: remove all federation block references from code). Drops the three legacy federation types (`RemoteMountProps`, `RemoteEntry`, `RemoteRegistry`) from `core/react/atoll/src/types.ts`; drops the same from `core/react/atoll/src/index.ts` re-exports; deletes `core/react/atoll/src/federation-shared.ts` (the Session J `export {};` stub); drops the `./federation-shared` subpath export from `core/react/atoll/package.json`. Rewrites `core/react/atoll/README.md` to drop the deprecation-history paragraph + the `## Why federationShared is a runtime export` section + the stub-`export {}` paragraph + the "Deprecated exports (slated for removal in Pass C)" block + 3 federation-history cross-references (adds Session N). Drops the six Module Federation emission points inside `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy`: header JSDoc, `pnpm add -D @module-federation/vite,@module-federation/enhanced`, `description` literal, `vite.config.ts` heredoc (both federation imports + `federation({})` plugin + MF-only `build.target`/`modulePreload` settings), `src/module-entry.ts` heredoc (deleted), ASCII banner; `writeWebpackConfig` body drops both MF imports + `ModuleFederationPlugin({})` plugin block. New islands scaffolded via `./gradlew scaffoldIsland -P...` now get a plain Vite + React SPA — no federation coupling layer. Doc sweep (per user's "Pass C scope plus the doc sweep" direction): drops the 24-line `## Why no federation mounts yet` paragraph in `examples/pacific-atoll/atoll-react-ui/README.md`; trims `examples/pacific-atoll/README.md` Layout + Status; replaces the `'Module Federation's federationShared map'` example in `documentation/architecture/fundamentals.md` line 129 with `'a federation runtime's shared-singleton map'`; drops `RemoteMountProps` from `documentation/README.md` "Class / type names" example; updates root `/README.md` project-tree `atoll/` annotation. Comment cleanup in `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` removes Pass-B annotation's `loadIslands` reference. Verification: `./gradlew :build-plugin:assemble` (8s) + `:core:react:atoll:{pnpmInstall, buildReactLib, assemble}` + `:core:react:routing:assemble` + `:examples:pacific-atoll:atoll-react-ui:{clean, pnpmInstall, cleanViteDepsCache, pnpmBuild, buildReact, assemble}` + `:examples:pacific-atoll:atoll-spring-service:assemble` all `BUILD SUCCESSFUL`; greps for `@module-federation` / `RemoteEntry` / `RemoteRegistry` / `RemoteMountProps` / `federationShared` / `loadIslands` return zero hits in code (annotation-comment hits are intentional Pass C markers). Plan's Status § flipped to "All passes (A + B + C) landed". Recommended next steps: vitest suite for `<IslandMount>`+`<IslandMountSandbox>`+`ErrorBoundary`+`ErrorSurface`+`<IslandRegistryBoundary>`+`<AtollIslandsRouter>`+`useIslands`/`useIslandsState`; browser click-through on `:5174`+`:8090`+`:5173`; future architecture-revision session for `documentation/architecture/archipelago-frontend-architecture.md` (federation-titled) + `fundamentals.md` Glossary row + lines 163/175 conceptual federation-history references.



