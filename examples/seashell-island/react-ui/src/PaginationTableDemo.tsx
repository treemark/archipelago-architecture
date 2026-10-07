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
//
// Toolbar + tri-state dialog (added 2026-09-22):
//   * A top-of-table toolbar holds a single
//     "Create seashell" `<Button>` that opens the same
//     modal dialog used for the per-row "Edit" button,
//     but in `mode: 'create'` — the dialog fetches
//     `GET /api/seashell/form/meta` only (skipping the
//     per-row GET), seeds RHF with create-mode defaults,
//     and POSTs to `POST /api/seashell/form`.
//   * The dialog's open/close + mode + row id are
//     represented by a single tri-state `dialogState`
//     discriminant union (see below). One dialog element
//     handles both flows; the dialog's own `mode` prop
//     branches the load, submit, and conflict UI. See
//     `EditSeashellDialog.tsx` (export now renamed to
//     `SeashellDialog`; file path kept for diff churn)
//     for the dialog-side handling and
//     `dev-log/forms/2026-09-22-create-row-form-dialog.md`
//     for the session narrative.
//
// Per-row Delete (added 2026-09-22):
//   * The Actions column now carries two `<Button>`s:
//     Edit (existing) and Delete (new). The Delete button
//     opens a focused confirm dialog
//     (`DeleteSeashellDialog.tsx`) — deliberately a
//     separate component rather than a new `mode` on
//     `<SeashellDialog />` because the delete UX has no
//     RHF / metadata / type-ahead / conflict surface; see
//     the file's own docstring for the full rationale.
//   * `confirmDelete` is a sibling discriminant union to
//     `dialogState` so the two dialogs cannot open at the
//     same time (only one cell row, only one click at a
//     time). On confirm, the dialog calls
//     `DELETE /api/seashell/form/{id}` via the generated
//     `SeaShellFormService.deleteSeashellFormById` and the
//     parent's `refreshTick` bumps so the row disappears
//     from the grid on the next page fetch.
//   * The endpoint already existed from the forms session
//     (`dev-log/forms/forms-end-to-end-plan.md`); this is
//     purely consumer-side.

