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
    GridFilterInputMultipleValue,
    type GridFilterOperator,
} from '@mui/x-data-grid';
import {
    archipelagoFilterOperators,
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

    // Session C: type-ahead searchText pass-through. The
    // adapter trims and drops empty values; the BFF does the
    // same on the server side, so the wire is symmetric.
    it('passes a non-empty searchText through to the request', () => {
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            [],
            undefined, // no filterModel
            undefined, // no filterCriteria
            'tan'
        );
        expect(request.searchText).toBe('tan');
    });

    it('trims surrounding whitespace from searchText', () => {
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            [],
            undefined,
            undefined,
            '  tan  '
        );
        expect(request.searchText).toBe('tan');
    });

    it('omits searchText when undefined, empty, or whitespace', () => {
        const cases = [undefined, '', '   ', '\t\n'];
        for (const value of cases) {
            const request = muiPaginationToRequest(
                { page: 0, pageSize: 10 },
                [],
                undefined,
                undefined,
                value
            );
            expect(request.searchText).toBeUndefined();
        }
    });

    it('includes searchText alongside filterCriteria (AND-composition pin)', () => {
        // Session C: the request can carry both; the BFF
        // AND-composes the per-criterion predicates with the
        // searchText OR-clause. This case pins the wire
        // shape (both fields present, no merge interaction).
        const filters = [
            { column: 'color', value: 'Tan', operator: 'EQUALS' as const },
        ];
        const request = muiPaginationToRequest(
            { page: 0, pageSize: 10 },
            [],
            undefined,
            filters,
            'species-05'
        );
        expect(request.filterCriteria).toEqual(filters);
        expect(request.searchText).toBe('species-05');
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

    it('warns and drops genuinely unknown operators', () => {
        // Session B retired the "startsWith" / "endsWith" / ">="
        // examples here — those are framework-supported now and
        // map cleanly. A made-up string is used so this test
        // continues to validate the warn-and-drop path for
        // unknown operators (e.g. a future MUI release that
        // ships a new operator the framework hasn't caught up
        // with yet).
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'notARealOp', value: 'x' },
                { id: '2', field: 'b', operator: 'equals', value: 'y' },
            ],
        });
        expect(out).toEqual([{ column: 'b', value: 'y', operator: 'EQUALS' }]);
        expect(warn).toHaveBeenCalledTimes(1);
        expect(warn).toHaveBeenCalledWith(
            expect.stringContaining("'notARealOp'")
        );
        warn.mockRestore();
    });

    it("maps 'startsWith' to STARTS_WITH, 'endsWith' to ENDS_WITH, 'doesNotContain' to DOES_NOT_CONTAIN", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'startsWith', value: 'Spec' },
                { id: '2', field: 'b', operator: 'endsWith', value: 'Tan' },
                { id: '3', field: 'c', operator: 'doesNotContain', value: 'red' },
            ],
        });
        expect(out).toEqual([
            { column: 'a', value: 'Spec', operator: 'STARTS_WITH' },
            { column: 'b', value: 'Tan', operator: 'ENDS_WITH' },
            { column: 'c', value: 'red', operator: 'DOES_NOT_CONTAIN' },
        ]);
    });

    it("maps '>=' to GREATER_THAN_OR_EQUAL, '<=' to LESS_THAN_OR_EQUAL, 'isAnyOf' to IS_ANY_OF", () => {
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: '>=', value: '10' },
                { id: '2', field: 'b', operator: '<=', value: '20' },
                { id: '3', field: 'c', operator: 'isAnyOf', value: 'red,blue' },
            ],
        });
        expect(out).toEqual([
            { column: 'a', value: '10', operator: 'GREATER_THAN_OR_EQUAL' },
            { column: 'b', value: '20', operator: 'LESS_THAN_OR_EQUAL' },
            { column: 'c', value: 'red,blue', operator: 'IS_ANY_OF' },
        ]);
    });

    it('does not warn for any of the framework-supported operators', () => {
        // Session B: every operator the framework supports is
        // mapped; the warn path fires only for genuinely
        // unknown strings. This test pins that contract.
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
        muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'contains', value: 'x' },
                { id: '2', field: 'a', operator: 'equals', value: 'x' },
                { id: '3', field: 'a', operator: '=', value: 'x' },
                { id: '4', field: 'a', operator: '!=', value: 'x' },
                { id: '5', field: 'a', operator: '>', value: '10' },
                { id: '6', field: 'a', operator: '<', value: '10' },
                { id: '7', field: 'a', operator: '>=', value: '10' },
                { id: '8', field: 'a', operator: '<=', value: '10' },
                { id: '9', field: 'a', operator: 'isEmpty' },
                { id: '10', field: 'a', operator: 'isNotEmpty' },
                { id: '11', field: 'a', operator: 'startsWith', value: 'x' },
                { id: '12', field: 'a', operator: 'endsWith', value: 'x' },
                { id: '13', field: 'a', operator: 'doesNotContain', value: 'x' },
                { id: '14', field: 'a', operator: 'isAnyOf', value: 'a,b' },
            ],
        });
        expect(warn).not.toHaveBeenCalled();
        warn.mockRestore();
    });

    it('coerces non-string values to String', () => {
        const out = muiFilterModelToFilterCriteria({
            items: [{ id: '1', field: 'a', operator: 'equals', value: 42 }],
        });
        expect(out).toEqual([{ column: 'a', value: '42', operator: 'EQUALS' }]);
    });

    it('drops entries with an empty or null value (avoids a 400 when the user opens a filter without typing)', () => {
        // User opens the column-filter dialog and picks an
        // operator from the dropdown but hasn't typed
        // anything yet: MUI emits the filter item with
        // value === '' (or value === undefined / null).
        // Forwarding that to the BFF would produce a 400
        // from `applyString` / `applyDate` / `applyEnum`
        // ("X value must not be null"), which shows up as a
        // transient error in the grid. The fix is to drop
        // the entry entirely — the user hasn't applied a
        // filter, so the request body should not include
        // it. Value-less operators (IS_NULL / IS_NOT_NULL)
        // are unaffected and always pass through.
        const out = muiFilterModelToFilterCriteria({
            items: [
                { id: '1', field: 'a', operator: 'equals', value: '' },
                { id: '2', field: 'b', operator: 'equals' },
                { id: '3', field: 'c', operator: 'equals', value: null },
                { id: '4', field: 'd', operator: 'isEmpty' },
                { id: '5', field: 'e', operator: 'equals', value: 'tan' },
            ],
        });
        expect(out).toEqual([
            // isEmpty -> IS_NULL is unaffected by the empty-value rule.
            { column: 'd', value: undefined, operator: 'IS_NULL' },
            // The 'equals' with a real value is unaffected.
            { column: 'e', value: 'tan', operator: 'EQUALS' },
        ]);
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

describe('archipelagoFilterOperators', () => {
    it('maps a string-allowlist to MUI operator entries with getApplyFilterFn returning null', () => {
        // The string column: the helper returns MUI operator
        // entries whose `value` is the MUI string the grid
        // emits, whose `label` is a human-readable string, and
        // whose `getApplyFilterFn` returns null (server-side
        // filtering). The framework → MUI mapping is the
        // reverse of mapSingleMuiOperator, in one place.
        const ops = archipelagoFilterOperators('string', [
            'EQUALS',
            'STARTS_WITH',
            'IS_NULL',
        ]);
        expect(ops).toHaveLength(3);
        expect(ops[0]).toMatchObject({ value: 'equals', label: 'equals' });
        expect(ops[1]).toMatchObject({ value: 'startsWith', label: 'starts with' });
        expect(ops[2]).toMatchObject({ value: 'isEmpty', label: 'is empty' });
        // Every entry disables client-side filtering — the
        // library's adapter reads the operator and the
        // framework's BFF applies the JPA predicate.
        for (const op of ops) {
            expect(op.getApplyFilterFn?.({ value: 'x' } as never)).toBeNull();
        }
    });

    it('maps an enum-allowlist to a small set of equality-style MUI operators', () => {
        // The Size column in the example: no ordering, no
        // substring — only the four equality-style operators.
        const ops = archipelagoFilterOperators('enum', [
            'EQUALS',
            'NOT_EQUALS',
            'IS_NULL',
            'IS_NOT_NULL',
        ]);
        expect(ops.map((o) => o.value)).toEqual([
            'equals',
            '!=',
            'isEmpty',
            'isNotEmpty',
        ]);
    });

    it('maps a date-allowlist to the six ordering/equality MUI operators', () => {
        // The discoveredOn column in the example: no substring,
        // no isAnyOf — the six ordering/equality operators.
        const ops = archipelagoFilterOperators('date', [
            'EQUALS',
            'NOT_EQUALS',
            'GREATER_THAN',
            'GREATER_THAN_OR_EQUAL',
            'LESS_THAN',
            'LESS_THAN_OR_EQUAL',
            'IS_NULL',
            'IS_NOT_NULL',
        ]);
        expect(ops).toHaveLength(8);
        // Date labels are human-readable (e.g. "after" for
        // ">"), not the raw operator symbol.
        const greaterThan = ops.find((o) => o.value === '>');
        expect(greaterThan?.label).toBe('after');
        const lessThanOrEqual = ops.find((o) => o.value === '<=');
        expect(lessThanOrEqual?.label).toBe('on or before');
    });

    it('returns an empty array for an empty framework allowlist', () => {
        expect(archipelagoFilterOperators('string', [])).toEqual([]);
    });

    it('wires InputComponent and requiresFilterValue so MUI renders the value field (Session B bugfix)', () => {
        // Regression for the "filter value is missing" bug:
        // without `InputComponent`, MUI v7's GridFilterForm
        // renders the value field as null and erases the typed
        // value on operator changes (see MUI_OPERATOR_INPUT's
        // docstring in adapter.ts). Every value-taking operator
        // must set `InputComponent`; every value-less operator
        // must set `requiresFilterValue: false`.
        const valueTaking = archipelagoFilterOperators('string', [
            'EQUALS', 'NOT_EQUALS', 'CONTAINS',
            'STARTS_WITH', 'ENDS_WITH', 'DOES_NOT_CONTAIN',
        ]);
        for (const op of valueTaking) {
            expect(typeof op.InputComponent).toBe('function');
            expect(op.requiresFilterValue).toBe(true);
        }
        const valueLess = archipelagoFilterOperators('string', [
            'IS_NULL', 'IS_NOT_NULL',
        ]);
        for (const op of valueLess) {
            expect(op.InputComponent).toBeUndefined();
            expect(op.requiresFilterValue).toBe(false);
        }
    });

    it("uses GridFilterInputMultipleValue for 'IS_ANY_OF' (multi-value input)", () => {
        // GridFilterInputMultipleValue emits an array; the
        // adapter's `String(value)` cast turns it into the
        // comma-separated string the BFF's
        // OperatorPredicates.isAnyOf splits on. This is the
        // only operator whose input differs by component, so
        // it gets a dedicated assertion.
        const ops = archipelagoFilterOperators('string', ['IS_ANY_OF']);
        expect(ops).toHaveLength(1);
        expect(ops[0]?.InputComponent).toBe(GridFilterInputMultipleValue);
        expect(ops[0]?.requiresFilterValue).toBe(true);
    });

    it('returns entries assignable to GridFilterOperator<R, any, any>[] for a row-typed consumer (Session 4 regression)', () => {
        // Session 4 regression: under MUI X DataGrid v7,
        // `GridFilterOperator` and `GridBaseColDef` both carry
        // a row-type generic. Before the generic signature on
        // `archipelagoFilterOperators<R>`, the helper returned
        // a non-generic `GridFilterOperator[]`, which forced
        // the entries to `GridFilterOperator<any, any, any>[]`
        // and broke row-typed column definitions such as
        // `GridColDef<ShellRow>[]`. This test pins the new
        // contract: the helper's return is assignable to a
        // row-typed `GridFilterOperator<R, any, any>[]` slot
        // when the caller specifies `R`.
        interface ShellRow {
            id: string;
        }
        const ops = archipelagoFilterOperators<ShellRow>('string', [
            'EQUALS',
            'CONTAINS',
            'IS_NULL',
        ]);
        // The assignment is the assertion: it would not
        // type-check against the pre-fix return type.
        const typed: GridFilterOperator<ShellRow, any, any>[] = ops;
        expect(typed).toBe(ops);
        expect(typed).toHaveLength(3);
    });

    it('defaults R to any when no row type is specified (backward-compatible call sites)', () => {
        // Pre-fix call sites call the helper without a type
        // argument (`archipelagoFilterOperators('string', ops)`).
        // After the generic signature lands, those calls must
        // still compile and produce the same runtime shape.
        // `R = any` keeps them working without any consumer
        // change at the call site.
        const ops = archipelagoFilterOperators('string', ['EQUALS']);
        // The wide return type is the same shape the pre-fix
        // callers got; structurally identical entries.
        expect(ops).toHaveLength(1);
        expect(ops[0]?.value).toBe('equals');
    });
});

});
