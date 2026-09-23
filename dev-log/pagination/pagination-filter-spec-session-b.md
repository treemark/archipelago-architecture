# Session B — grow the `Operator` enum + per-column MUI operator allowlist

## Summary

Session B of the three-session plan that flips the
"FilterCriteria wiring is deferred" item in
`dev-log/pagination/pagination-end-to-end-plan.md` (lines 474-481)
from "deferred" to "shipped." Session A built the JPA
`Specification` foundation; Session C (separate dev-log)
adds the type-ahead `searchText` virtual column. This
session is the operator-set middle slice: the framework
and the React library now agree on a thirteen-member
`Operator` enum, the consumer's per-column MUI dropdown
is constrained to the operators the framework actually
supports, and the `console.warn` that Session A admitted
into the adapter for "unknown operator" is only fired
for genuinely unknown strings (not for the six operators
the framework gained this session).

The Session A limitation that motivated this work: the
adapter's `mapSingleMuiOperator` only knew seven MUI
strings (`'contains'`, `'equals'`, `'='`, `'!='`,
`'>'`, `'<'`, `'isEmpty'`, `'isNotEmpty'`). Every
other MUI operator — including the common
`'startsWith'`, `'endsWith'`, `'doesNotContain'`,
`'>='`, `'<='`, `'isAnyOf'` — was dropped with a
`console.warn`, and the grid's column-filter dropdown
silently exposed them. A user picking `startsWith` on
`species` would see the rows unfiltered (the filter
entry never reached the wire). The fix is two-sided:
(1) framework-side, six new `Operator` enum members
and six matching `OperatorPredicates` methods; (2)
UI-side, a new `archipelagoFilterOperators` helper
that constrains the grid's per-column operator
dropdown to exactly the framework-supported set.

The framework primitives added this session:

- `core/spring/pagination/.../model/Operator.java` —
  six new enum members: `STARTS_WITH`, `ENDS_WITH`,
  `DOES_NOT_CONTAIN`, `IS_ANY_OF`,
  `GREATER_THAN_OR_EQUAL`, `LESS_THAN_OR_EQUAL`. The
  enum remains the single source of truth for what the
  BFF accepts on the wire.
- `core/spring/jpa/.../specification/OperatorPredicates.java` —
  six matching predicate methods. `startsWith` /
  `endsWith` / `doesNotContain` follow the same
  case-insensitive + LIKE-wildcard-escape conventions
  as `contains`; `isAnyOf` is a case-insensitive
  `cb.lower(path).in(lowerList)` over a
  comma-separated input; `greaterThanOrEqualTo` /
  `lessThanOrEqualTo` reuse the existing
  `assertComparableTypeMatches` type-check helper.

The example's per-projection knowledge:

