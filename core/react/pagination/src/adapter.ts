// adapter.ts — pure structural adapter for the
// `core/react/pagination` library.
//
// This module deliberately duplicates four types from the
// generated `types.gen.ts` shape: `SortBy`, `FilterCriteria`,
// `PaginationRequest`, and `PaginationResponse<T>`. The duplication
// is intentional — the library is generator-agnostic by design and
// must NOT import from any consumer's generated SDK. The field
// names, optionality, and the `FilterCriteria.operator` string
// literals are kept **verbatim** to match what the openapi
// generator emits today, so a consumer whose generated types come
// from the same generator (or any future one) can pass them
// directly to the library without a cast.
//
// The MUI-side types (`GridPaginationModel`, `GridSortModel`)
// are re-exported from `@mui/x-data-grid` directly. The library
// is tightly coupled to MUI X DataGrid v7 anyway (the
// `<PaginatedTable>` component renders a real `<DataGrid>`),
// so the structural indirection would only delay type errors
// at the consumer boundary. Consumers using a different MUI
// major version would hit a normal `peerDependencies` warning,
// not a structural type error.
//
// Translation rules (authoritative source:
// `core/spring/pagination/README.md` lines 60-117):
//   * Offset: `start = page * pageSize`.
//   * Sort: drop `sort: null` items; map `sort: 'asc' | 'desc'`
//     to `ascending: boolean`.
//   * Filter: pass `FilterCriteria[]` through unchanged.
//   * Row count: `response.totalCount` maps directly to the MUI
//     `rowCount` prop.
//   * Rows: `response.items ?? []` (the wire shape marks `items`
//     optional even though the BFF always sends it).
//
// This module imports nothing from React. It does import the
// MUI types (for `GridPaginationModel` / `GridSortModel`)
// because the adapter is the boundary where the MUI types
// become the framework's `PaginationRequest`.

import type {
    GridPaginationModel,
    GridSortModel,
} from '@mui/x-data-grid';

/**
 * Mirrors the generated `SortBy` type
 * (`examples/pagination/react-ui/src/api/generated/default/types.gen.ts`).
 * Field names are kept verbatim so consumer-generated types
 * round-trip without a cast.
 */
export interface SortBy {
    columnName?: string;
    ascending?: boolean;
}

/**
 * Mirrors the generated `FilterCriteria` type. `operator` is the
 * same string-literal union the openapi generator emits today;
 * the library passes the value through to the BFF unchanged.
 */
export type FilterOperator =
    | 'GREATER_THAN'
    | 'LESS_THAN'
    | 'EQUALS'
    | 'CONTAINS'
    | 'NOT_EQUALS'
    | 'IS_NULL'
    | 'IS_NOT_NULL';

export interface FilterCriteria {
    column?: string;
    value?: string;
    operator?: FilterOperator;
}

/**
 * Mirrors the generated `PaginationRequest` type. `start` is the
 * server-side offset primitive; the UI hands MUI a
 * `{ page, pageSize }` pair and the adapter computes the offset.
 */
export interface PaginationRequest {
    sortBy?: SortBy[];
    filterCriteria?: FilterCriteria[];
    start?: number;
    pageSize?: number;
}

/**
 * Mirrors the generated `PaginationResponse<T>` type. `items` is
 * the page slice; `totalCount` is the unpaged count for `rowCount`.
 */
export interface PaginationResponse<T> {
    items?: T[];
    start?: number;
    totalCount?: number;
}

// Re-export the MUI types under the library's preferred names
// so the public surface (and the `PaginatedTable` component's
// prop types) reads as `<PaginatedTable<TRow>>` not
// `<PaginatedTable<TRow, GridPaginationModel, GridSortModel>>`.
export type { GridPaginationModel as MuiPaginationModel };
export type { GridSortModel as MuiSortModel };

/**
 * Maps MUI's `{ page, pageSize }` + `sortModel` (plus optional
 * `filterCriteria`) to a framework `PaginationRequest`. Implements
 * the translation rules in `core/spring/pagination/README.md`
 * lines 60-117 line-for-line. Pure function — no React runtime;
 * the MUI type imports are compile-time only. Unit-testable in
 * isolation.
 */
export function muiPaginationToRequest(
    model: GridPaginationModel,
    sortModel: GridSortModel = [],
    filterCriteria?: FilterCriteria[]
): PaginationRequest {
    const start = model.page * model.pageSize;
    const sortBy = muiSortModelToSortBy(sortModel);
    const request: PaginationRequest = {
        start,
        pageSize: model.pageSize,
    };
    if (sortBy.length > 0) {
        request.sortBy = sortBy;
    }
    if (filterCriteria && filterCriteria.length > 0) {
        request.filterCriteria = filterCriteria;
    }
    return request;
}

/**
 * Maps MUI's `sortModel` to the framework's `SortBy[]`. Drops
 * items whose `sort` is `null` (MUI's "in the model but unsorted"
 * tri-state) or `undefined` (a state some MUI versions emit
 * when a header is clicked but the sort hasn't been applied
 * yet). `ascending = sort === 'asc'` after the null/undefined
 * filter.
 */
export function muiSortModelToSortBy(sortModel: GridSortModel): SortBy[] {
    const result: SortBy[] = [];
    for (const item of sortModel) {
        if (item.sort == null) {
            continue;
        }
        result.push({
            columnName: item.field,
            ascending: item.sort === 'asc',
        });
    }
    return result;
}

/**
 * Extracts the MUI `rowCount` value from a `PaginationResponse`.
 * Returns 0 if `totalCount` is missing (the wire shape marks it
 * optional, and the BFF can return `null` on an empty page).
 */
export function paginationResponseToMuiRowCount(
    response: PaginationResponse<unknown>
): number {
    return response.totalCount ?? 0;
}


