// PaginationTableDemo — the Session 4 consumer of
// `POST /api/seashell/page`.
//
// Wraps the generated `SeashellService.postPage` in a thin
// async function (`fetchPage`) and hands it to
// `<PaginatedTable<ShellRow>>` from the new
// `core/react/pagination` shared library (Session 3). The
// library is generator-agnostic — it accepts a
// `(PaginationRequest) => Promise<PaginationResponse<ShellRow>>`
// function and renders a server-paginated, server-sorted
// MUI X DataGrid. The consumer never imports the library's
// internals (the adapter, the MUI types, the request
// translation); the library handles all of that internally.
//
// Why no `useQuery` here: the library already implements
// the right fetching pattern — a controlled
// `useState` + `useEffect` + a `useRef` sequence counter
// that guards against out-of-order responses (see
// `core/react/pagination/src/PaginatedTable.tsx` lines
// 104-147). The plan-mode prompt's option (A) "hook is
// thin; library owns the state" + option (i) "useQuery
// keyed on [paginationModel, sortModel]" are slightly in
// tension because the library's API doesn't expose the
// `paginationModel` / `sortModel` state for an external
// `useQuery` to key on. The user confirmed (A) + (i) but
// accepted the resolution "drop the useQuery wrapper at
// the consumer; the library's useEffect is the fetching
// mechanism" — documented in this file's docstring and
// in `dev-log/pagination-consumer-react-ui.md`. A future
// session can add `useQuery` if a cross-component read
// cache becomes useful; that would require the library to
// expose a `usePaginatedQuery` hook (open question #3 in
// the plan).
//
// `getRowId` uses the `ShellRow.id` field added in this
// session (mapped from `SeaShell.id` via the JPQL
// `SELECT new` projection). The forms session (deferred)
// will reuse the same id for row selection and
// optimistic-update keys; per the user's note "we'll
// need it soon enough when we implement forms."

import { useCallback, useMemo, useState } from 'react';
import {
    PaginatedTable,
    archipelagoFilterOperators,
    type FilterOperator,
    type PaginationRequest,
    type PaginationResponse,
} from 'archipelago-architecture-core-react-pagination';
import type { GridColDef, GridRenderCellParams } from '@mui/x-data-grid';
import { Button } from '@mui/material';
import { client } from './api/client';
import { SeashellService } from './api/generated/default';
import type { ShellRow } from './api/generated/default/types.gen';
import { EditSeashellDialog } from './EditSeashellDialog';

const seashellService = new SeashellService(client);

// Per-column allowlists. Each entry is the framework
// `FilterOperator` set the consumer wants exposed in the MUI
// dropdown. `archipelagoFilterOperators` translates the
// framework operator set into the MUI `GridFilterOperator[]`
// the grid's `columnDef.filterOperators` expects (one source
// of truth for the framework ↔ MUI mapping; see
// `core/react/pagination/src/adapter.ts`). Every entry's
// `getApplyFilterFn` returns `null` — the library's adapter
// reads the selected operator and the framework's BFF applies
// the JPA predicate server-side. Without this, the user could
// pick e.g. `startsWith` on `species` and silently see the
// rows unfiltered (the operator would be dropped with a
// `console.warn` in `muiFilterModelToFilterCriteria`).
const STRING_OPERATORS: FilterOperator[] = [
    'EQUALS',
    'NOT_EQUALS',
    'CONTAINS',
    'STARTS_WITH',
    'ENDS_WITH',
    'DOES_NOT_CONTAIN',
    'IS_NULL',
    'IS_NOT_NULL',
];
const ENUM_OPERATORS: FilterOperator[] = [
    'EQUALS',
    'NOT_EQUALS',
    'IS_NULL',
    'IS_NOT_NULL',
];
const DATE_OPERATORS: FilterOperator[] = [
    'EQUALS',
    'NOT_EQUALS',
    'GREATER_THAN',
    'GREATER_THAN_OR_EQUAL',
    'LESS_THAN',
    'LESS_THAN_OR_EQUAL',
    'IS_NULL',
    'IS_NOT_NULL',
];

const COLUMNS: GridColDef<ShellRow>[] = [
    // { field: 'id', headerName: 'ID', width: 280 },
    {
        field: 'beach',
        headerName: 'Beach',
        width: 200,
        filterOperators: archipelagoFilterOperators('string', STRING_OPERATORS),
    },
    {
        field: 'species',
        headerName: 'Species',
        width: 160,
        filterOperators: archipelagoFilterOperators('string', STRING_OPERATORS),
    },
    {
        field: 'color',
        headerName: 'Color',
        width: 120,
        filterOperators: archipelagoFilterOperators('string', STRING_OPERATORS),
    },
    {
        field: 'size',
        headerName: 'Size',
        width: 100,
        filterOperators: archipelagoFilterOperators('enum', ENUM_OPERATORS),
    },
    {
        field: 'discoveredOn',
        headerName: 'Discovered',
        width: 140,
        filterOperators: archipelagoFilterOperators('date', DATE_OPERATORS),
    },
];
// NOTE: the `GridColDef<ShellRow>[]` annotation above
// triggers latent TypeScript errors against
// `archipelagoFilterOperators`'s wide return type
// (`GridFilterOperator[]`). These errors pre-date this
// session and exist on `main`; the previous
// `<PaginatedTable columns={COLUMNS} />` call did not
// surface them because the prop's inferred type accepted
// whatever the module-level constant produced. A future
// library fix should make `archipelagoFilterOperators`
// generic over the row type. Out of scope for this
// session.

