# React `core/react/form` — renderer registry

## Summary

Builds the `core/react/form` shared React library as a renderer
registry: a `Map<(dataType, valueSourceKind, cardinality, control),
React.ComponentType<…>>` that turns a per-resource `FormDefinition`
metadata object into a rendered form. The library is the
React-side counterpart of `core/spring/form`; the BFF's Java
record shapes (`FormFieldDefinition`, `ValueSource` sealed
interface, `Cardinality`, `Constraints`, `NamedValue`) are
mirrored verbatim in `src/types.ts` so a consumer's generated
SDK can pass the metadata straight to the library.

The library is **generator-agnostic by design** — the same
principle as `core/react/pagination`. The single data-fetching
surface for the type-ahead is a `fetchTypeAheadFor` prop that
the consumer wires to its BFF (or a generated
`<Tag>Service.getXxxTypeAhead({query})` method). The library
never imports from a consumer's generated SDK.

The framework ships renderers for the twelve common
`(dataType, valueSourceKind, cardinality)` tuples via
`createDefaultRegistry()`. Consumers extend the registry in two
ways: a `control` variant of an existing tuple (via
`ui: { control: "radio" }`), or a new `dataType` (a string the
consumer picks). Consumers cannot add a fifth `valueSourceKind`
— that's a framework change with its own design review.

### What's in this session

- `src/types.ts` — the wire types (12 interfaces mirroring the
  Java records verbatim).
- `src/rendererRegistry.ts` — the registry, the `RendererKey`,
  the `getRenderer` / `registerRenderer` / `rendererKeyFor` /
  `readControl` helpers, the two-pass lookup (control variant
  first, default second).
- `src/renderers/{TextField, BooleanField, SelectField,
  MultiSelectField, TypeAheadField}.tsx` — the five framework
  renderer primitives covering the twelve common tuples.
- `src/FormField.tsx` — the per-field dispatcher. Wires the
  registry lookup, the RHF `Controller`, the label, the
  required-asterisk, the placeholder, and the server-side
  error plumbing. Falls back to a `role="alert"` diagnostic
  for an unmapped tuple.
- `src/index.ts` — the public surface. Re-exports the types,
  the registry helpers, the renderer primitives, the
  dispatcher, and the `createDefaultRegistry` builder.
- `src/test/registry.test.ts` — Vitest unit tests for the
  registry: 7 test cases (twelve-tuple coverage, fallthrough
  safety net, custom dataType, custom control, unknown ui
  keys, `readControl` variants, key string stability).
- `src/test/renderers/TextField.test.tsx` — RTL + jsdom tests
  for `<TextField>`: 8 test cases (label, required-asterisk,
  placeholder, maxLength, error, number parsing, empty-input
  → null, date type).
- `README.md` — the library's contract: the twelve-tuple
  coverage table, the `ui["control"]` extension path, the
  `fetchTypeAheadFor` contract, the closed-`ValueSource`
  rationale, the build / test commands, the peer-version
  pins.
- `package.json` — adds `@mui/material`, `@emotion/react`,
  `@emotion/styled`, `react-hook-form`, dev deps for `vitest`
  + RTL + jsdom (mirroring `core/react/pagination`).
- `tsconfig.json` — adds the `vitest/globals` +
  `@testing-library/jest-dom` types.
- `tsconfig.build.json` — new file; excludes `src/test` and
  `vitest.config.ts` from the published `dist/` output.
- `vitest.config.ts` — new file; jsdom environment for the
  RTL + jsdom component tests.
- `build.gradle` — `pnpmTest` task mirroring
  `core/react/pagination/build.gradle` lines 52-129.

### What's deliberately NOT in this session

The plan's Session 5 lists a `<Form>` RHF wrapper, a
`mapServerErrorsToRfh` utility, and a `useFormConflict` hook.
This session builds the registry + dispatcher + 5 renderer
primitives + tests, and stops there. The `<Form>` wrapper is
a substantial component (state ownership, live-validate vs.
submit-validate dispatch, server-error mapping, conflict
dialog) that needs its own design discussion; the registry +
dispatcher is the load-bearing piece that every later
wrapper will sit on top of. The wrapper is the right
follow-up session.

