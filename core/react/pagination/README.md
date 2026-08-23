# core/react/pagination

Shared React library that wraps MUI X DataGrid (Community v7) for
server-paginated, server-sorted tables. Generic over `TRow`; the
consumer supplies `fetchPage`, `getRowId`, and `columns`. The
library is **generator-agnostic** by design and does not import
from any consumer's generated SDK.

## Purpose

Boilerplate-free server-side pagination + sort + filter for any
MUI X DataGrid. The library handles:

- The MUI ↔ framework wire-type translation
  (`paginationModel` + `sortModel` + `filterCriteria` →
  `PaginationRequest`).
- The `paginationModel` / `sortModel` state machine (controlled
  DataGrid, both `paginationMode="server"` and
  `sortingMode="server"`).
- Out-of-order request handling (a slower previous request
  cannot clobber a newer one).
- Error rendering as a `<div role="alert">` below the grid.
- Loading state via MUI's built-in `loading={isFetching}` prop.

## The `fetchPage` contract

The library is deliberately decoupled from any specific
generated client. The single data-fetching surface is a
`fetchPage` prop:

```ts
type FetchPage<TRow> = (
  request: PaginationRequest
) => Promise<PaginationResponse<TRow>>;
```

A consumer can supply any function with that signature:

```tsx
// Hand-rolled useQuery around a generated SDK
function useSeashellPage(): FetchPage<ShellRow> {
  return useCallback(async (request) => {
    const response = await seashellService.postPage({
      request,
      options: { signal: ... },
    });
    return response;
  }, [...]);
}
```

```tsx
// Hand-rolled useState + fetch (no useQuery)
function useSimplePage<TRow>(url: string): FetchPage<TRow> {
  return useCallback(async (request) => {
    const res = await fetch(url, {
      method: 'POST',
      body: JSON.stringify(request),
    });
    return res.json();
  }, [url]);
}
```

The library does not bundle `@tanstack/react-query`,
`@hey-api/openapi-ts`, or any other fetching library. The
Session 4 consumer (`examples/pagination/react-ui`) is the
first known caller.

## Public surface

| Export | Kind | Notes |
|--------|------|-------|
| `PaginatedTable<TRow>` | Component | The MUI X DataGrid wrapper. `TRow extends GridValidRowModel` (the MUI constraint). |
| `muiPaginationToRequest` | Function | Pure adapter. Maps `(model, sortModel, filterCriteria?)` → `PaginationRequest`. |
| `muiSortModelToSortBy` | Function | Pure adapter. Drops `sort: null`/`undefined` items, maps `'asc' \| 'desc'` → `ascending: boolean`. |
| `paginationResponseToMuiRowCount` | Function | Pure adapter. `response.totalCount ?? 0`. |
| `PaginationRequest` | Type | The framework wire request. Mirrors the generated `types.gen.ts` shape verbatim. |
| `PaginationResponse<T>` | Type | The framework wire response. |
| `SortBy` | Type | `{ columnName?: string; ascending?: boolean }`. |
| `FilterCriteria` | Type | `{ column?: string; value?: string; operator?: FilterOperator }`. |
| `FilterOperator` | Type | `'GREATER_THAN' \| 'LESS_THAN' \| 'EQUALS' \| 'CONTAINS' \| 'NOT_EQUALS' \| 'IS_NULL' \| 'IS_NOT_NULL'`. |

`MuiPaginationModel` and `MuiSortModel` are **internal** aliases
for MUI's `GridPaginationModel` and `GridSortModel` (imported
`import type` in `adapter.ts`). Consumers who need the MUI types
should import them directly from `@mui/x-data-grid`.

## Why a local copy of the four wire types?

The library defines `SortBy`, `FilterCriteria`, `PaginationRequest`,
and `PaginationResponse<T>` locally rather than re-importing them
from the consumer's generated `types.gen.ts`. The field names,
optionality, and the `FilterCriteria.operator` string-literal
union are kept **verbatim** to match the openapi generator's
output today, so a consumer whose generated types come from the
same generator (or any future one) can pass them directly to the
library without a cast.

The deliberate duplication keeps the library
generator-agnostic — re-importing the consumer's types would
couple the library to a specific client shape and break any
future fed-module load that uses a different generator. A future
session could centralize the types in a `core/react/types`
package; for now, the block comment at the top of
`src/adapter.ts` is the documentation.

## Translation rules

The adapter implements the rules in
`core/spring/pagination/README.md` lines 60-117
("Consumer compatibility") line-for-line:

- **Offset:** `start = page * pageSize`.
- **Sort:** drop `sort: null` items; map
  `sort: 'asc' | 'desc'` to `ascending: boolean`.
- **Filter:** pass `FilterCriteria[]` through unchanged.
- **Row count:** `response.totalCount` maps directly to MUI's
  `rowCount` prop; the adapter returns `0` if `totalCount` is
  missing.
- **Rows:** `response.items ?? []` (the wire shape marks
  `items` optional even though the BFF always sends it).

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide pin).
- **MUI X DataGrid:** `^7.0.0` (Community MIT license).
- **@emotion/react + @emotion/styled:** `^11.11.x` (MUI's
  required peer deps).

Bumping these requires a `package.json` edit + a
`pnpm-lock.yaml` refresh; there is no Gradle or plugin
constraint.

## Build and test

```bash
# Vitest suite (adapter + component tests). Alias of pnpmTest.
./gradlew :core:react:pagination:test

# TypeScript build (emits dist/ for downstream consumers).
# `archipelago.react-lib` registers `buildReactLib` (not the
# `java`-world `build`); `assemble` chains `buildReactLib`.
./gradlew :core:react:pagination:buildReactLib
./gradlew :core:react:pagination:assemble
```

The first run provisions Node 22.13.0 + pnpm via the
`com.github.node-gradle.node` plugin (already wired by
`archipelago.react-lib`). The pnpm setup resolves the latest
pnpm that the plugin downloads (pnpm 11+ as of this writing),
not the 9.5.0 from `gradle.properties` (that pin is honoured
when present in the pnpm version cache; the plugin picks the
highest available). Subsequent runs are incremental.

## Out of scope (carried forward from the plan)

- `usePaginatedQuery` hook (Open-question #3 in
  `dev-log/pagination-end-to-end-plan.md`).
- Federation singleton entry for `@mui/x-data-grid`
  (deferred-step 7 in `dev-log/pagination-table-skeleton.md`).
- Switching the Session 4 consumer from a hand-rolled
  `useQuery` to the generated `useGetPage` / `getPageOptions`
  / `getPageQueryKey` hooks (deferred until upstream Hey API
  ships a working TanStack plugin; see
  `dev-log/bug-8-tanstack-hooks-investigation.md`).
- Multi-filter `logicOperator` (the server contract doesn't
  support it; MUI Community only supports a single filter).
