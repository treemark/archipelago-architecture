# Session A — server-side filter wiring (the smallest shippable slice)

## Summary

Session A of the three-session plan that flips the
"FilterCriteria wiring is deferred" item in
`dev-log/pagination/pagination-end-to-end-plan.md` (lines 474-481) from
"deferred" to "shipped for the seven existing operators." Sessions
B and C add the additional operators and the type-ahead search;
Session A is the foundation they all build on.

The Session A diagnosis that motivated this work: the BFF's
`PaginationMapper.toPageable(...)` built a `Pageable` from
`start`/`pageSize`/`sortBy` only and never read `filterCriteria`.
The DataGrid's `filterModel` was set to client-side filtering by
default (only `paginationMode` and `sortingMode` were
`"server"`), so a column filter only ever applied to the current
10-row page — a 100-row table with a "color = blue" filter would
show 1–3 blue rows on page 1 and 0 rows on page 2. The fix is
two-sided: (1) BFF-side, the framework now actually applies the
filter via a JPA `Specification`; (2) UI-side, `<DataGrid>` now
sets `filterMode="server"`, so the filter model is sent to the
BFF on every page change.

The framework primitives added this session:

- `core/spring/jpa/.../specification/ColumnResolver.java` —
  per-projection interface; the framework's mapper calls
  `toPredicate(root, cb, criteria)` and `supports(columnName)`.
  The `supports` pre-flight produces a clear 400 for unknown
  column names, instead of Hibernate's less-actionable
  "could not resolve property" error.
- `core/spring/jpa/.../specification/OperatorPredicates.java` —
  the single source of truth for operator semantics. `EQUALS`
  and `CONTAINS` on `String` are case-insensitive (both sides
  wrapped in `cb.lower(...)`); `LIKE` wildcards (`%`, `_`,
  `\`) in user input are escaped; `greaterThan`/`lessThan`
  type-check the value against the path's Java type and throw
  `PaginationValidationException` on mismatch.
- `core/spring/jpa/.../mapper/JpaPaginationMapper.toSpecification(...)` —
  composes a `List<FilterCriteria>` into a JPA
  `Specification<T>` via the resolver. Empty/null list returns
  `Specification.where(null)` (no WHERE clause). Unknown columns
  fail loudly via `supports(...)`.
- `core/spring/jpa/.../repository/ArchipelagoJpaRepository.java` —
  now extends `JpaSpecificationExecutor<T>`, so every framework
  repository gets `findAll(Specification, Pageable)` and
  `count(Specification)` for free.

The example's per-projection knowledge:

- `examples/.../shell/ShellRowColumnResolver.java` — the
  `ColumnResolver<SeaShell>` for the `ShellRow` projection. Five
  cases (`beach` via joined `Beach.name`, `species`, `color`,
  `size` enum, `discoveredOn` LocalDate). Each case calls into
  `OperatorPredicates` for the predicate; the resolver owns the
  column → JPA path mapping and the type coercion.
- `examples/.../domain/SeaShellRepository.java` — drops the
  hand-written `@Query("SELECT new ...")`. The `#{#spec...}`
  SpEL escape-hatch that I tried first was rejected by Spring
  Data's grammar parser (`BadJpqlGrammarException` at the
  `#` token). The cleaner design: use
  `JpaSpecificationExecutor.findAll(spec, pageable)` to get
  `Page<SeaShell>`, then map to `Page<ShellRow>` in the
  controller. Spring Data composes the spec into the count
  query automatically, so `totalCount` is always filtered.
- `examples/.../shell/ShellPaginationController.java` — adds
  `@Transactional(readOnly = true)` (required: open-session-in-view
  is disabled in `application.yml` and the `Specification`
  composition needs an active Hibernate session) and the
  `entityPage.map(shell -> new ShellRow(...))` projection step.
  The `SeaShell.beach` association is `@ManyToOne(LAZY)`; the
  transaction keeps the session open across the mapping so the
  lazy load resolves.

