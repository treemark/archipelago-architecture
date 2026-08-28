// PaginatedTable.tsx — generic MUI X DataGrid (Community v7)
// wrapper for server-paginated tables.
//
// The component is **generator-agnostic by design**: it accepts a
// `fetchPage` function that returns a `Promise<PaginationResponse<TRow>>`.
// The consumer wires its own data-fetching strategy (hand-rolled
// `useQuery` around a generated SDK, `useSWR`, a hand-rolled
// `useState` + `fetch`, or anything else) and the grid consumes the
// result. The library never imports from any generated client.
//
// Server-pagination contract:
//   * MUI emits a `paginationModel = { page, pageSize }`.
//   * MUI emits a `sortModel: { field, sort: 'asc' | 'desc' | null }[]`.
//   * The adapter (`adapter.ts`) maps both to the framework's
//     `PaginationRequest`.
//   * The grid re-renders when `fetchPage` resolves with a new
//     `response.items` / `response.totalCount`.
//   * `getRowId` is a required prop: the default array-index
//     fallback is wrong across server pages (per
//     `core/spring/pagination/README.md` line 108-110).
//
// Error path: a `<div role="alert">` renders below the grid
// (RTL-friendly). Loading path: delegated to MUI's built-in
// `loading={isFetching}` state — no overlay slot needed.

import { useEffect, useRef, useState } from 'react';
import {
    DataGrid,
    GridColDef,
    GridFilterModel,
    GridValidRowModel,
} from '@mui/x-data-grid';
import {
    MuiPaginationModel,
    MuiSortModel,
    PaginationRequest,
    PaginationResponse,
    muiPaginationToRequest,
    paginationResponseToMuiRowCount,
} from './adapter';

export interface PaginatedTableProps<TRow extends GridValidRowModel> {
    /** Column definitions, as you would pass to MUI's `<DataGrid>`. */
    columns: GridColDef<TRow>[];
    /**
     * The data fetcher. Receives a framework `PaginationRequest`
     * (mapped from MUI's `paginationModel` + `sortModel` by the
     * adapter) and must return the matching
     * `PaginationResponse<TRow>`. Called on mount and whenever
     * `paginationModel` or `sortModel` changes.
     */
    fetchPage: (request: PaginationRequest) => Promise<PaginationResponse<TRow>>;
    /**
     * Extracts a stable row identity for React's key. Required for
     * correctness with server-paginated data. The default
     * array-index fallback is wrong across pages.
     */
    getRowId: (row: TRow) => string;
    /** Initial page size. Default 10. */
    initialPageSize?: number;
    /**
     * Initial sort model. Default `[]` (no sort). The first item's
     * `field` must match a column key in `columns`; an unknown
     * `field` is a no-op (the BFF rejects unknown columns at query
     * time, which is intentional — see
     * `core/spring/pagination/README.md` lines 79-90).
     */
    initialSortModel?: MuiSortModel;
    /**
     * Optional caller-supplied filter criteria, applied to every
     * `fetchPage` call. Sessions B/C will introduce MUI-side
     * filter helpers (the per-column allowlist) that surface as
     * the grid's own `filterModel`; this prop is for
     * server-driven filters the consumer wants pinned across
     * every request.
     *
     * <p>Caller-supplied entries win on column collisions with the
     * grid's `filterModel` (see the merge rules on
     * {@link muiPaginationToRequest}). Multi-filter is out of
     * scope per
     * `dev-log/pagination-end-to-end-plan.md` line 478; MUI
     * Community supports single-filter, so consumers only ever
     * send one entry today.
     */
    filterCriteria?: PaginationRequest['filterCriteria'];
    /**
     * Optional controlled value for the type-ahead search input
     * rendered above the grid (Session C). The library renders
     * the input (and the debounced `fetchPage` re-fire) only
     * when **both** `searchText` and `onSearchTextChange` are
     * provided; pass `undefined` to either to opt out entirely.
     *
     * <p>The value flows into the framework's
     * `PaginationRequest.searchText` (sibling of
     * `filterCriteria`) after a debounce window (default
     * 250 ms; configurable via `searchTextDebounceMs`). The
     * server fans the trimmed value out across the
     * projection's string columns via an OR-composed JPA
     * `Specification` and AND-composes the result with the
     * `filterCriteria` list. Empty / blank values are dropped
     * client-side (not sent on the wire) and server-side
     * (no search clause).
     */
    searchText?: string;
    /**
     * Required when `searchText` is provided. The consumer's
     * state setter for the search input; the library calls it
     * on every keystroke. The debounce is applied to the
     * value that flows into the request — the controlled
     * value itself is updated immediately so the input stays
     * responsive.
     */
    onSearchTextChange?: (value: string) => void;
    /**
     * Debounce window for `searchText` before it flows into
     * the `fetchPage` request. Default 250 ms. Pass `0` to
     * disable the debounce (the value is then sent on every
     * keystroke). Only consulted when `searchText` and
     * `onSearchTextChange` are both provided.
     */
    searchTextDebounceMs?: number;
    /**
     * Initial filter model. Default `{ items: [] }` (no filter).
     * Session A wires the grid into `filterMode="server"`; the
     * grid's own filter cells drive this state, which is then
     * translated by `muiFilterModelToFilterCriteria` into the
     * framework's `FilterCriteria` shape. Session B adds the
     * `archipelagoFilterOperators` helper that consumers
     * attach to each `GridColDef.filterOperators` to constrain
     * the dropdown to the framework-supported set; the grid
     * itself never sets a default `filterOperators` list.
     */
    initialFilterModel?: GridFilterModel;
}