import { useCallback, useMemo, useState } from 'react';
import {
    PaginatedTable,
    archipelagoFilterOperators,
    type FilterOperator,
    type PaginationRequest,
    type PaginationResponse,
} from 'archipelago-architecture-core-react-pagination';
import type { GridColDef, GridRenderCellParams } from '@mui/x-data-grid';
import { Button, Stack } from '@mui/material';
import { client } from './api/client';
import { SeashellService } from './api/generated/default';
import type { ShellRow } from './api/generated/default/types.gen';
import { SeashellDialog } from './EditSeashellDialog';
import { DeleteSeashellDialog } from './DeleteSeashellDialog';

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
// `archipelagoFilterOperators` history:
//   - Session 4 Bucket A (2026-10-07 11:09,
//     `dev-log/core/react-pagination-filter-operators-generic.md`)
//     added `<R extends GridValidRowModel = any>` to the
//     library signature; the row-typed `GridColDef<ShellRow>[]`
//     annotation above became well-formed at the type level.
//   - Session 4 Bucket C (2026-10-07 11:50, same dev-log
//     file, §"Bucket C: resolution") lifted
//     `@mui/material` from `^5.16.0` to `^7.0.0` in this
//     example (and `core/react/form`) to align with the
//     pagination library's transitive `@mui/material@7`
//     from `@mui/x-data-grid@^7`. That resolved the
//     pnpm-dedupe / nominal-module-identity mismatch that
//     was surfacing the `TS2322` errors at the `filterOperators:`
//     lines above; both the library and the example now
//     resolve `@mui/material` to the same `.pnpm/<hash>`
//     directory. `./gradlew assemble` and the consumer's
//     `pnpmBuild` are green from a clean checkout.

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
     * Tri-state discriminant for the modal dialog. Modeled
     * as a tagged union so the dialog's `mode` + `shellId`
     * props can be derived without a separate "is the
     * dialog open" flag:
     *
     *   * `{ kind: 'closed' }` — dialog is closed.
     *   * `{ kind: 'edit', id }` — editing row `id` (PUT
     *     to `/api/seashell/form/{id}`).
     *   * `{ kind: 'create' }` — creating a new shell
     *     (POST to `/api/seashell/form`); `id` will be
     *     server-assigned on success.
     *
     * Two affordances set this:
     *
     *   * The "Edit" per-row `<Button>` calls
     *     `onEditRow(id)` which sets
     *     `{ kind: 'edit', id }`.
     *   * The toolbar "Create seashell" `<Button>` calls
     *     `onCreateRow()` which sets `{ kind: 'create' }`.
     *
     * The dialog's own `onSaved` callback sets
     * `{ kind: 'closed' }` AND bumps `refreshTick` so the
     * grid re-fetches the current page (the dialog bumps
     * the same way in both modes).
     */
    const [dialogState, setDialogState] = useState<
        | { kind: 'closed' }
        | { kind: 'edit'; id: string }
        | { kind: 'create' }
    >({ kind: 'closed' });

    /**
     * Sibling discriminant union for the delete confirm
     * dialog. Separate from `dialogState` so the two dialogs
     * cannot open at the same time (the row has only one
     * Actions cell; one click at a time). The `label`
     * carries a human-readable identifier (the row's
     * `species`, falling back to the id) so the confirm body
     * reads "Delete Species-042?" rather than "Delete
     * 4f0a…?".
     */
    const [confirmDelete, setConfirmDelete] = useState<
        | { kind: 'closed' }
        | { kind: 'open'; id: string; label: string }
    >({ kind: 'closed' });

    /**
     * Bumped after every successful save (edit or create).
     * The `fetchPage` callback below has `refreshTick` in
     * its `useCallback` dep list, so the callback identity
     * changes; the library's internal `useEffect` in
     * `core/react/pagination/src/PaginatedTable.tsx` line
     * 244 has `fetchPage` in its dep list, so the effect
     * re-fires and re-fetches the current page. No library
     * changes required.
     */
    const [refreshTick, setRefreshTick] = useState(0);

    /**
     * Thin async wrapper around the generated
     * `SeashellService.postPage` SDK call. The library calls
     * this with a `PaginationRequest` (mapped from the
     * grid's `paginationModel` + `sortModel` by the
     * library's internal adapter) and expects a
     * `PaginationResponse<ShellRow>` back. `refreshTick` is
     * in the dep list so a successful PUT/POST re-fetches
     * the current page (see the comment on `refreshTick`).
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
        setDialogState({ kind: 'edit', id });
    }, []);

    /**
     * Toolbar "Create seashell" button handler. Opens the
     * dialog in create mode; the dialog does the rest
     * (skip the per-row GET, seed RHF, POST to
     * `/api/seashell/form`). Stable identity for symmetry
     * with `onEditRow`; not currently needed by the
     * toolbar, but worth keeping consistent.
     */
    const onCreateRow = useCallback(() => {
        setDialogState({ kind: 'create' });
    }, []);

    const onDialogSaved = useCallback(() => {
        setDialogState({ kind: 'closed' });
        setRefreshTick((t) => t + 1);
    }, []);

    const onDialogClose = useCallback(() => {
        setDialogState({ kind: 'closed' });
    }, []);

    /**
     * Per-row Delete button handler. Opens the confirm
     * dialog with a human-readable label (the row's
     * `species`; falls back to the id when absent). Stable
     * identity for parity with `onEditRow` / `onCreateRow`.
     */
    const onConfirmDeleteRow = useCallback((id: string, label: string) => {
        setConfirmDelete({ kind: 'open', id, label });
    }, []);

    const onDeleteDialogClose = useCallback(() => {
        // Close the dialog AND bump `refreshTick` so any
        // rows that were evicted server-side (e.g. a
        // concurrent delete that surfaced as a 404)
        // disappear from the grid. `setRefreshTick` is
        // idempotent when the dialog closed cleanly without
        // a server hit; the cost is one extra re-fetch of
        // the current page, which is acceptable.
        setConfirmDelete({ kind: 'closed' });
        setRefreshTick((t) => t + 1);
    }, []);

    const onDeleteDialogDeleted = useCallback(() => {
        // Successful DELETE — close the dialog and bump
        // `refreshTick` so the row disappears from the grid
        // on the next page fetch. The dialog itself also
        // calls `onClose` on success, but we don't rely on
        // the order: `setConfirmDelete` and `setRefreshTick`
        // are both idempotent under React's batching.
        setConfirmDelete({ kind: 'closed' });
        setRefreshTick((t) => t + 1);
    }, []);

    /**
     * Column definitions, with an appended "Actions" column
     * that renders an "Edit" and a "Delete" button per row.
     * The base `COLUMNS` array is module-level (stable across
     * renders); the Actions column is appended here so
     * `onEditRow` and `onConfirmDeleteRow` can be the
     * component-instance-specific `useCallback`s. `useMemo`
     * keeps the array reference stable when both handlers
     * are stable.
     *
     * The Actions column is `width: 180` so the two buttons
     * ("Edit" + "Delete", both `size="small" variant="outlined"`)
     * fit on one line without truncation at the default MUI
     * font size. The Delete button uses `color="error"` per
     * MUI's documented destructive-action affordance.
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
                width: 180,
                sortable: false,
                filterable: false,
                renderCell: (params: GridRenderCellParams<ShellRow>) => {
                    const id = params.row.id;
                    // Human-readable label for the confirm
                    // dialog body. Prefer the row's
                    // `species`; fall back to the id when
                    // the row hasn't loaded yet (defensive
                    // — the grid only renders loaded
                    // rows, but the type is `string |
                    // undefined`).
                    const label =
                        params.row.species ?? params.row.id ?? '';
                    if (!id) return null;
                    return (
                        <Stack direction="row" spacing={0.5}>
                            <Button
                                size="small"
                                variant="outlined"
                                onClick={(e) => {
                                    // Stop the click from
                                    // reaching the row's
                                    // own click handler
                                    // (MUI X DataGrid
                                    // treats row clicks
                                    // as selection by
                                    // default; we don't
                                    // want an Edit click
                                    // to also toggle row
                                    // selection).
                                    e.stopPropagation();
                                    onEditRow(id);
                                }}
                            >
                                Edit
                            </Button>
                            <Button
                                size="small"
                                variant="outlined"
                                color="error"
                                onClick={(e) => {
                                    e.stopPropagation();
                                    onConfirmDeleteRow(id, label);
                                }}
                            >
                                Delete
                            </Button>
                        </Stack>
                    );
                },
            },
        ],
        [onEditRow, onConfirmDeleteRow]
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
                Click <strong>Create seashell</strong> above the
                grid to add a new row (renders via{' '}
                <code>core/react/form</code>'s{' '}
                <code>&lt;FormField&gt;</code> dispatcher and saves
                through the BFF's validated{' '}
                <code>POST /api/seashell/form</code> endpoint);
                click <strong>Edit</strong> on any row to open the
                same modal in edit mode (saves through{' '}
                <code>PUT /api/seashell/form/{'{id}'}</code> with
                optimistic locking); click <strong>Delete</strong> on
                any row to open a confirm dialog that calls{' '}
                <code>DELETE /api/seashell/form/{'{id}'}</code> and
                refreshes the grid.
            </p>
            <Stack
                direction="row"
                justifyContent="flex-end"
                sx={{ mb: 1 }}
            >
                <Button
                    variant="contained"
                    onClick={onCreateRow}
                    aria-label="Create a new seashell"
                >
                    Create seashell
                </Button>
            </Stack>
            <PaginatedTable<ShellRow>
                columns={columns as unknown as Parameters<typeof PaginatedTable<ShellRow>>[0]['columns']}
                fetchPage={fetchPage}
                getRowId={(row) => row.id ?? ''}
                initialPageSize={10}
                searchText={searchText}
                onSearchTextChange={setSearchText}
            />
            <SeashellDialog
                open={dialogState.kind !== 'closed'}
                mode={dialogState.kind === 'create' ? 'create' : 'edit'}
                shellId={dialogState.kind === 'edit' ? dialogState.id : undefined}
                onClose={onDialogClose}
                onSaved={onDialogSaved}
            />
            <DeleteSeashellDialog
                open={confirmDelete.kind === 'open'}
                shellId={confirmDelete.kind === 'open' ? confirmDelete.id : undefined}
                shellLabel={confirmDelete.kind === 'open' ? confirmDelete.label : ''}
                onClose={onDeleteDialogClose}
                onDeleted={onDeleteDialogDeleted}
            />
        </div>
    );
}