The React side:

- `core/react/pagination/src/adapter.ts` — new
  `muiFilterModelToFilterCriteria(filterModel)` maps the seven
  framework-supported MUI operator strings (`'contains'`,
  `'equals'`, `'='`, `'!='`, `'>'`, `'<'`, `'isEmpty'`,
  `'isNotEmpty'`) to the framework's `FilterOperator` enum.
  Other MUI operators (`'startsWith'`, `'endsWith'`,
  `'doesNotContain'`, `'>='`, `'<='`, `'isAnyOf'`) are dropped
  with a `console.warn` — Sessions B/C add them. The
  `muiPaginationToRequest` signature now takes `filterModel`
  as the 3rd arg and `filterCriteria` prop as the 4th; the
  merge rule is "caller-supplied wins on column collisions,
  both contribute non-colliding entries."
- `core/react/pagination/src/PaginatedTable.tsx` — adds
  `filterMode="server"`, controlled `filterModel` /
  `onFilterModelChange`, and drives the `useEffect` off the
  new state. This is the half of the fix that makes the
  filter apply across pages.
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` —
  caption updated to mention "server-filtered"; a comment
  block documents the Session A limitation (no per-column
  allowlist yet, so `size` and `discoveredOn` columns
  inherit MUI's full string operator list and may surface
  `console.warn`s when picked).

The test changes:

- `examples/.../ShellPaginationControllerIT.java` —
  `page_withFilterCriteria_doesNotBreakQuery` (which
  asserted the unfiltered-empty-wiring path) is replaced
  by three real assertions:
  - `page_withColorEquals_returnsOnlyMatchingRows` —
    sends `color EQUALS 'Tan'`, asserts `totalCount == 50`
    AND walks every page of the response accumulating
    distinct species, asserting exactly 50 species are
    returned.
  - `page_withSpeciesContains_returnsOnlyMatchingRows` —
    sends `species CONTAINS 'Species-05'`, asserts
    `totalCount == 10` (indices 50–59) and every item's
    species contains the substring.
  - `page_withInvalidFilterColumn_returns400` — sends
    `column: "notAColumn"`, asserts HTTP 400 with
    `error: "pagination_validation"`.
- `core/react/pagination/src/test/adapter.test.ts` — three
  new tests for `muiFilterModelToFilterCriteria` (operator
  mapping, unknown-operator warn-and-drop, value coercion)
  plus a merge-rule test for `muiPaginationToRequest`
  (caller wins on column collisions). All 22 adapter +
  component tests pass.

A pre-flight bug that surfaced during testing: my first
attempt to inline the `Specification` into a `SELECT new`
projection via Spring Data's `#{#spec...}` SpEL escape-hatch
was rejected by the grammar parser at startup with
`BadJpqlGrammarException: At 1:150, token recognition error
at: '#'`. The SpEL substitution happens *after* the JPQL
parse, not before, so the parser chokes on the literal
`#{...}`. The clean fix — drop the `SELECT new`, use
`findAll(spec, pageable)`, project in the controller — is
strictly better: it removes a hand-written `countQuery`
that would have to be kept in lock-step with the data query,
and it gets the spec applied to the count for free.

## Recommended next steps

- **Session B**: grow the `Operator` enum with `STARTS_WITH`,
  `ENDS_WITH`, `DOES_NOT_CONTAIN`, `IS_ANY_OF`,
  `GREATER_THAN_OR_EQUAL`, `LESS_THAN_OR_EQUAL`; add the
  matching predicate methods in `OperatorPredicates`; add
  the MUI-side mapping in `muiFilterModelToFilterCriteria`;
  introduce the per-column `archipelagoFilterOperators`
  helper that constrains the grid's operator dropdown per
  column. The example's `size` column should expose
  `['EQUALS']` only; `discoveredOn` should expose the date
  comparison set; `beach`/`species`/`color` stay as the
  string set.
