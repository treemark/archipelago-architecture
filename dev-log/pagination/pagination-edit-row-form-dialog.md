# Session — wire form-validation into the pagination example: edit-row modal

## Summary

Adds an "Edit" button to each row of the existing MUI X
DataGrid in `examples/seashell-island/react-ui`'s
`<PaginationTableDemo />`. Clicking the button opens a modal
dialog that loads the row's full `ShellForm` (id, version,
species, color, size, beach, discoveredOn), renders the
fields via `core/react/form`'s `<FormField>` dispatcher +
default renderer registry, and submits via the generated
`SeaShellFormService.putSeashellFormById` SDK call.
Server-side validation errors map to per-field RHF
`formState.errors`; optimistic-locking conflicts (HTTP 409)
surface as a "reload" alert. After a successful PUT the grid
re-fetches the current page so the user sees the updated
row.

### What's built and what's not

Built in this session (all in
`examples/seashell-island/react-ui/`):

- A new `EditSeashellDialog.tsx` component (load + edit +
  submit + error mapping).
- An "Actions" column on the existing DataGrid with an
  "Edit" button per row.
- A `refreshTick` mechanism that re-fetches the current
  page after a successful PUT, implemented by wrapping the
  `fetchPage` callback in `useCallback` with `refreshTick`
  in the dep list. `PaginatedTable`'s internal `useEffect`
  (`core/react/pagination/src/PaginatedTable.tsx` line 244)
  includes `fetchPage` in its dep array, so a callback
  identity change triggers a re-fetch. No library changes
  required.

NOT built in this session (and why):

- **The `<Form>` RHF wrapper.** `core/react/form`'s README
  deliberately defers this
  (`core/react/form/README.md` §"Why no `<Form>` wrapper
  (yet)") because it has its own design surface (state
  ownership, live- vs. submit-validate dispatch, conflict
  dialog). The dialog here uses an inline RHF `FormProvider`
  + `useForm` + Submit/Cancel buttons; the wrapper is the
  right follow-up session and will replace this boilerplate.
