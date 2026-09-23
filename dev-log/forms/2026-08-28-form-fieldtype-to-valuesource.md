# FormFieldType → open (dataType, valueSource, cardinality, ui) model

## Summary

Replaced the closed `FormFieldType` Java enum (six members) with an
open four-axis model: `dataType` (a framework-shipped `String` from
`DataTypes`), `valueSource` (a sealed-interface union of four
framework-owned shapes), `cardinality` (uniform `SINGLE` / `MULTIPLE`),
and `ui` (an opaque consumer-defined `Map<String, Object>` of renderer
hints). The old `FormFieldType` enum and the three nested records
(`EnumOption`, `TypeAheadConfig`, `CustomTypeConfig`) are deleted;
`FormFieldDefinition` is rewritten as a new record with a smaller,
orthogonal component list. The example's `ShellFormMetadata` migrates
to the new model. The React side is unchanged (still a stub; the
registry-based dispatcher is a follow-up session).

The change was designed in plan mode over three rounds. The
load-bearing arguments (locked-in design decisions):

- **Extensibility is the headline win.** Java enums are closed at
  compile time; the framework cannot enumerate every future input
  shape. The new model commits the framework to the *shape of the
  metadata* (four orthogonal axes) but not to the *set of fields*
  (any `(dataType, valueSource, cardinality, ui)` tuple the consumer
  registers a renderer for is valid). Consumers extend without
  forking the framework.
- **Cardinality is a first-class field, not a UI hint.** Multi-select
  is a common need (many-to-many relationships, tag inputs, multi-
  select type-aheads) and was not expressible in the old model. It
  is independent of `valueSource` (you can have a multi-select enum,
  a multi-select type-ahead, a multi-select free-text tag input) and
  the React library's renderer registry covers each combination.
- **The `customType` fallthrough is deleted.** Two sources of truth
  for "what kind of field is this" (`type` + `customType.kind`) was
  the symptom of the design error. The new model has one source of
  truth: the four-axis tuple. `ui` is opaque to the framework, so a
  consumer's custom renderer can read whatever keys it needs without
  the framework knowing about them.
- **Sealed interface for `ValueSource` (closed `permits`).** The
  framework commits to four value-source shapes (free, fixed, list,
  endpoint). Adding a fifth is a framework change with its own
  design review. Consumers extend along `dataType` (a string they
  pick) and `ui` (an opaque map), not along the `ValueSource` union.
- **`dataType` is a `String` on the wire** (the documented small
  relaxation of strong typing). The framework ships `DataTypes` as
  the authoritative list of values its own code understands. The
  OpenAPI SDK types the field as `string` and loses exhaustiveness
  in the generated client; the per-consumer BFF can narrow back to
  an enum in its own spec.

## Recommended next steps

- The React `core/react/form` library is still a stub. The next
  session builds it as a renderer registry: `Map<RendererKey,
  React.ComponentType<…>>` keyed on
  `(dataType, valueSource.kind, ui["control"])`. The default
  registry covers the six common tuples; the example demonstrates
  a consumer registering a custom renderer.
- Once the React dispatcher lands, the OpenAPI generator regenerates
  the SDK against the new schema. The SDK's `FormFieldDefinition`
  will lose the closed-enum type and gain the four new fields.
- `FormDefinition`'s build-helper validation (a future session) can
  assert that every `dataType` is either in `DataTypes` or has a
  registered server-side validator.
- The constraints record today has only `maxLength` / `min` / `max`
  / `integer` / `pattern`. A future session that grows the
  framework's known constraints (a `multipleOf`, a `format`
  hint for strings, a `step` for numbers) extends the record
  without touching any other file.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/2026-08-28-form-fieldtype-to-valuesource.md` | 2026-08-28 22:00 | New. This file. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/DataTypes.java` | 2026-08-28 22:00 | New. Constants class for the five framework data types. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Cardinality.java` | 2026-08-28 22:00 | New. Enum `SINGLE` / `MULTIPLE`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/NamedValue.java` | 2026-08-28 22:00 | New. `record NamedValue(String value, String label, Integer order)` — the framework-agnostic option triple. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-08-28 22:00 | New. Sealed interface with closed `permits` clause and four record subtypes (`FreeValue`, `FixedValueList`, `ServerValueList`, `EndpointValue`). |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Constraints.java` | 2026-08-28 22:00 | New. `record Constraints(Integer maxLength, Double min, Double max, Boolean integer, String pattern)`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java` | 2026-08-28 22:00 | Rewritten. New components: `dataType`, `valueSource`, `cardinality`, `required`, `label`, `placeholder`, `constraints`, `ui`. Old components and nested types deleted. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldType.java` | 2026-08-28 22:00 | Deleted. |
| `core/spring/form/README.md` | 2026-08-28 22:00 | Edited. Class-summary table, wire-shape example, and "Custom field types" section rewritten. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-08-28 22:00 | Rewritten. All six field entries migrate to the new model. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-28 22:00 | Edited. New "Framework follow-up: open value-source / cardinality / data-type model" subsection appended + change-log row. |
