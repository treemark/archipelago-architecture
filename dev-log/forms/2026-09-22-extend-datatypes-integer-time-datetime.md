# Extend `DataTypes` with `integer`, `time`, `datetime`

## Summary

Widen the framework's `dataType` enum on both sides of the
wire (Java `DataTypes`, React `DataType`) to cover three cases the
audit found were missing or under-served:

- **`integer`** — first-class JSON-integer shape. Today the framework
  conflates it with `number`; `Constraints.integer` exists as a
  workaround but doesn't surface into the generated OpenAPI schema.
  Adding a dedicated wire value lets the React `TextField` render
  `<input type="number">` with `step={1}` and parse via
  `Number.parseInt`, and lets future OpenAPI work emit
  `{type: "integer"}` rather than `{type: "number"}`.
- **`time`** — time-of-day without date (HTML `type="time"`).
  Pairs with `(free, single)`; renders an MUI `<TextField type="time">`.
- **`datetime`** — date + time without timezone (HTML
  `type="datetime-local"`). Pairs with `(free, single)`; renders
  an MUI `<TextField type="datetime-local">`.

### Timezone decision

HTML's `type="time"` and `type="datetime-local"` inputs do not
carry timezone information — that's a constraint of the native
control, not a framework choice. The framework's default
renderer for `time` and `datetime` therefore does not
round-trip a timezone offset.

Consumers that need timezone semantics (e.g. an appointment at
"3pm US Eastern") model the field as `dataType: "string"` with a
`pattern` constraint that encodes the wire format, and register
their own renderer. The framework stays wire-format clean (no
`Z` / `+00:00` round-trip requirement that HTML can't enforce),
and the open-dataType design accommodates the consumer's
renderer without a framework change.

We do *not* add a `Constraints.includeTimezone` flag. The flag
would have no default-renderer behavior to bind to (the native
picker drops it), and the open-dataType escape hatch is
sufficient. If a future session needs first-class tz-aware
fields (e.g. for the `<Form>` RHF wrapper), it can revisit.

### Integer decision (defaults)

- Wire value `"integer"` mirrors JSON Schema's `integer` shape.
- `Constraints.integer` survives for the `number` dataType
  (still useful: "I'm modelling an int as a number for layout
  reasons"). The flag is now redundant for the `integer`
  dataType and is documented as such in `Constraints.java`.
- React `<TextField>` for `dataType: "integer"` renders
  `<input type="number">` with `step={1}` and parses via
  `Number.parseInt(value, 10)`. Empty input returns `null`,
  matching the `number` path.

### Build status (session end)

- `./gradlew :core:spring:form:compileJava` — succeeds.
- `./gradlew :core:spring:form:test :examples:seashell-island:spring-service:test`
  — both pass; the example consumer (which uses
  `DataTypes.STRING`, `REFERENCE`, `DATE`) is unaffected, confirming
  the change is non-breaking.
- `./gradlew :core:react:form:assemble` — succeeds.
- `./gradlew :core:react:form:test` — 29/29 tests pass
  (15 registry including the three new tuples, 14 `TextField`
  including the five new assertions).

## Recommended next steps

- Regenerate any consumer's openapi SDK (the generator continues to
  emit `type: string` for `dataType`, so the schema is wire-shape-
  stable; this is a constants-class and React library change only).
- Optional: add example metadata for `integer` / `time` /
  `datetime` to `examples/seashell-island/.../ShellFormMetadata.java`
  so consumers have a worked reference. Defer to a follow-up
  session if it bloats the example.
- Schema-side follow-up (out of scope for this session): the
  generator does not currently emit `format: date-time` for the
  `datetime` wire value. Worth a separate session in
  `dev-log/openapi-static-gen/`.
- The dev-log chronology summary in `dev-log/forms/README.md`
  describes the React renderer registry as "12 default renderers"
  but the current code (and the React README) say 10 / 13. The
  "12" recount is stale; flagged here for a future tidy-up
  session, not changed in this one (different scope).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/2026-09-22-extend-datatypes-integer-time-datetime.md` | 2026-09-22 12:00 | New. This file. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/DataTypes.java` | 2026-09-22 12:00 | Added `INTEGER`, `TIME`, `DATETIME` constants; added `<h2>Time and date-time without timezone</h2>` Javadoc section explaining the tz caveat and the recommended consumer pattern. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java` | 2026-09-22 12:00 | Updated the "Framework-validated strings" Javadoc enumeration and the "Uniform across all five `DataTypes`" line to count the three new values (now "all eight"). |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Cardinality.java` | 2026-09-22 12:00 | Updated Javadoc count from "all five" to "all eight". |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Constraints.java` | 2026-09-22 12:00 | Expanded the `integer` constraint-applicability note to acknowledge the redundant-on-`integer` split (flag remains useful on `number` fields). |
| `core/spring/form/README.md` | 2026-09-22 12:00 | Updated the `DataTypes` table cell count and added a `See also` link to this dev-log file. |
| `core/react/form/src/types.ts` | 2026-09-22 12:00 | Widened `DataType` union with `'integer' \| 'time' \| 'datetime'`; added the timezone-caveat note. |
| `core/react/form/src/renderers/TextField.tsx` | 2026-09-22 12:00 | Extended `inputType` mapping for `time` → `"time"`, `datetime` → `"datetime-local"`, `integer` → `"number"` with `step={1}`; extended `parseValue` for `integer` via `Number.parseInt` (empty → `null`); updated docblock. |
| `core/react/form/src/index.ts` | 2026-09-22 12:00 | Registered three new tuples (`integer × free × single`, `time × free × single`, `datetime × free × single`) in `createDefaultRegistry`; updated the count prose ("ten" → "thirteen") and the bullet list. |
| `core/react/form/src/test/registry.test.ts` | 2026-09-22 12:00 | Added `expect(...).toBeDefined()` coverage for the three new tuples; updated the file-header and test-name comments ("ten" → "thirteen"). |
| `core/react/form/src/test/renderers/TextField.test.tsx` | 2026-09-22 12:00 | Added five tests: `type="time"` for `time`, `type="datetime-local"` for `datetime`, `type="number"` + `step={1}` for `integer`, integer parse assertion, integer empty-input → `null` assertion. |
| `core/react/form/README.md` | 2026-09-22 12:00 | Updated the renderer-row description, the `RendererKey` inline comment, the "ten tuples" → "thirteen tuples" heading, the table rows 1–13, and added a `See also` link to this dev-log file. |
