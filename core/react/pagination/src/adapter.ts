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
    GridFilterModel,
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
 * Maps MUI's `{ page, pageSize }` + `sortModel` + `filterModel`
 * (plus optional caller-supplied `filterCriteria`) to a framework
 * `PaginationRequest`. Implements the translation rules in
 * `core/spring/pagination/README.md` lines 60-117 line-for-line.
 * Pure function — no React runtime; the MUI type imports are
 * compile-time only. Unit-testable in isolation.
 *
 * <p><b>Filter merge rules (Session A):</b>
 * <ul>
 *   <li>If both `filterModel` and the caller-supplied
 *       `filterCriteria` are present, the caller-supplied
 *       list wins on column collisions (the caller is
 *       authoritative for "this column has a fixed filter").
 *       Non-colliding entries from both are merged.</li>
 *   <li>If only `filterModel` is present, it is mapped via
 *       {@link muiFilterModelToFilterCriteria} and used directly.</li>
 *   <li>If only the caller-supplied `filterCriteria` is present,
 *       it is used as-is (back-compat with the pre-Session-A
 *       prop).</li>
 *   <li>If neither is present, the request has no
 *       `filterCriteria` (matching pre-Session-A behaviour).</li>
 * </ul>
 */
export function muiPaginationToRequest(
    model: GridPaginationModel,
    sortModel: GridSortModel = [],
    filterModel?: GridFilterModel,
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
    const merged = mergeFilterCriteria(
        muiFilterModelToFilterCriteria(filterModel),
        filterCriteria
    );
    if (merged && merged.length > 0) {
        request.filterCriteria = merged;
    }
    return request;
}

/**
 * Maps MUI's `filterModel.items` to a framework `FilterCriteria[]`.
 * MUI's `GridFilterItem.operator` is a string like `'contains'`,
 * `'equals'`, `'>'`, `'isEmpty'`; this function maps the
 * <b>seven operators the framework's `Operator` enum currently
 * supports</b> and drops everything else with a {@link console.warn}.
 *
 * <p>Sessions B and C add the missing MUI operators
 * (`'startsWith'`, `'endsWith'`, `'doesNotContain'`, `'>='`,
 * `'<='`, `'isAnyOf'`) — at that point the matching framework
 * enum members are added and this function grows accordingly.
 * Until then, a column that exposes a `startsWith` operator
 * will silently fail at the BFF: the framework does not
 * recognise `STARTS_WITH` in its enum.
 *
 * <p>The value is passed through unchanged. The framework's
 * `OperatorPredicates` is responsible for case-insensitivity
 * and LIKE-wildcard escaping on the server side.
 */
export function muiFilterModelToFilterCriteria(
    filterModel?: GridFilterModel
): FilterCriteria[] {
    if (!filterModel || !Array.isArray(filterModel.items)) {
        return [];
    }
    const out: FilterCriteria[] = [];
    for (const item of filterModel.items) {
        const mapped = mapSingleMuiOperator(item.operator);
        if (mapped === undefined) {
            // eslint-disable-next-line no-console
            console.warn(
                `PaginatedTable: MUI filter operator '${item.operator}' on column '${item.field}' is not supported by the framework and will be ignored.`
            );
            continue;
        }
        out.push({
            column: item.field,
            value: item.value == null ? undefined : String(item.value),
            operator: mapped,
        });
    }
    return out;
}

/**
 * Map a single MUI operator string to a framework `FilterOperator`.
 * Returns `undefined` for operators the framework doesn't
 * support yet (Sessions B/C add them).
 */
function mapSingleMuiOperator(
    muiOp: string | undefined
): FilterOperator | undefined {
    switch (muiOp) {
        case 'contains':    return 'CONTAINS';
        case 'equals':      return 'EQUALS';
        case '=':           return 'EQUALS';
        case '!=':          return 'NOT_EQUALS';
        case '>':           return 'GREATER_THAN';
        case '<':           return 'LESS_THAN';
        case 'isEmpty':     return 'IS_NULL';
        case 'isNotEmpty':  return 'IS_NOT_NULL';
        // Sessions B/C additions — currently dropped with a warn:
        // 'startsWith', 'endsWith', 'doesNotContain', '>=', '<=',
        // 'isAnyOf', 'doesNotEqual'.
        default:            return undefined;
    }
}

/**
 * Merge MUI-derived `FilterCriteria` with caller-supplied
 * `FilterCriteria`. Caller-supplied wins on column collisions;
 * both sides contribute their non-colliding entries. The
 * caller list's order is preserved; MUI-derived entries are
 * appended in the order MUI emitted them.
 */
function mergeFilterCriteria(
    fromFilterModel: FilterCriteria[],
    fromProp: FilterCriteria[] | undefined
): FilterCriteria[] | undefined {
    if (!fromProp || fromProp.length === 0) {
        return fromFilterModel.length > 0 ? fromFilterModel : undefined;
    }
    if (fromFilterModel.length === 0) {
        return fromProp;
    }
    const propColumns = new Set(
        fromProp
            .map((f) => f.column)
            .filter((c): c is string => typeof c === 'string')
    );
    const merged: FilterCriteria[] = [...fromProp];
    for (const f of fromFilterModel) {
        if (f.column && !propColumns.has(f.column)) {
            merged.push(f);
        }
    }
    return merged;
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