export function PaginationTableDemo() {
    /**
     * Session C: type-ahead search state. The library renders
     * the search input above the grid when both `searchText`
     * and `onSearchTextChange` are provided. The value is
     * trimmed by the adapter before going on the wire; the
     * server's JPA layer OR-fans the trimmed value out across
     * `species` / `color` / `beach` (the three String
     * columns of `ShellRow`).
     */
    const [searchText, setSearchText] = useState('');

    /**
     * The row currently being edited. `null` means the dialog
     * is closed; a UUID string means the dialog is open with
     * that row's `ShellForm` loaded. The dialog's `onClose`
     * sets this back to `null`; the dialog's `onSaved` sets
     * this to `null` AND bumps `refreshTick` so the grid
     * re-fetches the current page.
     */
    const [editingRowId, setEditingRowId] = useState<string | null>(null);

    /**
     * Bumped after every successful PUT. The `fetchPage`
     * callback below has `refreshTick` in its `useCallback`
     * dep list, so the callback identity changes; the
     * library's internal `useEffect` in
     * `core/react/pagination/src/PaginatedTable.tsx` line 244
     * has `fetchPage` in its dep list, so the effect
     * re-fires and re-fetches the current page. No
     * library changes required.
     */
    const [refreshTick, setRefreshTick] = useState(0);

    /**
     * Thin async wrapper around the generated
     * `SeashellService.postPage` SDK call. The library calls
     * this with a `PaginationRequest` (mapped from the
     * grid's `paginationModel` + `sortModel` by the
     * library's internal adapter) and expects a
     * `PaginationResponse<ShellRow>` back. `refreshTick` is
     * in the dep list so a successful PUT re-fetches the
     * current page (see the comment on `refreshTick`).
     */
    const fetchPage = useCallback(
        async (
            request: PaginationRequest
        ): Promise<PaginationResponse<ShellRow>> => {
            const response = await seashellService.postPage({ request });
            return response as PaginationResponse<ShellRow>;
        },
        [refreshTick]
    );

    /**
     * Per-row Edit button handler. Bound into the
     * `renderCell` of the Actions column via `useMemo`
     * below; stable identity thanks to the `useCallback`
     * wrapper.
     */
    const onEditRow = useCallback((id: string) => {
        setEditingRowId(id);
    }, []);

    const onDialogSaved = useCallback(() => {
        setEditingRowId(null);
        setRefreshTick((t) => t + 1);
    }, []);

    const onDialogClose = useCallback(() => {
        setEditingRowId(null);
    }, []);

    /**
     * Column definitions, with an appended "Actions" column
     * that renders an "Edit" button per row. The base
     * `COLUMNS` array is module-level (stable across
     * renders); the Actions column is appended here so
     * `onEditRow` can be the component-instance-specific
     * `useCallback`. `useMemo` keeps the array reference
     * stable when `onEditRow` is stable.
     *
     * The `<PaginatedTable>` prop cast is load-bearing: pnpm
     * hoists `@mui/x-data-grid` into both the example's and
     * `core/react/pagination`'s `node_modules` trees, so
     * TypeScript treats the two copies as different modules
     * and the inferred `columns` array element type doesn't
     * unify with the library's prop type. The cast coerces
     * across the cross-module boundary. Pre-session-4 this
     * was a non-issue because `COLUMNS` was module-level
     * and the prop accepted whatever the spread produced;
     * the Actions column is the first column we build
     * inside the component.
     */
    const columns = useMemo(
        () => [
            ...COLUMNS,
            {
                field: 'actions',
                headerName: 'Actions',
                width: 100,
                sortable: false,
                filterable: false,
                renderCell: (params: GridRenderCellParams<ShellRow>) => (
                    <Button
                        size="small"
                        variant="outlined"
                        onClick={(e) => {
                            // Stop the click from reaching
                            // the row's own click handler
                            // (MUI X DataGrid treats row
                            // clicks as selection by
                            // default; we don't want an
                            // Edit click to also toggle
                            // row selection).
                            e.stopPropagation();
                            const id = params.row.id;
                            if (id) onEditRow(id);
                        }}
                    >
                        Edit
                    </Button>
                ),
            },
        ],
        [onEditRow]
    );

    return (
        <div className="pagination-table-demo">
            <h1>Pagination panel</h1>
            <p className="pagination-table-demo__caption">
                Server-paginated, server-sorted, server-filtered
                MUI X DataGrid rendered against the generated{' '}
                <code>SeashellService.postPage</code> SDK. 100
                seeded shells; click a column header to sort, click
                the pagination controls to page, use the
                column-filter cells to filter server-side, or type
                in the search box above the grid to OR-fan the
                value across the species / color / beach columns.
                Click <strong>Edit</strong> on any row to open the
                form-validation modal (rendered via{' '}
                <code>core/react/form</code>'s{' '}
                <code>&lt;FormField&gt;</code> dispatcher) and save
                the row's edits through the BFF's validated{' '}
                <code>PUT /api/seashell/form/{'{id}'}</code> endpoint.
            </p>
            <PaginatedTable<ShellRow>
                columns={columns as unknown as Parameters<typeof PaginatedTable<ShellRow>>[0]['columns']}
                fetchPage={fetchPage}
                getRowId={(row) => row.id ?? ''}
                initialPageSize={10}
                searchText={searchText}
                onSearchTextChange={setSearchText}
            />
            <EditSeashellDialog
                open={editingRowId !== null}
                shellId={editingRowId}
                onClose={onDialogClose}
                onSaved={onDialogSaved}
            />
        </div>
    );
}

