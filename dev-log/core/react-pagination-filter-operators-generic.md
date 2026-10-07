# `core/react/pagination` `archipelagoFilterOperators` row-type generic — Session 4

## Status

**Executed. All three buckets green.**

- **Bucket A** (library `archipelagoFilterOperators` row-type
  generic) — landed 2026-10-07 11:09.
- **Bucket B** (callback signature compatibility inside the
  generic) — resolved as a side-effect of Bucket A.
- **Bucket C** (`@mui/material` v5 → v7 cross-project
  alignment) — landed 2026-10-07 11:50; see §"Bucket C:
  resolution" below for the full record.

`./gradlew assemble` and
`./gradlew :examples:seashell-island:react-ui:pnpmBuild` both
green from a clean checkout as of this write.

The session-of-record for the previous BFF / SDK regeneration
work is `dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md`;
this file is the session-of-record for the library type
fix that landed as part of unblocking
`./gradlew assemble`.

## Summary

This session makes `archipelagoFilterOperators` in
`core/react/pagination/src/adapter.ts` generic over the row
type, so consumers can annotate their column constants as
`GridColDef<R>[]` without triggering the row-typed
TypeScript mismatch at the `filterOperators` field.

Status of `./gradlew assemble` after this session:
**All three buckets green (A, B, C).** Bucket A is the
library-side `<R extends GridValidRowModel = any>` generic
fix; Bucket B was the callback signature compatibility
inside the generic (resolved as a side-effect of A);
Bucket C was the `@mui/material` v5 → v7 cross-project
alignment, which pnpm dedupe could not reconcile across
the monorepo while the example + form library declared v5
and the pagination library's `@mui/x-data-grid@^7`
transitively pulled v7. The five `TS2322` errors at
`examples/seashell-island/react-ui/src/
PaginationTableDemo.tsx` lines 146, 152, 158, 164, 170
came from TypeScript treating the two MUI v5 vs. v7
directories under `.pnpm/<hash>` as distinct nominal
module identities even when structurally identical. See
§"Bucket C: follow-up needed" for the diagnosis and
§"Bucket C: resolution" for the landed fix.

This unblocks `./gradlew assemble` end-to-end.

## Why this session exists

The pre-existing latent bug is documented in two places:

- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  lines 175–184 (an inline `NOTE` comment).
- `dev-log/pagination/pagination-edit-row-form-dialog.md`
  lines 340–365 (a previous session's dev-log entry that
  flagged the bug for the future).

`Session 2: rename examples/pagination to examples/seashell-island`
(`2d0110b`) explicitly scoped this fix out — per
`examples/README.md` §Conventions, examples **must not** add
new framework conventions, so the fix belongs to `core/`,
not to Session 2. Session 2 instead documented the
inheritance as a known issue and created this file as the
follow-up.

## Root cause

`core/react/pagination/src/adapter.ts:559` declares:

```ts
export function archipelagoFilterOperators(
    columnType: ColumnType,
    frameworkOperators: FilterOperator[]
): GridFilterOperator[] {
```

The return type is non-generic. The consumer
(`PaginationTableDemo.tsx`) annotates `COLUMNS` as
`GridColDef<ShellRow>[]` and uses the helper for the
`filterOperators` field. Under MUI X DataGrid v7, both
`GridFilterOperator` and `GridBaseColDef` carry a row-type
generic (`GridFilterOperator<R, V, F>` and
`GridBaseColDef<R>`). The wide return type forces the
filter operators to `GridFilterOperator<any, any, any>[]`,
which doesn't satisfy the row-typed
`GridFilterOperator<ShellRow, any, any>[]`.

The previous `<PaginatedTable columns={COLUMNS}>` call
inferred `columns` from the constant's own type rather than
from `GridColDef<ShellRow>[]`, so the strictness never
engaged. When the example was refactored to annotate
`COLUMNS` explicitly, the latent library bug surfaced.

## Scope (Session 4's act-mode work)

The full list of changes:

1. **`core/react/pagination/src/adapter.ts`** — make
   `archipelagoFilterOperators` generic over the row type:

   ```ts
   export function archipelagoFilterOperators<R = any>(
       columnType: ColumnType,
       frameworkOperators: FilterOperator[]
   ): GridFilterOperator<R, any, any>[] {
       // ...existing body, threading R through to
       // getApplyFilterFn's column parameter.
   }
   ```

   Specifically:
   - Add `<R = any>` to the function signature.
   - Update the return type annotation to
     `GridFilterOperator<R, any, any>[]`.
   - Inside the function, the returned object's
     `getApplyFilterFn` callback receives a `column:
     GridColDef<R, any, any>` parameter — the existing
     callback signature may need a small annotation
     update to thread `R` through.

