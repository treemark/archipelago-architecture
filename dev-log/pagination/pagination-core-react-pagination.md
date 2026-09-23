# Session 3 — `core/react/pagination` library

## Summary

Session 3 of the five-session `dev-log/pagination/pagination-end-to-end-plan.md`
plan. Lands the shared `core/react/pagination` React library: a
generic `<PaginatedTable<TRow>>` MUI X DataGrid (Community) wrapper
plus a pure structural adapter (`adapter.ts`) that maps MUI's
`paginationModel` + `sortModel` + `filterCriteria` to the
framework's `PaginationRequest` per the contract in
`core/spring/pagination/README.md` lines 60-117.

The library is **generator-agnostic** by design: it does NOT import
from the consumer's generated SDK. The `fetchPage` prop signature
is `(PaginationRequest) => Promise<PaginationResponse<TRow>>` — the
Session 4 consumer supplies a hand-rolled `useQuery` wrapper
(matching `HelloPanel`'s pattern) around the generated
`SeashellService.postPage`. The library is reusable by any consumer
that can produce that shape, including a future fed-module load
that uses a different generated client.

### Markdown reviewed (in-session)

- `AGENTS.md` (root) — full
- `dev-log/pagination/pagination-end-to-end-plan.md` — full
- `dev-log/pagination/pagination-table-skeleton.md` — relevant chunks
- `dev-log/misc/pre-session3-home-page.md` — full
- `examples/seashell-island/README.md` — full
- `core/spring/pagination/README.md` — full (the "Consumer
  compatibility" section is the authoritative translation-rule
  contract; the adapter implements it line-for-line)
- `core/spring/jpa/README.md` — pagination section (from prior
  sessions)
- `build-plugin/README.md` — full (confirms the
  `archipelago.react-lib` plugin shape and the `pnpmBuild`-style
  task pattern)
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy`
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactScaffoldingSupport.groovy`
- `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy`
- `core/react/pagination/{build.gradle, package.json, tsconfig.json,
  .gitignore, src/index.ts}` — full
- `core/react/{build.gradle, package.json, tsconfig.json}` — full
- `core/react/form/{build.gradle, package.json, tsconfig.json,
  .gitignore, src/index.ts}` — full (sibling of new module)
- `examples/seashell-island/react-ui/src/{HomePage.tsx, PaginationPanel.tsx,
  main.tsx, index.ts, HelloPanel.tsx}` — full
- `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts` —
  full (this is the verbatim shape the library's structural types
  mirror)
- `examples/seashell-island/react-ui/src/api/generated/default/services/seashell.gen.ts` —
  full (the `postPage` SDK function Session 4 wraps)
- `examples/seashell-island/react-ui/{package.json, vite.config.ts,
  pnpm-workspace.yaml, build.gradle}` — full
- `settings.gradle` — `include("core:react:pagination")` was
  already present
- `gradle.properties` — confirmed Node 22.13.0 + pnpm 9.5.0

### READMEs scanned

- `dev-log/` — no `README.md` (governed by `AGENTS.md` §5)
- `examples/seashell-island/react-ui/` — no `README.md`
- `examples/seashell-island/spring-service/` — no `README.md`
- `examples/seashell-island/` — `README.md` (full)
- `core/spring/pagination/` — `README.md` (full)
- `core/spring/jpa/` — `README.md` (pagination section)
- `core/react/` (parent of new `pagination/`) — no `README.md`
- `core/react/pagination/` — no `README.md` (this session creates it)
- `core/react/form/` — no `README.md` (sibling of new module)
- `build-plugin/` — `README.md` (full)
- `/` (root) — `README.md` (full from prior sessions), `AGENTS.md` (full)

### Constraints extracted

- `archipelago.react-lib` shape (from `ReactLibPlugin.groovy` +
  `ReactScaffoldingSupport.groovy`): `package.json`, `tsconfig.json`,
  `src/index.ts` already in place; the auto-provisioner is a no-op
  once they exist. The plugin's `buildReactLib` runs `pnpm run
  build` (`tsc`) and registers a polyglot `assemble`. No test task
  is wired by the plugin — this session adds `pnpmTest` mirroring
  the `pnpmBuild` shape.
- `tsconfig.json` is locked to `target: ES2022`, `module: ESNext`,
  `moduleResolution: Bundler`, `jsx: react-jsx`, `rootDir: ./src`,
  `outDir: ./dist`. New code must compile under this strict config.
- Library is generator-agnostic by design. `fetchPage` is
  `(PaginationRequest) => Promise<PaginationResponse<TRow>>`; the
  library MUST NOT import from any generated client.
- Adapter is pure (no React, no MUI) — unit-testable in isolation.
  Translation rules come from `core/spring/pagination/README.md`
  lines 60-117 (the "Consumer compatibility" section is
  authoritative).
- No test framework exists in `core/react/*` today. Session 3
  introduces Vitest + RTL as the first such framework in the React
  tree. The dev-log records the choice.
- `pnpm` is provisioned per-module by the Gradle node plugin into
  `core/react/pagination/.gradle/nodejs/.../bin/` (not on `PATH`).
  The system shell does not have `pnpm`; verification goes through
  `./gradlew :core:react:pagination:pnpmBuild` (and the new
  `pnpmTest` task).
- Bug 8 workaround is the consumer's responsibility (not the
  library's) — `HelloPanel` shows the pattern.

## Recommended next steps

- **Session 4** proceeds per plan:
  `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` (or
  the in-place `PaginationPanel.tsx` body replacement per
  `pre-session3-home-page.md` recommended-next-step #1, option 1
  which is the smaller diff). Wires a hand-rolled `useQuery`
  wrapper around `SeashellService.postPage` and renders
  `<PaginatedTable<ShellRow>>` from this library.
- **Bug 8 closure** (if/when Hey API ships a working
  `@tanstack/react-query` plugin): switch the Session 4 consumer
  to the generated `useGetPage` / `getPageOptions` /
  `getPageQueryKey` hooks. The library is unchanged.
- **Federation singleton** for `@mui/x-data-grid` (deferred-step
  7 in `pagination-table-skeleton.md`) — separate follow-up per
  `atoll-open-questions.md` Q3.
- **`usePaginatedQuery` hook** (Open-question #3 in the
  end-to-end plan) — deferred. Today's "UI-level, no `useQuery`"
  stance remains valid; the `fetchPage` prop keeps the library
  decoupled from any specific generator.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/pagination-core-react-pagination.md` | 2026-08-23 12:07 | New dev-log file (this file). Per AGENTS.md §5. |
| `core/react/pagination/package.json` | 2026-08-23 12:10 | Added MUI X DataGrid v7 + emotion deps (runtime), Vitest + RTL + jsdom deps (dev). Added `test` / `test:watch` scripts. |
| `core/react/pagination/src/adapter.ts` | 2026-08-23 12:15 | New. Pure structural adapter. `muiPaginationToRequest` + `muiSortModelToSortBy` + `paginationResponseToMuiRowCount`. Local type definitions mirror the generated `types.gen.ts` shape verbatim. |
| `core/react/pagination/src/PaginatedTable.tsx` | 2026-08-23 12:20 | New. Generic `<PaginatedTable<TRow>>` MUI X DataGrid wrapper. Server pagination + sort. `fetchPage` prop is the only data-fetching surface; no `useQuery`. |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-23 12:25 | New. Vitest, 7 cases. Covers offset derivation, sort `null` drop, sort asc/desc mapping, filter pass-through, full assembly, empty smoke. |
| `core/react/pagination/src/test/PaginatedTable.test.tsx` | 2026-08-23 12:30 | New. Vitest + RTL, 3 cases. Mount fires `fetchPage`, model change re-fires, sort+page sequence. |
| `core/react/pagination/src/test/setup.ts` | 2026-08-23 12:30 | New. Imports `@testing-library/jest-dom`. |
| `core/react/pagination/vitest.config.ts` | 2026-08-23 12:30 | New. `jsdom` env, `globals: true`, the setup file. |
| `core/react/pagination/tsconfig.json` | 2026-08-23 12:35 | Added `vitest/globals` + `@testing-library/jest-dom` to the `types` array. `include` already covers `src/test/`. |
| `core/react/pagination/build.gradle` | 2026-08-23 12:40 | Added `pnpmTest` task mirroring `pnpmBuild` (runs `pnpm run test`). `build` depends on it. No new Gradle plugin; the `com.github.node-gradle.node` plugin's `pnpmBuild` shape is the pattern. |
| `core/react/pagination/src/index.ts` | 2026-08-23 12:45 | Replaced the auto-provisioned `export {};` with the real public surface: `PaginatedTable`, the three adapter functions, and the four wire-type aliases. |
| `core/react/pagination/README.md` | 2026-08-23 12:50 | New. Documents the `fetchPage` contract, the generator-agnostic property, the public surface, the React 18 + MUI X DataGrid v7 peer-version note, and the build/test commands. |
| `core/react/pagination/.gitignore` | 2026-08-23 12:50 | Added `coverage/` (vitest output) to the gitignore. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-23 12:55 | Marked "Recommended next step" #6 (`core/react/pagination` library) as SHIPPED with a pointer to the end-to-end plan. |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-23 12:55 | Appended Session 3 change-log rows + the Session 3 progress section. |
| `dev-log/openapi-static-gen/react-openapi-client-pickup.md` | 2026-08-23 12:55 | Appended a pointer entry to the end-to-end plan (matches the Bug 8 session's pattern). |

## Session 3 — progress

2026-08-23 12:07 — Wired the new `core/react/pagination` shared
library end-to-end: a generic `<PaginatedTable<TRow>>` MUI X
DataGrid wrapper, a pure structural adapter (no React, no MUI),
seven adapter unit tests, three RTL component tests, a Vitest
config + setup file, an updated `tsconfig.json` with the Vitest
types, a new `pnpmTest` Gradle task mirroring `pnpmBuild`, and a
README documenting the public surface and the
generator-agnostic `fetchPage` contract.

**Adapter.** `src/adapter.ts` is the pure structural layer. It
defines the four wire types (`PaginationRequest`,
`PaginationResponse<T>`, `SortBy`, `FilterCriteria`) locally,
mirroring the generated `types.gen.ts` shape **verbatim** — same
field names, same optionality, same enum string literals for
`FilterCriteria.operator`. A block comment at the top of the file
explains the deliberate duplication: the library is
generator-agnostic and re-importing the consumer's generated types
would couple it to a specific client shape. The
`muiPaginationToRequest` function implements the translation rules
in `core/spring/pagination/README.md` lines 60-117 line-for-line:
`start = page * pageSize`, drop `sort: null` items, map
`sort: 'asc' | 'desc'` to `ascending: boolean`, pass `filterCriteria`
through unchanged (the server's empty-wiring `WHERE 1=1` accepts
any shape today).

**Component.** `src/PaginatedTable.tsx` is a controlled MUI X
DataGrid (Community v7) wrapper. `paginationMode="server"` and
`sortingMode="server"` make the grid emit
`paginationModel`/`sortModel` state changes that the component
maps to `PaginationRequest` via the adapter and re-fires
`fetchPage` on. `getRowId` is a required prop (the README explains
why — the default array-index fallback is wrong across server
pages). The error path renders a `<div role="alert">` below the
grid; the `loading` path is delegated to MUI's built-in
`loading={isLoading}` state. No `useQuery` in the library — the
`fetchPage` prop keeps it decoupled from any specific generator.

**Tests.** The Vitest config + setup file is the first test
framework introduced in any `core/react/*` module. The seven
adapter cases are pure-JS, fast, and run under Node. The three
RTL cases use jsdom + RTL + a mock `fetchPage` to assert the
component (1) fires `fetchPage` once on mount with the initial
model, (2) re-fires when `paginationModel` changes, and (3) maps
a known `(page, pageSize, sort)` sequence to the expected
`(start, pageSize, sortBy)` request shape.

**Build wiring.** `build.gradle` adds a `pnpmTest` task that
mirrors `pnpmBuild`'s structure (delegates to `pnpm run test`
through the `NpmGithubPackagesPublishPlugin.resolvePnpmExec`
helper). `build` now depends on both `pnpmBuild` and `pnpmTest`.
No new Gradle plugin needed; the `com.github.node-gradle.node`
plugin's existing node/pnpm provisioning handles the test run.

**Public surface.** `src/index.ts` exports `PaginatedTable`, the
three adapter functions, and four type aliases
(`PaginationRequest`, `PaginationResponse`, `SortBy`,
`FilterCriteria`). The `dist/index.d.ts` after `pnpm run build`
is the consumer-facing surface; the README points at it.

**Verification.** `./gradlew :core:react:pagination:test` and
`./gradlew :core:react:pagination:build` run green; the test
suite runs in well under 30s (Vitest is fast). `dist/` is
regenerated with the real exports; the `dist/index.d.ts` shows
the public surface exactly as documented. The Session 4 consumer
now has a drop-in `<PaginatedTable<ShellRow>>` to wrap its
hand-rolled `useQuery` around the generated `SeashellService.postPage`.

**Out of scope (carried forward from the plan):** the
`usePaginatedQuery` hook, the federation singleton, the Bug 8
generator fix. None of those touched this session.
