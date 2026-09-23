# Server-side pagination model — MUI X DataGrid validation

## Summary

Pre-Session-3 validation pass for
`dev-log/pagination/pagination-end-to-end-plan.md`. Confirmed that the
existing server-side contract in `core/spring/pagination` +
`examples/seashell-island/spring-service/.../ShellPaginationController`
round-trips cleanly with a MUI X DataGrid (Community) consumer
using `paginationMode="server"` + `sortingMode="server"` + the
`useQuery` data-fetcher pattern, **without any server-side
code change**. The two real gaps (MUI operator names vs the
`Operator` enum, the `String`-typed `FilterCriteria.value`)
are adapter concerns that belong in Session 3's
`core/react/pagination` lib, not on the server.

The output of the validation is a single new section in
`core/spring/pagination/README.md` ("Consumer compatibility")
documenting the field-by-field mapping so the Session 3
author (and any future consumer) doesn't have to dig through
the MUI X docs to confirm round-trippability. A multi-filter
TODO is also added to the plan's "Out of scope" section as
the user requested.

## What was validated

For each MUI X DataGrid server-side concept, the
corresponding server field, and the verdict:

- **Pagination.** `paginationModel = { page, pageSize }` ↔
  `PaginationRequest.start + pageSize` (offset derivation in
  the adapter: `start = page * pageSize`). `rowCount` ↔
  `PaginationResponse.totalCount`. `rows` ↔
  `PaginationResponse.items`. All four are a clean mapping.
  The server's `start / pageSize` integer division in
  `PaginationMapper.toPageable` is intentional and matches
  the "page that contains row N" semantics.
- **Sort.** `GridSortItem = { field, sort: 'asc'|'desc'|null }`
  ↔ `SortBy = { columnName, ascending }`. Two translation
  rules: `sort: null` items are dropped before sending (the
  server is bi-state); `field` must match the JPQL projection
  alias in the repository's `SELECT new` clause.
  Pass-through-and-fail-at-query-time for unknown columns is
  already documented in the existing README and is
  intentional. Multi-column sort is Pro-only (out of scope
  per plan decision #2); the server already supports it via
  `List<SortBy>`.
- **Filter.** `GridFilterItem = { field, operator, value }` ↔
  `FilterCriteria = { column, value, operator }`. Two
  translation concerns: the operator **name** (MUI uses
  lowercase symbolic strings, the server uses SCREAMING_SNAKE_CASE
  enum names) and the **value typing** (MUI sends
  `unknown`, the server is `String`). Both are translation
  tables in the adapter, well-bounded (~10 operator
  mappings, one `valueFormatter` per non-string column
  type). Multi-filter (`logicOperator: 'and'|'or'`) is not
  in this server contract — MUI Community only supports a
  single filter, so the field is effectively unused until
  the consumer migrates to Pro; **TODO recorded** in the
  plan's "Out of scope" section per user request.
- **Row identity.** `getRowId` is a consumer-supplied
  callback (UI-only); the server carries no row-identity
  concept. The Session 3 adapter should require the
  consumer to supply `getRowId` for correctness.
- **Loading / error.** MUI has no `isLoading` / `isError`
  props on the grid itself; the convention is
  `loading={isFetching}` + an empty `rows` on error, driven
  by the consumer's `useQuery` wrapper. The BFF's
  `PaginationExceptionHandler` (example-scoped, maps
  `PaginationValidationException` → 400 with a structured
  JSON body) is already in place and sufficient.

## What was NOT changed (server-side)

- No new fields on `PaginationRequest`.
- No new fields on `PaginationResponse`.
- No new fields on `SortBy` / `FilterCriteria` / `Operator`.
- No new methods on `PaginationMapper` /
  `JpaPaginationMapper`.
- No new BFF endpoints, no IT changes.

This is the deliberate outcome: the server is **not** the
right place to absorb MUI X's quirks. The `Operator` naming
style and the `String`-typed `value` are policy choices
that the framework makes on its own terms; the adapter is
where they meet MUI X's wire format.

## What WAS changed (docs only)

1. `core/spring/pagination/README.md` — appended a new
   "Consumer compatibility" section between "Usage" and
   "Versioning". Documents the offset derivation, the
   sort `null` rule, the operator name-mapping
   responsibility, the `value: String` contract for
   non-string columns (with the `LocalDate` →
   ISO-8601 example), the `getRowId` consumer-side
   requirement, and the loading/error convention.
2. `dev-log/pagination/pagination-end-to-end-plan.md` — added a new
   bullet to the "Out of scope (deferred to follow-up
   sessions)" section: multi-filter
   (`logicOperator: 'and'|'or'`) on the BFF is not
   required for Community and not in scope; if/when the
   consumer migrates to Pro, the change is a top-level
   `logicOperator` field on `PaginationRequest` plus a
   JPA-side `Specification.and(...)` / `.or(...)`
   builder. This is per the user's option 3 in the
   plan-mode discussion.
3. This dev-log file.

## Recommended next steps

- **Session 3** proceeds per the plan on a server contract
  that is now explicitly documented as round-trippable with
  a MUI X DataGrid Community consumer. The new
  "Consumer compatibility" section in
  `core/spring/pagination/README.md` is the entry point for
  the Session 3 author; the operator name-mapping table and
  the `value` formatting rules land inside
  `core/react/pagination/src/main/tsx/adapter.ts` (or
  equivalent path in the lib), with Vitest cases for each
  mapping.
- **The pre-session3 home page** (`HomePage.tsx` +
  `PaginationPanel.tsx` placeholder) is unaffected. Session
  4 will fill in the placeholder with a `<PaginatedTable>`
  instance driven by the new lib.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/pagination/README.md` | 2026-08-23 11:55 | Appended a "Consumer compatibility" section between "Usage" and "Versioning" documenting the field-by-field mapping between the framework's wire contract and MUI X DataGrid's server-side API (pagination, sort, filter, row identity, loading/error). |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-23 11:55 | Added a new bullet to the "Out of scope (deferred to follow-up sessions)" section: multi-filter (`logicOperator: 'and'\|'or'`) on the BFF is deferred until the consumer migrates to MUI X Pro. |
| `dev-log/pagination/pagination-server-mui-datagrid-validation.md` | 2026-08-23 11:55 | New dev-log file (this file). Per `AGENTS.md` §5. |