- **Session C**: add the `searchText` virtual column. The
  wire gets a new `searchText?: String` field on
  `PaginationRequest`; the React side gets a debounced
  `<input>` wrapper (default 250ms); the
  `ShellRowColumnResolver` grows a `searchText` case that
  returns `cb.or(...)` over the framework's
  `OperatorPredicates.like(...)` calls for
  `species`/`color`/`beach` (the three `String` columns).
- **Hand-validate the filter end-to-end in the browser**
  when running `:examples:seashell-island:react-ui:pnpm_dev`:
  type "Tan" into the `color` column filter, scroll to
  page 2, and confirm the row count is filtered (50 / 10
  per page = 5 pages) rather than the old client-side
  behaviour of "10 rows on page 1, 0 rows on page 2."
- **Session A "non-bug" wrinkle (NOW FIXED in Session B)**:
  when the user picks an operator that the framework
  didn't support yet (e.g. `startsWith` on the `species`
  column), the adapter used to log a `console.warn` and
  drop the entry from the wire request. The grid still
  showed the rows unfiltered for that column. Session B
  fixed this two-sided: (1) the framework's `Operator`
  enum grew to thirteen members and matching
  `OperatorPredicates` methods, so the adapter's
  `mapSingleMuiOperator` no longer drops any
  currently-supported MUI operator; (2) the per-column
  `archipelagoFilterOperators` helper constrains the
  grid's dropdown to the framework-supported set, so a
  user can no longer pick a non-framework operator in
  the first place. The "warn and drop" path is now
  reserved for genuinely unknown strings (a future
  MUI release that ships an operator the framework
  hasn't caught up with). See
  `dev-log/pagination/pagination-filter-spec-session-b.md` for
  the operator-set slice.
- **Session C follow-up (SHIPPED)**: the type-ahead
  `searchText` virtual column. See
  `dev-log/pagination/pagination-filter-spec-session-c.md` for
  the third slice of the three-session plan (top-level
  wire field, debounced React input, BFF OR-fan-out
  via the new `ColumnResolver.toSearchTextPredicate(...)`
  method).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/specification/ColumnResolver.java` | 2026-08-25 10:30 | New per-projection resolver interface |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/specification/OperatorPredicates.java` | 2026-08-25 10:30 | New: single source of truth for operator semantics (case-insensitivity, LIKE escape, type checks) |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java` | 2026-08-25 10:30 | Now extends `JpaSpecificationExecutor<T>` |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java` | 2026-08-25 10:30 | New `toSpecification(criteria, resolver, entityClass)` |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellRowColumnResolver.java` | 2026-08-25 10:30 | New: per-projection resolver for the 5 `ShellRow` columns |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-25 10:30 | Replaced hand-written `@Query` with `JpaSpecificationExecutor` extension |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellPaginationController.java` | 2026-08-25 10:30 | Added `@Transactional(readOnly = true)`, Specification composition, entity→projection mapping |
| `core/react/pagination/src/adapter.ts` | 2026-08-25 10:30 | New `muiFilterModelToFilterCriteria`; extended `muiPaginationToRequest` with `filterModel` arg and merge rules |
| `core/react/pagination/src/PaginatedTable.tsx` | 2026-08-25 10:30 | Added `filterMode="server"`, controlled `filterModel` state, wired into `useEffect` |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-25 10:30 | New tests for `muiFilterModelToFilterCriteria` and the merge rule |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-08-25 10:30 | Caption updated; Session A limitation comment block |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/shell/ShellPaginationControllerIT.java` | 2026-08-25 10:30 | Replaced empty-wiring IT with three real filter assertions |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-25 10:30 | Flipped the "FilterCriteria wiring" out-of-scope item to SHIPPED |
| `dev-log/pagination/pagination-filter-spec-session-a.md` | 2026-08-25 10:30 | This file |

