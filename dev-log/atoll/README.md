# atoll

Shell island: master SPA + BFF + IaC. Records from the early
scaffolding phase through samples planning.

## Chronology (abbreviated)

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

