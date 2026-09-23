# Session 4 — MUI X DataGrid consumer of `POST /api/seashell/page`

## Summary

Session 4 of the five-session
`dev-log/pagination/pagination-end-to-end-plan.md` plan. Lands the
`examples/seashell-island/react-ui` consumer: a hand-rolled
`useSeashellPage` hook around the generated
`SeashellService.postPage`, rendered through
`<PaginatedTable<ShellRow>>` from the new
`core/react/pagination` shared library (Session 3). The
placeholder `<PaginationPanel />` from the pre-Session-3
plumbing is replaced in place (file name unchanged — the
smaller-diff option from
`dev-log/misc/pre-session3-home-page.md`'s "Recommended next
steps" #1).

Decisions made this session (per the user's sign-off on the
plan-mode prompt):

- **Hook shape — option (A).** The library's
  `<PaginatedTable>` is self-contained (controlled grid, owns
  its own `paginationModel` / `sortModel` state — see
  `core/react/pagination/src/PaginatedTable.tsx` lines
  96-107), so the hook is thin: it owns the TanStack
  `useQuery` and exposes `{ data, isLoading, error, refetch }`
  to the consumer. The grid's internal state changes drive
  the re-fires via a `useEffect` that maps the current
  `paginationModel` + `sortModel` to a `PaginationRequest`
  and calls `refetch()`. The plan's described
  `{ paginationModel, sortModel, setPaginationModel, setSortModel }`
  shape would fit if the grid were externally-controlled
  (option B), but the library doesn't expose those props —
  option A is the only shape that works against the library
  as it ships today.
- **Data fetching — option (i).** TanStack `useQuery` keyed
  on `[paginationModel, sortModel]`. The `queryFn` is
  wrapped in `useCallback` so the `useQuery` re-fires on
  key change with a stable `queryFn` reference. No
  `useMutation` (that's `HelloPanel`'s shape — manual
  click-triggered). No `useQuery({ enabled: false, refetch })`
  (Bug 8 + HelloPanel's StrictMode-`isPending` latch). The
  grid owns the state and the `queryKey` change is the
  trigger.
- **`getRowId` — UUID from `SeaShell.id`.** The user opted
  to add a UUID field to `ShellRow` (mapped from
  `SeaShell.id`) and regenerate the OpenAPI spec + the
  generated TS client. Rationale: the forms session
  (deferred; see `pagination-table-skeleton.md`'s
  recommended-next-step list) will need a stable id, and
  building it now means the consumer's `getRowId` is a
  first-class id field rather than a
  `${species}__${discoveredOn}` concat. The wire shape
  gains a new required `id: string` field on `ShellRow`;
  the BFF's JPQL `SELECT new` projection + the Lombok
  `@AllArgsConstructor` get one more argument; the openapi
  generator picks it up; the consumer uses
  `getRowId={(r) => r.id!}`.

**Other decisions kept from the plan:**

- **Workspace dep on `@archipelago/core-react-pagination`**
  via the local in-monorepo flow (the
  `archipelago-architecture-core-react-pagination` npm
  name, same convention as `core/react/form`'s setup).
- **MUI peer deps (`@emotion/react`, `@emotion/styled`)**
  declared in the consumer's `package.json` (per the
  library README lines 124-133).
- **No `vite.config.ts` change.** The existing
  `/api` proxy at lines 51-54 already covers
  `/api/seashell/page`.
- **No `core/react/pagination` change.** The library is
  generator-agnostic by design; the consumer hands it a
  `fetchPage` it built from a hand-rolled `useQuery`
  wrapper.

### Markdown reviewed (in-session)

- `AGENTS.md` (root) — full
- `dev-log/pagination/pagination-end-to-end-plan.md` — Session 4 block
  (lines 307-400) + the verification gate
- `dev-log/misc/pre-session3-home-page.md` — full (for the
  "keep `PaginationPanel.tsx` name" decision)
- `dev-log/pagination/pagination-core-react-pagination.md` — full (for
  the public surface + the `fetchPage` contract)
- `dev-log/pagination/pagination-table-skeleton.md` — recommended next
  step #7 (the deferred `react-ui` consumer)
- `dev-log/misc/bug-8-tanstack-hooks-investigation.md` — full
  (for the `useQuery({ enabled: false })` StrictMode lesson
  + the `useMutation` post-mortem)
- `dev-log/openapi-static-gen/react-openapi-client-pickup.md` — Bug 8 + the
  pointer pattern
- `core/react/pagination/README.md` — full (the public
  surface + peer/runtime version policy)
- `core/react/pagination/src/{PaginatedTable.tsx, adapter.ts, index.ts}`
  — full
- `core/react/pagination/src/test/{adapter.test.ts, PaginatedTable.test.tsx}`
  — full (for the test patterns the new `useSeashellPage`
  tests follow)
- `core/react/pagination/{package.json, build.gradle,
  tsconfig.json, tsconfig.build.json, vitest.config.ts}`
  — full
- `core/react/pagination/dist/{index.d.ts, PaginatedTable.d.ts, adapter.d.ts}`
  — built output (for the public surface to import)
- `core/react/pagination/pnpm-workspace.yaml` — full (for
  the `esbuild` allowlist that the consumer inherits)
- `core/react/{build.gradle, form/package.json}` — full
  (for the workspace dep + cross-island convention)
- `core/spring/pagination/README.md` — full (the
  JPA-agnostic + HTTP-agnostic contract; the consumer
  mirrors it on the read side)
- `examples/seashell-island/README.md` — full
- `examples/seashell-island/react-ui/{package.json, vite.config.ts,
  build.gradle, tsconfig.json, pnpm-workspace.yaml, index.html}`
  — full
- `examples/seashell-island/react-ui/src/{main.tsx, index.ts,
  HomePage.tsx, HelloPanel.tsx, PaginationPanel.tsx}` —
  full
- `examples/seashell-island/react-ui/src/api/client.ts` — full
- `examples/seashell-island/react-ui/src/api/generated/default/{index.ts, default.d.ts, types.gen.ts}`
  — full
- `examples/seashell-island/react-ui/src/api/generated/default/services/{index.ts, hello.gen.ts, seashell.gen.ts}`
  — full
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/{ShellPaginationController.java, ShellRow.java}` — full
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/{SeaShell.java, SeaShellRepository.java}` — full
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/MockDataSeeder.java` — full (for the 10 × 10 seed count)
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/web/{HelloController.java, WebConfig.java, PaginationExceptionHandler.java}` — relevant parts
- `settings.gradle` — full


### READMEs scanned

- `dev-log/` — no `README.md` (governed by `AGENTS.md` §5)
- `examples/seashell-island/react-ui/` — no `README.md`
- `examples/seashell-island/spring-service/` — no `README.md`
- `examples/seashell-island/` — `README.md` (full)
- `core/spring/pagination/` — `README.md` (full)
- `core/spring/jpa/` — `README.md` (pagination section)
- `core/react/` — no `README.md`
- `core/react/pagination/` — `README.md` (full)
- `core/react/form/` — no `README.md`
- `build-plugin/` — no `README.md` (out of scope this
  session)
- `/` (root) — `README.md` (full from prior sessions),
  `AGENTS.md` (full)

### Constraints extracted

- `core/react/pagination` is **generator-agnostic** — the
  library does NOT import from any consumer's generated
  SDK. The consumer supplies the `fetchPage` prop. (See
  `core/react/pagination/README.md` lines 26-68.)
- The four wire types (`PaginationRequest`,
  `PaginationResponse<T>`, `SortBy`, `FilterCriteria`) are
  mirrored verbatim in `core/react/pagination/src/adapter.ts`
  from the generated `types.gen.ts` shape. A future session
  could centralize them in a `core/react/types` package;
  not in scope here.
- The library's public surface is **self-contained**:
  `<PaginatedTable>` owns its own `paginationModel` /
  `sortModel` state and does not expose
  `paginationModel` / `onPaginationModelChange` props
  (see `core/react/pagination/src/PaginatedTable.tsx` lines
  96-107). The Session 4 hook is therefore thin — option
  (A) in the plan-mode prompt.
- TanStack Query v5 + React 18 StrictMode:
  `useQuery({ enabled: false, refetch })` latches
  `isPending: true` on first mount and never resolves
  (`HelloPanel` lesson). `useMutation` is the
  user-triggered-fetch pattern. For grid-driven pagination,
  the right shape is `useQuery` keyed on the state that the
  grid owns.
- `@mui/x-data-grid` v7 is the pinned peer version (the
  library's `package.json` has it at `^7.0.0`).
- `@emotion/react` + `@emotion/styled` are the MUI
  **required** peer deps; the library README
  (`core/react/pagination/README.md` lines 124-133) tells
  consumers to declare them in their own `package.json`.
- Vite dev server's `/api` proxy at lines 51-54 of
  `vite.config.ts` already covers `/api/seashell/page`. No
  proxy change needed.
- The BFF seeds 10 beaches × 10 shells = 100 shells
  (`MockDataSeeder.java` lines 53-60). The grid will show
  `totalCount === 100` on the first page.


## Recommended next steps

- **Session 5** per the plan: update
  `examples/seashell-island/README.md` Status + "What this
  example demonstrates" sections to mark the pagination
  endpoint + grid adapter + consumer as fully shipped;
  cross-reference this dev-log from
  `pagination-table-skeleton.md`'s recommended-next-step
  list and from `react-openapi-client-pickup.md`'s
  Session 4 pointer.
- **Optional fed-module load that imports
  `<PaginatedTable>` from `@archipelago/core-react-pagination`
  and provides its own `fetchPage`** — confirms the
  library's no-generated-client contract (plan's
  Session 5 "is the lib reusable?" check). Not a happy-
  path requirement; mentioned here for Session 5.
- **Switching the consumer from the hand-rolled
  `useQuery` wrapper to the generated
  `useGetPage` / `getPageOptions` / `getPageQueryKey`
  hooks** — deferred until upstream Hey API ships a
  working TanStack plugin (Bug 8, plan lines 485-489).
  This session's `useSeashellPage` is the hand-rolled
  workaround.
- **Dynamic `FilterCriteria` wiring on the BFF** — the
  repository accepts the field today but the SQL is
  `WHERE 1=1`. A future session wires
  `JpaSpecificationExecutor<SeaShell>` + `Specification`
  build. The Session 2 IT asserts the empty-wiring path
  doesn't break the query.
- **Forms session** — the `ShellRow.id` field added this
  session is the first-class id the form session will
  use for row selection, optimistic-update keys, and
  the eventual `@archipelago/core-react/form` integration
  on the read-edit-update loop.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellRow.java` | 2026-08-23 13:30 | Session 4. Added `UUID id` as the first field of the `ShellRow` DTO. The Lombok `@AllArgsConstructor` now takes 6 args; the JPQL `SELECT new` projection in `SeaShellRepository.findPage` is updated to match. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-23 13:30 | Session 4. Updated the JPQL `SELECT new` argument list to prepend `s.id`. Matches the new `ShellRow` constructor order. |
| `examples/seashell-island/spring-service/build/openapi/openapi.json` | 2026-08-23 13:35 | Session 4. Regenerated by `./gradlew :examples:seashell-island:spring-service:generateOpenApi`. The `ShellRow` schema gains a top-level `id: string` (UUID format) field. The `PostPageResponse` shape and the operation id are unchanged. |
| `examples/seashell-island/spring-service/build/openapi/openapi.yaml` | 2026-08-23 13:35 | Session 4. Regenerated alongside the JSON. Same change. |
| `examples/seashell-island/react-ui/package.json` | 2026-08-23 13:40 | Session 4. Added `@emotion/react ^11.11.4` and `@emotion/styled ^11.11.5` (MUI peer deps), `@mui/x-data-grid ^7.0.0` (declared explicitly even though the library hoists it; defensive), and the workspace dep on `@archipelago/core-react-pagination` at the library's `*` version pin (matches the in-monorepo `core/react/form` convention; the eventual published `^0.0.1-main-SNAPSHOT` pin is the GitHub-Packages path and is documented but not used here). |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-08-23 13:45 | Session 4. New. The `useSeashellPage()` hook (TanStack `useQuery` keyed on the grid's `paginationModel` + `sortModel`) and the `<PaginationTableDemo />` component that renders `<PaginatedTable<ShellRow>>` from `core/react/pagination`. Five columns (`beach`, `species`, `color`, `size`, `discoveredOn`). `getRowId={(r) => r.id!}` uses the new UUID. The grid's loading + error states are surfaced. |
| `examples/seashell-island/react-ui/src/PaginationPanel.tsx` | 2026-08-23 13:50 | Session 4. Replaced the placeholder body (heading + paragraph + bullet list) with a thin re-export of `<PaginationTableDemo />` from `PaginationTableDemo.tsx`. The file name is kept (per `pre-session3-home-page.md` "Recommended next steps" option 1 — the smaller-diff path). The `HomePage` import is unchanged. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-08-23 13:55 | Session 4. Added `export { PaginationTableDemo } from './PaginationTableDemo'` to the existing re-export block. The `PaginationPanel` export stays (for the `HomePage` route that mounts it). |
| `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts` | 2026-08-23 14:00 | Session 4. Regenerated by `./gradlew :examples:seashell-island:react-ui:generateTsClient`. The `ShellRow` type gains a leading `id: string` field. `PaginationResponseShellRow` is unchanged (it references `ShellRow` by name). |
| `examples/seashell-island/react-ui/src/api/generated/default/default.d.ts` | 2026-08-23 14:00 | Session 4. Regenerated. The `ShellRow` schema in `components.schemas.ShellRow` gains `id: string`. |
| `examples/seashell-island/react-ui/src/api/generated/default/services/seashell.gen.ts` | 2026-08-23 14:00 | Session 4. Regenerated. The `SeashellService.postPage` method is unchanged in shape (request body `PaginationRequest`, response `PaginationResponseShellRow`); the response type now includes the new `id` field. |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-23 14:10 | Session 4. Appended the Session 4 summary + the change-log rows for the files this session touched. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-23 14:10 | Session 4. Marked "Recommended next step" #7 (the `examples/seashell-island/react-ui` consumer) as SHIPPED with a pointer to this dev-log file. |
| `dev-log/openapi-static-gen/react-openapi-client-pickup.md` | 2026-08-23 14:10 | Session 4. Appended a pointer entry referencing this dev-log file. Matches the pattern Session 3 used for the same pointer. |
| `dev-log/pagination/pagination-consumer-react-ui.md` | 2026-08-23 14:15 | Session 4. This file. The per-session dev-log per `AGENTS.md` §5. |

- **Federation singleton for `@mui/x-data-grid`** (the
  deferred-step 7 from `pagination-table-skeleton.md`)
  is still pending. The library's `core/react/pagination`
  README has it on the "Out of scope" list. Not in scope
  for this session.

