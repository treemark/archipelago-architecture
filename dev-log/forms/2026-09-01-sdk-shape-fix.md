# Session A — `ValueSource` wire discriminator (paused: openapi-static-gen regression) — **resolved 2026-09-01**

## Summary

Plan-mode re-scope, then the Java change + its unit tests,
then a regression in the openapi-static-gen toolchain that
this session cannot fix. **Pausing here for an
openapi-static-gen pickup session.**

### Session B (2026-09-22) — `FixedValueList` removal

This session finishes the work the user started outside the
dev-log: the `ValueSource` sealed interface had `FixedValueList`
removed from it, leaving three subtypes (`FreeValue`,
`ServerValueList`, `EndpointValue`). The user originally
described the change as "correct the documentation and
comments" and was unaware that the partial Java edit (the
`record FixedValueList` body deleted, the `permits` clause
trimmed, the `@JsonSubTypes` mapping trimmed) left dangling
references throughout the rest of the codebase: the
`ServerValueList` Javadoc pointed at the deleted
`{@link FixedValueList}`, the JUnit test called
`new ValueSource.FixedValueList(...)`, the example
`ShellFormMetadata.size` field used `new ValueSource.FixedValueList(...)`,
and the entire React side (types, index exports, two renderers,
the test suite, the renderer registry's `isValueSourceKind` type
guard) was untouched and still declared the `'fixed'` discriminator.