The OpenAPI SDK regeneration is also out of scope. The
library is generator-agnostic; consumers pass
`ShellFormMetadata.DEFINITION` (or its wire-shape equivalent)
as a prop. The `examples/seashell-island/react-ui` consumer's
`seashell.gen.ts` is still on the old schema and will need a
regen in a future session — flagged in the change log and in
`forms-end-to-end-plan.md` "Recommended next steps".

## Decisions made in this session

- **Generator-agnostic principle.** The library does not
  import from any consumer's generated SDK. The wire types
  in `src/types.ts` are deliberately duplicated from the
  Java record shapes; the `fetchTypeAheadFor` prop is the
  only surface through which the library reaches outside
  itself. This mirrors `core/react/pagination`'s `fetchPage`
  prop (see that lib's README "The `fetchPage` contract"
  section).

- **Renderer key shape.** The lookup key is the four
  orthogonal axes that describe a field: `dataType` (a
  string, framework-owned or consumer-defined),
  `valueSourceKind` (one of four framework-owned kinds),
  `cardinality` (one of two framework-owned values), and
  `control` (an optional string read from `ui["control"]`).
  The first three are framework-owned; the fourth is the
  consumer's extension point. The lookup is two-pass:
  `(dataType, valueSourceKind, cardinality, control)` first,
  then `(dataType, valueSourceKind, cardinality)` for the
  default. A miss on both is a programming error.

- **Closed `ValueSource` union.** Consumers can add a
  `dataType` (a string they pick) and a `ui["control"]` (an
  opaque map key), but cannot add a fifth `valueSourceKind`.
  The four shapes (free / fixed / list / endpoint) are the
  framework's commitment to the wire-shape family; adding a
  fifth is a framework change with its own design review.
  See the Java `ValueSource` Javadoc for the rationale.

