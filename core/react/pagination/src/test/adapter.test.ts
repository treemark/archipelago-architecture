// adapter.test.ts — pure-JS unit tests for the structural
// adapter. No React, no RTL, no jsdom needed in principle
// (the vitest config uses jsdom for the component test only).
//
// Cases cover the translation rules in
// `core/spring/pagination/README.md` lines 60-117:
//
//   1. Offset derivation: `start = page * pageSize`.
//   2. Page-size round-trips (no clamping / no default applied).
//   3. Sort model with `sort: null` is dropped (MUI's tri-state
//      "in the model but unsorted" must not become a request item).
//   4. Sort model ascending/descending maps to `ascending: boolean`.
//   5. Filter pass-through (no translation, no validation).
//   6. Full request assembly: page + pageSize + sort + filter.
//   7. Empty input smoke (no sort, no filter, page 0).

import { describe, it, expect } from 'vitest';
import {
    muiPaginationToRequest,
    muiSortModelToSortBy,
    paginationResponseToMuiRowCount,
} from '../adapter';

describe('muiPaginationToRequest', () => {
    it('derives start = page * pageSize', () => {
        const request = muiPaginationToRequest(
            { page: 2, pageSize: 10 },
            []
        );
        expect(request.start).toBe(20);
        expect(request.pageSize).toBe(10);
    });

    it('round-trips pageSize without clamping or default', () => {
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 0 },
            []
        );
        expect(request.start).toBe(0);
        expect(request.pageSize).toBe(0);
    });

    it('passes filterCriteria through unchanged', () => {
        const filters = [
            { column: 'color', value: 'red', operator: 'EQUALS' as const },
        ];
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 25 },
            [],
            filters
        );
        expect(request.filterCriteria).toEqual(filters);
    });

    it('omits filterCriteria when not provided', () => {
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            []
        );
        expect(request.filterCriteria).toBeUndefined();
    });

    it('assembles a full request: page + pageSize + sort + filter', () => {
        const request = muiPaginationToRequest(
            { page: 3, pageSize: 25 },
            [{ field: 'species', sort: 'asc' }],
            [{ column: 'beach', value: 'north', operator: 'CONTAINS' }]
        );
        expect(request).toEqual({
            start: 75,
            pageSize: 25,
            sortBy: [{ columnName: 'species', ascending: true }],
            filterCriteria: [
                { column: 'beach', value: 'north', operator: 'CONTAINS' },
            ],
        });
    });

    it('smoke: page 0, no sort, no filter', () => {
        const request = muiPaginationToRequest({ page: 0, pageSize: 10 });
        expect(request).toEqual({ start: 0, pageSize: 10 });
    });
});

describe('muiSortModelToSortBy', () => {
    it('drops items whose sort is null', () => {
        const result = muiSortModelToSortBy([
            { field: 'species', sort: 'asc' },
            { field: 'color', sort: null },
            { field: 'size', sort: 'desc' },
        ]);
        expect(result).toEqual([
            { columnName: 'species', ascending: true },
            { columnName: 'size', ascending: false },
        ]);
    });

    it("maps sort: 'asc' to ascending: true", () => {
        expect(
            muiSortModelToSortBy([{ field: 'a', sort: 'asc' }])
        ).toEqual([{ columnName: 'a', ascending: true }]);
    });

    it("maps sort: 'desc' to ascending: false", () => {
        expect(
            muiSortModelToSortBy([{ field: 'a', sort: 'desc' }])
        ).toEqual([{ columnName: 'a', ascending: false }]);
    });
});

describe('paginationResponseToMuiRowCount', () => {
    it('returns totalCount when present', () => {
        expect(
            paginationResponseToMuiRowCount({ items: [], totalCount: 42 })
        ).toBe(42);
    });

    it('returns 0 when totalCount is missing', () => {
        expect(paginationResponseToMuiRowCount({ items: [] })).toBe(0);
    });
});
