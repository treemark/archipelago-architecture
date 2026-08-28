# core/spring/pagination

JPA-agnostic server-side contract for offset/sort paginated APIs.

## Purpose

Defines the wire shape every paginated endpoint in the framework speaks:

- `PaginationRequest` — `{ start, pageSize, List<SortBy { columnName, ascending }>, List<FilterCriteria>, searchText? }`
- `PaginationResponse<T>` — `{ items: List<T>, totalCount: long }`
- `PaginationMapper` — converts `PaginationRequest` to Spring `Pageable`,
  and adapts a list + totalCount to a `PaginationResponse`.
- `PaginationValidationException` — thrown on invalid `start` / `pageSize`.

## What this module is NOT

- **No JPA.** This module never imports `jakarta.persistence` or
  `org.springframework.data.domain.Page`. Adapting a JPA `Page<T>` to a
  `PaginationResponse<T>` lives in the JPA lib:

  ```java
  return JpaPaginationMapper.toResponse(seaShellRepository.findPage(pageable));
  ```

  See `core/spring/jpa`'s `JpaPaginationMapper` for the implementation.
  The split keeps `archipelago.spring-lib` free of JPA — see
  `build-plugin/.../spring/SpringLibPlugin.groovy`. Libraries that do
  not use JPA are not forced to drag it in.

- **No Spring Web / controllers.** Controller-layer concerns (request
  bodies, response entities, validation annotations) belong to the
  consuming `archipelago.spring-service` module. This lib speaks
  domain types only.

- **No ORM-specific sort. **The mapper passes column names through to
  Spring Data, which forwards them to the underlying repository. An
  unknown column will fail at query time, not silently — this is
  intentional, so a typo in a UI sort header surfaces in development
  rather than as a confusing empty result in production.

## Usage

```java
PaginationRequest req = new PaginationRequest();
req.setStart(20);
req.setPageSize(10);
req.setSortBy(List.of(new SortBy("species", true), new SortBy("discoveredAt", false)));

Pageable pageable = PaginationMapper.toPageable(req);
// pageable = PageRequest.of(2, 10, Sort by species ASC, then discoveredAt DESC)

PaginationResponse<SeaShellRow> response =
    PaginationMapper.toResponse(rows, totalCount);
```

## Consumer compatibility

The wire shape is round-trippable with a MUI X DataGrid (Community)
consumer using `paginationMode="server"` and `sortingMode="server"`,
driven by a `useQuery` (or equivalent) data fetcher:

- **Offset derivation.** MUI hands a
  `{ page, pageSize }` pair; the server takes a `start`
  offset. The adapter in `core/react/pagination` does
  `start = page * pageSize`. The server's
  `start / pageSize` integer-division in
  `PaginationMapper.toPageable` makes the reverse direction
  lossy in the same way (e.g. `start=15, pageSize=10` is
  recovered as `page=1`, never `page=1.5`); the
  `(page, pageSize)` model is the UI-side primitive, `start`
  is the server-side primitive.
- **`rowCount`.** The MUI grid's `rowCount` prop maps
  directly to `PaginationResponse.totalCount`.
- **`rows`.** Maps to `PaginationResponse.items`.
- **Sort.** `GridSortItem` is `{ field, sort: 'asc' | 'desc'
  | null }`; `SortBy` is `{ columnName, ascending }`. Two
  translation rules for the adapter:
  - `sort: null` means "in the model but unsorted" — the
    adapter drops that item before sending (the server's
    `SortBy` is bi-state).
  - `ascending = sort === 'asc'`. `null` is filtered out
    before the mapping, so the adapter never has to map it
    to a boolean.
  - `field` must match the JPQL projection alias in the
    repository's `SELECT new` clause (e.g. `beach`,
    `species`, `color`, `size`, `discoveredOn` for the
    pagination example). An unknown column will fail at
    query time — intentionally, so a typo in a UI sort
    header surfaces in development, not as a confusing
    empty result in production.
- **Filter.** MUI's `GridFilterItem` is
  `{ field, operator, value }` where `operator` is a
  string like `'contains'`, `'>'`, `'='`, `'isEmpty'`,
  `'isNotEmpty'`. The server's `Operator` enum
  (`GREATER_THAN`, `LESS_THAN`, `EQUALS`, `CONTAINS`,
  `NOT_EQUALS`, `IS_NULL`, `IS_NOT_NULL`,
  `STARTS_WITH`, `ENDS_WITH`, `DOES_NOT_CONTAIN`,
  `IS_ANY_OF`, `GREATER_THAN_OR_EQUAL`,
  `LESS_THAN_OR_EQUAL`) is a name-mapped superset of
  MUI's built-in string and number operators; the
  translation table is the adapter's responsibility (see
  `core/react/pagination/src/adapter.ts`). The
  React-side `archipelagoFilterOperators` helper
  constrains the per-column dropdown to the
  framework-supported set, so a user can't pick an
  operator the BFF doesn't accept.
  `FilterCriteria.value` is `String` — the adapter must
  format non-string values (e.g. ISO-8601 `YYYY-MM-DD`
  for `LocalDate` columns) before sending. Multi-filter
  (`logicOperator: 'and' | 'or'`) is **not** supported by
  this server contract — MUI Community only supports
  single-filter, so the field is effectively unused until
  the consumer migrates to Pro; see the
  "Out of scope (deferred to follow-up sessions)" section
  in `dev-log/pagination-end-to-end-plan.md`.
- **`searchText` (type-ahead, Session C).** A sibling
  top-level `String?` field on `PaginationRequest` that
  the BFF's JPA layer fans out across the projection's
  string columns via an OR-composed JPA
  `Specification`, then AND-composes with the
  `filterCriteria` list. It is deliberately NOT a
  `FilterCriteria` entry: there is no single JPA path
  for it, and it has no per-column operator. The
  framework's `ColumnResolver` interface gains a
  `toSearchTextPredicate(root, cb, searchText)` method
  (in `core/spring/jpa`) that the per-projection
  resolver implements by OR-ing
  `OperatorPredicates.contains(...)` calls over its
  string columns. Empty / blank values are dropped
  client-side (the adapter in
  `core/react/pagination/src/adapter.ts` trims and
  omits) and server-side (`JpaPaginationMapper`'s
  four-argument overload treats null/blank as "no
  searchText clause"). The React library's
  `<PaginatedTable>` renders a debounced (default
  250 ms) `<input type="search">` above the grid when
  both `searchText` and `onSearchTextChange` props are
  supplied; the input is opt-in. See
  `dev-log/pagination-filter-spec-session-c.md` for the
  full design.
- **`getRowId`.** A consumer-supplied `getRowId` is
  required for correctness with server-paginated data
  (the default array-index fallback is wrong across
  pages). This is a UI-only concern; the server carries
  no row-identity concept.
- **Loading / error.** No `isLoading` / `isError` prop on
  the MUI grid. The consumer's `useQuery` wrapper drives
  `loading={isFetching}` and an empty `rows` on error.
  The BFF's `PaginationExceptionHandler` (example-scoped)
  maps `PaginationValidationException` to a 400 with a
  structured JSON body.

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.