- **Type-ahead fetcher signature.** The `fetchTypeAheadFor`
  prop returns a per-field fetcher:
  `(name: string) => (endpoint, query) => Promise<TypeAheadOption[]>`.
  The library does not know which BFF endpoint corresponds
  to which field — the consumer's `fetchTypeAheadFor` is a
  function that maps a field name to the right fetcher. A
  field with no registered fetcher returns `[]` (the field
  renders with no options; the consumer should not ship a
  field that needs a fetcher it hasn't wired).

- **Out-of-order request handling.** The `TypeAheadField`
  renderer uses a `requestSeq` ref to ignore stale responses
  (a slow earlier request cannot clobber a newer one). This
  mirrors the out-of-order-request handling in
  `core/react/pagination/src/PaginatedTable.tsx` lines
  104-147.

- **Debounce inside the component, not as a hook.** The
  `TypeAheadField` component owns the `useState` for the
  input value, the `setTimeout` for the debounce, and the
  `useEffect` for the fetch. A separate `useTypeAhead` hook
  was considered and deferred — the only consumer of a
  type-ahead is the field itself, and a hook would force
  every consumer to wire `useTypeAhead` + a state variable
  in the host component for no real benefit. The component
  is the right atomic unit.

- **Number parsing.** The `<TextField>` renderer parses
  `dataType: "number"` inputs to a `Number` (or `null` on
  empty / `NaN`) so the form DTO receives a number, not a
  string. Server-side Jakarta validation runs on the parsed
  value.

- **Boolean defaulting.** The `<BooleanField>` renderer
  coerces its `value` prop to a `Boolean` to defend against
  RHF emitting `"true"` / `"false"` strings on a
  re-mount.

- **MUI v5 pin.** The peer-deps pin is `^5.16.0` (the v5
  line). MUI v6 / v7 introduce breaking changes that the
  renderer code does not yet account for; a future session
  that needs v6 / v7 would touch every renderer.

- **The `<Form>` wrapper is deferred.** The plan's Session 5
  lists it. Building it in this session would require
  design decisions on state ownership, live-validate vs.
  submit-validate dispatch, server-error mapping, and the
  conflict dialog — substantial work that needs its own
  plan-mode discussion. The registry + dispatcher are the
  right atomic unit first; the wrapper is the right
  follow-up.


## Recommended next steps

- **`<Form>` RHF wrapper.** Substantial component with its
  own design surface (state ownership, live-validate vs.
  submit-validate dispatch, server-error mapping, conflict
  dialog). Land it as a separate session. The registry +
  dispatcher are the load-bearing piece that the wrapper
  will sit on top of.

- **`mapServerErrorsToRfh` utility.** Pure helper that
  maps a `FormErrorResponse.fieldErrors` list to RHF's
  `formState.errors` shape. Lives in the same session as
  the `<Form>` wrapper (the wrapper is the only caller).

- **OpenAPI SDK regeneration.** The example's
  `examples/seashell-island/react-ui/src/api/generated/default/`
  is still on the old `FormFieldType` schema (the regen
  happened before `6cf5c88 refactor form datamodel`). The
  regen picks up the four-axis metadata model. Single
  command (`./gradlew :examples:seashell-island:spring-service:generateOpenApi`
  + `:examples:seashell-island:react-ui:generateTsClient`); the
  library is generator-agnostic, so the consumer's code
  doesn't need to change beyond a possibly-new service
  method name.

- **Example consumer (`ShellFormDialog.tsx`).** Plan Session
  6. Mounts the registry, wires the `fetchTypeAheadFor` to
  the generated `getSeachellFormBeachTypeAhead`, opens /
  closes the dialog from a "New" / "Edit" button on the
  pagination table, handles the 409 conflict via the
  framework's `FormConflictErrorResponse` envelope.

- **`FormDefinition` build-helper validation.** A future
  session can add a `FormDefinitionValidator` (Java) that
  asserts every `dataType` is either in `DataTypes` or has
  a registered server-side validator. Catches typos at BFF
  startup. Out of scope for this session.

- **Chip-group variants.** A future session can register
  a chip-group variant for `(string, fixed, multiple)`
  with `ui: { control: "chips" }` and a chip-X variant for
  `(reference, endpoint, multiple)` with
  `ui: { control: "chip-x" }`. The current single-select
  defaults are correct, just not the prettiest for
  multi-cardinality.

- **Extending constraints.** The `Constraints` record
  today has `maxLength` / `min` / `max` / `integer` /
  `pattern`. A future session that grows the framework's
  known constraints (`multipleOf`, `step`, a string
  `format` hint) extends the record without touching any
  other file.

## Adjacent issues observed

This session ran `./gradlew assemble` from the repo root as
part of post-build verification (the polyglot end-to-end
sanity check) and hit a failure in
`:examples:seashell-island:spring-service:generateOpenApi` —
`NoClassDefFoundError: org/springframework/data/repository/config/RepositoryConfigurationSource`
inside the bundled-base child JVM. The failure **reproduces
on a clean `main` without this session's changes** (verified
via `git stash --include-untracked` → `./gradlew assemble` →
failure → `git stash pop`).

The failure is unrelated to the forms work — the
`generateOpenApi` task does not load any
`core/react/form/**` code, the chain is `pnpmBuild → tsc`
(pure Node) and `pnpmTest → vitest` (pure Node), and no
JVM-tainted deps are contributed. The forms session's
verification commands
(`./gradlew :core:react:form:assemble`,
`./gradlew :core:react:form:test`) all pass.