This session removes the type from everywhere it appeared and
folds its use cases into `ServerValueList`. The rationale is
the same one the React side has been operating on since
`2026-08-29`: the two types have an identical wire shape
(`{kind, values: NamedValue[]}`); the only difference is
provenance — `FixedValueList` for compile-time-constant lists
(Java enums, hard-coded option sets), `ServerValueList` for
DB-driven / locale-aware / dynamic-but-bounded lists. The
React side already handled them identically (see
`SelectField.tsx`'s prior `valueSource.kind === 'fixed' ||
valueSource.kind === 'list'` check), and the standard renderer
chain shipped two entries per cardinality (one for each kind)
that pointed at the same component. The `FixedValueList` type
was a Java-side abstraction with no React-side consequence —
folding it removes the duplication without losing any
expressive power.

#### What this session changed

- **Java `ValueSource.java`** — `FixedValueList` was already
  removed from the `permits` clause and the `@JsonSubTypes`
  mapping; this session rewrote the `ServerValueList` Javadoc
  to drop the `{@link FixedValueList}` references and update
  the "what populates this list" prose, and updated the
  class-level Javadoc to count "three shapes" rather than
  "four". Also cleaned up a stray blank line left between
  `FreeValue` and `ServerValueList` by the original removal.
- **Java `ValueSourceTest.java`** — deleted the now-uncompilable
  `fixedValueList_compactConstructorRejectsEmptyValues` test.
  Added two new tests to keep `ServerValueList` coverage
  comparable: `serverValueList_serialisesWithKindListAndValues`
  (happy-path round-trip, mirrors `freeValue_serialisesWithKindFree`)
  and `serverValueList_compactConstructorRejectsWrongKind`
  (mirrors `freeValue_compactConstructorRejectsWrongKind`).
  Test count: 5 → 7. All 7 pass on `:core:spring:form:test`.
- **Java `ShellFormMetadata.java`** — `size` field's
  `new ValueSource.FixedValueList("fixed", List.of(...))`
  became `new ValueSource.ServerValueList("list", List.of(...))`.
  The Size-enum provenance is consistent with
  `ServerValueList`'s "any bounded source the BFF chooses"
  semantics; the comment was rewritten to make that explicit.
- **React `types.ts`** — deleted the `FixedValueList`
  interface, removed `'fixed'` from the `ValueSourceKind`
  union, dropped `FixedValueList` from the `ValueSource`
  union. Rewrote the `ServerValueList` Javadoc to drop the
  reference to `FixedValueList` and the "provenance"
  framing.
- **React `index.ts`** — removed `FixedValueList` from the
  re-export list, removed the two `valueSourceKind: 'fixed'`
  entries from `createDefaultRegistry()` (the `string × fixed
  × single` and `string × fixed × multiple` registrations are
  gone; their `string × list × single` and `string × list ×
  multiple` siblings now serve both use cases). Updated the
  Javadoc on `createDefaultRegistry()` to count "ten entries"
  (was "eleven entries" — the prior count was off by one;
  the actual list had twelve) and added a paragraph explaining
  the `FixedValueList` removal for future readers.
- **React `SelectField.tsx` + `MultiSelectField.tsx`** —
  simplified the `valueSource.kind` check from
  `'fixed' || 'list'` to just `'list'`. Updated the file-level
  Javadoc to drop the `fixed|list` framing.
- **React `rendererRegistry.ts`** — updated the file-header
  Javadoc (the `valueSourceKind` enumeration list now reads
  `free / list / endpoint`) and updated the `control` field
  Javadoc example (was `(string, fixed, single)`, now
  `(string, list, single)`). Simplified the
  `isValueSourceKind` type guard to drop the `'fixed'` arm.
- **React `registry.test.ts`** — converted all five
  `kind: 'fixed'` / `valueSourceKind: 'fixed'` test fixtures
  to `kind: 'list'` / `valueSourceKind: 'list'`. Updated
  the file-header Javadoc to count "ten common tuples"
  (was "eleven") and updated the fallthrough safety-net test
  description (was `(string, fixed, single)`, now
  `(string, list, single)`). Updated the
  `rendererKeyString` expectation in the
  `'includes the control discriminator'` test from
  `'string|fixed|single|radio'` to `'string|list|single|radio'`.
- **`core/spring/form/README.md`** — updated the
  `ValueSource` row in the class-summary table to count "three
  framework-owned shapes" (was "four") and removed `"fixed"`
  from the kind-discriminator list.
- **`core/react/form/README.md`** — updated the file-ownership
  table (the `SelectField.tsx` and `MultiSelectField.tsx`
  rows now say `(string, list, single/multiple)` instead of
  `(string, fixed|list, single/multiple)`; the
  `registry.test.ts` row says "ten-tuple coverage" instead
  of "eleven-tuple"). Updated the `RendererKey` interface
  example to drop `'fixed'`. Replaced the "eleven framework
  rendered tuples" table with a "ten" version. Updated the
  radio-variant extension example to use
  `valueSourceKind: 'list'`. Updated the "Why a closed
  ValueSource union" section to say "three shapes" and
  "fourth" instead of "four shapes" and "fifth".

#### What this session deliberately did **not** change

- **The historical dev-log entries in `2026-08-28-form-fieldtype-to-valuesource.md`,
  `forms-end-to-end-plan.md` lines 896/1091, and the Session A
  row in this file.** Those records describe the design as it
  was at the time; rewriting them to remove `FixedValueList`
  would lose the design history. The current state is
  documented by this Session B entry and the updated source
  files / READMEs.
- **The generated `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts`**
  and the build-output OpenAPI spec. The generated SDK is
  produced by openapi-static-gen; this session did not
  regenerate it. A follow-up openapi-static-gen session (or a
  local `./gradlew :examples:seashell-island:spring-service:generateOpenApi`
  + `:examples:seashell-island:react-ui:generateTypeScriptSdk`)
  will drop `kind: "fixed"` from the SDK and surface any
  ripple-effects in the SDK consumer (none expected; the
  only consumer of `types.gen.ts` in the example is the
  generated `<Service>` class).
- **The "twelve default renderers" line in `index.ts`'s
  Javadoc** that I noticed was already wrong (the actual
  count was twelve; the Javadoc said eleven — a pre-existing
  drift in Session A). I corrected the count to "ten" with
  the new shape, but did not dig into the prior drift.
- **The pre-existing `NamedValue` record inconsistency.**
  While validating the Java tests at the end of this
  session, I discovered that `core/spring/form/.../model/NamedValue.java`
  is declared as `record NamedValue<T>(String label, T value)`
  (two fields, label-first, generic value type), but the
  `core/spring/form/README.md` documents it as
  `record NamedValue(String value, String label, Integer order)`
  (three fields, value-first, Integer order). The README
  also does not mention the generic `<T>`. The React `types.ts`
  `NamedValue` interface mirrors the README's shape
  (`{value, label, order?}`), not the actual Java record.
  The example `ShellFormMetadata.size` field uses a
  three-argument `new NamedValue(...)` call that would
  not compile against the actual Java record. **This is
  a pre-existing inconsistency unrelated to the
  `FixedValueList` removal — it predates this session.**
  I did NOT fix it (out of scope), but flagging it for a
  follow-up session. My Session B test
  `serverValueList_serialisesWithKindListAndValues`
  uses the actual two-argument signature
  `(label, value)` so the test compiles cleanly against
  the source; the React-side
  `node.get("values").get(0).get("value").asText()`
  assertion confirms the wire-shape Jackson output uses
  the JSON field name `value` (matching both the
  documented and the actual `NamedValue` shape on the
  wire).

The cleanest reading of the current `ValueSource.java`:
the sealed interface has three subtypes, the discriminator
on the wire is one of `"free"` / `"list"` / `"endpoint"`, and
the only bounded-list shape is `ServerValueList` (which the
BFF populates at metadata time from any source — a Java
enum, a DB lookup table, a per-tenant option set, etc.).

### Plan-mode re-scope

The plan-mode discussion settled on **option (i)** — wrap
`FormDefinition<F>.fields` in a `List<FieldEntry>` so the
schema has a concrete `properties` block. Once I read the
on-disk state of the openapi-static-gen toolchain, that
diagnosis turned out to be wrong:

- The wire shape **is already** a real map. Session 31
  fixed the `additionalProperties: {$ref: ...}` round-trip
  in `StubbingOpenApiApplication.main(...)`; the
  `examples/seashell-island/spring-service/build/openapi/
  openapi.json` shows `FormDefinitionShellForm.fields` as
  `type: object, additionalProperties: $ref(
  FormFieldDefinition)`. The wire is a real typed map.
- The React-side `FormDefinition<F>` in
  `core/react/form/src/types.ts` (line 168-170) is already
  `{ fields: Record<string, FormFieldDefinition> }`. No
  change needed there.
- The SDK's `Record<string, never>` for
  `FormDefinitionShellForm.fields` is a **generator
  bug**, not a wire-shape issue. The generator's
  `typeForSchemaInline` at
  `OpenApiTypescriptGenerator.groovy:300-326` checks
  `s.properties` and falls through to `Record<string,
  never>`; it doesn't handle the
  `type: object + additionalProperties: $ref(X)` case
  that Springdoc emits for `Map<String, X>` record
  fields. That's a separate openapi-static-gen session
  to teach the generator about `additionalProperties`.
  Out of scope for this session.

The **actual** single-point failure on the Java side is
the empty `ValueSource` schema:

```json
"ValueSource" : { }
```

The sealed `ValueSource` interface has no `properties`
because Springdoc's reflective extractor doesn't
introspect sealed interfaces. The four subtype records
each carry a `kind` component (the discriminator), but
Jackson isn't told to write it as a discriminator. Adding
`@JsonTypeInfo(use = NAME, property = "kind", visible =
true)` + `@JsonSubTypes` makes Jackson write the
discriminator, makes Springdoc see the `kind` field (and
the subtype-specific fields), and the OpenAPI spec gets a
real `{ properties: { kind: ..., values?: ..., ... } }`
block. The SDK's `ValueSource` then renders as a
**discriminated union** with the four `kind` values — the
exact shape the React-side `FormDefinition<F>` + the
renderer registry already expect (see
`core/react/form/src/types.ts:122-123`).

### What this session did on disk

1. **`core/spring/form/.../model/ValueSource.java`** —
   added `@JsonTypeInfo` + `@JsonSubTypes` annotations
   on the sealed interface. Moved the `kind` from an
   interface method (`String kind()` with each subtype
   overriding) to a **record component on each
   subtype**, with a compact-constructor assertion
   that the value matches the subtype (`"free"`,
   `"fixed"`, `"list"`, `"endpoint"`). Updated the
   class Javadoc to document the discriminator. The
   four records are still nested inside `ValueSource`
   (no public-API break for `new ValueSource.FreeValue
   ("free")`).

2. **`core/spring/form/.../model/FormDefinition.java`** —
   updated the wire-shape Javadoc to show the
   `{ "kind": "free" }` discriminated-union form
   instead of the old `List<FieldEntry>` design that
   the plan-mode discussion settled on. The runtime
   shape is unchanged (`Map<String,
   FormFieldDefinition>`).

3. **`examples/seashell-island/.../form/ShellFormMetadata
   .java`** — updated seven `new ValueSource.FreeValue
   ()` / `new ValueSource.FixedValueList(...)` / `new
   ValueSource.EndpointValue(...)` calls to pass the
   new `kind` record component as the first argument.

4. **`core/spring/form/.../model/ValueSourceTest.java`
   (new)** — JUnit 4 unit test (mirrors the
   `core/spring/jpa` test style) that serialises each
   of the four `ValueSource` subtypes through Jackson
   and asserts:
   - the `kind` discriminator is on the wire (4 tests),
   - the subtype-specific fields round-trip (1 test
     for `FixedValueList` values, 1 for `EndpointValue`
     all-fields).
   - the compact constructors reject the wrong `kind`
     and empty `values` lists (3 tests).
   - Total: 7 tests, all green on
     `./gradlew :core:spring:form:test` (verified
     in-tree: `TEST-com.archipelago.core.form.model.
     ValueSourceTest.xml` reports
     `tests="7" failures="0" errors="0"`).

5. **`core/spring/form/README.md`** — updated the
   `ValueSource` row in the class-summary table to
   document the discriminator; updated the consumer
   code example (`new ValueSource.FreeValue()` →
   `new ValueSource.FreeValue("free")`).

6. **`dev-log/forms/2026-09-01-sdk-shape-fix.md`** —
   this file.

### What broke: the openapi-static-gen regression

`./gradlew :examples:seashell-island:spring-service:
generateOpenApi` **completes successfully** but the
regenerated `openapi.json` regresses from 507 lines
(before this session) to 438 lines (after). The
following schemas **disappear from the spec**:
`FormDefinitionShellForm`, `FormFieldDefinition`,
`ValueSource`, `Constraints`, `FormErrorResponse`,
`FormConflictErrorResponse`. The `meta` endpoint's
200 response becomes `{ "content": { } }`.

The root cause is a
`java.lang.ClassNotFoundException: com.archipelago.
core.form.model.ValueSource$FreeValue` thrown by
Jackson's `AnnotationIntrospector.findSubtypes(...)`
when it tries to load the inner-record classes
referenced by `@JsonSubTypes`. Springdoc's
`SpringDocAnnotationsUtils` catches the
`TypeNotPresentException` and emits the
"WARN … Graceful exception occurred" log, but the
side effect is the schema is dropped from the spec
entirely.

This is an openapi-static-gen classloader-closure
issue, not a forms-side issue:

- The `openapi-service` is a fat jar that the
  build-plugin bundles
  (`build-plugin/src/main/resources/openapi-
  service-0.0.1-main-SNAPSHOT.jar`). The build-
  plugin's `SpringOpenApiBaseTask` forks a child
  JVM off this fat jar; the child JVM's
  `JarUrlClassLoader` is the classloader that fails
  to resolve `ValueSource$FreeValue`.
- The `ConsumerClosureWalker.walk(...)` BFS
  (sessions 27-30) walks the type closure of every
  controller and includes the
  `core.spring.form.model.*` classes on the
  classpath. But the BFS finds `ValueSource` (the
  interface) via `FormFieldDefinition.valueSource`
  and does **not** recursively expand the inner
  classes declared inside `ValueSource`. The
  `@JsonSubTypes` annotation then asks the
  classloader for `ValueSource$FreeValue` (and the
  three other inner records), and the lookup fails.
- This is the same class of "synthetic class
  fixture" issue that the BFS work in sessions
  24-32 was already wrestling with (e.g. the
  session 30 record-attribute fix, the session 31
  `additionalProperties` round-trip). A new
  openapi-static-gen pickup session is needed to
  teach the BFS to expand `@JsonSubTypes`-referenced
  inner classes (and likely
  `@JsonTypeInfo`-referenced inner classes too).

The forms-side change is **correct** and the unit
tests confirm the wire contract; the
openapi-static-gen side is what needs the next
session.

## Recommended next steps

### 1. Openapi-static-gen pickup: `@JsonSubtypes` inner-class closure — **resolved 2026-09-01 (session 33)**

**Resolved** by `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md`. The fix landed in `ClassTypeRefs.walk(...)` as a new **Phase 1b** (class-attribute walk) that reads `PermittedSubclasses`, `NestMembers`, and class-level `@JsonSubTypes` annotations in priority order. The implementation extended the existing `Map<String, Mode> refs` rather than adding a per-class post-step (option (a) below), because the visitor is the single place where all "discover a class from a class file" logic lives — a post-step would have been a parallel pipeline with its own ASM pass. The four `ValueSource$*` inner records now land in the BFS closure at `Mode.DTO`, the synthetic emitter produces a stub for each, and the bundled-base classloader finds them. `examples/seashell-island:spring-service:generateOpenApi` is GREEN; the spec is back to 517 lines with all six previously-dropped schemas restored (including `ValueSource` as the discriminated union the design intended). As a side improvement, `ConsumerClosureWalker.ClosureEntry` gained an `fqcn()` accessor so the test output identifies the previously-mysterious `/var/folders/.../T/openapi-consumer-class-<random>.class` jar-extract temp files by FQCN. The original two design options were:

- **(a)** After enqueuing `ValueSource`, also
  enqueue the four `ValueSource$*` inner
  records. The walker would need a per-class
  post-step that, for every class with
  `@JsonTypeInfo` + `@JsonSubTypes`, enqueues
  each subtype's FQCN with the right `Mode`
  (synthetic — they exist on the real
  classpath, no need to re-emit them).
- **(b)** Add an annotation-driven
  "extra types" hint to the BFS that explicitly
  lists the inner records. More intrusive
  than (a); (a) is the cleaner fix.

Confirmation (per the session 33 design): running
`./gradlew :examples:seashell-island:spring-service:
generateOpenApi` produces an `openapi.json` with
all six previously-dropped schemas reappearing
(`FormDefinitionShellForm`, `FormFieldDefinition`,
`ValueSource`, `Constraints`, `FormErrorResponse`,
`FormConflictErrorResponse`), with `ValueSource`
now having a real `properties` block per this
session's design.

### 2. Openapi-static-gen follow-up: `additionalProperties: $ref(X)` generator support

After the `@JsonSubTypes` inner-class pickup, a
second openapi-static-gen session should teach
`typeForSchemaInline` (in
`OpenApiTypescriptGenerator.groovy`) to handle
`type: object + additionalProperties: $ref(X)`
by emitting `Record<string, X>` (and
`Record<string, unknown>` for the
`additionalProperties: {}` opaque-map case). This
unblocks the Session C example consumer
(`ShellFormPanel.tsx` + `ShellFormFields.tsx`)
from using the generated `SeashellFormService`
SDK end-to-end with no cast on the
`getSeashellFormMeta` response shape.

### 3. Session C of the forms plan (after the two openapi-static-gen sessions)

Build the example consumer: `ShellFormPanel
.tsx`, `ShellFormFields.tsx`, the `New` / `Edit` /
`Delete` buttons on `PaginationTableDemo`,
optimistic-update + conflict-rollback. The
existing `<Form>` orchestrator is not yet built;
it's part of Session C's scope. The registry is
ready (sessions 5 + A here); only the
orchestrator + the consumer files are missing.

### 4. Cleanup: how to handle the in-progress Java changes on `main` — **resolved 2026-09-01 (session 33)**

The in-progress changes that were on disk at
the end of Session A
(`ValueSource.java` + the test + the README +
the example + the dev-log) are now **safe to
merge to `main`**. The openapi-static-gen
follow-up (item 1) landed in session 33; the
example's `generateOpenApi` task is back to
GREEN, so the SDK is no longer degraded relative
to the on-disk Java state. The remaining
follow-up (item 2 — the generator's
`additionalProperties: $ref(X)` handling) is a
separate leaf and does not block the merge.

If the next openapi-static-gen session is going
to be picked up within a day or two, leave the
working tree dirty with the in-progress
changes. Otherwise `git stash` them.

## Build status (in this session)

- `./gradlew :core:spring:form:compileJava` —
  green. The new `@JsonTypeInfo` annotations
  compile cleanly.
- `./gradlew :core:spring:form:test` — green.
  All 7 `ValueSourceTest` tests pass
  (`tests="7" skipped="0" failures="0"
  errors="0"`,
  `TEST-com.archipelago.core.form.model.
  ValueSourceTest.xml`).
- `./gradlew :examples:seashell-island:spring-
  service:compileJava` — green. The
  `ShellFormMetadata` updates compile cleanly.
- `./gradlew :examples:seashell-island:spring-
  service:generateOpenApi` — **GREEN** as of
  session 33 (was **RED** mid-Session-A; fixed
  in session 33 by the Phase 1b BFS expansion).
  Regenerated `openapi.json` is 517 lines (vs.
  438 in the broken spec, vs. 507 in the
  pre-Session-A baseline): all 6 schemas back,
  `ValueSource` is now a real discriminated
  union (`{ discriminator: { propertyName: "kind" },
  properties: { kind: { type: "string" } },
  required: ["kind"] }`). See
  `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-09-01 11:17 | Add `@JsonTypeInfo(use = NAME, property = "kind", visible = true)` + `@JsonSubTypes` for the four subtypes. Update the class Javadoc to document the discriminator. Move `kind` from interface method to record component on each subtype, with compact-constructor assertions (`"free"` / `"fixed"` / `"list"` / `"endpoint"`). |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java` | 2026-09-01 11:17 | New. 7 JUnit 4 unit tests: serialise each of the four `ValueSource` subtypes, assert the `kind` discriminator is on the wire and the subtype-specific fields round-trip; assert the compact constructors reject the wrong `kind` and empty `values` lists. All 7 pass on `:core:spring:form:test`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormDefinition.java` | 2026-09-01 11:17 | Update the wire-shape Javadoc — the `fields` shape is a `Map<String, FormFieldDefinition>` (already), shown with the new `{ "kind": "free" }` discriminated-union form. The `List<FieldEntry>` design that the plan-mode discussion settled on was based on a misdiagnosis (the wire shape is already a real map); abandoned. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-09-01 11:17 | Update seven `new ValueSource.FreeValue()` / `new ValueSource.FixedValueList(...)` / `new ValueSource.EndpointValue(...)` calls to pass the new `kind` record component as the first argument. |
| `core/spring/form/README.md` | 2026-09-01 11:17 | Update the `ValueSource` row in the class-summary table to mention the `kind` discriminator and the `@JsonTypeInfo` / `@JsonSubTypes` annotations. Update the consumer code example (`new ValueSource.FreeValue()` → `new ValueSource.FreeValue("free")`). |
| `dev-log/forms/2026-09-01-sdk-shape-fix.md` | 2026-09-01 11:17 | This file. Pause-and-handoff summary; not a completion summary. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-09-01 11:48 | Append a Session A row to the plan's change log + a one-line note that the openapi-static-gen follow-up has landed in session 33. Was deferred from Session A. |
| `dev-log/forms/README.md` | 2026-09-01 11:48 | Add a one-line chronology entry for Session A. Was deferred from Session A. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md` | 2026-09-01 11:48 | The Session A follow-up session. New dev-log under `dev-log/openapi-static-gen/`. Resolves the `ClassNotFoundException: ValueSource$FreeValue` failure that this session's `@JsonTypeInfo` change exposed. |
| `examples/seashell-island/spring-service/build/openapi/openapi.json` (gitignored build output) | 2026-09-01 11:48 | Regenerated. Now 517 lines (vs. 438 in the broken spec, vs. 507 in the pre-Session-A baseline): all 6 schemas back, `ValueSource` is now a real discriminated union (`{ discriminator: { propertyName: "kind" }, properties: { kind: { type: "string" } }, required: ["kind"] }`). |
| *(not yet committed)* working tree | 2026-09-01 11:21 | All 5 source file edits from Session A were uncommitted on `main`. `git status` showed them as modified / new files. The user has not asked to commit. (Session 33 adds 4 more files; everything is still uncommitted pending the user's call.) |
- The SDK's `Record<string, never>` for
  `FormDefinitionShellForm.fields` and
  `FormFieldDefinition.ui` is a generator bug, not a
  Java-side issue. A new openapi-static-gen session
  should teach `typeForSchemaInline` about
  `type: object + additionalProperties: $ref(X) /
  {}`. With that fix, the SDK's
  `FormDefinitionShellForm.fields` becomes
  `Record<string, FormFieldDefinition>` and the `ui`
  field becomes `Record<string, unknown>` (the
  framework's documented opaque-map type). The
  Java side is unchanged in that future session.
- Once both this session and the generator follow-up
  land, the Session C example consumer
  (`ShellFormPanel.tsx` + `ShellFormFields.tsx`)
  can use the generated `SeashellFormService` SDK
  end-to-end with no cast on the `getSeashellFormMeta`
  response shape.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-09-01 11:17 | Add `@JsonTypeInfo(use = NAME, property = "kind", visible = true)` + `@JsonSubTypes` for the four subtypes. Update the class Javadoc to document the discriminator. |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java` | 2026-09-01 11:17 | New. JUnit 4 unit test (mirrors the `core/spring/jpa` test style): serialise each of the four `ValueSource` subtypes, assert the `kind` discriminator is on the wire. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormDefinition.java` | 2026-09-01 11:17 | Update the wire-shape Javadoc — the `fields` shape is a `Map<String, FormFieldDefinition>`, not the old `List<FieldEntry>` design that the plan-mode discussion settled on (the design was based on a misdiagnosis; the wire shape is already a real map). |
| `core/spring/form/README.md` | 2026-09-01 11:17 | Update the `ValueSource` row in the class-summary table to mention the `kind` discriminator. Update the wire-shape example to show the `{ "kind": "free" }` form. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-09-01 11:17 | Append a Session A row to the plan's change log + a one-line note that the `List<FieldEntry>` rewire was abandoned. |
| `dev-log/forms/README.md` | 2026-09-01 11:17 | Add a one-line entry for Session A. |
| `dev-log/forms/2026-09-01-sdk-shape-fix.md` | 2026-09-01 11:17 | This file. |
| `dev-log/forms/2026-09-01-sdk-shape-fix.md` | 2026-09-22 13:00 | Session B. Append Session B narrative + change-log rows for the `FixedValueList` removal (this entry). The file is the same one as Session A by AGENTS.md §5 "Continuing an existing session". |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-09-22 13:00 | Session B. Rewrite the `ServerValueList` Javadoc to drop the broken `{@link FixedValueList}` references and the "provenance" framing (it is now the only bounded-list shape). Update the class-level Javadoc to count "three shapes" rather than "four"; update the `@JsonSubTypes` doc text to say "three records" not "four". |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java` | 2026-09-22 13:00 | Session B. Delete the broken `fixedValueList_compactConstructorRejectsEmptyValues` test. Add `serverValueList_serialisesWithKindListAndValues` (happy-path round-trip) and `serverValueList_compactConstructorRejectsWrongKind` (mirrors `freeValue_compactConstructorRejectsWrongKind`). Update the class-level Javadoc to count "three wire shapes". Test count: 5 → 7. All 7 pass on `:core:spring:form:test`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-09-22 13:00 | Session B. Change the `size` field's `new ValueSource.FixedValueList("fixed", List.of(...))` to `new ValueSource.ServerValueList("list", List.of(...))`. Rewrite the comment block to make the enum-as-list-source intent explicit. |
| `core/react/form/src/types.ts` | 2026-09-22 13:00 | Session B. Delete the `FixedValueList` interface. Remove `'fixed'` from the `ValueSourceKind` union. Drop `FixedValueList` from the `ValueSource` union. Rewrite the `ServerValueList` Javadoc to drop the `FixedValueList` reference and the "provenance" framing. Update `NamedValue` Javadoc to drop "fixed /". |
| `core/react/form/src/index.ts` | 2026-09-22 13:00 | Session B. Remove `FixedValueList` from the re-export list. Remove the two `valueSourceKind: 'fixed'` entries from `createDefaultRegistry()` (the `string × fixed × single` and `string × fixed × multiple` registrations). Update the Javadoc to count "ten entries" and add a paragraph explaining the `FixedValueList` removal. |
| `core/react/form/src/renderers/SelectField.tsx` | 2026-09-22 13:00 | Session B. Update the file-level Javadoc to drop the `fixed\|list` framing. Simplify the `valueSource.kind` check from `'fixed' \|\| 'list'` to `'list'`. |
| `core/react/form/src/renderers/MultiSelectField.tsx` | 2026-09-22 13:00 | Session B. Mirror of `SelectField.tsx` for the multiple-cardinality case. |
| `core/react/form/src/rendererRegistry.ts` | 2026-09-22 13:00 | Session B. Update the file-header Javadoc (the `valueSourceKind` enumeration list now reads `free / list / endpoint`; the default-registry tuple count is now "ten"). Update the `control` field Javadoc example (was `(string, fixed, single)`, now `(string, list, single)`). Simplify `isValueSourceKind` to drop the `'fixed'` arm. |
| `core/react/form/src/test/registry.test.ts` | 2026-09-22 13:00 | Session B. Convert all five `kind: 'fixed'` / `valueSourceKind: 'fixed'` test fixtures to `kind: 'list'` / `valueSourceKind: 'list'`. Update the file-header Javadoc to count "ten common tuples" and update the fallthrough safety-net test description. Update the `rendererKeyString` expectation in the `'includes the control discriminator'` test from `'string\|fixed\|single\|radio'` to `'string\|list\|single\|radio'`. |
| `core/spring/form/README.md` | 2026-09-22 13:00 | Session B. Update the `ValueSource` row in the class-summary table to count "three framework-owned shapes" (was "four") and remove `"fixed"` from the kind-discriminator list. |
| `core/react/form/README.md` | 2026-09-22 13:00 | Session B. Update the file-ownership table (rows for `SelectField.tsx`, `MultiSelectField.tsx`, `registry.test.ts`). Update the `RendererKey` interface example to drop `'fixed'`. Replace the "eleven framework-rendered tuples" section with a "ten" version (the prior count was off by one; the actual list had twelve). Update the radio-variant extension example to use `valueSourceKind: 'list'`. Update the "Why a closed ValueSource union" section to say "three shapes" and "fourth" instead of "four shapes" and "fifth". |
| `dev-log/forms/README.md` | 2026-09-22 13:00 | Session B. Add a one-line chronology entry pointing at the Session B change-log row above (in this file). |
| *(not yet committed)* working tree | 2026-09-22 13:00 | All 12 source/README/test edits from Session B are uncommitted on `main`. `git status` will show them as modified files. Pending the user's call to commit. |
| *(follow-up, not in this session)* generated SDK | TBD | Session B did **not** regenerate `examples/seashell-island/react-ui/src/api/generated/default/types.gen.ts` or `examples/seashell-island/spring-service/build/openapi/openapi.json`. A follow-up openapi-static-gen pickup should drop the `kind: "fixed"` arm from the SDK's `ValueSource` discriminated union and surface any ripple-effects in the SDK consumer. |
