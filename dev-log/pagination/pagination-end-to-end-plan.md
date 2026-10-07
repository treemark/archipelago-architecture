# Pagination end-to-end plan — paginated table (BFF + MUI X DataGrid)

## Summary

Five-session plan to take the deferred work in
`dev-log/pagination/pagination-table-skeleton.md` (items 2-7) all the way
through to a working consumer: a BFF endpoint built on the
existing `ShellPaginationController` + `core/spring/pagination`
contract, a JPA `findPage` query, a `MockMvc` IT against the
Testcontainers Postgres, a new shared `core/react/pagination`
library that wraps MUI X DataGrid, and a consumer page in
`examples/seashell-island/react-ui` that calls the BFF through the
generated SDK.

The plan assumes TanStack Query stays in `openapi-ts.config.ts`
for now; the consumer uses a hand-rolled `useQuery` wrapper
(matching `HelloPanel`'s pattern) until upstream Hey API ships
a working release. **If Hey API's v0.66 → v0.99 line keeps
introducing blocking bugs, we will revisit the choice of
generator entirely** (Orval, Kubb, or `openapi-fetch` +
`openapi-react-query` are the documented alternatives in
`dev-log/openapi-static-gen/react-openapi-client-pickup.md`).

## Scope

- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/{shell,domain}/` — BFF controller body + repository query
- `examples/seashell-island/spring-service/src/test/java/.../shell/` — controller IT
- `core/react/pagination/` — new shared library (the grid wrapper + adapter)
- `examples/seashell-island/react-ui/src/` — consumer page
- `dev-log/` — pointer entries + Bug 8 update if needed
- `settings.gradle` — include the new `core:react:pagination` module

## Markdown reviewed

- `AGENTS.md` (root) — full
- `README.md` (root) — full
- `examples/seashell-island/README.md` — full
- `core/spring/pagination/README.md` — full
- `core/spring/jpa/README.md` — pagination section (from prior search; lines 95-115)
- `dev-log/pagination/pagination-table-skeleton.md` — full
- `dev-log/pagination/pagination-local-postgres.md` — full
- `dev-log/openapi-static-gen/react-openapi-client-pickup.md` — lines 1-641
- `dev-log/misc/bug-8-tanstack-hooks-investigation.md` — full
- `examples/seashell-island/react-ui/src/{HelloPanel,main,index}.ts` — read this session
- `examples/seashell-island/react-ui/{openapi-ts.config.ts, package.json}` — read this session
- `examples/seashell-island/react-ui/src/api/generated/{types.gen.ts, sdk.gen.ts}` — read this session
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/PaginationExampleApplication.java` — read this session (seed data confirmed)
- `core/spring/pagination/src/main/java/com/archipelago/core/pagination/{model/*, mapper/PaginationMapper.java}` — read this session
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java` — read this session
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/{shell/ShellPaginationController.java, shell/ShellRow.java, domain/SeaShellRepository.java, domain/SeaShell.java, web/HelloController.java}` — read this session

## READMEs scanned

- `dev-log/` — no `README.md` (uses per-session files; `AGENTS.md` §5 is the governing doc)
- `examples/seashell-island/react-ui/` — no `README.md`
- `examples/seashell-island/spring-service/` — no `README.md`
- `examples/seashell-island/` — `README.md` (full)
- `core/spring/pagination/` — `README.md` (full)
- `core/spring/jpa/` — `README.md` (pagination section in scope)
- `core/spring/` (parent of `pagination/`, `jpa/`) — to be confirmed in Session 3 when wiring the new `core/react/pagination` module's parent
- `core/react/` (parent of new `pagination/`) — to be confirmed in Session 3
- `build-plugin/` — no `README.md` read this session (not in scope)
- `/` (root) — `README.md` (full), `AGENTS.md` (full)

## Constraints extracted

- `core/spring/pagination` — JPA-agnostic by design. Mapper
  returns Spring Data `Pageable` / consumes `List + totalCount`.
  Never imports `jakarta.persistence` or
  `org.springframework.data.domain.Page`.
- `core/spring/jpa` — provides `JpaPaginationMapper.toResponse(Page)`
  for the `Page<T>` → `PaginationResponse<T>` adaptation. Lives
  here (not in the pagination lib) precisely to keep the
  pagination lib JPA-agnostic.
- `archipelago.react-lib` / `archipelago.react-container` plugin
  shape — new `core/react/pagination` library mirrors this
  shape (Groovy plugin in `build-plugin/`, Vite/TS sources,
  workspace dep on the consumer side).
- `archipelago.react-openapi-client` — provisions
  `openapi-ts.config.ts`, `package.json`, and the
  `generateReactApiClient` task. No plugin-side changes are
  required for this plan; the existing configuration already
  emits the SDK we need.
- Examples are not deployed, only integration-tested. The IT
  is the "production-shaped" verification path.
- Bug 8 (see `dev-log/misc/bug-8-tanstack-hooks-investigation.md`)
  — Finding 2 fires on `PaginationRequest`'s `start` field.
  Not in scope to fix upstream here. The plan accommodates
  by hand-rolling `useQuery` wrappers in the consumer (same
  pattern as `HelloPanel`). The upstream bug report is filed
  as part of Session 1.

## Decisions (this plan)

1. **`POST` + `@RequestBody` from the start.** The on-disk
   `@GetMapping` on `/api/seashell` is replaced by
   `@PostMapping("/api/seashell/page")` + `@RequestBody
   PaginationRequest`. `filterCriteria` arrays ship as JSON
   cleanly. Matches the dev-log's deferred plan
   (`pagination-table-skeleton.md` deferred-step 3).
2. **MUI X DataGrid (Community).** Server-pagination / sort /
   filter is a one-line config (`paginationMode="server"`,
   `sortingMode="server"`, `rowCount` from the response).
   Free tier covers everything we need; Enterprise features
   (grouping, aggregation, tree data) are out of scope.
3. **Seed data already in `PaginationExampleApplication.initData()`.**
   10 beaches × 10 shells = 100 rows. No new Flyway migration.
   The IT re-uses this seed path.
4. **TanStack Query stays in `openapi-ts.config.ts`.** The
   consumer uses a hand-rolled `useQuery` wrapper around the
   generated SDK function (mirrors `HelloPanel`'s pattern).
   This is the Bug 8 workaround. When upstream ships a
   working release, the consumer swap is a one-file change.
   The upstream bug report (findings 1, 2, 3 from the Bug 8
   dev-log) is filed as part of Session 1.
5. **No new `@tanstack/react-query` runtime dep.** The
   `@tanstack/react-query ^5.59.0` already in
   `examples/seashell-island/react-ui/package.json` is used at
   runtime by the consumer's hand-rolled `useQuery` path.
6. **Generator is `@hey-api/openapi-ts` for now.** This plan
   assumes the Bug 8 workaround is sufficient. **If Hey API
   keeps introducing blocking bugs in the v0.66 → v0.99 line,
   the next session should evaluate Orval or Kubb as a
   replacement** (see the candidate matrix in
   `dev-log/openapi-static-gen/react-openapi-client-pickup.md` lines 24-32).
   That is a Session-N evaluation, not a Session 1 action.

## Planned changes — by session

### Session 1 — BFF controller body + repository query

**Scope:** `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/{shell,domain}/`

**Markdown reviewed in-session:** `examples/seashell-island/README.md`,
`core/spring/pagination/README.md`,
`dev-log/pagination/pagination-table-skeleton.md` (deferred-steps 2-3).

**Changes:**

- `examples/seashell-island/.../shell/ShellPaginationController.java` —
  switch to `@PostMapping("/api/seashell/page")` +
  `@RequestBody PaginationRequest`, add Springdoc `@Operation`
  and `@Tag` annotations (mirroring `HelloController`'s style).
  Replace the `return null;` body with the real call:
  ```java
  Pageable pageable = PaginationMapper.toPageable(request);
  Page<ShellRow> page = seaShellRepository.findPage(pageable);
  return JpaPaginationMapper.toResponse(page);
  ```
- `examples/seashell-island/.../domain/SeaShellRepository.java` —
  add `findPage(Pageable)` returning `Page<ShellRow>`. JPQL
  `SELECT new` join: `SELECT new com.archipelago.seashell.example.shell.ShellRow(s, b) FROM SeaShell s JOIN s.beach b`
  plus a `countQuery` companion. Uses the existing `ShellRow`
  DTO's all-args constructor (5 fields: `beach`, `species`,
  `color`, `size`, `discoveredOn`).
- `examples/seashell-island/.../shell/ShellRow.java` — add
  `@AllArgsConstructor` (5 args) for the `SELECT new`
  projection. The existing `@Data` + field set already
  matches; only the ctor is missing.
- **File the upstream Bug 8 report.** Write up findings 1, 2, 3
  from `dev-log/misc/bug-8-tanstack-hooks-investigation.md` as a
  GitHub issue draft (kept in this plan file as
  `## Bug 8 upstream report draft` for the user to file).
- **Re-run the consumer's `generateReactApiClient` task** to
  confirm what the Bug 8 stripper does and doesn't catch on
  the new spec. Update Bug 8 dev-log if any new finding
  surfaces (likely: Finding 2 will fire on `start` / `pageSize`
  when the IR-processing step runs over `PaginationRequest`,
  even with TanStack removed from the active plugin set; the
  dev-log's `What this session did NOT fix` section already
  predicts this).
- `examples/seashell-island/README.md` — update the Status section
  to note the BFF endpoint is now implemented.
- `dev-log/pagination/pagination-table-skeleton.md` — mark deferred
  next-steps 2 and 3 as SHIPPED.
- Append a Session 1 row to this plan's Change log.

**Verification:**

- `./gradlew :examples:seashell-island:spring-service:test` —
  all green (existing `ExampleApplicationIT` unaffected).
- `./gradlew :examples:seashell-island:react-ui:generateReactApiClient`
  — runs to completion. Generated spec contains
  `/api/seashell/page`; generated `sdk.gen.ts` exports
  `postSeashellPage`; generated `types.gen.ts` includes
  `PaginationResponseShellRow` (renamed if the
  `PaginationResponse<T>` openapi-generator naming produces
  a different identifier; if so, update the consumer
  accordingly).
- If the regenerate crashes on Finding 2, capture the
  exact stack trace in this dev-log and proceed with
  the Bug 8 workaround documented below.

### Session 2 — BFF controller IT

**Scope:** `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/shell/`

**Markdown reviewed in-session:** `examples/seashell-island/README.md`
(test section), `dev-log/pagination/pagination-table-skeleton.md`
(deferred-step 4).

**Changes:**

- `examples/seashell-island/.../shell/ShellPaginationControllerIT.java`
  (new) — `@SpringBootTest` against the Testcontainers
  Postgres. Re-uses the existing `initData()` seed path
  (point the test at a fresh DB; `initData()` populates
  100 shells). Asserts:
  - `POST /api/seashell/page` with `start=10`, `pageSize=5`,
    `sortBy=[{columnName: "species", ascending: true}]`
    returns `items.size() == 5`, `totalCount == 100`, and
    the first item is the alphabetically-earliest species
    at row index 10.
  - Same request with one `FilterCriteria` (e.g.
    `EQUALS` on `color`) does not break the query (the
    empty-wiring code path is `WHERE 1=1`; future
    sessions wire the dynamic filter).
  - Invalid `pageSize=0` returns 400 (the
    `PaginationValidationException` flow).
- `examples/seashell-island/README.md` — append a "Pagination
  endpoint IT" section.
- `dev-log/pagination/pagination-table-skeleton.md` — mark deferred
  next-step 4 as SHIPPED.
- Append a Session 2 row to this plan's Change log.

**Verification:**

- `./gradlew :examples:seashell-island:spring-service:test` —
  all green (existing 2 tests + new controller IT).

### Session 3 — `core/react/pagination` library

**Scope:** `core/react/pagination/` (new module)

**Markdown reviewed in-session:** `AGENTS.md` (plugin shape
section), the existing `core/react/` and `core/spring/`
parent modules (to confirm Gradle conventions), the MUI X
DataGrid 2026 docs (server-side pagination story),
`dev-log/openapi-static-gen/react-openapi-client-pickup.md` (deferred-steps 5, 7).

**Changes:**

- `core/react/pagination/build.gradle` — new module.
  Depends on:
  - `@mui/x-data-grid` (Community)
  - `@emotion/react`, `@emotion/styled` (MUI peer)
  - `@tanstack/react-query` (peer — we expose a
    `useQuery`-aware variant of `fetchPage` but the
    library does not bundle the runtime)
  - `react`, `react-dom` (peer)
  - Any shared utilities from `@archipelago/react-lib`
    (TBD in-session)
- `core/react/pagination/src/main/tsx/PaginatedTable.tsx` —
  generic `<PaginatedTable<TRow>>` wrapper. Props:
  - `columns: GridColDef[]`
  - `fetchPage: (req: PaginationRequest) => Promise<PaginationResponse<TRow>>`
  - `getRowId: (row: TRow) => string`
  - `initialPageSize?: number` (default 10)
  - Optional: `filterCriteria?: FilterCriteria[]`

  Internal:
  - MUI `paginationMode="server"`, `sortingMode="server"`,
    `rowCount={response.totalCount}`,
    `rows={response.items}`.
  - Maps MUI's `paginationModel` + `sortModel` to
    `PaginationRequest` via the pure adapter module.
  - Handles `isLoading` (no rows yet) and `isError` (MUI's
    `slots.noRowsOverlay`).
  - No dependency on any specific generated client.

- `core/react/pagination/src/main/tsx/adapter.ts` — pure
  structural adapter (no React, no MUI):
  - `muiPaginationToRequest(model, sortModel, filterCriteria?)` →
    `PaginationRequest`
  - `paginationResponseToMuiRowCount(response)` → `number`
  - `muiSortModelToSortBy(sortModel)` → `SortBy[]`
  - Unit-testable in isolation.

- `core/react/pagination/README.md` — documents the
  `fetchPage` contract: "this library expects a
  `(PaginationRequest) => Promise<PaginationResponse<TRow>>`
  function. Any caller that can produce that shape can use
  `<PaginatedTable>`. No dependency on a specific generated
  client."

- `core/react/pagination/src/test/tsx/adapter.test.ts` —
  Vitest, 4-6 cases covering pagination, sort, filter
  round-trips.

- `core/react/pagination/src/test/tsx/PaginatedTable.test.tsx` —
  RTL with a mock `fetchPage`. Asserts the grid receives
  the right `paginationModel`, `sortModel`, `rowCount`,
  and `rows` for a sequence of state changes.

- `settings.gradle` — `include('core:react:pagination')`.

- `dev-log/pagination/pagination-table-skeleton.md` — mark deferred
  next-step 5 as SHIPPED.

- Append a Session 3 row to this plan's Change log.

**Verification:**

- `./gradlew :core:react:pagination:test` — all green.
- `./gradlew :core:react:pagination:build` — green.

### Session 4 — `examples/seashell-island/react-ui` consumer

**Scope:** `examples/seashell-island/react-ui/src/`

**Markdown reviewed in-session:** the existing
`{HelloPanel,main,index}.ts` (consumer pattern), the
generated `sdk.gen.ts` + `types.gen.ts` (read-only downstream
of the SDK), `dev-log/openapi-static-gen/react-openapi-client-pickup.md` (Bug 8
workaround pattern), `dev-log/misc/bug-8-tanstack-hooks-investigation.md`
(`HelloPanel`'s `useState` state machine as a model).

**Changes:**

- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  (new) — `useSeashellPage()` hook: a hand-rolled
  `useQuery` wrapper around the generated `postSeashellPage`
  SDK function. Returns
  `{ data, isLoading, error, refetch, paginationModel, sortModel, setPaginationModel, setSortModel }`
  — the shape `<PaginatedTable>` expects. Columns: `beach`,
  `species`, `color`, `size`, `discoveredOn`. Renders
  `<PaginatedTable>` with the hook.

- `examples/seashell-island/react-ui/src/main.tsx` — mount
  `<PaginationTableDemo />` next to the existing
  `<HelloPanel />` (the dev shell shows both endpoints).

- `examples/seashell-island/react-ui/src/index.ts` — export
  `PaginationTableDemo`.

- `examples/seashell-island/react-ui/package.json` — add:
  - `@mui/x-data-grid` (Community)
  - `@emotion/react`, `@emotion/styled` (MUI peer deps)
  - workspace dep on `@archipelago/core-react-pagination`

- `examples/seashell-island/react-ui/vite.config.ts` — confirm
  the existing `/api` proxy covers the new path
  (`/api/seashell/page`).

- `dev-log/openapi-static-gen/react-openapi-client-pickup.md` — append a
  pointer entry to this plan file (matches the Bug 8
  session's pattern).

- Append a Session 4 row to this plan's Change log.

**Verification:**

- `docker compose up -d` (Postgres on `localhost:5432`).
- `./gradlew :examples:seashell-island:spring-service:bootRun`
  in one terminal.
- `pnpm run dev` (or `./gradlew ... :pnpmRun --args dev`)
  in the `pagination/react-ui` dir in another.
- Open `http://localhost:5173/`, observe the grid
  renders with 100 rows, sort by `species` works, page
  size 10 jumps to page 2 with rows 11-20, `totalCount`
  stays at 100, "Click button to call /api/hello" still
  works (the `HelloPanel` smoke test is preserved).

### Session 5 — verify, document, dev-log

**Scope:** `dev-log/`, `examples/seashell-island/README.md`.

**Markdown reviewed in-session:** this plan file
(re-read), Bug 8 dev-log (re-read),
`pagination-table-skeleton.md` (re-read).

**Changes:**

- `examples/seashell-island/README.md` — update the Status
  section to mark the pagination endpoint + grid adapter
  as shipped. Update the "What this example demonstrates"
  bullets to mention the `core/react/pagination` library.
- `dev-log/pagination/pagination-table-skeleton.md` — final pass to
  mark all relevant deferred next-steps as SHIPPED, and
  add a pointer to this plan file.
- `dev-log/openapi-static-gen/react-openapi-client-pickup.md` — append a
  pointer entry (or extend the Session 4 one) to this
  plan file.
- If Bug 8 surfaced a new finding during Session 1's
  regenerate, update
  `dev-log/misc/bug-8-tanstack-hooks-investigation.md`
  accordingly. Otherwise no Bug 8 change.
- Append a Session 5 row to this plan's Change log.

**Verification:**

- Full end-to-end smoke (docker compose + `bootRun` +
  `pnpm dev`) on a clean clone of the repo.
- Optional: a fed-module load that imports
  `<PaginatedTable>` from `@archipelago/core-react-pagination`
  and provides its own `fetchPage` — confirms the
  library's no-generated-client contract. (Out of scope
  for this plan's happy path; mentioned for Session 5's
  "is the lib reusable?" check.)

## Bug 8 upstream report draft

To be filed at `https://github.com/hey-api/hey-api/issues`
by the user. The findings are copied from
`dev-log/misc/bug-8-tanstack-hooks-investigation.md`.

> **Title:** `@hey-api/openapi-ts` v0.66.7 crashes on
> `PaginationRequest` with `start` field; v0.99.0's
> TanStack Query plugin is a rename stub
>
> **Environment:** `@hey-api/openapi-ts@0.66.7`, Node 20,
> spec with a POST endpoint whose request body has a
> `start` field (any of `start` / `page` / `offset` /
> `cursor` / `after` / `before` triggers this).
>
> **Reproduction:**
>
> 1. `pnpm add -D @hey-api/openapi-ts@^0.66.0`
> 2. Add an OpenAPI operation with a request body schema
>    that has a `start` property.
> 3. Run `openapi-ts -c @hey-api/client-fetch -f
>    ./openapi-ts.config.ts` with `'@tanstack/react-query'`
>    in the plugins list.
> 4. Crash:
>    `TypeError: Cannot read properties of undefined
>    (reading 'start')` at
>    `src/openApi/3.1.x/parser/mediaType.ts` inside
>    `mediaTypeObject({content: ref.content})`.
>
> **Expected:** Plugin emits a typed SDK and
> `use<OperationId>` / `<operationId>Options` /
> `<operationId>QueryKey` hooks.
>
> **Actual:** Three independent defects:
>
> 1. **v0.99.0's `tanstackReactQuery` is a rename stub.**
>    The doc page at
>    `https://heyapi.dev/openapi-ts/plugins/tanstack-query`
>    lists the plugin as a native emitter, but the
>    v0.99.0 release does not ship the plugin code. v0.66.7
>    ships the code (see
>    `src/plugins/@tanstack/query-core/plugin.ts`) but it
>    crashes on our spec (see #2 and #3).
>
> 2. **v0.66.7 `src/openApi/3.1.x/parser/mediaType.ts`
>    null-check bug.** `mediaTypeObject` iterates with
>    `for (const mediaType in content)`, but the caller
>    passes `ref.content` for a parameter ref, which is
>    `undefined`. Fix: add `if (!content) return undefined;`
>    before the `for...in` loop.
>
> 3. **v0.66.7 `bin/index.cjs` (lines 96-107) clobbers
>    `userConfig.plugins` when `-c <client>` is passed.**
>    When `userConfig.client` is set AND
>    `userConfig.plugins` was loaded from the config
>    file, the current code REPLACES the plugins array
>    with `['@hey-api/typescript', '@hey-api/sdk']` and
>    appends the client. Fix: merge rather than replace
>    when both `userConfig.client` and
>    `userConfig.plugins` are set:
>    ```js
>    if (userConfig.client && !params.plugins) {
>      userConfig.plugins = Array.from(new Set([
>        ...(userConfig.plugins ?? []),
>        ...['@hey-api/typescript', '@hey-api/sdk'],
>      ]));
>    }
>    ```
>
> **Impact:** Any spec with a paginated endpoint (which
> is most production APIs) is unusable with the v0.66 →
> v0.99 line.

## Out of scope (deferred to follow-up sessions)

- **Dynamic `FilterCriteria` wiring in the BFF.** ✅
  **SHIPPED in Session A** of the three-session plan
  (`dev-log/pagination/pagination-filter-spec-session-a.md`). The
  repository now extends `JpaSpecificationExecutor<SeaShell>`
  and the controller calls
  `JpaPaginationMapper.toSpecification(...)` to translate the
  wire-level `FilterCriteria` list into a JPA `Specification`.
  Per-projection column → path mapping lives in
  `ShellRowColumnResolver`; operator semantics (case-insensitivity,
  LIKE-wildcard escaping, type matching) live in the framework's
  `OperatorPredicates` class. The IT now asserts the filter is
  actually applied (filtered `totalCount`, filtered `items`).
   - **Session B (SHIPPED)**: the missing MUI operators
     (`STARTS_WITH`, `ENDS_WITH`, `DOES_NOT_CONTAIN`,
     `IS_ANY_OF`, `GREATER_THAN_OR_EQUAL`,
     `LESS_THAN_OR_EQUAL`) are now framework-supported.
     The per-column `archipelagoFilterOperators` helper
     constrains the grid's dropdown to the
     framework-supported set. See
     `dev-log/pagination/pagination-filter-spec-session-b.md` for
     the operator-set slice. The only remaining piece
     of the original "missing MUI operators" item is
     the type-ahead `searchText` virtual column, which
     is Session C.
- **Federation singleton entry for `@mui/x-data-grid`**
  (deferred-step 7 in
  `dev-log/pagination/pagination-table-skeleton.md`).
- **Type-ahead `searchText` virtual column** ✅
  **SHIPPED in Session C** of the three-session plan
  (`dev-log/pagination/pagination-filter-spec-session-c.md`). The
  wire now carries a top-level `searchText?: String` field
  on `PaginationRequest` (sibling of `filterCriteria`, not
  inside it). The BFF's
  `JpaPaginationMapper.toSpecification(criteria,
  searchText, resolver, entityClass)` overload composes
  the per-criterion `Specification` with a new
  `ColumnResolver.toSearchTextPredicate(...)` method
  that OR-fans the trimmed value across the projection's
  string columns (in the pagination example:
  `species` / `color` / joined `beach.name`); null/blank
  `searchText` is "no searchText clause." The React
  library's `<PaginatedTable>` accepts optional
  `searchText` + `onSearchTextChange` + `searchTextDebounceMs`
  props (default 250 ms) and renders a debounced
  `<input type="search">` above the grid when both
  controlled props are supplied. The consumer SDK was
  regenerated; the new `searchText?: string` is in
  `types.gen.ts`. 7 new test cases (4 adapter + 1
  component + 3 IT) all pass; the original 30+ tests
  remain green.
- **Switching the consumer from hand-rolled `useQuery`
  to the generated `useGetPage` / `getPageOptions` /
  `getPageQueryKey` hooks** — deferred until upstream
  Hey API ships a working TanStack plugin (Bug 8
  recommended-next-step #1).
- **Replacing `@hey-api/openapi-ts` with another
  generator** — only if Bug 8 stays unfixed past the
  next upstream release cycle. The candidates are
  Orval, Kubb, or `openapi-fetch` + `openapi-react-query`
  (per
  `dev-log/openapi-static-gen/react-openapi-client-pickup.md` lines 24-32).
  This is an evaluation, not an action in this plan.
- **Multi-filter (`logicOperator: 'and' | 'or'`) on the
  BFF.** MUI X DataGrid Community only supports a single
  filter, so this server contract is currently sufficient.
  If/when the consumer migrates to Pro (or otherwise needs
  `logicOperator`), add a top-level `logicOperator: 'AND'
  | 'OR'` field to `PaginationRequest` and a JPA-side
  `Specification.and(...)` / `.or(...)` builder. Today:
  not in scope; the field does not exist on the wire.
  Recorded during the Session 3 prep validation
  (see "Consumer compatibility" in
  `core/spring/pagination/README.md`).

## Open questions

1. **Bug 8 upstream bug report — should the Session 1
   work include the actual GitHub filing, or just the
   draft text?** Default: Session 1 includes the draft
   text (in this plan file under "Bug 8 upstream report
   draft"). The user files the issue on GitHub.
2. **The Bug 8 stripper's `exampleSetFlag` removal is a
   one-key list.** Springdoc specs also have fields like
   `x-extension-openapi`, `x-internal`, etc. that future
   Hey API versions may also choke on. Add them
   defensively to the stripper in a follow-up? Default:
   leave the list minimal; add keys reactively when a
   new crash surfaces.
3. **Should `core/react/pagination` export a
   `usePaginatedQuery` hook** (built on `@tanstack/react-query`'s
   `useQuery`)? Or stay strictly UI-level and let each
   consumer write its own hook? Default: stay UI-level
   for this plan. The Session 4 consumer's
   `useSeashellPage` is the only caller, and the
   `fetchPage` prop signature keeps the library decoupled
   from any specific generator.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-21 14:30 | New. Five-session plan for the deferred work in `dev-log/pagination/pagination-table-skeleton.md` items 2-7. TanStack stays in `openapi-ts.config.ts`; consumer uses a hand-rolled `useQuery` wrapper (Bug 8 workaround). Bug 8 upstream report draft included. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellRow.java` | 2026-08-21 14:45 | Session 1. Added `@AllArgsConstructor` (Lombok) so the 5-arg JPQL `SELECT new` projection in `SeaShellRepository.findPage` resolves. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-21 14:45 | Session 1. Added `Page<ShellRow> findPage(Pageable)` with JPQL `SELECT new` join (`b.name, s.species, s.color, s.size, s.discoveredOn` from `SeaShell s JOIN s.beach b`) and a separate `countQuery = "SELECT count(s) FROM SeaShell s"` (Spring Data cannot auto-derive a count from a `SELECT new` projection). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellPaginationController.java` | 2026-08-21 14:45 | Session 1. Switched from `@GetMapping` + `return null;` to `@PostMapping("/page") + @RequestBody PaginationRequest`. Wired the JPA repository through `PaginationMapper.toPageable` and `JpaPaginationMapper.toResponse`. Added Springdoc `@Operation` / `@Tag`. The controller sets `response.setStart(request.getStart())` after the mapper call (the mapper is intentionally request-agnostic). |
| `examples/seashell-island/README.md` | 2026-08-21 14:45 | Session 1. Updated the Status section: the BFF endpoint `POST /api/seashell/page` is now implemented; remaining work is the controller IT (Session 2), the shared `core/react/pagination` library (Session 3), and the consumer page (Session 4). |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-21 14:45 | Session 1. Marked "Recommended next steps" items 2 (`SeaShellRepository.findPage`) and 3 (`SeaShellController`) as SHIPPED. Documented the renames vs. the original spec (`ShellRow` vs. `SeaShellRow`, `ShellPaginationController` vs. `SeaShellController`, path `/api/seashell/page` vs. `/api/seashells/page`). |
| `examples/seashell-island/spring-service/build/openapi/openapi.json` | 2026-08-21 14:50 | Session 1. Regenerated by `./gradlew :examples:seashell-island:spring-service:generateOpenApi`. The spec now includes `POST /api/seashell/page` (operationId `postPage`, body `PaginationRequest`, response `PaginationResponseShellRow`). |
| `examples/seashell-island/react-ui/src/api/generated/sdk.gen.ts` | 2026-08-21 14:50 | Session 1. Regenerated by `./gradlew :examples:seashell-island:react-ui:generateReactApiClient`. The old `getPage(options)` is replaced by `postPage(options)` calling `POST /api/seashell/page` with `body: PaginationRequest`. The `hello` SDK function is unchanged. |
| `examples/seashell-island/react-ui/src/api/generated/types.gen.ts` | 2026-08-21 14:50 | Session 1. Regenerated. New `PostPageData` (with `body: PaginationRequest`, `url: '/api/seashell/page'`) and `PostPageResponse = PaginationResponseShellRow`. The old `GetPageData` / `GetPageResponse` are removed. The stripper removed 34 `exampleSetFlag` keys (Bug 8); Bug 8 Finding 2 (the v0.66.7 `mediaType.ts` null-check) did NOT fire on the new spec. |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/shell/ShellPaginationControllerIT.java` | 2026-08-21 13:50 | Session 2. New `MockMvc` IT against the Testcontainers Postgres. Three cases: (1) sorted + paged request returns the expected slice and `totalCount`; (2) `FilterCriteria` on the request does not break the query (empty-wiring path); (3) invalid `pageSize` returns HTTP 400 (via `PaginationExceptionHandler`). Seeds its own deterministic 100-shell dataset (1 beach × 100 shells, `Species-000` … `Species-099`) so assertions are independent of Faker's randomness. Uses `@ActiveProfiles("test")` to disable `MockDataSeeder`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/web/PaginationExceptionHandler.java` | 2026-08-21 13:50 | Session 2. New `@RestControllerAdvice` mapping `PaginationValidationException` → HTTP 400 with a `{ error: "pagination_validation", message, timestamp }` body. Scoped to the example (not the pagination lib) because the lib is deliberately JPA-agnostic AND HTTP-agnostic; a future session will introduce a universal error-handling strategy. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/MockDataSeeder.java` | 2026-08-21 13:50 | Session 2. New `@Component` extracted from `PaginationExampleApplication.initData()`. `@Profile("!test")` so integration tests can opt out of the production seed path. Extracted to a separate class because `@Profile` on a method of an existing `@SpringBootApplication` is a no-op — Spring's profile-aware condition evaluator only acts on `@Bean` methods and on `@Component` classes. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/PaginationExampleApplication.java` | 2026-08-21 13:50 | Session 2. Removed the `initData()` method (moved to `MockDataSeeder`) and its now-unused imports (`Beach`, `SeaShell`, `EventListener`, `ApplicationReadyEvent`, `Profile`, `PlatformTransactionManager`). The class is now just the `main` + Spring Boot entry point + the autowired `MockDataService` / `EntityManager` / `TransactionTemplate` collaborators (still used by `MockDataSeeder`). |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/ExampleApplicationIT.java` | 2026-08-21 13:50 | Session 2. Added `@ActiveProfiles("test")` so the seeder is disabled for this test. Previously the test had no profile, so the seeder ran and the `assertEquals(1, beachRepository.findAll().size())` assertion at line 139 intermittently saw 11 (10 seeded + 1 inserted) instead of 1. The pre-existing in-flight change `assertEquals(11, …) → assertEquals(1, …)` is no longer needed as a "fix the race" workaround — the race is structurally eliminated. |
| `examples/seashell-island/spring-service/src/main/resources/db/migration/V3__beach_region_widened.sql` | 2026-08-21 13:50 | Session 2. New migration widening `beach.region` from `varchar(40)` to `varchar(120)` to match the `Beach` entity's `@Column(length = 120)`. The pre-existing schema/entity mismatch caused `PSQLException: value too long for type character varying(40)` in `initData()` whenever Faker's `MockDataEnum.ADDRESS_COUNTRY` produced a > 40-char country name. Intermittent and unpredictable. |
| `examples/seashell-island/README.md` | 2026-08-21 13:50 | Session 2. Updated the "Status" section to mark the controller IT, the `PaginationExceptionHandler`, and the V3 migration as shipped. Appended a "Pagination endpoint IT" section describing the three test cases and the test-profile mechanism that disables `MockDataSeeder`. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-21 13:50 | Session 2. Marked "Recommended next step" #5 (`SeaShellControllerIT`) as SHIPPED, with a pointer to this plan file. |
| `examples/seashell-island/react-ui/src/HomePage.tsx` | 2026-08-23 11:00 | Pre-Session-3. New top-level dev-shell component. Hand-rolled `useHashRoute()` hook + `NavLink` sub-component. Mounts `<HelloPanel />` and the placeholder `<PaginationPanel />` based on the current hash segment. Exports `useHashRoute` for testability. |
| `examples/seashell-island/react-ui/src/PaginationPanel.tsx` | 2026-08-23 11:00 | Pre-Session-3. New placeholder. No `useQuery`, no MUI dep, no SDK import. Replaced in Session 4. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-08-23 11:00 | Pre-Session-3. Replaced the direct `<HelloPanel />` mount with `<HomePage />`; kept `QueryClientProvider` at the root. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-08-23 11:00 | Pre-Session-3. Added real exports of `HomePage` and `PaginationPanel`. |
| `examples/seashell-island/react-ui/index.html` | 2026-08-23 11:00 | Pre-Session-3. Updated the mount-node comment to reference `HomePage` and the hash router. |
| `examples/seashell-island/README.md` | 2026-08-23 11:00 | Pre-Session-3. Appended a "Home page (pre-Session-3)" subsection to the Status section. |
| `dev-log/misc/pre-session3-home-page.md` | 2026-08-23 11:00 | Pre-Session-3. New dev-log file (per AGENTS.md §5). |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-23 11:00 | Pre-Session-3. This row. |
| `core/react/pagination/package.json` | 2026-08-23 12:30 | Session 3. Added `@mui/x-data-grid@^7`, `@emotion/react@^11`, `@emotion/styled@^11` as runtime deps. Added `vitest@^2`, `@testing-library/react@^16`, `@testing-library/jest-dom@^6`, `jsdom@^25` as devDeps. Added `test` and `test:watch` scripts. The `build` script now uses `tsc -p tsconfig.build.json` (the build-specific tsconfig excludes the test files + `vitest.config.ts` so the `tsc` build stays inside the `src/` rootDir). |
| `core/react/pagination/pnpm-workspace.yaml` | 2026-08-23 12:30 | Session 3. New. pnpm 11 `onlyBuiltDependencies: [esbuild]` allowlist (Vite/Vitest need esbuild's platform-binary postinstall; without it `pnpm install` fails with `[ERR_PNPM_IGNORED_BUILDS]`). |
| `core/react/pagination/.pnpmrc` | 2026-08-23 12:30 | Session 3. New. `verify-deps-before-run=false` so pnpm's `runDepsStatusCheck` (which spawns a child `pnpm install`) doesn't trip the same `[ERR_PNPM_IGNORED_BUILDS]` exit-1 on a `pnpm run` invocation. Project-level setting; wins over user-level `pnpm config`. |
| `core/react/pagination/.gitignore` | 2026-08-23 12:30 | Session 3. Added `coverage/` (vitest output) to the gitignore. |
| `core/react/pagination/tsconfig.json` | 2026-08-23 12:30 | Session 3. Added `vitest/globals` and `@testing-library/jest-dom` to the `types` array. Added `vitest.config.ts` to `include` so Vitest type-checks the config file. |
| `core/react/pagination/tsconfig.build.json` | 2026-08-23 12:30 | Session 3. New. Extends `tsconfig.json`; `rootDir: ./src`; `include: ["src"]`; `exclude: ["src/test/**/*", "vitest.config.ts"]`. Used by `pnpm run build` so the emitted `dist/` contains only the public surface, not the test files. |
| `core/react/pagination/vitest.config.ts` | 2026-08-23 12:30 | Session 3. New. `defineConfig({ test: { environment: 'jsdom', globals: true, setupFiles: ['./src/test/setup.ts'] } })`. |
| `core/react/pagination/src/test/setup.ts` | 2026-08-23 12:30 | Session 3. New. Imports `@testing-library/jest-dom` (the standard Vitest + RTL setup pattern). |
| `core/react/pagination/src/adapter.ts` | 2026-08-23 12:35 | Session 3. New. Pure structural adapter (no React runtime; MUI types imported as `import type`). `muiPaginationToRequest` + `muiSortModelToSortBy` + `paginationResponseToMuiRowCount`. The four wire types are defined locally with the generated `types.gen.ts` shape **verbatim**. `MuiPaginationModel` and `MuiSortModel` are `import type` aliases of MUI's `GridPaginationModel` and `GridSortModel`. `muiSortModelToSortBy` drops items whose `sort` is `null` OR `undefined`. |

## Session 1 — progress

2026-08-21 14:45 — Wired the BFF's paginated endpoint end-to-end at the
controller + repository + JPA-projection level. Three Java files
edited; two markdown files updated; generated SDK regenerated.

`ShellPaginationController` now does the real work:
`@PostMapping("/page")` + `@RequestBody PaginationRequest`, calls
`PaginationMapper.toPageable(request)`, then
`seaShellRepository.findPage(pageable)`, then
`JpaPaginationMapper.toResponse(page)`. The
`response.setStart(request.getStart())` line is a deliberate
controller-side decision: `JpaPaginationMapper` is request-agnostic
(by design — the pagination lib is JPA-agnostic), so the controller
fills in the wire envelope's `start` field. The Springdoc
annotations (`@Tag` on the class, `@Operation` on the method) are
required for the `archipelago.spring-service-openapi` static
spec generator to emit a meaningful spec for the new endpoint.

`SeaShellRepository.findPage(Pageable)` is a Spring Data JPA method
with a 5-arg `SELECT new` projection over `SeaShell JOIN Beach`. The
projection is `b.name, s.species, s.color, s.size, s.discoveredOn`
— deliberately drops the entity PK columns (the UI never uses them).
`countQuery = "SELECT count(s) FROM SeaShell s"` because Spring
Data cannot auto-derive a count from a `SELECT new` projection.
`ShellRow` got `@AllArgsConstructor` (Lombok) for the projection.

`POST /api/seashell/page` is in the regenerated OpenAPI spec. The
consumer's regenerated SDK now exports `postPage(options)` calling
`POST /api/seashell/page` with `body: PaginationRequest`. The old
`getPage` is gone (GET → POST). The stripper's `exampleSetFlag`
removal (34 keys) is the only transformation the spec needs —
**Bug 8 Finding 2 (the v0.66.7 `mediaType.ts` null-check) did NOT
fire** on the new spec. The plan's "What this session did NOT fix"
section predicted this would be likely; confirmed end-to-end.

**Pre-existing test failures discovered during verification (NOT
caused by this session, but blocking the plan's "all green"
verification).** `./gradlew :examples:seashell-island:spring-service:test`
exhibits two pre-existing intermittent failures:

1. **Schema/entity mismatch on `beach.region`.** The V1 Flyway
   migration declares `region varchar(40)`, but the `Beach`
   entity's `@Column(name = "region", length = 120, ...)` says
   120. The `MockDataEnum.ADDRESS_COUNTRY` generator occasionally
   produces country names > 40 chars (e.g. "United Kingdom of Great
   Britain and Northern Ireland"), which crashes the `initData()`
   seed at `ApplicationReadyEvent` with
   `PSQLException: value too long for type character varying(40)`.
   This is a pre-existing bug from the original
   `pagination-table-skeleton.md` session 1. JPA's
   `ddl-auto: validate` does NOT catch it (the `length`
   attribute is advisory, not a constraint for validation).
2. **Race condition between `initData()` and the test methods.**
   `initData()` listens on `ApplicationReadyEvent`. The
   `ExampleApplicationIT` test method `persistAndReadBack` ends
   with `assertEquals(1, all.size())` after
   `beachRepository.findAll()`. If the seed event listener
   runs BEFORE the test method starts, the test sees 10 seeded
   beaches (+ the 1 it inserted = 11) and fails. The race is
   timing-dependent; the previous session-4 verification in
   `pagination-table-skeleton.md` happened to win it.

Neither failure is in the Session 1 scope. The new code itself is
correct: `compileJava` passes, the OpenAPI spec is generated
correctly with `POST /api/seashell/page`, the React SDK regenerates
without crashing, and the stripper handles the Springdoc
`exampleSetFlag` fields as expected. The Session 2 deliverable (the
controller IT) will assert the end-to-end shape against the
Testcontainers Postgres; the pre-existing test fixes are tracked in
the "Recommended next steps" below.

## Recommended next steps

- **Session 2 — BFF controller IT** (the next session per the
  plan). The new `ShellPaginationControllerIT` will:
  - POST a `PaginationRequest` with
    `start=10, pageSize=5, sortBy=[{species, ASC}]` and assert
    `items.size() == 5`, `totalCount == 100`, and the first item
    is the alphabetically-earliest species at row index 10.
  - Repeat the request with one `FilterCriteria`
    (EQUALS on `color`) and assert the empty-wiring code path
    (`WHERE 1=1`) does not break the query.
  - POST with `pageSize=0` and assert the response is 400 (the
    `PaginationValidationException` flow via
    `PaginationMapper.toPageable`).
- **Pre-existing test failure fixes** (shipped as part of Session 2
  per the user's Q3 decision — the verification path was unusable
  without them):
  - ✅ Added `V3__beach_region_widened.sql` to widen `beach.region`
    to `varchar(120)`. The pre-existing schema/entity mismatch
    (V1 declared `varchar(40)`, `Beach.region` is `length = 120`)
    caused `PSQLException: value too long for type character
    varying(40)` in `initData()` whenever Faker's
    `MockDataEnum.ADDRESS_COUNTRY` produced a > 40-char country
    name. Intermittent and unpredictable.
  - ✅ Resolved the `initData()` race by extracting the seeder to a
    separate `@Component` (`MockDataSeeder`) with
    `@Profile("!test")`, and adding `@ActiveProfiles("test")` to
    `ExampleApplicationIT` (which previously had no profile) so the
    seeder is also disabled for that test. Under the `test` profile,
    `MockDataSeeder` is not registered, so `initData` does not
    race with test methods and the
    `beachRepository.findAll().size() == 1` assertion is no longer
    flaky. Note: `@Profile("!test")` on a method of an existing
    `@SpringBootApplication` class is a no-op — Spring's
    profile-aware condition evaluator only acts on `@Bean` methods
    and on `@Component` classes. Extracting the seeder to a separate
    component was required.

## Session 2 — progress

2026-08-21 13:50 — Wrote the BFF controller IT end-to-end at the
controller + repository + JPA-projection + HTTP-error-handling
level. Three Java files added, two refactored, one migration added,
two markdown files updated. Generated artifacts untouched (the
`openapi.json` from Session 1 already covers the endpoint shape; no
new OpenAPI surface was added in Session 2).

`ShellPaginationControllerIT` is the new `MockMvc` IT. It boots the
example against the Testcontainers Postgres, seeds a deterministic
100-shell dataset (1 beach × 100 shells, species `Species-000` …
`Species-099`) in a `@BeforeEach`, and asserts three cases against
`POST /api/seashell/page`. (1) Sorted + paged request returns the
expected slice and `totalCount` — the first-item assertion is
derived from the seeded dataset's own sorted-distinct species list
so the test is robust to Postgres' internal row layout. (2)
`FilterCriteria` on the request does not break the query (the
empty-wiring path is currently a no-op in the JPQL — see
"Out of scope" above). (3) Invalid `pageSize` returns HTTP 400 via
`PaginationExceptionHandler` (the framework throws
`PaginationValidationException` from `PaginationMapper.toPageable`;
the new `@RestControllerAdvice` maps that to 400 with a structured
JSON body).

`PaginationExceptionHandler` is the new `@RestControllerAdvice` in
the example's `web` package. Scoped to the example (not the
`core/spring/pagination` lib) because the lib is deliberately
JPA-agnostic **and** HTTP-agnostic — the Web-layer translation of an
invalid request to a 400 is a consumer concern. A future session
will introduce a universal error-handling strategy; this handler
will be folded into that strategy.

`MockDataSeeder` is the new `@Component` extracted from
`PaginationExampleApplication.initData()`. The original
implementation lived as a method on the `@SpringBootApplication`
class, which made `@Profile("!test")` a no-op (Spring's
profile-aware condition evaluator only acts on `@Bean` methods and
on `@Component` classes, not on arbitrary methods of an existing
bean). Extracting to a separate component made the
`@ActiveProfiles("test")` opt-out work as intended for both the new
IT and the existing `ExampleApplicationIT`.

`ExampleApplicationIT` got `@ActiveProfiles("test")` so the seeder
is disabled for that test too. The pre-existing in-flight
`assertEquals(11, …) → assertEquals(1, …)` change to line 139 is
no longer needed as a "fix the race" workaround — the race is
structurally eliminated because the seeder no longer runs under
the test profile.

`V3__beach_region_widened.sql` widens `beach.region` from
`varchar(40)` to `varchar(120)` to match the `Beach` entity's
`@Column(length = 120)`. The pre-existing schema/entity mismatch
caused `PSQLException: value too long for type character
varying(40)` in `initData()` whenever Faker's
`MockDataEnum.ADDRESS_COUNTRY` produced a > 40-char country name
(e.g. "United Kingdom of Great Britain and Northern Ireland").
Intermittent and unpredictable; the user decided to fix it as part
of Session 2 (Q3) so verification could actually run.

**Verification:** `./gradlew :examples:seashell-island:spring-service:test`
runs **5 tests, 0 failures, 0 errors, 100% green** in 15s. Verified
across 3 consecutive runs (the plan's "verify the IT passes 3x in
a row" gate). The new IT contributes 3 tests
(`page_returnsExpectedSliceAndTotalCount`,
`page_withFilterCriteria_doesNotBreakQuery`,
`page_withInvalidPageSize_returns400`); the existing IT contributes
2 (`flywayRunsAndJpaValidates`, `persistAndReadBack`).

`:core:spring:pagination:test` and `:core:spring:jpa:test` also run
green — no framework-lib regressions from this session (Session 2
touched only the example module and the example's test module, plus
the V3 migration which is example-scoped).
| `core/react/pagination/src/PaginatedTable.tsx` | 2026-08-23 12:40 | Session 3. New. Generic `<PaginatedTable<TRow extends GridValidRowModel>>` MUI X DataGrid v7 wrapper. `paginationMode="server"` + `sortingMode="server"`. The single data-fetching surface is the `fetchPage` prop; no `useQuery`, no `@hey-api/openapi-ts`. `getRowId` is a required prop. Out-of-order request handling via a `useRef` sequence counter. Error path: `<div role="alert">` below the grid. Loading: MUI's built-in `loading={isFetching}` state. |
| `core/react/pagination/src/index.ts` | 2026-08-23 12:45 | Session 3. Replaced the auto-provisioned `export {};` placeholder with the real public surface: `PaginatedTable` + `PaginatedTableProps`, the three adapter functions, and the four wire type aliases. |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-23 12:50 | Session 3. New. Vitest, 11 cases. Covers offset derivation, page-size round-trips, filter pass-through, sort `null` drop, sort `asc`/`desc` mapping, full assembly, `paginationResponseToMuiRowCount` present + missing cases. |
| `core/react/pagination/src/test/PaginatedTable.test.tsx` | 2026-08-23 12:55 | Session 3. New. Vitest + RTL + jsdom, 3 cases. Mount fires `fetchPage` once, `paginationModel` change re-fires, initial `sortModel` is mapped correctly on mount. |
| `core/react/pagination/build.gradle` | 2026-08-23 13:00 | Session 3. Added a `pnpmTest` task (delegates to `pnpm run test` via `project.exec`; pnpm bin dir injected into `PATH` for pnpm 11's `runDepsStatusCheck`). Set `pnpmInstall.ignoreExitValue = true`. Added a `test` alias task that depends on `pnpmTest`. |
| `core/react/pagination/README.md` | 2026-08-23 13:05 | Session 3. New. Documents the `fetchPage` contract, the public surface, the translation rules, the peer/runtime version policy, the build and test commands, and the out-of-scope list. |
| `dev-log/pagination/pagination-core-react-pagination.md` | 2026-08-23 13:10 | Session 3. New. Per-session dev-log (per AGENTS.md §5). |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-23 13:10 | Session 3. Marked all three occurrences of "Recommended next step" item 5/6 (`core/react/pagination` library) as SHIPPED with a pointer to this plan and the Session 3 dev-log. |
| `dev-log/openapi-static-gen/react-openapi-client-pickup.md` | 2026-08-23 13:10 | Session 3. Appended a pointer entry to this plan file (matches the Bug 8 session's pattern). |

## Session 3 — progress

2026-08-23 12:30 — Wired the new `core/react/pagination` shared
library end-to-end. The library is a thin MUI X DataGrid v7 wrapper
plus a pure structural adapter; it does not bundle `useQuery` or
import from any generated SDK, and the consumer supplies a
`fetchPage` function that satisfies
`(PaginationRequest) => Promise<PaginationResponse<TRow>>`. The
Session 4 consumer is the first caller; the library is reusable by
any future consumer that can produce that shape.

**Public surface** (`src/index.ts` → `dist/index.d.ts`):
`PaginatedTable<TRow extends GridValidRowModel>`, the three
adapter functions (`muiPaginationToRequest`,
`muiSortModelToSortBy`, `paginationResponseToMuiRowCount`), and
the four wire type aliases (`SortBy`, `FilterCriteria`,
`FilterOperator`, `PaginationRequest`, `PaginationResponse`).
The MUI-side types are imported as `import type` from
`@mui/x-data-grid` and re-exported under the library's
preferred names (`MuiPaginationModel`, `MuiSortModel`) for the
internal adapter signature; consumers should import the MUI
types directly.

**Adapter** (`src/adapter.ts`): pure structural layer. The four
wire types are defined locally with the generated
`types.gen.ts` shape **verbatim** (same field names, same
optionality, same `FilterCriteria.operator` string-literal
union) — a block comment at the top of the file explains the
deliberate duplication. The translation rules implement
`core/spring/pagination/README.md` lines 60-117 line-for-line:
`start = page * pageSize`, drop `sort: null`/`undefined` items
(the latter is a state some MUI v7 versions emit when a header
click hasn't been applied yet), map `sort: 'asc' | 'desc'` to
`ascending: boolean`, pass `filterCriteria` through unchanged.

**Component** (`src/PaginatedTable.tsx`): controlled MUI X
DataGrid v7 wrapper. `paginationMode="server"` +
`sortingMode="server"`. The single data-fetching surface is the
`fetchPage` prop; no `useQuery`, no `@hey-api/openapi-ts`.
`getRowId` is a required prop. Out-of-order request handling via
a `useRef` sequence counter. Error path: `<div role="alert">`
below the grid. Loading: MUI's built-in `loading={isFetching}`.

**Tests**: 11 adapter cases (pure JS, ~2ms) + 3 RTL cases
(jsdom + RTL, ~180ms) = 14/14 green. The Vitest config is the
first test framework introduced in any `core/react/*` module.
`tsconfig.build.json` excludes the test files +
`vitest.config.ts` so `tsc` stays inside the `src/` rootDir;
the test files are type-checked separately by Vitest + Vite.

**Build wiring** (`build.gradle`): added `pnpmTest` (runs
`pnpm run test` via `project.exec`; pnpm bin dir injected into
`PATH` for pnpm 11's `runDepsStatusCheck` child-process spawn).
Set `pnpmInstall.ignoreExitValue = true` (the benign
`[ERR_PNPM_IGNORED_BUILDS]` warning from pnpm 9.5/11 fails the
`PnpmInstallTask` by default; the allowlist in
`pnpm-workspace.yaml` + `.pnpmrc` `verify-deps-before-run=false`
together make the install + run flow clean). Added a `test`
alias task that depends on `pnpmTest` so
`./gradlew :core:react:pagination:test` works (the Gradle
convention from the `java` world; the `archipelago.react-lib`
plugin does not apply the `java` plugin).

**Verification**:
- `./gradlew :core:react:pagination:test :core:react:pagination:buildReactLib` — green, 3x in a row.
- `./gradlew :core:react:pagination:assemble` — green.
- The 14 tests cover the structural adapter exhaustively and the
  component's mount + page-change + initial-sort paths.
- The `dist/` output (`index.d.ts`, `index.js`, `PaginatedTable.{d.ts,js}`,
  `adapter.{d.ts,js}`) reflects the public surface exactly as
  documented in the README.

**Out of scope (carried forward from the plan):** the
`usePaginatedQuery` hook, the federation singleton, the Bug 8
generator fix. None of those touched this session.

## Session 4 — `examples/seashell-island/react-ui` consumer (progress)

2026-08-23 — Landed the MUI X DataGrid consumer of
`POST /api/seashell/page`. Replaces the placeholder
`<PaginationPanel />` with a working
`<PaginationTableDemo />` that renders
`<PaginatedTable<ShellRow>>` from the new
`core/react/pagination` shared library. The consumer
hands the library a thin `fetchPage` callback that
wraps the generated `SeashellService.postPage` SDK
function. The library is fully self-contained: it
owns the `paginationModel` / `sortModel` state
internally, runs its own `useEffect` + `useRef`
sequence-counter fetching pattern, and renders a real
MUI X DataGrid. The consumer's `fetchPage` is a
stable `useCallback` (empty deps) that the library
re-fires on every grid state change. The consumer
file is `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
(new); the placeholder `PaginationPanel.tsx` is
now a thin re-export of `<PaginationTableDemo />` as
`<PaginationPanel />` (per `pre-session3-home-page.md`
"Recommended next steps" option 1 — the
smaller-diff path; the home page's import is
unchanged).

**User-confirmed decisions (in-session):**

- **(A) Hook shape:** thin; library owns the
  `paginationModel` / `sortModel` state. The
  `useSeashellPage` shape from the original plan
  (`{ data, isLoading, error, refetch, paginationModel,
  sortModel, setPaginationModel, setSortModel }`) is
  not actually implementable against the library as
  it ships today (the library's `<PaginatedTable>`
  doesn't expose `paginationModel` /
  `onPaginationModelChange` props — see
  `core/react/pagination/src/PaginatedTable.tsx`
  lines 96-107). The consumer therefore just renders
  `<PaginatedTable>` with the three required props
  (`columns`, `fetchPage`, `getRowId`).
- **(i) `useQuery` shape:** confirmed, but the
  library's internal `useEffect` is the actual
  fetching mechanism; the consumer's `fetchPage` is
  a plain async wrapper around
  `seashellService.postPage`. The option (i) shape
  would require the library to expose
  `paginationModel` / `onPaginationModelChange`
  props; that's a Session 3 follow-up
  (`usePaginatedQuery` hook in
  `core/react/pagination`, plan open-question #3).
  Documented in
  `dev-log/pagination/pagination-consumer-react-ui.md`.
- **Add a UUID to `ShellRow`:** user opted to add
  `UUID id` to the `ShellRow` DTO, mapped from
  `SeaShell.id` via the JPQL `SELECT new`
  projection. The `getRowId` is now
  `getRowId={(row) => row.id ?? ''}` (a real id
  field, not a `${species}__${discoveredOn}` concat).
  The wire shape gains a top-level `id: string`
  (UUID format) on `ShellRow`; the openapi spec +
  the generated TS client were regenerated to pick
  it up. The forms session (deferred; see
  `pagination-table-skeleton.md`'s
  recommended-next-step list) will reuse the same id
  for row selection and optimistic-update keys.


**Files added / modified this session:**

- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellRow.java`
  — added `UUID id` as the first field; the Lombok
  `@AllArgsConstructor` now takes 6 args.
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java`
  — JPQL `SELECT new` argument list updated to
  prepend `s.id`; matches the new `ShellRow`
  constructor order.
- `examples/seashell-island/spring-service/build/openapi/openapi.{json,yaml}`
  — regenerated by
  `./gradlew :examples:seashell-island:spring-service:generateOpenApi`.
  The `ShellRow` schema gains a top-level
  `id: string` (UUID format) field.
- `examples/seashell-island/react-ui/src/api/generated/default/{types.gen.ts, default.d.ts, services/seashell.gen.ts}`
  — regenerated by
  `./gradlew :examples:seashell-island:react-ui:generateTsClient`.
  The `ShellRow` type gains a leading
  `id?: string` field.
- `examples/seashell-island/react-ui/package.json` —
  added `@emotion/react ^11.11.4`,
  `@emotion/styled ^11.11.5`,
  `@mui/x-data-grid ^7.0.0`, and the `link:`
  dep on `archipelago-architecture-core-react-pagination`
  pointing at the in-monorepo library path
  (`../../../core/react/pagination`). The
  eventual published path
  (`^0.0.1-main-SNAPSHOT` from GitHub Packages, the
  same shape as
  `atoll/atoll-react-ui/package.json`'s
  `@treemark/core-react-lib`) is the cross-island
  flow; the `link:` path is the in-monorepo dev
  flow that this session needs.
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  — new. The consumer component.
- `examples/seashell-island/react-ui/src/PaginationPanel.tsx`
  — replaced the placeholder body with a thin
  re-export of `<PaginationTableDemo />` as
  `<PaginationPanel />`.
- `examples/seashell-island/react-ui/src/index.ts` —
  added
  `export { PaginationTableDemo } from './PaginationTableDemo'`.
- `settings.gradle` — removed the stale
  "intentionally NOT included yet" comment for
  `examples:seashell-island:react-ui`; the module is
  already on line 35.
- `dev-log/pagination/pagination-table-skeleton.md` — marked
  deferred-step 7 (the `examples/seashell-island/react-ui`
  consumer) as SHIPPED in 3 occurrences (the
  "Recommended next steps" section item 7, the
  same in a different session's "Recommended next
  steps" snapshot, and the inline list at line
  195). All point at this session's per-session

**Verification (this session):**

- `./gradlew :examples:seashell-island:spring-service:test`
  — green (5 tests, 0 failures, 0 errors; the
  pre-existing `ExampleApplicationIT` and
  `ShellPaginationControllerIT` are unaffected by
  the JPQL `SELECT new` argument-list change; the
  `id` field flows through the `ShellRow`
  constructor cleanly).
- `./gradlew :examples:seashell-island:spring-service:generateOpenApi`
  — green; the regenerated `openapi.json` and
  `openapi.yaml` reflect the new `ShellRow.id`
  field.
- `./gradlew :examples:seashell-island:react-ui:generateTsClient`
  — green; the regenerated `types.gen.ts`,
  `default.d.ts`, and `services/seashell.gen.ts`
  reflect the new `id?: string` field.
- `./gradlew :examples:seashell-island:react-ui:pnpmInstall`
  — green; 61 new packages installed (the MUI
  peer deps + the linked library + the MUI
  X DataGrid hoisted from the library); the lockfile
  now contains the linked
  `archipelago-architecture-core-react-pagination`.
- `cd examples/seashell-island/react-ui && ./node_modules/.bin/tsc --noEmit`
  — green. The new `<PaginationTableDemo />` and
  the library's `<PaginatedTable<ShellRow>>` typecheck
  against the generated `ShellRow` shape.
- `./gradlew :examples:seashell-island:react-ui:assemble`
  — green. The new `PaginationTableDemo.tsx` is in
  the emitted `dist/`.
- `./gradlew :core:react:pagination:test` — green
  (14/14). No library regressions from the
  consumer work; the library was untouched this
  session.

**Out of scope (carried forward):**

- **The `useSeashellPage` hook shape from the
  original plan.** The plan described a hook that
  returns
  `{ data, isLoading, error, refetch, paginationModel, sortModel, setPaginationModel, setSortModel }`,
  which would be the right shape for an externally-
  controlled grid. The library doesn't expose
  those props; the consumer therefore renders
  `<PaginatedTable>` with the three required
  props and lets the library own the state. A
  future session can add the `usePaginatedQuery`
  hook + the controlled-mode props to the library
  (plan open-question #3) if a cross-component
  read cache becomes useful.
- **The federation singleton for
  `@mui/x-data-grid`** (deferred-step 7 from
  `pagination-table-skeleton.md`). Still pending;
  not in scope this session.
- **The dynamic `FilterCriteria` wiring on the
  BFF** (Session 2's empty-wiring path; plan lines
  474-481). The BFF's JPQL `WHERE 1=1` is unchanged
  this session.
- **Session 5 work** (plan lines 364-388): update
  `examples/seashell-island/README.md` Status +
  "What this example demonstrates" sections; final
  cross-references in
  `pagination-table-skeleton.md` +
  `react-openapi-client-pickup.md`; the full
  clean-clone smoke test. Not in scope this session.
- **The forms session** that motivated the
  `ShellRow.id` field this session. The id is in
  place; the form session is deferred.
- **Multi-filter `logicOperator` on the BFF**
  (plan lines 497-507). The wire contract doesn't
  support it; not in scope.

  dev-log.
- `dev-log/pagination/pagination-consumer-react-ui.md` — new.
  The per-session dev-log per `AGENTS.md` §5.
- `dev-log/openapi-static-gen/react-openapi-client-pickup.md` —
  appended a Session 4 pointer entry referencing
  this session's per-session dev-log. Matches the
  pattern Session 3 used for the same pointer.