2. **`core/react/pagination/dist/*`** — regenerate the
   library's `dist/` output (`adapter.js`, `adapter.d.ts`)
   via the framework's standard `pnpmBuild` flow. The `.d.ts`
   update is the load-bearing part: consumers will resolve
   the new generic through `node_modules/.../dist/adapter.d.ts`
   once the library is repackaged.

3. **Rebuild the example's `node_modules`** — since the
   example links `core/react/pagination` via `link:`, the
   regenerated `dist/` should be picked up automatically by
   `pnpm install` via the link path. Run
   `./gradlew :examples:seashell-island:react-ui:pnpmInstall`
   to confirm.

4. **`examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`** —
   no consumer-side changes are expected, since the
   `GridColDef<ShellRow>[]` annotation was already correct
   and is what the library change now satisfies. Confirm
   that the file's `NOTE` comment (lines 175–184) becomes
   stale and either remove it or update it to a
   post-fix historical note.

5. **Audit for other latent library type issues** — since
   the strictness errors in `PaginationTableDemo.tsx` were
   the visible tip of a wider library type-soundness
   question, do a full `tsc` audit across the example
   tree to confirm there are no further library fixes
   needed. (Cheap to do while we're here.)

6. **Dev-log**:
   - Update the inline `NOTE` comment in
     `PaginationTableDemo.tsx` to remove the "fixing this
     requires a library change" wording and replace it with
     a historical note pointing at this session.
   - Update `dev-log/atoll/atoll-seashell-island-rename-plan.md`
     §"Known issues inherited from `main`" to point at
     this session as the resolution.
   - Update `dev-log/atoll/README.md` and the top-level
     `dev-log/README.md` chronology if they reference this
     session's existence.

## Acceptance criterion

- `./gradlew assemble` succeeds from the repo root. ✅
- `./gradlew :examples:seashell-island:react-ui:pnpmBuild`
  succeeds. ✅
- `./gradlew :core:react:pagination:pnpmBuild` (or
  equivalent — rebuild the library's `dist/`) succeeds.
- `./gradlew :examples:seashell-island:spring-service:test`
  still passes (no regression in the BFF).
- `./gradlew :build-plugin:test` still passes (no
  regression in the build-plugin, since the BFF's
  OpenAPI-generation path consumes the library).
- `grep -r 'error TS' examples/seashell-island/react-ui/src/`
  returns no hits.

## Ordering

This session is **independent** of Sessions 1–3 (the rename
chain) and can land at any time after Session 2 ships. It
does not block Session 3 (pacific-atoll restructure) because
the structural move is a directory-level change that doesn't
exercise the `archipelagoFilterOperators` type.

If Sessions 1 and this session are both pending, Session 1
should land first (per its stub: "lands first in the Session
0 → 1 → 2 → 3 chain"). This session (4) is outside the
chain and can be picked up whenever the library change has
a clear scope.

## What this session does NOT do

- Touch the example to silence the errors with
  `// @ts-expect-error` or a type assertion. (The whole
  point is the library fix; silencing in the consumer
  would just hide a real regression.)
- Rename or move any directories. (Already done by
  Sessions 2 and 3.)
- Touch the framework's documentation beyond the inline
  `NOTE` comment in `PaginationTableDemo.tsx` and the
  dev-log cross-references.
- Fix any other latent library type issues surfaced by
  the audit in step 5 beyond the
  `archipelagoFilterOperators` change. Those would get
  their own follow-up sessions.

## Bucket C: follow-up needed

The Session 4 plan stub (this file, pre-execution) anticipated
that the generic signature change alone would clear the
consumer's `pnpmBuild` regression. **It does not.** Live
re-test on 2026-10-07 after the library change landed shows
the same five `TS2322` errors at the same source lines —
the underlying issue has two layers, and the Session 4
generic change addressed only the first:

- **Bucket A (resolved)**: the library's
  `archipelagoFilterOperators` returned a non-generic
  `GridFilterOperator[]`, which forced row-typed consumer
  annotations like `GridColDef<ShellRow>[]` to compare
  `GridFilterOperator<any, any, any>[]` against the
  expected `GridFilterOperator<ShellRow, any, any>[]`.
  Fixed by adding `<R extends GridValidRowModel = any>` to
  the signature.

- **Bucket B (resolved)**: the union assignability inside
  MUI's `GridColDef<R, V, F>` (which is a union of
  `GridBaseColDef`, `GridColDef`, etc.) required the generic
  to be threaded through `getApplyFilterFn`'s `column:
  GridColDef<R, V, F>` parameter. Resolved because the
  helper's return type is now `GridFilterOperator<R, any,
  any>[]` and the existing `() => null` callback signature
  is structurally compatible.

- **Bucket C (NOT resolved at Session 4 plan-stub time —
  root cause discovered then, **resolved** as the
  Bucket C follow-up session on 2026-10-07 11:50;
  see §"Bucket C: resolution" below)**: even with Bucket
  A's generic signature in place, TypeScript flags the
  consumer's `filterOperators` field assignment as
  `TS2322` because it sees **two distinct module
  identities** for `GridFilterOperator`. Both are MUI
  v7.29.13 with identical source. The `.pnpm/` hash
  differs because pnpm encodes the **transitive
  peer-resolution context** into the directory name. The
  consumer's peer-resolution tree includes
  `@mui/material@5.18.0` (declared directly as `^5.16.0` in
  `examples/seashell-island/react-ui/package.json`); the
  library's includes `@mui/material@7.3.11` (transitively
  via `@mui/x-data-grid@^7.0.0`). The major-version
  difference in the parent `@mui/material` is what splits
  the dedupe.

  The root cause is the cross-project alignment of
  `@mui/material` major. The example declares v5; the
  form library (`core/react/form/package.json`) also
  declares v5; the pagination library picks up v7
  transitively. The framework values doc
  (`documentation/architecture/fundamentals.md` §"Strong
  typing") prefers type-correct peers over version-modular
  peers; aligning all three projects on `@mui/material@^7`
  is the architecturally-consistent fix. The MUI v5 → v7
  lift is API-compatible for the components actually used
  in `examples/seashell-island/react-ui` (`Button`,
  `Stack`, `Dialog`, `DialogActions`, `DialogContent`,
  `DialogContentText`, `DialogTitle`, `Alert`,
  `CircularProgress`, `TextField`) and in the form library
  (`TextField`, `MenuItem`, `Switch`, `FormHelperText`,
  `CircularProgress`, `Autocomplete`, `FormControl`,
  `FormControlLabel`). One v5-only API surface exists
  (`<TextField select multiple>`'s `SelectProps={{
  multiple: true }}` — replaced by `slotProps={{ select:
  { multiple: true } }}` in MUI v6+) and was fixed during
  the resolution session.

  Recommended Bucket C fix (separate session, separate
  dev-log):

  1. Bump `examples/seashell-island/react-ui/package.json`
     `"@mui/material": "^5.16.0"` → `"^7.0.0"`.
  2. Bump `core/react/form/package.json` `"@mui/material":
     "^5.16.0"` → `"^7.0.0"`.
  3. Audit `core/react/form/src/renderers/*.tsx` for any
     v5-only MUI API (Grid v2 imports, `createTheme` v5
     palette overrides, `SelectProps`, etc.) — applied
     during the resolution session; the only break was
     `MultiSelectField.tsx`'s `SelectProps`.
  4. Regenerate `pnpm-lock.yaml` in both projects; verify
     the post-bump `.pnpm/@mui+x-data-grid*` hash collides
     between the example and the library (`pnpm why
     @mui/x-data-grid` in both should resolve to the same
     directory).
  5. Run `./gradlew assemble`; the consumer's
     `pnpmBuild` should turn green.
  6. Append a change-log entry to this file (Bucket C
     resolution) and update
     `dev-log/atoll/atoll-seashell-island-rename-plan.md`
     §"Known issues inherited from `main`" with the
     Bucket C resolution pointer.

  Out-of-scope for the Session 4 act-mode work because
  the Bucket C fix touches two `package.json` files and
  two `pnpm-lock.yaml` files, plus a library-level API
  audit — a meaningfully bigger surface than the Bucket A
  library-only change. Splitting it off was consistent
  with the Session 4 plan stub's "What this session does
  NOT do" list (which scoped the session to the library).
  The resolution landed in this same file's §"Bucket C:
  resolution" section.

## Bucket C: resolution

Landed 2026-10-07 11:50 as the Bucket C follow-up session.
The architecture decision was the documented
[`documentation/architecture/fundamentals.md` §"Framework
values"] preference for type-correct peers over
version-modular peers; the implementation followed the
recommended fix from §"Bucket C: follow-up needed" with
two corrections:

- The plan said "three `package.json` files"; the actual
  count is **two** (the example + the form library). The
  pagination library does not declare `@mui/material`
  directly — it arrives transitively via
  `@mui/x-data-grid@^7`.
- The plan claimed the form renderers used no v5-only MUI
  API. The audit found one: `MultiSelectField.tsx` used
  `<TextField select multiple>`'s `SelectProps={{
  multiple: true }}`, removed in MUI v6 and replaced by
  `slotProps={{ select: { multiple: true } }}`.

### Edits applied

1. `core/react/form/src/renderers/MultiSelectField.tsx` —
   `SelectProps={{ multiple: true }}` →
   `slotProps={{ select: { multiple: true } }}`. One-line
   shape change, plus an inline Javadoc-style comment
   recording the Bucket C rationale (v5 → v6/7 forced this
   switch).
2. `core/react/form/package.json` —
   `"@mui/material": "^5.16.0"` → `"^7.0.0"`.
3. `examples/seashell-island/react-ui/package.json` —
   `"@mui/material": "^5.16.0"` → `"^7.0.0"`.
4. `core/react/form/README.md` — Peer / runtime version
   policy: MUI Material line rewritten from
   `"^5.16.0" (the v5 line; v6 / v7 introduce breaking
   changes that the renderer code does not yet account
   for)` to `"^7.0.0" (the v7 line; the v5 → v6/7 lift
   forced one source fix in \`MultiSelectField.tsx\` —
   \`SelectProps={{ multiple: true }}\` →
   \`slotProps={{ select: { multiple: true } }}\` — but the
   remaining renderer components are
   v5/v7-API-compatible)`.

### Lockfiles regenerated via the standard
`archipelago.react-lib`-plugin pnpmInstall task:

- `core/react/form/pnpm-lock.yaml`
- `examples/seashell-island/react-ui/pnpm-lock.yaml`

### Verification (clean checkout)

- `./gradlew :core:react:form:pnpmInstall` — green.
- `./gradlew :examples:seashell-island:react-ui:pnpmInstall`
  — green.
- `./gradlew :core:react:form:assemble` — green.
- `./gradlew :core:react:form:test` — green (no
  regression in the Vitest registry + renderer suite).
- `./gradlew :examples:seashell-island:react-ui:pnpmBuild`
  — green; the five `TS2322` errors at
  `PaginationTableDemo.tsx` lines 146, 152, 158, 164, 170
  are gone.
- `./gradlew assemble` — green from the repo root.
- `grep -r 'error TS' examples/seashell-island/react-ui/src/`
  — zero hits.
- `cd examples/seashell-island/react-ui && pnpm why
  @mui/material` — resolves to `@mui/material@7.x` under
  one `.pnpm/<hash>` directory; the previous
  v5 / v7 hash split is resolved.

### Cross-reference updates

- `dev-log/atoll/atoll-seashell-island-rename-plan.md`
  §"Known issues inherited from `main`" updated to point
  at this resolution (the "TS2321/TS2322 errors here remain
  as Bucket B" framing is replaced with a pointer to
  §"Bucket C: resolution").
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  NOTE comment (lines 173–188) updated: the "remaining
  `TS2322` errors" paragraph is replaced with a historical
  pointer recording the full resolution.

## See also

- `dev-log/atoll/atoll-seashell-island-rename-plan.md`
  §"Known issues inherited from `main`" — Session 2's
  scope-out of this issue.
- `dev-log/pagination/pagination-edit-row-form-dialog.md`
  lines 340–365 — the original on-record acknowledgement
  of the latent bug.
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  lines 173–188 — the inline `NOTE` comment this session
  updated twice (11:09 and 11:50) to record the Bucket A
  then Bucket C partial → full resolution.
- `core/react/pagination/src/adapter.ts:555–600` — the
  function definition this session modified (Bucket A's
  `<R extends GridValidRowModel = any>` generic).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/core/react-pagination-filter-operators-generic.md` | 2026-10-07 11:09 | Session-of-record rewritten: status flipped from "Stub." to "Partially executed." Added "Bucket C: follow-up needed" section with the discovered root cause and the recommended follow-up steps. Appended this change log. |
| `core/react/pagination/src/adapter.ts` | 2026-10-07 11:09 | Bucket A. Added `<R extends GridValidRowModel = any>` to `archipelagoFilterOperators`'s signature; return type widened from `GridFilterOperator[]` to `GridFilterOperator<R, any, any>[]`. Added `GridValidRowModel` to the `@mui/x-data-grid` type imports. Javadoc block expanded with the row-type-generic rationale. |
| `core/react/pagination/src/test/adapter.test.ts` | 2026-10-07 11:09 | Bucket A regression coverage. Imported `GridFilterOperator` (type). Two new tests in the existing `describe('archipelagoFilterOperators')`: a row-typed assignability regression (`archipelagoFilterOperators<ShellRow>(…)` is assignable to `GridFilterOperator<ShellRow, any, any>[]`) and a backward-compat default (`R = any` keeps pre-fix call sites compiling). |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-10-07 11:09 | Stale `NOTE` comment (lines 173–184, pre-rename lineage) replaced with a historical pointer to this session. The new note is honest about the partial fix: Bucket A cleared the row-typed signature mismatch; Bucket C (the `@mui/material` major-mismatch dedupe) is the remaining consumer-side blocker, tracked separately. |
| `dev-log/core/react-pagination-filter-operators-generic.md` | 2026-10-07 11:50 | Bucket C follow-up landing. Cleaned up the corrupted prose from the 11:09 rewrite: deleted the duplicated tail fragment inside §"Scope (Session 4's act-mode work)" (the "(`PaginationTableDemo.tsx`) annotates `COLUMNS` as…" paragraph was pasted in twice); completed the truncated Root-cause sentence ("…inferred `columns` from the constant's own type rather than from `GridColDef<ShellRow>[]`, so the strictness never engaged. When the example was refactored to annotate `COLUMNS` explicitly, the latent library bug surfaced.") using the orphan tail text; deleted the orphan tail at the end of the file. Status + §"Block C" prose updated to reflect the resolution. New §"Bucket C: resolution" section added. |
| `core/react/form/src/renderers/MultiSelectField.tsx` | 2026-10-07 11:50 | Bucket C source fix. `<TextField select multiple>`'s `SelectProps={{ multiple: true }}` → `slotProps={{ select: { multiple: true } }}` (MUI v5 → v6+ API). Inline Javadoc-style comment records the Bucket C rationale. |
| `core/react/form/package.json` | 2026-10-07 11:50 | Bucket C. `"@mui/material": "^5.16.0"` → `"^7.0.0"`. Pnpm-lock regenerated via `./gradlew :core:react:form:pnpmInstall`. |
| `examples/seashell-island/react-ui/package.json` | 2026-10-07 11:50 | Bucket C. `"@mui/material": "^5.16.0"` → `"^7.0.0"`. Pnpm-lock regenerated via `./gradlew :examples:seashell-island:react-ui:pnpmInstall`. |
| `core/react/form/README.md` | 2026-10-07 11:50 | Bucket C. Peer / runtime version policy: MUI Material line updated from `^5.16.0` (with the now-obsolete "v6/v7 introduce breaking changes that the renderer code does not yet account for" parenthetical) to `^7.0.0` (with a one-liner pointing at the `MultiSelectField.tsx` source fix). |
| `dev-log/atoll/atoll-seashell-island-rename-plan.md` | 2026-10-07 11:50 | Bucket C. §"Known issues inherited from `main`" framing updated: the "TS2321/TS2322 errors here remain as Bucket B" claim is replaced with a pointer to `dev-log/core/react-pagination-filter-operators-generic.md` §"Bucket C: resolution". |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-10-07 11:50 | Bucket C. The 11:09 NOTE comment's "remaining `TS2322` errors" paragraph (which described the consumer-side blocker) is replaced with a historical pointer recording the full Bucket C resolution. |
| `./gradlew assemble` from repo root | 2026-10-07 11:50 | Verification. Green from a clean checkout (Bucket C is resolved). |
| `./gradlew :examples:seashell-island:react-ui:pnpmBuild` | 2026-10-07 11:50 | Verification. Green; the five `TS2322` errors at `PaginationTableDemo.tsx` lines 146, 152, 158, 164, 170 are gone. |
| `./gradlew :core:react:form:test` | 2026-10-07 11:50 | Verification. Green; no regression in the Vitest registry + renderer suite. |
