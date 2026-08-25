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

import { useCallback } from 'react';
import {
    PaginatedTable,
    type PaginationRequest,
    type PaginationResponse,
} from 'archipelago-architecture-core-react-pagination';
import type { GridColDef } from '@mui/x-data-grid';
import { client } from './api/client';
import { SeashellService } from './api/generated/default';
import type { ShellRow } from './api/generated/default/types.gen';

const seashellService = new SeashellService(client);

const COLUMNS: GridColDef<ShellRow>[] = [
    // { field: 'id', headerName: 'ID', width: 280 },
    { field: 'beach', headerName: 'Beach', width: 200 },
    { field: 'species', headerName: 'Species', width: 160 },
    { field: 'color', headerName: 'Color', width: 120 },
    { field: 'size', headerName: 'Size', width: 100 },
    { field: 'discoveredOn', headerName: 'Discovered', width: 140 },
    // Session A note: each column inherits MUI's default
    // operator list (a `string` column gets the full string
    // operator list — `contains`, `equals`, `startsWith`,
    // `endsWith`, etc.). The framework's BFF only accepts the
    // seven operators in the `Operator` enum; an operator the
    // framework doesn't recognise is dropped with a
    // `console.warn` by the adapter. Session B introduces a
    // `filterOperators` helper that constrains the dropdown
    // per column, so a `size` column won't expose
    // `GREATER_THAN` and `discoveredOn` won't expose
    // `CONTAINS`. Until then, picking a non-framework
    // operator silently no-ops on the wire (and the BFF will
    // return 400 for a wire operator the framework doesn't
    // support).
];

export function PaginationTableDemo() {
    /**
     * Thin async wrapper around the generated
     * `SeashellService.postPage` SDK call. The library calls
     * this with a `PaginationRequest` (mapped from the
     * grid's `paginationModel` + `sortModel` by the
     * library's internal adapter) and expects a
     * `PaginationResponse<ShellRow>` back. The reference is
     * stable across renders (empty dep array) so the
     * library's `useEffect` doesn't re-fire on every render.
     */
    const fetchPage = useCallback(
        async (
            request: PaginationRequest
        ): Promise<PaginationResponse<ShellRow>> => {
            const response = await seashellService.postPage({ request });
            return response as PaginationResponse<ShellRow>;
        },
        []
    );

    return (
        <div className="pagination-table-demo">
            <h1>Pagination panel</h1>
            <p className="pagination-table-demo__caption">
                Server-paginated, server-sorted, server-filtered
                MUI X DataGrid rendered against the generated{' '}
                <code>SeashellService.postPage</code> SDK. 100
                seeded shells; click a column header to sort, click
                the pagination controls to page, and use the
                column-filter cells to filter server-side.
            </p>
            <PaginatedTable<ShellRow>
                columns={COLUMNS}
                fetchPage={fetchPage}
                getRowId={(row) => row.id ?? ''}
                initialPageSize={10}
            />
        </div>
    );
}

