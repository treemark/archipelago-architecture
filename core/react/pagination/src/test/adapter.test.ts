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

import { describe, it, expect, vi } from 'vitest';
import {
    muiFilterModelToFilterCriteria,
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

    it('passes caller-supplied filterCriteria through unchanged', () => {
        const filters = [
            { column: 'color', value: 'red', operator: 'EQUALS' as const },
        ];
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 25 },
            [],
            undefined, // no filterModel
            filters
        );
        expect(request.filterCriteria).toEqual(filters);
    });

    it('omits filterCriteria when neither filterModel nor prop is provided', () => {
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            []
        );
        expect(request.filterCriteria).toBeUndefined();
    });

    it('assembles a full request: page + pageSize + sort + filterModel', () => {
        const request = muiPaginationToRequest(
            { page: 3, pageSize: 25 },
            [{ field: 'species', sort: 'asc' }],
            {
                items: [
                    { id: 'f1', field: 'beach', operator: 'contains', value: 'north' },
                ],
            }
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

    it('merges filterModel and caller-supplied filterCriteria; caller wins on column collisions', () => {
        const callerSupplied = [
            { column: 'color', value: 'red', operator: 'EQUALS' as const },
        ];
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            [],
            {
                items: [
                    { id: 'f1', field: 'color', operator: 'equals', value: 'blue' },
                    { id: 'f2', field: 'beach', operator: 'contains', value: 'north' },
                ],
            },
            callerSupplied
        );
        expect(request.filterCriteria).toEqual([
            // Caller-supplied wins on the 'color' column.
            { column: 'color', value: 'red', operator: 'EQUALS' },
            // The non-colliding 'beach' filter from filterModel is appended.
            { column: 'beach', value: 'north', operator: 'CONTAINS' },
        ]);
    });

    it('smoke: page 0, no sort, no filter', () => {
        const request = muiPaginationToRequest({ page: 0, pageSize: 10 });
        expect(request).toEqual({ start: 0, pageSize: 10 });
    });
});

describe('muiFilterModelToFilterCriteria', () => {
    it('returns [] for undefined or empty filterModel', () => {
        expect(muiFilterModelToFilterCriteria(undefined)).toEqual([]);
        expect(muiFilterModelToFilterCriteria({ items: [] })).toEqual([]);
    });

    it("maps 'contains' to CONTAINS", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [{ id: '1', field: 'color', operator: 'contains', value: 'tan' }],
        });
        expect(out).toEqual([{ column: 'color', value: 'tan', operator: 'CONTAINS' }]);
    });

    it("maps 'equals' and '=' to EQUALS", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'equals', value: 'x' },
                { id: '2', field: 'b', operator: '=', value: 'y' },
            ],
        });
        expect(out).toEqual([
            { column: 'a', value: 'x', operator: 'EQUALS' },
            { column: 'b', value: 'y', operator: 'EQUALS' },
        ]);
    });

    it("maps '!=' to NOT_EQUALS, '>' to GREATER_THAN, '<' to LESS_THAN", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: '!=', value: 'x' },
                { id: '2', field: 'b', operator: '>', value: '10' },
                { id: '3', field: 'c', operator: '<', value: '20' },
            ],
        });
        expect(out).toEqual([
            { column: 'a', value: 'x', operator: 'NOT_EQUALS' },
            { column: 'b', value: '10', operator: 'GREATER_THAN' },
            { column: 'c', value: '20', operator: 'LESS_THAN' },
        ]);
    });

    it("maps 'isEmpty' to IS_NULL and 'isNotEmpty' to IS_NOT_NULL", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'isEmpty' },
                { id: '2', field: 'b', operator: 'isNotEmpty' },
            ],
        });
        expect(out).toEqual([
            { column: 'a', value: undefined, operator: 'IS_NULL' },
            { column: 'b', value: undefined, operator: 'IS_NOT_NULL' },
        ]);
    });

    it('warns and drops unsupported operators (Sessions B/C add them)', () => {
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'startsWith', value: 'x' },
                { id: '2', field: 'b', operator: 'equals', value: 'y' },
            ],
        });
        expect(out).toEqual([{ column: 'b', value: 'y', operator: 'EQUALS' }]);
        expect(warn).toHaveBeenCalledTimes(1);
        expect(warn).toHaveBeenCalledWith(
            expect.stringContaining("'startsWith'")
        );
        warn.mockRestore();
    });

    it('coerces non-string values to String', () => {
        const out = muiFilterModelToFilterCriteria({
            items: [{ id: '1', field: 'a', operator: 'equals', value: 42 }],
        });
        expect(out).toEqual([{ column: 'a', value: '42', operator: 'EQUALS' }]);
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
