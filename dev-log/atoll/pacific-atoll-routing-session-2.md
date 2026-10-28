# Pacific-atoll routing — Session 2 (Executed 2026-10-07)

## Summary

Session 2 of
[`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md)
lands the `core/react/routing/` library — the framework-level
horizontal-concern home for the router-integration type
contracts. The library is **types-only** by design: it ships
`RouteEntry` / `RouteRegistry` / `NavItem` / `NavDescriptor` and
nothing more. The plan's "Open questions" section defers the
implementation move (a default `<RoutingShell />`, a
`<BrowserRouter>` mount, an `<Outlet />` wrapper) until a
second atoll appears; pacific-atoll is the only consumer today,
and one consumer doesn't justify an implementation in `core/`.

The library is the third sibling of `core/react/form/` and
`core/react/pagination/`. It mirrors their Gradle + pnpm
wiring exactly (the `archipelago.react-lib` plugin, the
`pnpmInstall { ignoreExitValue = true }` workaround, the
`pnpmExecProvider` closure, the `pnpmTest` + `test` alias
task wiring). The `package.json` `test` script is a
placeholder echo (no Vitest suite today; the
implementation-move future revision adds one).

The acceptance criterion (the routing library builds; the
type contracts are exported; the README documents the
contract) is met. All three of `assemble`, `buildReactLib`,
and `pnpmTest` pass. Sibling `:core:react:form`,
`:core:react:pagination`, and `:examples:pacific-atoll:*`
all still pass — no regression.

The dependency on routing chrome that the
auth-on-the-shell session needs is now in place. Session 3
(pacific-atoll consumes `core/react/routing` +
`core/react/atoll/`) is unblocked for the `RouteEntry`-typed
route table + the `BrowserRouter` mount; Session 4 (mount
seashell-island) is still gated on Session B of the prior
chain landing.

## What landed

### Files created (under `core/react/routing/`)

| File | Purpose |
|------|---------|
| `build.gradle` | `id 'archipelago.react-lib'`. Mirrors `core/react/form/build.gradle`'s pnpm wiring (`pnpmInstall { ignoreExitValue = true }`, `pnpmExecProvider`, `pnpmTest` + `test` alias). No Gradle deps (the runtime deps are in `package.json`). |
| `package.json` | Named `archipelago-architecture-core-react-routing` (the `form` / `pagination` npm-naming convention). `react@^18.2.0` / `react-dom@^18.2.0` deps; `react-router-dom@^6.26.0` dep + peer. `scripts.build: tsc --noEmit`; `scripts.test: echo 'no tests yet'` placeholder. `tsconfig.json` resolution: `Bundler`; `main` + `types`: `./src/index.ts`. |
| `tsconfig.json` | `target: ES2022`, `module: ESNext`, `jsx: react-jsx`, `strict: true`. Mirrors the sibling-lib tsconfig; no `vitest/globals` types (no tests). |
| `pnpm-workspace.yaml` | `onlyBuiltDependencies: [esbuild]` allow-list (pnpm 9.5's `[ERR_PNPM_IGNORED_BUILDS]` workaround). Same rationale as `core/react/form/pnpm-workspace.yaml`. |
| `.gitignore` | `node_modules` + `dist`. No `coverage` (no tests); no generated-client block (no SDK consumer). |
| `README.md` | Documents: purpose (framework-level horizontal concern), why types-only (open-question deferral), public surface (the four exported types), peer / runtime version policy (React 18.2, react-router-dom 6.26), build commands, see-also links. |
| `src/types.ts` | The type contracts: `RouteEntry` (one row of the host's route table), `RouteRegistry` (the table alias), `NavItem` (one top-bar nav entry), `NavDescriptor` (the nav table alias). All router-library-agnostic at the type level (`element: ComponentType` from `react`, not from `react-router-dom`). |
| `src/index.ts` | The public surface: re-exports the four types from `./types`. No runtime exports (types-only library). |

### Files modified

- `settings.gradle` — added `include("core:react:routing")` next to the existing `core:react:form` / `core:react:pagination` includes (line 25).
- `examples/pacific-atoll/README.md` — flipped the Session 2 line in the status sub-list to "landed"; updated the conventions section to reference the new `core/react/routing/` library and explain that the still-pending `core/react/atoll/` library is the one Session 6 introduces.
- `examples/pacific-atoll/atoll-react-ui/README.md` — flipped the Session 1+2 status block; updated the "Why no federation chrome yet" section to clarify that routing chrome is now landed and that Sessions 3-6 add the federation chrome.
- `dev-log/atoll/README.md` — appended a Session 2 chronology entry parallel to the Session 1 entry.
- `dev-log/atoll/pacific-atoll-example.md` — appended five Session 2 change-log rows (library files, `settings.gradle` include, session-of-record, `dev-log/atoll/README.md` update, this entry).

## Acceptance

- ✅ `./gradlew :core:react:routing:buildReactLib` passes.
- ✅ `./gradlew :core:react:routing:assemble` passes.
- ✅ `./gradlew :core:react:routing:pnpmTest` passes (echo placeholder).
- ✅ `RouteEntry` + `RouteRegistry` + `NavItem` + `NavDescriptor` are exported from the package (verifiable by `cat core/react/routing/src/index.ts`).
- ✅ `core/react/routing/README.md` documents the type-level contract.
- ✅ No regression: `:core:react:form:buildReactLib`, `:core:react:pagination:buildReactLib`, `:examples:pacific-atoll:atoll-react-ui:assemble`, `:examples:pacific-atoll:atoll-spring-service:assemble` all still pass.
- ✅ Sibling tasks' `:build` ambiguity (Gradle name-clash with `buildEnvironment`) is pre-existing on every `archipelago.react-lib` consumer; not a Session 2 regression.

## Key design decisions

- **Types-only library, no implementation.** The plan's round-4
  clarification was explicit: "Today (round-4) keeps the
  implementation in pacific-atoll until a second atoll
  appears." This session lands the type-level contracts; the
  `<BrowserRouter>` mount, the `<RoutingShell />` wrapper, and
  the `<Outlet />` / `<NavLink />` consumer patterns are
  pacific-atoll's concretions (Session 3).
- **Router-library-agnostic at the type level.** The
  `RouteEntry.element: ComponentType` contract is sourced from
  `react`, not from `react-router-dom`. A consumer that swaps
  `react-router-dom` for `@tanstack/react-router` keeps the
  same `RouteEntry` shape. The `react-router-dom` dep is in
  the consumer's `package.json` (the host needs to mount a
  `<BrowserRouter>` at runtime) but the type contracts don't
  import from it.
- **`NavDescriptor` as a separate type from `RouteRegistry`.**
  A route may have a `label` (and appear in the nav) without a
  `NavDescriptor` entry (e.g. a 404 page), and a `NavItem` may
  point at a route that doesn't appear in `RouteRegistry`
  (e.g. an external link). The two are independent.
- **Empty `test` script placeholder.** Adding
  `"test": "echo '...'"` keeps the `pnpmTest` task wiring
  consistent with `core/react/form` and `core/react/pagination`
  (which both have a `vitest` suite behind the same wiring). A
  future revision that adds a default `<RoutingShell />`
  implementation can drop a Vitest suite in without
  re-architecting the Gradle plumbing.

## Recommended next steps

- **Session 3 — Pacific-atoll consumes `core/react/routing/` + `core/react/atoll/`** (the SPA concretion).
  - `examples/pacific-atoll/atoll-react-ui/package.json` gains a `link:` reference to `core/react/routing/`.
  - `src/main.tsx` wraps the mount in `<BrowserRouter>` + `<ShellFrame>`.
  - `src/shell/RouteRegistry.tsx` exports a concrete `RouteRegistry` typed against the framework's `RouteRegistry` alias.
  - Empty chrome (no federation mounts yet) — Session 4 adds seashell-island.
  - **Prerequisites for Session 3** that are still open: Session 6 (`core/react/atoll/` lands), since Session 3 also imports federation chrome from it.

- **Future revision of `core/react/routing/`** (deferred per the plan's "Open questions" §"library vs implementation" bullet):
  - Move the default `<RoutingShell />` implementation up from pacific-atoll.
  - Land a default `<Outlet />` / `<NavLink />` pattern library.
  - Add a Vitest suite for the implementation.
  - When? When a second atoll appears.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan this session implements Follow-up Session 2 of. §"Follow-up session 2" lines 253-273 are the canonical spec; §"Open questions" lines 856-863 are the implementation-deferral rationale.
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](atoll-fundamentals-revisited.md) §"The router contract" — the canonical router contract (`react-router-dom` v6, `BrowserRouter` + `Routes` + `Route` + `Outlet` + `NavLink`).
- [`dev-log/atoll/atoll-host-shell-mvp-plan.md`](atoll-host-shell-mvp-plan.md) lines 210-235 — the `RouteEntry` design, adopted by the master plan and mirrored verbatim in this lib's `src/types.ts`.
- [`core/react/routing/README.md`](../../../../core/react/routing/README.md) — the library's own README; documents the public surface and the types-only rationale.
- [`dev-log/atoll/pacific-atoll-skeleton-session-1.md`](pacific-atoll-skeleton-session-1.md) — Session 1's record, the predecessor session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/routing/build.gradle` | 2026-10-07 14:36 | New: `id 'archipelago.react-lib'`; mirrors `core/react/form/build.gradle`'s pnpm wiring. |
| `core/react/routing/package.json` | 2026-10-07 14:36 | New: `archipelago-architecture-core-react-routing`; `react` / `react-dom` / `react-router-dom@^6.26.0`; `tsc --noEmit` build script; echo test placeholder. |
| `core/react/routing/tsconfig.json` | 2026-10-07 14:36 | New: ES2022 / ESNext / Bundler / `react-jsx` / strict; no vitest types (no tests). |
| `core/react/routing/pnpm-workspace.yaml` | 2026-10-07 14:36 | New: `onlyBuiltDependencies: [esbuild]` allow-list. |
| `core/react/routing/.gitignore` | 2026-10-07 14:36 | New: `node_modules`, `dist`. |
| `core/react/routing/README.md` | 2026-10-07 14:37 | New: documents the public surface, the types-only rationale, the peer-dep version policy, the build commands, and the see-also links. |
| `core/react/routing/src/types.ts` | 2026-10-07 14:36 | New: `RouteEntry` / `RouteRegistry` / `NavItem` / `NavDescriptor` type contracts. Router-library-agnostic at the type level. |
| `core/react/routing/src/index.ts` | 2026-10-07 14:36 | New: public surface — re-exports the four types from `./types`. |
| `settings.gradle` | 2026-10-07 14:40 | Add `include("core:react:routing")` next to `core:react:form` / `core:react:pagination`. |
| `examples/pacific-atoll/README.md` | 2026-10-07 14:40 | Status block: flip Session 2 to "landed"; conventions: clarify the still-pending `core/react/atoll/` vs the landed `core/react/routing/`. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-07 14:40 | Status block: Session 1+2; clarify routing chrome is in `core/react/routing/`, federation chrome is still pending Sessions 3-6. |
| `dev-log/atoll/README.md` | 2026-10-07 14:40 | Append Session 2 chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:40 | Append Session 2 change-log rows. |
| `dev-log/atoll/pacific-atoll-routing-session-2.md` | 2026-10-07 14:40 | New: this file — session-of-record for the routing-library land. Markdown-only. |