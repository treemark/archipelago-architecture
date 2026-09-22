# forms

Forms feature work: end-to-end plan, the fieldtype-to-valuesource
refactor, and the React renderer registry.

## Chronology (abbreviated)

- `forms-end-to-end-plan.md` — end-to-end plan
- `2026-08-28-form-fieldtype-to-valuesource.md` — fieldtype →
  ValueSource refactor
- `2026-08-29-react-renderer-registry.md` — React `core/react/form`
  renderer registry (12 default renderers, the
  `ui["control"]` extension path, the `fetchTypeAheadFor`
  contract, the per-field dispatcher)
- `2026-09-01-sdk-shape-fix.md` — Session A: `ValueSource`
  wire discriminator (`@JsonTypeInfo` + `@JsonSubTypes`,
  `kind` record component on each subtype). Paused for
  an openapi-static-gen pickup session to teach the BFS
  to expand inner-class refs. **Resolved 2026-09-01 by
  `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md`**
  (Phase 1b in `ClassTypeRefs.walk(...)` +
  `ClosureEntry.fqcn()`). **Session B (2026-09-22)**:
  `FixedValueList` removal — folded the redundant
  `FixedValueList` subtype into `ServerValueList` (both
  carried identical wire shapes); updated the Java
  sealed interface, the React types/registry/renderers,
  the unit tests, the example consumer, and the
  READMEs. Generated SDK regeneration deferred to a
  follow-up openapi-static-gen session.
- `2026-09-22-extend-datatypes-integer-time-datetime.md` —
  widen the framework's `dataType` constants (`integer`,
  `time`, `datetime`); ten → thirteen default registry
  entries; thirteen `TextField` cases pin the three new
  wire shapes (no timezone on `time` / `datetime`).
- `2026-09-22-create-row-form-dialog.md` — Create seashell
  toolbar above the paginated DataGrid; parameterise
  `EditSeashellDialog` (renamed export `SeashellDialog`,
  file path unchanged) for both `edit` and `create` modes
  sharing the same RHF / `<FormField>` / metadata / error
  pipeline; create-mode skips the GET and POSTs to
  `POST /api/seashell/form` with `id`/`version` both
  `null`.
- `2026-09-22-boolean-field-error-plumbing.md` —
  `<BooleanField>` (the only renderer in
  `core/react/form` that previously dropped the `error`
  prop) now wraps its `<FormControlLabel>` in a
  `<FormControl error={...}>` and renders the error via
  `<FormHelperText role="alert">`, matching the red
  helperText treatment of `<TextField>`,
  `<SelectField>`, `<MultiSelectField>`, and
  `<TypeAheadField>`. 8 new Vitest test cases cover the
  label / required / checked / toggle / error plumbing.