- `examples/.../shell/ShellRowColumnResolver.java` —
  `applyString` grows `STARTS_WITH` / `ENDS_WITH` /
  `DOES_NOT_CONTAIN`; `applyDate` grows the two new
  ordering operators and explicitly rejects
  substring-style operators on `LocalDate`; `applyEnum`
  rejects `IS_ANY_OF` for this session (the

The React library's MUI-side mapping:

- `core/react/pagination/src/adapter.ts` — six new
  case arms in `mapSingleMuiOperator`
  (`'startsWith' → STARTS_WITH`, `'endsWith' →
  ENDS_WITH`, `'doesNotContain' → DOES_NOT_CONTAIN`,
  `'isAnyOf' → IS_ANY_OF`, `'>=' →
  GREATER_THAN_OR_EQUAL`, `'<=' → LESS_THAN_OR_EQUAL`).
  The previous "Sessions B/C additions — currently
  dropped" comment is replaced with an accurate
  "all currently-supported MUI operators are mapped;
  unrecognised strings are dropped with a warn" note.
- `core/react/pagination/src/adapter.ts` — new export
  `archipelagoFilterOperators(columnType, frameworkOperators)`
  that takes the per-column framework-allowlist and
  returns a `GridFilterOperator[]` suitable for direct
  use as a `GridColDef.filterOperators` value. Each
  entry has a `value` (the MUI string), a `label`
  (human-readable), and `getApplyFilterFn` returning
  `null` (server-side filtering). The helper keeps
  the framework → MUI mapping in one place so a
  consumer doesn't have to hand-author
  `GridFilterOperator` objects.
- `core/react/pagination/src/index.ts` — re-exports
  `GridFilterOperator` (under the library's preferred
  name `MuiGridFilterOperator`), the new
  `archipelagoFilterOperators` function, and the
  `ColumnType` union.
- `core/react/pagination/src/test/adapter.test.ts` —
  six new mapping cases; a case that asserts no
  `console.warn` fires for any of the new supported
  operators; a new case for
  `archipelagoFilterOperators('string', ['EQUALS',
  'STARTS_WITH', 'IS_NULL'])`. The existing
  "warns and drops unsupported operators" case is
  updated to use a made-up string (`'notARealOp'`)
  so it continues to validate the warn-and-drop
  path for genuinely unknown operators.

The example's consumer:

- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` —
  replaces the inline `COLUMNS` array entries with
  objects that pass a `filterOperators` field. The
  three string columns (`beach`, `species`, `color`)
  expose the eight string operators; the `Size` enum
  column exposes the four equality-style operators;
  the `discoveredOn` date column exposes the six
  ordering/equality operators. The Session A "until
  then, picking a non-framework operator silently
  no-ops" comment block is removed; the dropdown is
  now constrained per column.

## Recommended next steps

- **Session C (SHIPPED)**: add the `searchText` virtual
  column. The wire got a new `searchText?: String`
  field on `PaginationRequest`; the React side got a
  debounced `<input type="search">` wrapper (default
  250 ms) on `<PaginatedTable>`; the
  `ShellRowColumnResolver` grew an
  `applySearchText(cb, root, value)` helper that returns
  `cb.or(...)` over the framework's
  `OperatorPredicates.contains(...)` calls for
  `species`/`color`/`beach` (the three `String`
  columns). The framework's `JpaPaginationMapper` gained
  a four-argument `toSpecification(criteria, searchText,
  resolver, ...)` overload that AND-composes the
  per-criterion predicates with the `searchText`
  OR-clause. See
  `dev-log/pagination/pagination-filter-spec-session-c.md` for
  the full session log.
- **Regenerate the React consumer's SDK** (SHIPPED in
  Session C). The framework's `Operator` enum and the
  `PaginationRequest.searchText` field are now
  reflected in the consumer's generated `types.gen.ts`.
  The regenerate ran as part of Session C's
  verification:
  `./gradlew :examples:seashell-island:spring-service:generateOpenApi
  :examples:seashell-island:react-ui:generateTsClient`.
- **Add `IS_ANY_OF` on enum columns.** The
  `applyEnum` path explicitly rejects `IS_ANY_OF` for
  this session because the single-value
  `Size.valueOf` coercion model doesn't fit a
  comma-separated input. A follow-up session adds
  `applyEnumSet` (a parallel helper that splits,
  coerces each element, and produces a `Set<Size>`)
  and a new `OperatorPredicates.isAnyOfEnum(...)`
  method that takes a `Set<? extends Enum<?>>` and
  emits `path.in(parsedSet)`. The change is
  ~10 lines of framework code plus a parallel
  `ShellRowColumnResolver` switch arm.
- **Hand-validate the new operators end-to-end in
  the browser** when running
  `:examples/seashell-island:react-ui:pnpm_dev`: confirm
  the `species` column dropdown now shows
  `STARTS_WITH` and `ENDS_WITH` options that were
  previously dropped-with-warn.

  `Size.valueOf` coercion model only handles a single
  value; a future session that wants `IS_ANY_OF` on
  enum columns adds a parallel `applyEnumSet` helper
  and a new `OperatorPredicates.isAnyOfEnum(...)`).
- `examples/.../shell/ShellPaginationControllerIT.java` —
  new `page_withStartsWithFilter_returnsExpectedCount`
  IT case asserts the `STARTS_WITH` operator is wired
  end-to-end through the new framework code.

### Bugfix follow-up — filter value missing, 400 from `POST /api/seashell/page`

User-reported symptom after Session B: sorting and initial load
worked, but selecting a column filter produced a 400 from
`POST /api/seashell/page` with a `null` `FilterCriteria.value`,
and the server console showed no error. The 400 was correct
(the BFF's `applyString` / `applyDate` / `applyEnum` reject
`null` values for value-taking operators), and the lack of a
server log was correct (the `@RestControllerAdvice` in
`examples/.../web/PaginationExceptionHandler` short-circuits
the exception to a clean 400 JSON body, so Spring's default
500 path never fires). The actual bug was upstream, in the
UI: `archipelagoFilterOperators` did not set `InputComponent`
on the returned `GridFilterOperator` entries, and MUI v7's
`GridFilterForm` (line 376 of
`node/.../components/panel/filterPanel/GridFilterForm.js`)
checks `currentOperator?.InputComponent` before rendering the
value input. With `InputComponent` undefined, the input is
rendered as `null`, and the same component's
`eraseFilterValue` / `eraseItemValue` checks (lines 216 / 244)
wipe the typed value on every operator change. The adapter
forwarded `value: undefined` to the BFF, which correctly
rejected it.

The fix is in `core/react/pagination/src/adapter.ts`:
`archipelagoFilterOperators` now spreads `InputComponent` from
a new `MUI_OPERATOR_INPUT` map and sets
`requiresFilterValue: InputComponent !== undefined` for every
entry (the MUI v7 default is `true`; the override is only
needed for the two value-less operators). The two halves of
the MUI contract (`InputComponent` truthy for value-taking,
`requiresFilterValue: false` for value-less) are kept in
lockstep by deriving the latter from the former. The Session B
test block was extended with two new `it(...)` cases that fail
without the fix and pass with it, locking in the behaviour for
any future MUI major version. No consumer or BFF changes were
needed; every consumer that uses `archipelagoFilterOperators`
is repaired in one place.

### Follow-up — empty filter value, no transient 400

After the Session B bugfix, a second, related symptom showed
up: opening a column-filter dialog and picking an operator
from the dropdown (but not typing a value yet) still produced
a transient 400 from `POST /api/seashell/page`. The cause is
MUI's own behaviour — it emits the filter item as soon as the
operator is picked, with `value: ''` (or `undefined`), and
only updates `value` when the user actually types. The BFF's
`applyString` / `applyDate` / `applyEnum` correctly reject
the empty value (`"X value must not be null"`), and the
`@RestControllerAdvice` correctly returns a 400 — but every
filter the user opens briefly shows an error toast / `<div
role="alert">` in the grid before they type anything. The fix
is in `muiFilterModelToFilterCriteria`: value-taking
operators whose value is `null` / `undefined` / empty string
are now **dropped entirely** from the wire request, as if the
user hadn't applied a filter. Value-less operators
(`IS_NULL` / `IS_NOT_NULL`) are unaffected — they intentionally
have no input and the value is irrelevant. The new
`'drops entries with an empty or null value'` test case in
`adapter.test.ts` pins the behaviour. No BFF, mapper, or
consumer changes were needed; the fix is a single function in
the library, and the framework's wire contract is unchanged
(only the "ignored value" semantics are slightly relaxed).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/Operator.java` | 2026-08-25 12:00 | Six new enum members |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/specification/OperatorPredicates.java` | 2026-08-25 12:00 | Six new predicate methods (LIKE/IN/ordering) |
| `core/spring/jpa/src/test/java/com/archipelago/core/jpa/specification/OperatorPredicatesTest.java` | 2026-08-25 12:00 | New test file: LIKE escape, case-insensitivity, IN split, type-mismatch on new ordering operators |
| `core/spring/pagination/README.md` | 2026-08-25 12:00 | New `Operator` enum members documented under "Consumer compatibility → Filter" |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/shell/ShellRowColumnResolver.java` | 2026-08-25 12:00 | String + date + enum switches updated for the six new operators; Javadoc refreshed |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/shell/ShellPaginationControllerIT.java` | 2026-08-25 12:00 | New `STARTS_WITH` IT case |
| `core/react/pagination/src/adapter.ts` | 2026-08-25 12:00 | Extended `FilterOperator` union; six new MUI mapping cases; new `archipelagoFilterOperators` helper |
| `core/react/pagination/src/index.ts` | 2026-08-25 12:00 | Re-exports `MuiGridFilterOperator`, `archipelagoFilterOperators`, `ColumnType` |
| `core/react/pagination/src/PaginatedTable.tsx` | 2026-08-25 12:00 | Session B comment block updated |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-25 12:00 | Six new mapping cases; no-warn case for new operators; `archipelagoFilterOperators` case; existing warn-and-drop case now uses a made-up string |
| `core/react/pagination/README.md` | 2026-08-25 12:00 | `FilterOperator` union updated; new helper + `ColumnType` rows |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-08-25 12:00 | Per-column `filterOperators` allowlist via `archipelagoFilterOperators`; Session A comment block removed |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-25 12:00 | "Missing MUI operators" bullet flipped to SHIPPED in Session B |
| `dev-log/pagination/pagination-filter-spec-session-a.md` | 2026-08-25 12:00 | Pointer added to Session B dev-log |
| `dev-log/pagination/pagination-filter-spec-session-b.md` | 2026-08-25 12:00 | This file |
| `core/react/pagination/src/adapter.ts` | 2026-08-25 13:30 | Bugfix: `archipelagoFilterOperators` now wires `InputComponent` and `requiresFilterValue`; without these, MUI v7's `GridFilterForm` renders the value field as `null` and erases the typed value on operator changes. New `MUI_OPERATOR_INPUT` map (sibling of `FILTER_OPERATOR_TO_MUI`) is the second half of the framework ↔ MUI contract. |
| `core/react/pagination/src/adapter.ts` | 2026-08-25 13:45 | Follow-up: `muiFilterModelToFilterCriteria` now drops value-taking filter items whose value is `null` / `undefined` / empty string, so opening a column-filter dialog and picking an operator (before typing a value) no longer produces a transient 400 from the BFF. `IS_NULL` / `IS_NOT_NULL` are unaffected. |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-25 13:30 | Bugfix regression: two new `it(...)` cases assert `InputComponent` is set on every value-taking operator entry and `requiresFilterValue: false` on the two value-less ones; the `IS_ANY_OF` case pins the input to `GridFilterInputMultipleValue`. |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-08-25 13:45 | Follow-up regression: new `it(...)` case pins the empty-value drop behaviour (`equals` with `value: ''` / no value / `value: null` is dropped; `isEmpty` and `equals` with a real value pass through). |
| `core/react/pagination/README.md` | 2026-08-25 13:30 | "Server-side filter note" paragraph updated to mention the `InputComponent` / `requiresFilterValue` contract. |
| `core/react/pagination/README.md` | 2026-08-25 13:45 | "Filter" translation-rule bullet expanded to describe the two drop-rules (value-less operators pass through; empty value-taking entries are dropped). |
| `dev-log/pagination/pagination-filter-spec-session-b.md` | 2026-08-25 13:30 | This bugfix follow-up. |
| `dev-log/pagination/pagination-filter-spec-session-b.md` | 2026-08-25 13:45 | This empty-value follow-up. |

