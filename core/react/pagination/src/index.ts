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
//   * `archipelagoFilterOperators` / `ColumnType` — the
//     per-column MUI filter-allowlist helper. See
//     `src/adapter.ts` for the framework ↔ MUI mapping table.
//   * `PaginationRequest` / `PaginationResponse` / `SortBy` /
//     `FilterCriteria` / `FilterOperator` — the wire types.
//     Mirrored verbatim from the generated `types.gen.ts`
//     shape so a consumer's generated types round-trip without
//     a cast. The library is generator-agnostic by design and
//     does NOT import from any consumer's generated SDK.
//   * `MuiGridFilterOperator` — the re-exported MUI
//     `GridFilterOperator` type. Library consumers who need
//     the type can import it through the library to keep the
//     surface narrow; consumers using a different MUI major
//     version would hit a normal `peerDependencies` warning.

export { PaginatedTable } from './PaginatedTable';
export type { PaginatedTableProps } from './PaginatedTable';

export {
    muiPaginationToRequest,
    muiSortModelToSortBy,
    paginationResponseToMuiRowCount,
    archipelagoFilterOperators,
} from './adapter';

export type {
    SortBy,
    FilterCriteria,
    FilterOperator,
    PaginationRequest,
    PaginationResponse,
    ColumnType,
} from './adapter';
export type { GridFilterOperator as MuiGridFilterOperator } from '@mui/x-data-grid';
// `MuiPaginationModel` and `MuiSortModel` are re-exports of
// MUI's `GridPaginationModel` and `GridSortModel`. Consumers
// who need the MUI types can `import type { GridPaginationModel,
// GridSortModel } from '@mui/x-data-grid'` directly; the aliases
// are kept for the internal adapter signature and for callers
// who already use the library's preferred names.
