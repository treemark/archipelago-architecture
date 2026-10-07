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