interface State<TRow> {
    data: TRow[];
    totalCount: number;
    isLoading: boolean;
    error: Error | null;
}

function emptyState<TRow>(): State<TRow> {
    return {
        data: [],
        totalCount: 0,
        isLoading: true,
        error: null,
    };
}

/**
 * Renders a server-paginated, server-sorted MUI X DataGrid. The
 * `fetchPage` prop is the only data-fetching surface; the
 * component does not bundle `useQuery`, `useSWR`, or any other
 * fetching library.
 */
export function PaginatedTable<TRow extends GridValidRowModel>({
    columns,
    fetchPage,
    getRowId,
    initialPageSize = 10,
    initialSortModel = [],
    filterCriteria,
    searchText,
    onSearchTextChange,
    searchTextDebounceMs = 250,
    initialFilterModel = { items: [] },
}: PaginatedTableProps<TRow>) {
    const [paginationModel, setPaginationModel] =
        useState<MuiPaginationModel>({ page: 0, pageSize: initialPageSize });
    const [sortModel, setSortModel] = useState<MuiSortModel>(initialSortModel);
    const [filterModel, setFilterModel] =
        useState<GridFilterModel>(initialFilterModel);
    const [state, setState] = useState<State<TRow>>(() => emptyState<TRow>());

    // Session C: debounced searchText. The controlled value
    // (searchText prop) updates immediately on every keystroke so
    // the input stays responsive; the value that flows into
    // `fetchPage` is held back by `searchTextDebounceMs` (default
    // 250 ms; pass 0 to disable). A `0` debounce is a no-op (the
    // effect re-fires on every keystroke), and a `null` or
    // `undefined` input means "no searchText field on the request"
    // (the adapter's `muiPaginationToRequest` already drops empty
    // values). The two effects share the same timer reference so
    // rapid keystrokes coalesce to a single re-fire.
    const [debouncedSearchText, setDebouncedSearchText] =
        useState<string | undefined>(searchText);
    useEffect(() => {
        if (searchText == null) {
            setDebouncedSearchText(undefined);
            return;
        }
        if (searchTextDebounceMs <= 0) {
            setDebouncedSearchText(searchText);
            return;
        }
        const timer = setTimeout(() => {
            setDebouncedSearchText(searchText);
        }, searchTextDebounceMs);
        return () => clearTimeout(timer);
    }, [searchText, searchTextDebounceMs]);

    // Track the latest request so an out-of-order response from a
    // previous (slower) request does not clobber a newer one.
    const requestSeq = useRef(0);

    useEffect(() => {
        const request = muiPaginationToRequest(
            paginationModel,
            sortModel,
            filterModel,
            filterCriteria,
            debouncedSearchText
        );
        const seq = ++requestSeq.current;
        setState((prev) => ({ ...prev, isLoading: true, error: null }));
        fetchPage(request)
            .then((response) => {
                if (seq !== requestSeq.current) {
                    return;
                }
                setState({
                    data: (response.items ?? []) as TRow[],
                    totalCount: paginationResponseToMuiRowCount(response),
                    isLoading: false,
                    error: null,
                });
            })
            .catch((err: unknown) => {
                if (seq !== requestSeq.current) {
                    return;
                }
                setState({
                    data: [],
                    totalCount: 0,
                    isLoading: false,
                    error:
                        err instanceof Error
                            ? err
                            : new Error(String(err)),
                });
            });
    }, [paginationModel, sortModel, filterModel, filterCriteria, debouncedSearchText, fetchPage]);

    // Session C: opt-in search input above the grid. The
    // input is only rendered when both `searchText` and
    // `onSearchTextChange` are provided; otherwise the
    // consumer is opting out of the type-ahead search and
    // the existing MUI grid (filter cells + sort + paging)
    // is the full surface. The input is a thin
    // `<input type="search">` with an aria-label so RTL
    // queries can target it; the consumer's
    // `onSearchTextChange` is the only state owner.
    const showSearchInput = searchText !== undefined && onSearchTextChange !== undefined;

    return (
        <div className="paginated-table">
            {showSearchInput && (
                <div className="paginated-table__search">
                    <input
                        type="search"
                        aria-label="Search"
                        placeholder="Search…"
                        value={searchText}
                        onChange={(e) => onSearchTextChange(e.target.value)}
                    />
                </div>
            )}
            <DataGrid<TRow>
                columns={columns}
                rows={state.data}
                rowCount={state.totalCount}
                loading={state.isLoading}
                getRowId={getRowId}
                paginationMode="server"
                sortingMode="server"
                // Session A: filter is now also server-side. This
                // is the fix for the "filter breaks when the user
                // paginates" bug (filterModel in the
                // client-side default would re-filter the new
                // 10-row page slice instead of the full set).
                // Session B: per-column `filterOperators` is the
                // consumer's responsibility (use
                // `archipelagoFilterOperators` to constrain the
                // dropdown to the framework-supported set); the
                // grid itself never sets a default
                // `filterOperators` list.
                // Session C: the type-ahead `searchText` input
                // is library-owned and rendered above the grid
                // (see the `showSearchInput` block); the grid's
                // own `filterModel` is for the per-column
                // dropdown filters, not the search input. Both
                // flow into `muiPaginationToRequest` and are
                // AND-composed server-side.
                filterMode="server"
                paginationModel={paginationModel}
                onPaginationModelChange={setPaginationModel}
                sortModel={sortModel}
                onSortModelChange={setSortModel}
                filterModel={filterModel}
                onFilterModelChange={setFilterModel}
            />
            {state.error && (
                <div className="paginated-table__error" role="alert">
                    Error: {state.error.message}
                </div>
            )}
        </div>
    );
}
