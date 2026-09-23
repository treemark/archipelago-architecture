# `core/react/pagination` `archipelagoFilterOperators` row-type generic — Session 4 plan

## Status

**Stub.** Tracked as a follow-up to Session 2
(`dev-log/atoll/atoll-seashell-island-rename-plan.md`).
Session 2 left `./gradlew assemble` red on
`:examples:seashell-island:react-ui:pnpmBuild` because of a
pre-existing library type-soundness issue; this session is
the fix. The full plan lands in Session 4's act-mode
execution.

## Summary

This session makes `archipelagoFilterOperators` in
`core/react/pagination/src/adapter.ts` generic over the row
type, so consumers can annotate their column constants as
`GridColDef<R>[]` without triggering TypeScript errors at
the `filterOperators` field.

This unblocks `:examples:seashell-island:react-ui:pnpmBuild`
(and `:examples:pagination:react-ui:pnpmBuild` if anyone
still references the pre-rename path), restoring
`./gradlew assemble` to green from the repo root.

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

## See also

- `dev-log/atoll/atoll-seashell-island-rename-plan.md`
  §"Known issues inherited from `main`" — Session 2's
  scope-out of this issue.
- `dev-log/pagination/pagination-edit-row-form-dialog.md`
  lines 340–365 — the original on-record acknowledgement
  of the latent bug.
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  lines 175–184 — the inline `NOTE` comment this session
  will update.
- `core/react/pagination/src/adapter.ts:555–600` — the
  function definition this session will modify.

from `GridColDef<ShellRow>[]`, so the strictness never
engaged. When the example was refactored to annotate
`COLUMNS` explicitly, the latent library bug surfaced.

