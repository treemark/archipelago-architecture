// archipelago-architecture-core-react-pagination entry point.
//
// Public surface:
//   * `PaginatedTable` — the generic MUI X DataGrid (Community v7)
//     wrapper for server-paginated tables. See
//     `src/PaginatedTable.tsx` for the full prop contract.
//   * `muiPaginationToRequest` / `muiSortModelToSortBy` /
//     `paginationResponseToMuiRowCount` — the pure structural
//     adapter functions. See `src/adapter.ts` for the
//     translation rules (the authoritative source is
//     `core/spring/pagination/README.md` lines 60-117).
//   * `PaginationRequest` / `PaginationResponse` / `SortBy` /
//     `FilterCriteria` — the wire types. Mirrored verbatim from
//     the generated `types.gen.ts` shape so a consumer's
//     generated types round-trip without a cast. The library is
//     generator-agnostic by design and does NOT import from any
//     consumer's generated SDK.

export { PaginatedTable } from './PaginatedTable';
export type { PaginatedTableProps } from './PaginatedTable';

export {
    muiPaginationToRequest,
    muiSortModelToSortBy,
    paginationResponseToMuiRowCount,
} from './adapter';

export type {
    SortBy,
    FilterCriteria,
    FilterOperator,
    PaginationRequest,
    PaginationResponse,
} from './adapter';
// `MuiPaginationModel` and `MuiSortModel` are re-exports of
// MUI's `GridPaginationModel` and `GridSortModel`. Consumers
// who need the MUI types can `import type { GridPaginationModel,
// GridSortModel } from '@mui/x-data-grid'` directly; the aliases
// are kept for the internal adapter signature and for callers
// who already use the library's preferred names.
