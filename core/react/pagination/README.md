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
| `PaginatedTable<TRow>` | Component | The MUI X DataGrid wrapper. `TRow extends GridValidRowModel` (the MUI constraint). Accepts optional `searchText` + `onSearchTextChange` props (Session C) that render a debounced type-ahead search input above the grid. |
| `muiPaginationToRequest` | Function | Pure adapter. Maps `(model, sortModel, filterModel?, filterCriteria?, searchText?)` → `PaginationRequest`. Empty / blank `searchText` is dropped. |
| `muiSortModelToSortBy` | Function | Pure adapter. Drops `sort: null`/`undefined` items, maps `'asc' \| 'desc'` → `ascending: boolean`. |
| `paginationResponseToMuiRowCount` | Function | Pure adapter. `response.totalCount ?? 0`. |
| `archipelagoFilterOperators` | Function | Pure helper. Maps a per-column allowlist of framework `FilterOperator`s to the MUI `GridFilterOperator[]` shape that `GridColDef.filterOperators` expects. See "The `archipelagoFilterOperators` helper" below. |
| `PaginationRequest` | Type | The framework wire request. Mirrors the generated `types.gen.ts` shape verbatim. |
| `PaginationResponse<T>` | Type | The framework wire response. |
| `SortBy` | Type | `{ columnName?: string; ascending?: boolean }`. |
| `FilterCriteria` | Type | `{ column?: string; value?: string; operator?: FilterOperator }`. |
| `FilterOperator` | Type | `'GREATER_THAN' \| 'LESS_THAN' \| 'EQUALS' \| 'CONTAINS' \| 'NOT_EQUALS' \| 'IS_NULL' \| 'IS_NOT_NULL' \| 'STARTS_WITH' \| 'ENDS_WITH' \| 'DOES_NOT_CONTAIN' \| 'IS_ANY_OF' \| 'GREATER_THAN_OR_EQUAL' \| 'LESS_THAN_OR_EQUAL'`. The thirteen-member set is the framework's `core/spring/pagination/.../model/Operator` enum, mirrored verbatim. |
| `ColumnType` | Type | `'string' \| 'number' \| 'date' \| 'enum'`. Coarse column-type tag passed to `archipelagoFilterOperators`; the framework does not use it for predicate semantics (the BFF validates at query time), only for picking the right MUI operator label. |
| `MuiGridFilterOperator` | Type | Re-export of MUI's `GridFilterOperator` for library consumers who need the type but want to keep their import surface narrow. |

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

## The `archipelagoFilterOperators` helper

The library exposes a small helper that constrains the
per-column MUI operator dropdown to the framework-supported
set. Without this, the user could pick an MUI operator
(e.g. `startsWith` on a `string` column) that the framework
BFF would silently drop with a `console.warn` —
`muiFilterModelToFilterCriteria` only knows the framework
operators, and the grid would show the rows unfiltered for
that column.

The helper takes a per-column allowlist of framework
`FilterOperator`s plus a `ColumnType` tag (used to pick the
right MUI operator label; the framework does not use it for
predicate semantics — the BFF validates at query time), and
returns a `GridFilterOperator[]` suitable for direct use as
`columnDef.filterOperators`. Every returned entry's
`getApplyFilterFn` returns `null` (the documented MUI way
to disable client-side filtering for a column — the grid
still renders the dropdown, but the filter runs through the
BFF). Every value-taking entry also sets `InputComponent`
(either `GridFilterInputValue` or `GridFilterInputMultipleValue`
for `IS_ANY_OF`) so MUI v7's `GridFilterForm` actually renders
the value input; without it, the grid renders the input as
`null` and erases the typed value on operator changes (see
`MUI_OPERATOR_INPUT`'s docstring in `src/adapter.ts` for the
MUI source-line references). Value-less operators
(`IS_NULL` / `IS_NOT_NULL`) set `requiresFilterValue: false`
instead.

