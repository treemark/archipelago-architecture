# Boolean field error plumbing

## Summary

Closes the only gap in the per-field server-error rendering
pipeline: `core/react/form`'s `<BooleanField>` renderer silently
dropped the `error` prop that the `<FormField>` dispatcher
forwards from RHF's `formState.errors[name]?.message`. The other
four renderers (`<TextField>`, `<SelectField>`,
`<MultiSelectField>`, `<TypeAheadField>`) already wired
`error={Boolean(error)} helperText={error}` — MUI's `<TextField>`
renders `helperText` in the framework's `palette.error.main`
colour when in `error` state, which is the "red under the
field" rendering the seashell modal relies on. `<BooleanField>`
needed the equivalent plumbing for the MUI `<Switch>`.

### Why `<FormControl>` + `<FormHelperText>`

The MUI v5 idiom for an inline `<Switch>` with an error
message is `<FormControl error={true}><FormControlLabel
... /><FormHelperText>{error}</FormHelperText></FormControl>`.
`<FormHelperText>` inside an `<error>` `<FormControl>`
automatically picks up `palette.error.main` — the same
default colour `<TextField>`'s helperText uses, so the
visual treatment matches across the five renderers. The
`<FormControl>` wrapper also gives the `<Switch>` access to
the form-control `disabled` state, so a parent form's
disable now propagates correctly.

The renderer also adds `role="alert"` on the helper text so
assistive tech announces the error when it appears.

### What's in this session

- `core/react/form/src/renderers/BooleanField.tsx` —
  imports `FormControl` + `FormHelperText` from
  `@mui/material`; wraps `<FormControlLabel>` in
  `<FormControl error={hasError} disabled={disabled}>`;
  renders `<FormHelperText role="alert">{error}</FormHelperText>`
  only when `hasError` is true; expanded the docblock.
- `core/react/form/src/test/renderers/BooleanField.test.tsx`
  — new file. 8 Vitest test cases mirroring the
  `TextField.test.tsx` harness pattern (a `<Harness>` that
  wraps the renderer in a `FormProvider` so RHF's
  `useFormContext` resolves):
    1. Renders the switch with its label.
    2. Renders the required-asterisk when `required: true`.
    3. Does NOT mark the input required when `required: false`.
    4. Reflects the value as checked when `true`.
    5. Reflects the value as unchecked when `false`.
    6. Emits the new checked value on toggle.
    7. Does NOT render an error message when no error is passed
       (asserts `queryByRole('alert')` is null — confirms we
       don't add a helper-text DOM node on the happy path).
    8. Renders the error message under the switch when an error
       is passed (asserts `getByRole('alert')` has the error
       text and the switch is still rendered — no regression).

### Build status

- `./gradlew :core:react:form:assemble` — succeeds.
- `./gradlew :core:react:form:test` — 37/37 tests pass (15
  registry + 14 TextField + 8 new BooleanField).

### Why no example-side change

`examples/seashell-island/react-ui`'s seashell form uses only
`string / number / date / reference` field shapes (see
`pagination-edit-row-form-dialog.md` and the registry test
annotations on rows 80-83, 105-110). The example never
renders a `dataType: 'boolean'` field, so no consumer-side
edit is needed; the framework change is the load-bearing
piece. A future example that adds a boolean field (e.g. a
"isActive" toggle on the seashell form) will pick up the
new behaviour automatically because
`createDefaultRegistry()` already binds
`BooleanField` to the `(boolean, free, single)` tuple
(`index.ts` line 178-182).

## Recommended next steps

- **Add a boolean field to the seashell example** as a
  smoke test for the new rendering. Candidate: a
  `featured: boolean` flag the form carries but the table
  doesn't currently expose. One small `ShellFormMetadata`
  edit + one `EDITABLE_FIELDS` entry in
  `EditSeashellDialog.tsx`. Until then, only the Vitest
  unit test exercises the new plumbing.
- **`<Form>` RHF wrapper** (deferred per `core/react/form`
  README "Why no `<Form>` wrapper (yet)"): the wrapper
  would consolidate the error-mapping loop that
  `EditSeashellDialog.tsx` lines 511-517 inlines
  (`for (const fe of value.fieldErrors) setError(fe.field,
  { type: 'server', message: fe.message })`) and would
  call `clearErrors()` on a successful submit / dialog
  open.
- **A `ui: { control: "checkbox" }` variant** for boolean
  fields. The `<Switch>` is the framework default per
  `BooleanField.tsx` line 19-20; a checkbox / radio pair
  would register as a `control` variant in the same
  registry without touching this error-plumbing change.
- **Live client-side validation** (RHF `mode: 'onChange'`
  rules). Out of scope: framework value is server-side-only
  per `core/spring/form/README.md` "Validation" and
  `FormField.tsx` docblock lines 17-22. Two parallel
  validation systems would surface drift.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/2026-09-22-boolean-field-error-plumbing.md` | 2026-09-22 14:15 | New. This file. |
| `core/react/form/src/renderers/BooleanField.tsx` | 2026-09-22 14:15 | Added `FormControl` + `FormHelperText` imports; wrapped `<FormControlLabel>` in `<FormControl error={hasError} disabled={disabled}>`; conditional `<FormHelperText role="alert">{error}</FormHelperText>`; expanded docblock to call out the MUI v5 idiom and the colour-matching with the other four renderers. |
| `core/react/form/src/test/renderers/BooleanField.test.tsx` | 2026-09-22 14:15 | New. 8 Vitest test cases: label, required-asterisk, unchecked-when-not-required, checked-when-true, unchecked-when-false, toggle-emits-new-value, no-helper-text-without-error (no DOM noise on the happy path), error-renders-under-switch-with-role-alert. |
| `dev-log/forms/README.md` | 2026-09-22 14:15 | Chronology gains a one-line entry for this session. |