The failure is the same shape as the
`openapi-static-gen-session-20-pickup.md` incident (the
synthetic-stub workaround): Spring Boot's
`JpaRepositoriesAutoConfiguration` (on the bundled fat jar's
classpath) `@Import`s `RepositoryConfigurationSource` (not
on the bundled base), and the auto-config fires before the
bean post-processor — so the synthetic-stub workaround
doesn't catch it. Diagnosis, reproduction, and three
workaround options for the next session are in
`dev-log/openapi-static-gen/openapi-static-gen-session-22-pickup.md`.
The fix is its own session; the forms work does not block
on it.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/2026-08-29-react-renderer-registry.md` | 2026-08-29 10:30 | New. This file. |
| `core/react/form/src/types.ts` | 2026-08-29 10:30 | New. 12 wire-type interfaces mirroring the Java record shapes verbatim. |
| `core/react/form/src/rendererRegistry.ts` | 2026-08-29 10:30 | New. The `RendererRegistry` `Map`, the `RendererKey` / `FieldRenderer` / `FieldRendererProps` types, the two-pass `getRenderer` lookup, the `registerRenderer` / `rendererKeyFor` / `rendererKeyString` / `readControl` helpers. |
| `core/react/form/src/renderers/TextField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField>` for `(string\|number\|date, free, single)`. |
| `core/react/form/src/renderers/BooleanField.tsx` | 2026-08-29 10:30 | New. MUI `<Switch>` (inside `<FormControlLabel>`) for `(boolean, free, single)`. |
| `core/react/form/src/renderers/SelectField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField select>` for `(string, fixed\|list, single)`. |
| `core/react/form/src/renderers/MultiSelectField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField select multiple>` for `(string, fixed\|list, multiple)`. |
| `core/react/form/src/renderers/TypeAheadField.tsx` | 2026-08-29 10:30 | New. MUI `<Autocomplete>` for `(reference, endpoint, single\|multiple)`. |
| `core/react/form/src/FormField.tsx` | 2026-08-29 10:30 | New. The per-field dispatcher. |
| `core/react/form/src/index.ts` | 2026-08-29 10:30 | Rewritten. Re-exports the wire types, the registry helpers, the renderer primitives, the dispatcher, and the `createDefaultRegistry` builder (12 entries). |
| `core/react/form/src/test/registry.test.ts` | 2026-08-29 10:30 | New. 7 Vitest test cases for the registry. |
| `core/react/form/src/test/renderers/TextField.test.tsx` | 2026-08-29 10:30 | New. 8 RTL + jsdom test cases for the `<TextField>` renderer. |
| `core/react/form/src/test/setup.ts` | 2026-08-29 10:30 | New. Side-effect import of `@testing-library/jest-dom`. |
| `core/react/form/package.json` | 2026-08-29 10:30 | Edited. Added MUI + emotion + react-hook-form + dev deps; added `build` and `test` scripts. |
| `core/react/form/tsconfig.json` | 2026-08-29 10:30 | Edited. Added `"types": ["vitest/globals", "@testing-library/jest-dom"]`. |
| `core/react/form/tsconfig.build.json` | 2026-08-29 10:30 | New. Excludes `src/test` and `vitest.config.ts` from the published `dist/` output. |
| `core/react/form/vitest.config.ts` | 2026-08-29 10:30 | New. jsdom environment. |
| `core/react/form/build.gradle` | 2026-08-29 10:30 | Edited. Added the `pnpmTest` task + the `test` alias. |
| `core/react/form/README.md` | 2026-08-29 10:30 | New. The library's contract. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-29 10:30 | Edited. The "Recommended next steps" section marks the React dispatcher as SHIPPED. Change-log row added. |
| `dev-log/forms/README.md` | 2026-08-29 10:30 | Edited. The chronology gains a one-line entry for this session. |


| `dev-log/forms/README.md` | 2026-08-29 10:30 | Edited. The chronology gains a one-line entry for this session. |
| `dev-log/forms/2026-08-29-react-renderer-registry.md` | 2026-08-29 11:15 | Edited. New "Adjacent issues observed" section cross-references `openapi-static-gen-session-22-pickup.md` for the pre-existing `./gradlew assemble` failure; clarifies that the failure is unrelated to the forms work. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-22-pickup.md` | 2026-08-29 11:15 | New. Diagnosis + reproduction + design options for the next session's fix. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md` | 2026-08-29 11:15 | Edited. New "Session 22 follow-up" section cross-references the session-22 pickup; explains why the synthetic-stub workaround doesn't fix the auto-config case. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-29 11:15 | Edited. The chronology gains a one-line entry for the session-22 pickup. |

