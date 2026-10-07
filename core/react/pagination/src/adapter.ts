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

import {
    GridFilterInputMultipleValue,
    GridFilterInputValue,
} from '@mui/x-data-grid';
import type {
    GridFilterModel,
    GridFilterOperator,
    GridPaginationModel,
    GridSortModel,
    GridValidRowModel,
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
    | 'IS_NOT_NULL'
    // Session B additions — the framework's Operator enum grew
    // to thirteen members. The MUI-side adapter is the
    // single source of truth for the framework ↔ MUI mapping;
    // see mapSingleMuiOperator and archipelagoFilterOperators
    // below. The 'Operator' type in the generated types.gen.ts
    // will catch up on the next generateReactApiClient run.
    | 'STARTS_WITH'
    | 'ENDS_WITH'
    | 'DOES_NOT_CONTAIN'
    | 'IS_ANY_OF'
    | 'GREATER_THAN_OR_EQUAL'
    | 'LESS_THAN_OR_EQUAL';

export interface FilterCriteria {
    column?: string;
    value?: string;
    operator?: FilterOperator;
}

/**
 * Mirrors the generated `PaginationRequest` type. `start` is the
 * server-side offset primitive; the UI hands MUI a
 * `{ page, pageSize }` pair and the adapter computes the offset.
 *
 * <p><b>Session C: type-ahead {@code searchText}.</b> A
 * sibling top-level field next to {@code filterCriteria}. The
 * server's BFF fans a non-empty {@code searchText} out across
 * the projection's string columns via an OR-composed JPA
 * {@code Specification} (see
 * {@code core/spring/jpa}'s
 * {@code JpaPaginationMapper.toSpecification(criteria, searchText, resolver, ...)}).
 * It is AND-composed with the {@code filterCriteria} list.
 * Empty / blank values are dropped by the adapter (not sent on
 * the wire) and by the BFF (no search clause). The library's
 * {@code <PaginatedTable>} renders a debounced text input
 * above the grid when both the {@code searchText} and
 * {@code onSearchTextChange} props are supplied; the value is
 * trimmed before being placed on the request.
 */
export interface PaginationRequest {
    sortBy?: SortBy[];
    filterCriteria?: FilterCriteria[];
    searchText?: string;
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
    filterCriteria?: FilterCriteria[],
    searchText?: string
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
    // Session C: type-ahead searchText. Trim and drop on
    // empty/whitespace so the BFF never sees a meaningless
    // value (the BFF also drops it via the framework's
    // JpaPaginationMapper overload, but trimming client-side
    // keeps the wire clean and matches what
    // muiFilterModelToFilterCriteria does for empty values).
    if (searchText != null) {
        const trimmed = searchText.trim();
        if (trimmed.length > 0) {
            request.searchText = trimmed;
        }
    }
    return request;
}

/**
 * Maps MUI's `filterModel.items` to a framework `FilterCriteria[]`.
 * MUI's `GridFilterItem.operator` is a string like `'contains'`,
 * `'equals'`, `'>'`, `'isEmpty'`; this function maps the
 * <b>thirteen operators the framework's `Operator` enum currently
 * supports</b> (Session B grew the set from seven) and drops
 * everything else with a {@link console.warn}.
 *
 * <p>Use the per-column `archipelagoFilterOperators` helper to
 * constrain the dropdown to the framework-supported set, so users
 * can't pick an operator that won't be sent. Without that
 * constraint, a column that exposes `startsWith` in MUI's
 * built-in default operators will have the filter entry dropped
 * with a `console.warn` here, and the rows will be unfiltered
 * for that column.
 *
 * <p>The value is passed through unchanged. The framework's
 * `OperatorPredicates` is responsible for case-insensitivity
 * and LIKE-wildcard escaping on the server side.
 *
 * <p><b>Empty values are dropped, not sent.</b> When a
 * value-taking operator (e.g. {@code 'equals'}) is selected
 * but the user hasn't typed anything yet — MUI emits the
 * filter item as soon as the user picks the operator from
 * the dropdown, with {@code value: ''} or {@code value:
 * undefined} — the entry is dropped entirely, as if the
 * user hadn't applied a filter yet. This avoids a transient
 * 400 from {@code POST /api/seashell/page} on every column
 * filter the user opens (the BFF's
 * {@code applyString} / {@code applyDate} / {@code applyEnum}
 * reject {@code null} values for value-taking operators).
 * Value-less operators ({@code IS_NULL} / {@code IS_NOT_NULL},
 * which intentionally have no input) are unaffected: the
 * value is irrelevant for them and the entry is always
 * sent.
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
        // Value-less operators intentionally have no input;
        // send the entry through with value=undefined.
        if (mapped === 'IS_NULL' || mapped === 'IS_NOT_NULL') {
            out.push({
                column: item.field,
                value: undefined,
                operator: mapped,
            });
            continue;
        }
        // Value-taking operators: drop the entry when the
        // user hasn't typed anything yet. MUI emits the
        // filter item as soon as the operator is picked,
        // typically with value === '' or value === undefined;
        // forwarding either would produce a 400 from the
        // BFF and a transient error in the grid.
        const raw = item.value;
        if (raw == null || (typeof raw === 'string' && raw.length === 0)) {
            continue;
        }
        out.push({
            column: item.field,
            value: String(raw),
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
        case '>=':          return 'GREATER_THAN_OR_EQUAL';
        case '<=':          return 'LESS_THAN_OR_EQUAL';
        case 'isEmpty':     return 'IS_NULL';
        case 'isNotEmpty':  return 'IS_NOT_NULL';
        case 'startsWith':    return 'STARTS_WITH';
        case 'endsWith':      return 'ENDS_WITH';
        case 'doesNotContain': return 'DOES_NOT_CONTAIN';
        case 'isAnyOf':       return 'IS_ANY_OF';
        // All currently-supported MUI operator strings are mapped.
        // Unrecognised strings are dropped with a console.warn
        // (see muiFilterModelToFilterCriteria). The previous
        // "Sessions B/C additions" comment is retired; if a new
        // MUI operator is added in a future MUI minor release
        // (e.g. 'between'), add the new case here AND in the
        // framework's Operator enum together.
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


/**
 * Coarse column-type tag the consumer passes to
 * {@link archipelagoFilterOperators} so the helper can pick
 * sensible MUI operator labels. The framework does NOT use
 * this for predicate semantics (the BFF validates the
 * operator against the column's JPA type at query time);
 * it only affects the human-readable `label` on each
 * `GridFilterOperator` entry. `'date'` and `'number'`
 * currently produce identical label sets; the split is
 * kept for forward-compatibility (a future session may
 * add a date-only operator or a number-only operator).
 */
export type ColumnType = 'string' | 'number' | 'date' | 'enum';

/**
 * Map each framework `FilterOperator` to the MUI input component
 * that knows how to read a user-entered value. This is the second
 * half of the framework ↔ MUI mapping: `FILTER_OPERATOR_TO_MUI`
 * picks the operator string, this map picks the input component
 * the grid renders for the value.
 *
 * <p><b>Why this matters (bugfix, post-Session B).</b> In
 * MUI X DataGrid v7.29, `GridFilterForm` checks
 * `currentOperator?.InputComponent` before rendering the value
 * field (see
 * {@code node_modules/@mui/x-data-grid/node/components/panel/filterPanel/GridFilterForm.js}
 * around lines 216, 244, 259, 376). If the operator entry omits
 * `InputComponent`, the grid renders the value field as `null`
 * — the user has nowhere to type — and an `eraseFilterValue` /
 * `eraseItemValue` side-effect on operator changes wipes whatever
 * the user has already typed. The net result is a
 * `filterItem.value` of `undefined` in the `onFilterModelChange`
 * payload, which the library's adapter forwards as-is, which the
 * BFF's `applyString` / `applyDate` / `applyEnum` rejects with
 * `PaginationValidationException("X value must not be null")` —
 * the visible symptom: a 400 from `POST /api/seashell/page` on
 * any column filter, and a 0-row "filtered" result in the grid.
 *
 * <p>For operators that take no value at all (`IS_NULL`,
 * `IS_NOT_NULL`), the entry must set `requiresFilterValue:
 * false` so the grid skips the value field entirely (per the
 * `GridFilterOperator` type docstring in
 * {@code @mui/x-data-grid/models/gridFilterOperator.d.ts}). The
 * `archipelagoFilterOperators` helper below sets
 * `requiresFilterValue: InputComponent !== undefined` to keep
 * the two halves of the contract in lockstep — the MUI v7
 * default is `true`, so we only override it for the two
 * value-less operators.
 *
 * <p>`IS_ANY_OF` is the one multi-value input — the framework's
 * `OperatorPredicates.isAnyOf` takes a comma-separated
 * `String`, so the adapter's `String(item.value)` cast turns
 * MUI's array value into `"a,b,c"` before sending. A future
 * session that wants a different on-the-wire shape can add a
 * dedicated `isAnyOfAdapter` here.
 */
const MUI_OPERATOR_INPUT: Record<FilterOperator, React.JSXElementConstructor<any> | undefined> = {
    EQUALS: GridFilterInputValue,
    NOT_EQUALS: GridFilterInputValue,
    CONTAINS: GridFilterInputValue,
    STARTS_WITH: GridFilterInputValue,
    ENDS_WITH: GridFilterInputValue,
    DOES_NOT_CONTAIN: GridFilterInputValue,
    IS_ANY_OF: GridFilterInputMultipleValue,
    IS_NULL: undefined,
    IS_NOT_NULL: undefined,
    GREATER_THAN: GridFilterInputValue,
    LESS_THAN: GridFilterInputValue,
    GREATER_THAN_OR_EQUAL: GridFilterInputValue,
    LESS_THAN_OR_EQUAL: GridFilterInputValue,
};

/**
 * Map each framework `FilterOperator` to its MUI counterpart
 * (the reverse of `mapSingleMuiOperator`). One source of
 * truth: both this map and `mapSingleMuiOperator` are
 * updated together when a new operator is added to the
 * framework's `Operator` enum. If you add a row here, the
 * compile-time exhaustiveness check on the framework-→-MUI
 * direction forces you to handle the new operator.
 */
const FILTER_OPERATOR_TO_MUI: Record<FilterOperator, string> = {
    EQUALS: 'equals',
    NOT_EQUALS: '!=',
    CONTAINS: 'contains',
    STARTS_WITH: 'startsWith',
    ENDS_WITH: 'endsWith',
    DOES_NOT_CONTAIN: 'doesNotContain',
    IS_ANY_OF: 'isAnyOf',
    IS_NULL: 'isEmpty',
    IS_NOT_NULL: 'isNotEmpty',
    GREATER_THAN: '>',
    LESS_THAN: '<',
    GREATER_THAN_OR_EQUAL: '>=',
    LESS_THAN_OR_EQUAL: '<=',
};

/**
 * Default human-readable labels per operator. The
 * framework's "filter" UX never ships a UI copywriter's
 * pass; the labels here are functional English. A
 * consumer that wants localised labels can post-process
 * the returned `GridFilterOperator[]` and override
 * `.label` per entry — the helper's only contract is
 * the `value` (which MUST match what
 * `mapSingleMuiOperator` accepts).
 */
const MUI_OPERATOR_LABELS: Record<ColumnType, Record<string, string>> = {
    string: {
        contains: 'contains',
        equals: 'equals',
        '!=': 'does not equal',
        startsWith: 'starts with',
        endsWith: 'ends with',
        doesNotContain: 'does not contain',
        isAnyOf: 'is any of',
        isEmpty: 'is empty',
        isNotEmpty: 'is not empty',
    },
    number: {
        equals: '=',
        '!=': '≠',
        '>': '>',
        '<': '<',
        '>=': '≥',
        '<=': '≤',
        isEmpty: 'is empty',
        isNotEmpty: 'is not empty',
    },
    date: {
        equals: '=',
        '!=': '≠',
        '>': 'after',
        '<': 'before',
        '>=': 'on or after',
        '<=': 'on or before',
        isEmpty: 'is empty',
        isNotEmpty: 'is not empty',
    },
    enum: {
        equals: 'is',
        '!=': 'is not',
        isAnyOf: 'is any of',
        isEmpty: 'is empty',
        isNotEmpty: 'is not empty',
    },
};

/**
 * Build the per-column `filterOperators` array for an MUI
 * `GridColDef`. The consumer passes the framework
 * `FilterOperator`s it wants exposed (one per row in the
 * MUI dropdown) plus a `columnType` tag so the helper can
 * pick the right MUI operator-string mapping and a
 * human-readable label. The returned array is suitable
 * for direct use as `columnDef.filterOperators`.
 *
 * <p>Why a helper instead of a hand-rolled array: keeping
 * the framework ↔ MUI mapping in one place (here AND in
 * `mapSingleMuiOperator`) means a new `Operator` enum
 * member is a single-file change. The exhaustiveness
 * check on `FILTER_OPERATOR_TO_MUI` (a `Record<FilterOperator,
 * string>`) will fail the TypeScript build if a new
 * member is added to the `FilterOperator` union without
 * a matching row here.
 *
 * <p>Server-side filter note: every returned entry's
 * `getApplyFilterFn` is `() => null`. This is the
 * documented MUI way to disable client-side filtering
 * for a column — the grid still renders the dropdown
 * and the input, but the row filter runs through the
 * BFF. The library's own `muiFilterModelToFilterCriteria`
 * reads the selected operator and converts it to the
 * framework `FilterOperator`; the framework then runs
 * the JPA predicate server-side.
 *
 * <p>Row-type generic: the function is generic over the
 * row model `R` (default `any`) so consumers can annotate
 * their column constants as `GridColDef<R>[]` and have
 * the returned entries satisfy the row-typed
 * `GridFilterOperator<R, any, any>[]` slot under MUI X
 * DataGrid v7's generic types. Without this generic, the
 * wide `GridFilterOperator[]` return type forces the
 * entries to `GridFilterOperator<any, any, any>[]`, which
 * is not assignable to the row-typed column definition.
 * Callers that don't need the row-type link can simply
 * call the helper without specifying `R` — `R` defaults
 * to `any`, preserving the historical signature.
 */
export function archipelagoFilterOperators<R extends GridValidRowModel = any>(
    columnType: ColumnType,
    frameworkOperators: FilterOperator[]
): GridFilterOperator<R, any, any>[] {
    const labels = MUI_OPERATOR_LABELS[columnType];
    return frameworkOperators.map((op) => {
        const muiValue = FILTER_OPERATOR_TO_MUI[op];
        // The fallback label is the framework's enum name —
        // readable enough, and the TypeScript build would
        // have already caught a missing row in
        // FILTER_OPERATOR_TO_MUI.
        const label = labels[muiValue] ?? op;
        // The InputComponent / requiresFilterValue pair is
        // the fix for the Session B "filter value is
        // missing" bug. See MUI_OPERATOR_INPUT's docstring
        // for the full MUI v7 GridFilterForm rationale. We
        // omit `InputComponent` (not set it to `undefined`)
        // when the operator is value-less, so the resulting
        // entry matches the type exactly and the grid's
        // truthiness check on `currentOperator.InputComponent`
        // takes the "no input" path cleanly.
        const InputComponent = MUI_OPERATOR_INPUT[op];
        return {
            value: muiValue,
            label,
            getApplyFilterFn: () => null,
            ...(InputComponent ? { InputComponent } : {}),
            requiresFilterValue: InputComponent !== undefined,
        };
    });
}


