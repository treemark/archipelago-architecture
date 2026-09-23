# Add a "Create" button above the paginated table

## Summary

Adds a top-of-table toolbar with a "Create seashell" button to
`<PaginationTableDemo />`. Clicking it opens the same modal dialog the
edit-row flow uses, parameterised for both modes: in **edit** mode the
dialog fetches `GET /api/seashell/form/{id}` and submits via
`PUT /api/seashell/form/{id}` (existing behaviour); in **create** mode
it skips the GET, sends `{ id: null, version: null, ... }` via
`POST /api/seashell/form`, and omits the optimistic-locking conflict UI
(no version to round-trip). The dialog file is renamed export-wise to
`SeashellDialog` (the file path `EditSeashellDialog.tsx` stays for diff
churn); the `core/react/form` `<FormField>` dispatcher, default
registry, RHF `FormProvider`/`useForm`, `FormErrorResponse` mapping,
top-level alert, Cancel/Save buttons, and AbortController lifecycle are
all reused verbatim.

### BFF, SDK, and form DTO already supported create

This session is React-only because the rest of the chain was wired by
the prior forms sessions:

- `ShellFormController.postSeashellForm` exposes
  `POST /api/seashell/form`, returning `201` + the server-assigned
  `ShellForm` (`id` + `version` populated, optimistic-locking not
  applicable on create).
- `SeaShellFormService.create(form)` builds a new `SeaShell`, maps the
  form onto it via `mapFormOntoEntity`, and saves it.
- `ShellForm.id` and `ShellForm.version` are `null` on the create path
  (the record's Javadoc lines 24-31 document this; `setVersion` is a
  no-op `throw` because records are immutable — the BFF builds a new
  record via the canonical constructor on `saveAndFlush`).
- The generated SDK's `SeaShellFormService.postSeashellForm({ request:
  ShellForm })` exists and types its request body as `ShellForm`.

The "Edit seashell" modal that already ships
(`examples/seashell-island/react-ui/src/EditSeashellDialog.tsx`) was the
right foundation to extend — its load + render + submit + error-map
shape is the same on create except for three decisions: load vs. not
load, PUT vs. POST, and drop the conflict `<Alert>`.

### Why parameterise instead of two thin wrappers

A separate `<CreateSeashellDialog />` would have meant two parallel
`DialogState`s, two `useEffect`s, two `onSubmit`s, two sets of MUI
buttons, with no design payoff: every other piece (RHF, metadata
fetch, `<FormField>` dispatcher, registry, type-ahead resolver, error
type-guards) is identical. Going with **(A) a single dialog with a
`mode: 'edit' | 'create'` prop** — the canonical "open a form, let
the user save" component.

The single-piece-of-state rule shows up in the parent
(`PaginationTableDemo.tsx`): the existing `editingRowId: string |
null` becomes a tri-state
`{ kind: 'closed' } | { kind: 'edit'; id: string } | { kind: 'create' }`
discriminated union. One dialog element, both modes.
## Recommended next steps

- **Jump-to-first-page after create.** When a new row is added from a
  mid-pagination page, the user has to navigate manually to see it.
  The library could expose a `usePaginatedQuery`-style hook that
  supports an imperative "refetch from page 0", or the parent could
  pass a `refreshFromStart` flag down to `<PaginatedTable>` so it
  resets `paginationModel.page = 0` on the next refresh. Likely a
  small library change.
- **Extract `<SeashellFormBody>` on the third caller.** When the
  third modal of this shape arrives (the `atoll` shell, a "duplicate
  row" affordance, or another resource), extract the shared RHF +
  FormProvider + FormField loop into a `<SeashellFormBody>` and make
  the dialogs thin wrappers that supply `defaultValues` and an
  `onSubmit`. Same idea for the future `<Form>` RHF wrapper from
  `core/react/form` (still deferred per the edit-row dev-log §"NOT
  built in this session").
- **Generator follow-up:** the openapi-static-gen gaps flagged in
  `pagination-edit-row-form-dialog.md` ("`FormDefinitionShellForm.fields`
  `Record<string, never>`" + `ValueSource` discriminated-union
  narrowing) don't surface new issues on the create path but the
  regenerated SDK would benefit from the narrowing when the next
  consumer picks it up.
- **Example-side Vitest harness.** The `examples/seashell-island/react-ui/`
  side has no Jest/Vitest setup today; the only verification is the
  Gradle `assemble` (type-check). A future session that wants
  component-level coverage would add a Vitest mirror of
  `core/react/form`'s harness (`core/react/form/vitest.config.ts`).
- **Disabled-by-default safety on create.** The current toolbar is
  always enabled; if a row is being edited and the user clicks
  "Create seashell", RHF resets cleanly because the dialog closes +
  reopens with `mode: 'create'` and a new `useForm` instance. Worth a
  future polish session — e.g. disable the Create button while a save
  is in flight — but not in scope today.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/2026-09-22-create-row-form-dialog.md` | 2026-09-22 12:45 | New. This file. |
| `examples/seashell-island/react-ui/src/EditSeashellDialog.tsx` | 2026-09-22 12:45 | Renamed export `EditSeashellDialog` → `SeashellDialog`; added `mode: 'edit' \| 'create'` prop (`shellId` now optional and only used when `mode === 'edit'`); broadened the docblock; branched the load `useEffect` on `isEdit` (create skips the `getSeashellFormById` GET and seeds RHF with the create-mode defaults); branched the `onSubmit` handler (create calls `postSeashellForm`, edit calls `putSeashellFormById`); suppressed the `FormConflictErrorResponse` branch and the conflict `<Alert>` JSX in create mode; added the `formatDateForInput` helper for `discoveredOn`'s create default; build-time fix: in create mode the request body omits `id` / `version` rather than sending `null` (the SDK types them as `id?: string`, not `string \| null`). |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-09-22 12:45 | Replaced `editingRowId: string \| null` state with a tri-state `dialogState: { kind: 'closed' } \| { kind: 'edit'; id: string } \| { kind: 'create' }` discriminated union; added a top-of-table toolbar with a single "Create seashell" button; updated the explanatory `<p>` caption; updated the docblock; updated the dialog import to `SeashellDialog` and the prop wiring to read `mode` + optional `shellId` from `dialogState`; added the `Stack` MUI import for the toolbar. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-09-22 12:45 | Re-export renamed from `EditSeashellDialog` to `SeashellDialog` (the file path stays `EditSeashellDialog.tsx` for diff churn). |
| `examples/seashell-island/README.md` | 2026-09-22 12:45 | Rewrote the "Edit-row modal" §"Status" paragraph as "Edit + Create modals" describing both affordances and the dual-mode dialog contract; cross-references the new dev-log. |
| `dev-log/forms/README.md` | 2026-09-22 12:45 | Chronology gained a one-line entry pointing at this file (and incidentally restored the missing 2026-09-22 extend-data-types entry that had been omitted from the prior session). |