```tsx
import { archipelagoFilterOperators } from 'archipelago-architecture-core-react-pagination';
import type { FilterOperator } from 'archipelago-architecture-core-react-pagination';

const STRING_OPERATORS: FilterOperator[] = [
  'EQUALS', 'NOT_EQUALS', 'CONTAINS',
  'STARTS_WITH', 'ENDS_WITH', 'DOES_NOT_CONTAIN',
  'IS_NULL', 'IS_NOT_NULL',
];

const columns: GridColDef<ShellRow>[] = [
  {
    field: 'species',
    headerName: 'Species',
    filterOperators: archipelagoFilterOperators('string', STRING_OPERATORS),
  },
  // ... other columns
];
```

The framework ↔ MUI mapping lives in one place
(`FILTER_OPERATOR_TO_MUI` and `mapSingleMuiOperator` in
`src/adapter.ts`); adding a new `Operator` enum member is a
single-file change, and the `Record<FilterOperator, string>`
exhaustiveness check forces both sides to be updated
together. The example consumer
(`examples/pagination/react-ui/src/PaginationTableDemo.tsx`)
uses this helper on every column.

## Translation rules

The adapter implements the rules in
`core/spring/pagination/README.md` lines 60-117
("Consumer compatibility") line-for-line:

- **Offset:** `start = page * pageSize`.
- **Sort:** drop `sort: null` items; map
  `sort: 'asc' | 'desc'` to `ascending: boolean`.
- **Filter:** pass `FilterCriteria[]` through, with two
  drop-rules. (1) Value-less entries (`IS_NULL` /
  `IS_NOT_NULL`) are passed through with `value: undefined`
  — the value is irrelevant for those operators. (2)
  Value-taking entries whose value is `null`, `undefined`,
  or an empty string are **dropped entirely** — MUI emits
  the filter item as soon as the user picks the operator
  from the dropdown but before the user types anything,
  and forwarding the empty value would produce a 400 from
  the BFF's `applyString` / `applyDate` / `applyEnum`
  ("X value must not be null"). This is the difference
  between "the user has a filter dialog open but hasn't
  applied it yet" and "the user typed a value and applied
  a filter" — only the latter reaches the wire.
- **Row count:** `response.totalCount` maps directly to MUI's
  `rowCount` prop; the adapter returns `0` if `totalCount` is
  missing.
- **Rows:** `response.items ?? []` (the wire shape marks
  `items` optional even though the BFF always sends it).
- **`searchText` (Session C, type-ahead):** the
  optional `searchText?: string` 5th argument to
  `muiPaginationToRequest` is trimmed and placed on the
  request as `request.searchText` when non-empty; the BFF
  OR-fans it across the projection's string columns and
  AND-composes with the `filterCriteria` list. The
  `<PaginatedTable>` component debounces the value by
  250 ms (configurable via the `searchTextDebounceMs`
  prop; pass `0` to disable) before calling
  `muiPaginationToRequest`, so a fast typist coalesces
  keystrokes into a single `fetchPage`. The debounce
  applies to the value that flows into the request only;
  the controlled input updates immediately so the input
  stays responsive.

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
- `@mui/x-data-grid` version coordination across the host
  + any hosted island (formerly the federation-era
  `federationShared` singleton-entry deferred step 7 from
  `dev-log/pagination-table-skeleton.md`; after the
  iframe-mount pivot in Session I / K.1, `<IslandMount>`
  isolates each side's bundle — each consumer pins its
  own `@mui/x-data-grid` version independently and the
  atoll host never imports the island's grid component).
- Switching the Session 4 consumer from a hand-rolled
  `useQuery` to the generated `useGetPage` / `getPageOptions`
  / `getPageQueryKey` hooks (deferred until upstream Hey API
  ships a working TanStack plugin; see
  `dev-log/bug-8-tanstack-hooks-investigation.md`).
- Multi-filter `logicOperator` (the server contract doesn't
  support it; MUI Community only supports a single filter).
