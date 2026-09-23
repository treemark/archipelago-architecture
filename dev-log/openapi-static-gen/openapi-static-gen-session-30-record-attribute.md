# OpenAPI static-gen — Session 30 pickup (record-component round-trip in `SyntheticClassEmitter`)

## Context

Session 29 closed the regression that dropped 6 of `ShellFormController`'s
mapping methods plus the entire `ShellPaginationController`. The
generated `examples/seashell-island/spring-service/build/openapi/openapi.json`
grew from 90 to 459 lines, with all 7 consumer paths now in the spec.
But the schemas for the three record DTOs in the closure
(`HelloResponse`, `FormDefinitionShellForm`,
`TypeAheadResponseBeachOption`) came back empty:

```json
"TypeAheadResponseBeachOption" : { "exampleSetFlag" : false },
"FormDefinitionShellForm"      : { "exampleSetFlag" : false },
"HelloResponse"                : { "exampleSetFlag" : false }
```

No `properties` block. Every non-record DTO in the same spec
(`Size`, `ShellRow`, `PaginationResponseShellRow`) has its
`properties` block populated correctly. The gap is
record-specific.

The session 28 dev-log's recommended next-step #1
("Schema-extraction completeness for record DTOs") already
flagged this surface, with an annotation-focused hypothesis
("the component annotations are on the source's `RecordComponent`
attribute, not on the class, so the synthetic needs to forward
them"). The user reopened the issue in session 30 and that
hypothesis turns out to be **partial**: the missing annotations
are a downstream symptom of a more fundamental problem —
**the `Record` attribute itself is dropped from the synthetic**.

## Diagnosis (one leaf)

`SyntheticClassEmitter.emitSynthetic`'s `ClassVisitor` wraps
the underlying `ClassWriter` (`cw`) and never overrides
`visitRecordComponent`. ASM's `ClassVisitor` default-forwarder
*does* call `super.visitRecordComponent(...)` on the wrapped
`ClassWriter`. But the `ClassWriter` enforces a record-specific
invariant: a class with a `Record` attribute must extend
`java.lang.Record`. The emitter's `visit(...)` override
hard-codes the synthetic's `superName` to `"java/lang/Object"`
(session 28 design choice: the original superclass chain is
always reset to `Object` to drop framework supertypes like
`JpaRepository`). When the source's `superName` is
`java/lang/Record` (as it is for any Java record) and the
synthetic's `superName` is `java/lang/Object`, `ClassWriter`
silently drops the `visitRecordComponent` callbacks. No
`Record` attribute is emitted, so `Class.getRecordComponents()`
on the synthetic returns an empty array.

Springdoc's record-schema extractor reads the components via
that reflection API. With zero components, it produces a schema
with no `properties`. End result: the empty schemas we see in
the spec for every record DTO in the closure.

The non-record DTOs are unaffected because they have no
`Record` attribute to lose; their getters + JavaBean-getter
predicate is sufficient for Springdoc to extract `properties`.

The session 29 closure (per `walk_printsFullClosure`) reached
all three missing-field records correctly: `HelloResponse` is
a nested record inside `HelloController` (the BFS enqueues
`com.archipelago.seashell.example.web.HelloController$HelloResponse`
via the `hello()` method's return-type descriptor;
`ClasspathPaths.findClassFile` handles the `$` per its
docstring at lines 137-144), and `ShellForm` / `BeachOption`
are reached as `@RequestBody` / `TypeAheadResponse<T>`
parameters.

## Fix

Override `visitRecordComponent` in the synthetic-emit visitor
to forward every component (name, descriptor, signature) and
its annotations to the writer. When `isRecord` is true, emit
the synthetic with `superName = "java/lang/Record"` (the
`ClassWriter` invariant) and update the no-arg `<init>` to
call `java/lang/Record.<init>:()V` instead of
`java/lang/Object.<init>:()V`. Preserve the source's
class-level `Signature` attribute so the generic-parameter
info on `FormDefinition<F>` / `TypeAheadResponse<T>` survives.

The fix is local to `SyntheticClassEmitter.emitSynthetic`. The
BFS side (`ClassTypeRefs.walk`) is unchanged — its
record-handling (the `isRecord` flag grants a permissive
pass on the DTO getter rule) was already correct.

## Regression test

The session 28 `dto_record_emitsAllAccessors` test passed even
with the broken emitter because its assertion was
`methodNames.contains("name")` / `methodNames.contains("species")`
— it only checked that the method names survived, not that the
`Record` attribute did. Worse, the test's `buildRecordDto`
fixture didn't even call `cw.visitRecordComponent(...)`, so the
"source" was a malformed record with no `Record` attribute.
This is the same shape of test blind spot that hid the session
29 regressions (single-method / single-ctor fixtures hiding
multi-method / multi-ctor bugs).

The session 30 regression test follows the
session 29 lesson: build a **real** record via
`RecordComponentVisitor`, run it through the emitter, and
assert on three things — `ACC_RECORD` survives, the `Record`
attribute's components are present in declaration order, and
the synthetic can be reflectively loaded and
`Class.getRecordComponents()` returns the expected components.
The last assertion is the strong one: it catches a synthetic
that's structurally right (Record attribute present) but
JVM-verifier-rejected (e.g. wrong super-call in `<init>`).

The `SyntheticStructure` reader is extended to surface
`isRecord` and the `Record` attribute (a new
`visitRecordComponent` override) so future tests can assert on
record metadata without re-loading the class via
`URLClassLoader`.


## Recommended next steps (session 31+)

1. **`additionalProperties` deserialization error.**
   **Discovered during session 30, becomes a build
   failure when the synthetic is a real record.**
   With the session 29 emitter, the record DTOs
   (HelloResponse, FormDefinitionShellForm,
   TypeAheadResponseBeachOption) had empty
   `Record` attributes, so Springdoc didn't introspect
   their components and never generated an
   `additionalProperties` field for the `Map<String, ?>`
   property of `FormDefinition<F>`. With the session 30
   fix, the records are introspectable; the
   `FormDefinition.fields` schema now carries an
   `additionalProperties` referring to the
   `FormFieldDefinition` schema, and Jackson's
   deserializer rejects the produced JSON with
   "additionalProperties must be either a Boolean or
   a Schema instance" (stack:
   `OpenAPI["components"]["schemas"]["FormDefinitionShellForm"]["properties"]["fields"]["additionalProperties"]`).
   The session 28 "Investigate the `additionalProperties`
   error" item is no longer parked — it's now a
   hard build failure. The likely cause: Springdoc is
   emitting an anonymous-nested-schema for the
   `Map<String, FormFieldDefinition>` value that
   Jackson's deserializer can't map to `Schema`.
   Options: (a) make the synthetic's component
   accessors not just return-types but also
   parameter-types so Springdoc fully resolves the
   `Map` key/value types, (b) post-process the
   Springdoc-emitted JSON to coerce the broken
   `additionalProperties` value, or (c) drop the
   `FormDefinition<ShellForm>` schema entirely from
   the BFS closure (treat `FormDefinition` as
   framework-only). Recommend (a) as the cleanest
   fix; defer to session 31.