- **The beach FK expansion.** Per the user's note
  ("Leave the beach FK out for now, we'll tackle that in a
  future session"), the beach field is left as-is: the
  metadata's existing `(reference, endpoint, single)` tuple
  renders the `TypeAheadField` (MUI `<Autocomplete>`) the
  framework already ships. The user can pick any beach; we
  don't add new beach fields.
- **A live-validate mode.** The `FormIntent` header
  (`SUBMIT_VALIDATE` / `LIVE_VALIDATE`) is parsed by the BFF
  but no domain rules exist today
  (`ShellFormService.java` lines 143-148). The dialog does
  not send the header — it relies on Jakarta Bean Validation
  running at the controller boundary via `@Valid`, which is
  the path today.

### Why the modal calls `GET /api/seashell/form/{id}` first

`ShellRow` (the `POST /api/seashell/page` projection) only
carries `{id, species, color, size, discoveredOn, beach}` —
no `version`. The modal needs the `version` (for
optimistic-locking round-trip) and the full `BeachOption`
shape (for the type-ahead's `value`/`label` pair).
Round-trip via `GET /api/seashell/form/{id}` is the
cleanest path; we don't add `version` to `ShellRow` (it
would be a wire-shape leak on the pagination endpoint, which
is server-paginated and doesn't need optimistic-locking
fields).

### Generator bugs the dialog works around

Two known generator bugs surface in the dialog (documented
in `dev-log/openapi-static-gen/`):

1. **`FormDefinitionShellForm.fields` is `Record<string,
   never>`** (session 33 line 60: "Session 34+ candidate").
   The wire shape is `Record<string, FormFieldDefinition>`.
   The dialog casts the `getSeashellFormMeta` response
   through `unknown` to `core/react/form`'s `FormDefinition`
   type — the framework's wire-shape type is authoritative;
   when the generator bug is fixed the cast becomes a no-op.
2. **`FormErrorResponse` and `FormConflictErrorResponse` are
   dropped from the SDK** (session A §6: "Session A schema
   additions/disappearances"). The dialog imports these
   envelopes from `core/react/form` instead — the framework
   library's wire types are the source of truth.

### How errors map to UI

- **HTTP 400 `FormErrorResponse`** — the BFF returns a
  `fieldErrors: {field, code, message}[]` list. The dialog
  iterates it and calls `setError(name, { message })` from
  RHF for each entry. `<FormField>` reads from
  `formState.errors[name]?.message`
  (`core/react/form/src/FormField.tsx` line 99) and passes
  it to the renderer as `error`. The framework is the
  single source of truth for validation; the dialog does
  no client-side constraint logic.
- **HTTP 409 `FormConflictErrorResponse`** — the dialog
  renders an MUI `<Alert severity="warning">` with the
  envelope's `message` and a "Reload" button. Reload
  re-fetches `GET /api/seashell/form/{id}` and replaces the
  form values, letting the user merge their changes
  manually.
- **Other errors** (network, 500) — surface as a single
  red alert with the error message; the form fields stay
  populated so the user can retry.

### Refresh mechanism

`PaginatedTable` owns its page/sort/filter state and does
not expose a `refresh()` method. The cleanest
no-library-touch path is to bump a `refreshTick` counter
after a successful PUT; the consumer's
`useCallback(fetchPage, [refreshTick])` gets a new identity;
the library's internal `useEffect` re-fires. This is a
documented property of `fetchPage`'s position in the
library's dep list, not a side-channel hack.

### Dependencies added

- `@mui/material@^5.16.0` — for the `<Dialog>` and
  `<Alert>`. Pinned to match `core/react/form`'s version
  (the framework convention: one MUI v5 line per repo).
- `react-hook-form@^7.52.0` — for the inline `useForm` +
  `FormProvider` + `Controller` plumbing in the dialog.
  Pinned to match `core/react/form`'s peer dep.

## Recommended next steps

- **Build the `<Form>` RHF wrapper in `core/react/form`.**
  Replace the dialog's inline `useForm` plumbing with
  `<Form definition={...} onSubmit={...}>`. The library
  README explicitly defers this; the dialog proves the load
  shape and the error-mapping that the wrapper would
  consolidate.
- **Add a Vitest suite for the dialog.** Today the example
  has no UI tests. A future session can add
  `@testing-library/react` + `jsdom` (already used in
  `core/react/form`'s tests) and assert the load → render →
  submit → error-mapping flow against an SDK mock.
- **Optimistic locking UX polish.** Today's 409 handler
  prompts the user to merge manually. A follow-up could
  offer "Reload + auto-merge" or "Force overwrite" buttons;
  these touch BFF semantics (a force-overwrite would need a
  new endpoint) and are out of scope here.
- **Lift the `refreshTick` trick into `PaginatedTable`.** A
  small `refreshKey` prop that, when bumped, re-fires the
  fetch effect, would make this idiom library-native
  instead of consumer-side trickery.

### Runtime errors observed (and fixed) in subsequent testing

The dialog worked end-to-end for the load + render path
once the build was wired up, but two latent bugs surfaced
in user-driven testing (the user's manual click-through of
the modal, observed in real time on `2026-09-22`). Both
are documented below and both were fixed in the same
session per the user's "keep it combined" call.

#### Cardinality wire-format fix

**Symptom:** the modal renders five red "No renderer
registered" `<div role="alert">` boxes (one per editable
field), each carrying a `Tuple: {...}` JSON dump. Example
from the user's report:

```
No renderer registered for species
Tuple: {"dataType":"string","valueSourceKind":"free","cardinality":"SINGLE"}
```

**Root cause:** the `Cardinality` Java enum
(`core/spring/form/src/main/java/com/archipelago/core/form/model/Cardinality.java`)
shipped with no Jackson `@JsonValue` override, so Jackson
emitted the enum constant name verbatim — `"SINGLE"` and
`"MULTIPLE"`. The class's own Javadoc claimed the wire
format was lowercase (`"single"` / `"multiple"`), and
`core/react/form/src/rendererRegistry.ts`'s `Cardinality`
type and default-registry entries use lowercase. At
runtime, `rendererKeyFor` read `definition.cardinality`
(uppercase) and missed every default-registry entry
(lowercase), producing the diagnostic.

This was a latent bug since `6cf5c88` (2026-08-28,
"refactor form datamodel"); it only surfaced now because
the dialog is the first example consumer that exercises
`Cardinality` at runtime. The OpenAPI generator, the
generated SDK, and Jackson's default serialisation were
all consistent — all uppercase — so the divergence was
between the documented wire format on the Java side and
the React-side expectation; the Java Javadoc was right
and Jackson needed to be told to honour it.

**Fix:** added `@JsonValue wire()` (returns
`name().toLowerCase(Locale.ROOT)`) and `@JsonCreator
fromWire(String)` (case-insensitive, null defaults to
`SINGLE`, throws `IllegalArgumentException` on unknown
values). The `@JsonCreator` accepts the legacy uppercase
form so any client whose SDK was generated against the
pre-`@JsonValue` code continues to round-trip on
deserialisation. 6 new tests in `CardinalityTest.java`
pin the wire format, the round-trip, the
case-insensitive legacy compat path, the null default,
and the unknown-value rejection.

**SDK regeneration:** `./gradlew :examples:seashell-island:react-ui:generateTsClient`
was rerun. The generated `types.gen.ts` now types
`cardinality` as `"single" | "multiple"` (lowercase)
instead of `"SINGLE" | "MULTIPLE"`. The runtime
`rendererKeyFor` lookup now hits the default registry
and every editable field renders the framework's
matching `<TextField>` / `<SelectField>` /
`<TypeAheadField>` primitive.

#### NamedValue argument-order fix

**Symptom:** the modal loaded and rendered correctly
after the cardinality fix, but clicking Save produced:

```
Resolved [org.springframework.http.converter.HttpMessageNotReadableException:
  JSON parse error: Cannot deserialize value of type
  `com.archipelago.seashell.example.domain.Size`
  from String "Medium": not one of the values accepted for
  Enum class: [LARGE, MEDIUM, SMALL]]
```

**Root cause:** the BFF's `ShellFormMetadata.size` field
constructed each option with reversed argument order:
`new NamedValue(Size.SMALL.name(), "Small")`. The
positional constructor is
`record NamedValue<T>(String label, T value)` — `label`
first, `value` second. The call put `Size.SMALL.name()`
(`"SMALL"`) into `label` and `"Small"` into `value`. The
wire JSON the React side received was therefore
`{label: "SMALL", value: "Small"}`; `<SelectField>`
rendered "SMALL" in the dropdown and submitted "Small".
The BFF then rejected "Small" because `Size` only accepts
the enum constant names.

**Fix:** swapped the three `new NamedValue(...)` calls in
`ShellFormMetadata.java` to `("Display", Size.X.name())`.
New explanatory comment on the `size` field documents the
order requirement. Rewrote the `NamedValue.java` Javadoc
with an "Argument order — easy to get wrong" section
citing this exact failure mode. Corrected the
long-erroneous `core/spring/form/README.md` row from a
three-arg `record NamedValue(String value, String label,
Integer order)` (the documented shape since 2026-08-28
but never the actual source) to
`record NamedValue<T>(String label, T value)`. 3 new
tests in `NamedValueTest.java` pin the wire shape
(`{label, value}` in that order), the argument-order
sensitivity via distinct strings, and the
`ServerValueList`-envelope round-trip.

This was also flagged but explicitly deferred in
`dev-log/forms/2026-09-01-sdk-shape-fix.md` Session B
line 153 ("flagging it for a follow-up session"). The
follow-up happened now because the runtime failure was
load-bearing for the dialog.

#### Generator gaps that remain after this session

Two SDK regeneration gaps that this session did NOT fix:

1. **`ValueSource` discriminator narrowing.** The OpenAPI
   spec emits a discriminator
   (`discriminator: { propertyName: "kind" }`) but doesn't
   list the `oneOf` subtypes. The Velocity template emits
   `ValueSource = { kind: string }` — a degenerate but
   valid interpretation. The runtime side is unaffected
   (the framework reads `kind` as a `string` and dispatches
   off the literal value); only the compile-time narrowing
   is missing.
2. **`FormDefinitionShellForm.fields` additionalProperties
   narrowing.** The OpenAPI spec correctly declares
   `additionalProperties: { $ref: FormFieldDefinition }`
   (verified in the regenerated
   `examples/seashell-island/spring-service/build/openapi/openapi.json`).
   The Velocity template emits `fields?: Record<string,
   never>` instead of
   `Record<string, FormFieldDefinition>`. The dialog's
   `asFormDefinition` cast is therefore still load-bearing;
   the cast's comment was updated to reflect the current
   state.

Both gaps are flagged as Session 34+ candidates in
`dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md`
line 60. This session explicitly left them out of scope:
the user's "delete the cast" call was predicated on the
cast becoming a no-op after SDK regeneration, and it did
not become a no-op for either of these reasons.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/react-ui/src/EditSeashellDialog.tsx` | 2026-09-22 13:30 | New file. MUI `<Dialog>` + inline RHF `FormProvider`/`useForm` wrapping `core/react/form`'s `<FormField>` dispatcher. Loads `ShellForm` via `SeaShellFormService.getSeashellFormById`, submits via `putSeashellFormById`, maps `FormErrorResponse.fieldErrors` to RHF `setError` and renders `FormConflictErrorResponse` as a reload-prompt `<Alert>`. |
| `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` | 2026-09-22 13:30 | Added an "Actions" `GridColDef` with a per-row "Edit" button; renders `<EditSeashellDialog>` below the grid; wraps `fetchPage` in `useCallback` with a `refreshTick` counter so a successful PUT re-fetches the current page. |
| `examples/seashell-island/react-ui/package.json` | 2026-09-22 13:30 | Added `@mui/material@^5.16.0`, `react-hook-form@^7.52.0`, and the `link:` dep on `archipelago-architecture-core-react-form` to `dependencies`. Pins match `core/react/form`'s peer deps. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-09-22 13:30 | Added `pnpmInstall { ignoreExitValue = true }` so the Gradle-managed install is non-fatal on the benign `[ERR_PNPM_IGNORED_BUILDS]` warning. Same pattern as `core/react/form/build.gradle` lines 28-32. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-09-22 13:30 | Re-export `EditSeashellDialog` from the example's public barrel. |
| `examples/seashell-island/README.md` | 2026-09-22 13:30 | Appended a "Edit-row modal" paragraph under "Status" describing the new flow and pointing at this dev-log. |
| `dev-log/pagination/README.md` | 2026-09-22 13:30 | Appended a one-line chronology entry per the convention. |
| `dev-log/pagination/pagination-edit-row-form-dialog.md` | 2026-09-22 13:30 | This file. Per-session dev-log per `AGENTS.md` §5. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Cardinality.java` | 2026-09-22 16:55 | Add `@JsonValue` (`wire()` returning lowercase) and `@JsonCreator` (`fromWire(String)`, case-insensitive, null defaults to `SINGLE`). Forces Jackson to emit `"single"` / `"multiple"` instead of `"SINGLE"` / `"MULTIPLE"`. Closes the runtime wire-format drift between the Java enum and the `core/react/form` registry (see "Cardinality wire-format fix" below). |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/CardinalityTest.java` | 2026-09-22 16:55 | New. 6 JUnit tests pinning the lowercase wire format, the round-trip path, the case-insensitive `@JsonCreator` legacy-compat path, the null-default-to-SINGLE contract, and the unknown-value rejection. |
| `core/react/form/src/rendererRegistry.ts` | 2026-09-22 16:55 | Updated `rendererKeyFor` Javadoc to document the lowercase cardinality wire format (per the Java `@JsonValue`) and the case-insensitive input compatibility. No code change. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-09-22 16:55 | Fixed `size` field's three `new NamedValue(...)` calls: argument order swapped from `(Size.X.name(), "Display")` to `("Display", Size.X.name())`. The positional constructor is `(label, value)`; the reverse mapping put the enum constant in the dropdown and the human-readable string in the submit payload, which the BFF then rejected at PUT time with `Cannot deserialize value of type Size from String "Medium"`. New explanatory comment on the `size` field documents the order requirement (see "NamedValue argument-order fix" below). |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/NamedValue.java` | 2026-09-22 16:55 | Rewrote the Javadoc to make the `(label, value)` argument order explicit, with a "Argument order — easy to get wrong" section that cites the runtime failure this class is designed to prevent. The wire shape is documented as `{label, value}` (was incorrectly documented as `{value, label, order?}` until now). |
| `core/spring/form/README.md` | 2026-09-22 16:55 | Corrected the `NamedValue` row in the class-summary table from `record NamedValue(String value, String label, Integer order)` (the long-erroneous three-arg shape) to `record NamedValue<T>(String label, T value)` (the actual source). The generic `<T>` is now documented. |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/NamedValueTest.java` | 2026-09-22 16:55 | New. 3 JUnit tests pinning the wire shape (`{label, value}` in that order), the argument-order sensitivity via distinct strings, and the `ServerValueList`-envelope round-trip. Pre-empts a regression of the call-site arg-order bug. |
| `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts` | 2026-09-22 16:55 | Regenerated via `./gradlew :examples:seashell-island:react-ui:generateTsClient`. `cardinality` is now `"single" \| "multiple"` (was `"SINGLE" \| "MULTIPLE"`). `ValueSource` and `FormDefinitionShellForm.fields` remain `{ kind: string }` and `Record<string, never>` respectively — these are separate generator gaps flagged as Session 34+ candidates in `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md` line 60. The dialog's `asFormDefinition` cast is therefore still load-bearing; the cast's comment was updated to reflect that. |
| `examples/seashell-island/react-ui/src/EditSeashellDialog.tsx` | 2026-09-22 16:55 | Updated the `asFormDefinition` comment block to cite the regenerated `openapi.json`'s `additionalProperties` declaration (which is correct) and explain that the Velocity template's emission of `Record<string, never>` for it is the outstanding generator gap. No code change. |
| `dev-log/pagination/pagination-edit-row-form-dialog.md` | 2026-09-22 16:55 | Appended two new sections ("Cardinality wire-format fix" and "NamedValue argument-order fix") plus this change-log row. Per-session continuation per `AGENTS.md` §5. |

### Session verification (2026-09-22 14:00)

Ran the Gradle-driven verification per the user's
correction: "should be using the gradle pnpm tasks instead
of trying to use them directly." Three tasks run, all
green:

- `./gradlew :examples:seashell-island:react-ui:pnpmInstall`
  — installs deps via the Gradle-resolved pnpm 9.5.
  Completes after the `pnpmInstall { ignoreExitValue =
  true }` override added this session.
- `./gradlew :core:react:pagination:test` and
  `./gradlew :core:react:form:test` — both pass; no
  library regressions from the example-side changes.
- `./gradlew :examples:seashell-island:spring-service:test`
  — passes; no BFF regressions (BFF was not touched).

`./gradlew :examples:seashell-island:react-ui:assemble` runs
`generateTsClient` + `pnpmBuild` (= `tsc --noEmit`); it
fails with 6 pre-existing TypeScript errors on the
unchanged `COLUMNS` const definition (lines 99-129). I
verified these errors exist on `main` by running the same
`tsc` command against a stashed working tree — they are
NOT caused by this session. The root cause is
`core/react/pagination/src/adapter.ts` line 560:
`archipelagoFilterOperators` returns
`GridFilterOperator[]` (no generic), which is
incompatible with the `GridColDef<ShellRow>[]` annotation
on `COLUMNS` under MUI X DataGrid v7's
`GridBaseColDef`/`GridSingleSelectColDef` union. The
errors were latent because the previous
`<PaginatedTable columns={COLUMNS}>` call inferred the
column type from the module-level constant rather than
from the library's prop. Fixing this requires a library
change (make `archipelagoFilterOperators` generic over
the row type); per `examples/README.md` §Conventions, I
did not touch the library in this session. A `NOTE`
comment was added to `PaginationTableDemo.tsx` (lines
132-142) flagging the latent bug for the future.

The new code (`EditSeashellDialog.tsx` and the
Actions-column plumbing in `PaginationTableDemo.tsx`)
type-checks clean — verified by grepping the `tsc`
output for `EditSeashellDialog`: zero hits.

### Session verification (2026-09-22 16:55)

Two library tasks and one example task run, all green:

- `./gradlew :core:spring:form:test` — passes; 16 tests
  total (7 `ValueSourceTest` + 6 `CardinalityTest` + 3
  `NamedValueTest`). The 9 new tests pin the wire format
  for `Cardinality` and `NamedValue` and prevent
  regression of the two runtime failures this session
  addresses.
- `./gradlew :core:react:form:test` — passes; no
  library regressions from the Javadoc-only update to
  `rendererRegistry.ts`.
- `./gradlew :examples:seashell-island:spring-service:test` —
  passes; the BFF integration test still works after the
  `ShellFormMetadata.size` field's `NamedValue` arg-order
  fix. The Testcontainers Postgres IT seeds 100 shells,
  exercises the form metadata endpoint, and asserts the
  full wire shape; nothing changed in the entity or
  controller layers.

The SDK regeneration (`./gradlew :examples:seashell-island:react-ui:generateTsClient`)
succeeded and the regenerated
`examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts`
now types `cardinality` as `"single" | "multiple"`
(lowercase) — the cardinality wire-format fix is
observable at the SDK boundary. The two outstanding
generator gaps (`ValueSource` discriminator narrowing
and `FormDefinitionShellForm.fields` narrowing) are
documented above and remain flagged as Session 34+
candidates.