2. **Drop the `consumerControllerFqns` parameter** from
   `ConsumerClosureWalker.walk(...)`. The walker no longer
   uses it (the `modeByFqcn` map carries the role info per
   FQCN). Parked from session 27 / 28 / 29; safe to drop now
   that the record fix is in.
3. **`URLClassLoader` filter** in
   `ConsumerClosureWalker.walk(...)` — the session 24
   outstanding recommendation, parked from session 26. Now
   defence-in-depth, since the per-class `Mode` filter
   already drops the framework types in the example
   consumer.
4. **Clean up the jar-branch temp-file leak** in
   `ClasspathPaths.findClassFile` (lines 177-198 of
   `ClasspathPaths.java`). Every jar-resolved FQCN creates
   a new `File.createTempFile("openapi-consumer-class-",
   ".class")` and never deletes it. After one BFS run
   there are 5+ files in `/var/folders/.../T/`; they
   eventually get OS-reaped but pollute the closure
   printout and can mask new temp-file bugs.
5. **Composite-annotation support** in
   `SpringWebMappingAnnotations` (parked from session 27
   / 28 / 29). For `@ArchipelagoEndpoint`-style user-defined
   annotations that meta-annotate `@GetMapping` etc.
6. **Field-forwarding for record DTOs** (out-of-scope for
   session 30; the new `emitCanonicalInit` covers
   Jackson's needs without emitting backing fields).
   Springdoc's component extractor reads the accessors
   and the `Record` attribute, so this is sufficient
   for schema extraction. If a future consumer (not
   Springdoc) needs the canonical constructor's
   actual field assignments, that's a separate
   session.
7. **Add multi-component + annotated-component cases to
   the `SyntheticClassEmitterTest` fixture library.**
   Session 30's two new tests cover the minimal
   round-trip; future additions should default to the
   more representative shapes (multi-component,
   annotated component, generic-component).



## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticClassEmitter.java` | 2026-08-30 21:00 | Forward `Record` attribute in `emitSynthetic`. Override `visitRecordComponent` to forward every component (name, descriptor, signature) and its annotations to the writer; when `isRecord` is true, set the synthetic's `superName` to `java/lang/Record` and update the no-arg `<init>` to call `java/lang/Record.<init>:()V`. New `emitCanonicalInit` helper emits the canonical record constructor `<init>(<comp-types>)V` (descriptor built from the captured component descriptors) so Jackson's `JDK14Util.findCanonicalRecordConstructor` can find it; without the canonical, Springdoc's "graceful exception" path omits the schema from the spec entirely. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/SyntheticClassEmitterTest.java` | 2026-08-30 21:00 | New `buildRealRecordDto` fixture that emits a record with a real `Record` attribute via `RecordComponentVisitor` (sets `ACC_FINAL` alongside `ACC_RECORD`; the JVM silently degrades the record-ness to false if `ACC_FINAL` is missing). New `buildAnnotatedRecordDto` + `buildMarkerAnnotationClass` fixtures for the annotation test. Two new tests: `dto_record_preservesRecordAttribute` (asserts `ACC_RECORD` + component names + reflective `getRecordComponents()` + canonical `<init>` descriptor) and `dto_record_preservesComponentAnnotations` (asserts a component-level annotation survives the round-trip via `RecordComponent.getAnnotation(...)`). Extended `SyntheticStructure` + `readStructure` to surface `isRecord` and the `Record` attribute. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-30-record-attribute.md` | 2026-08-30 21:00 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-30 21:00 | One-line chronology entry for session 30. |

