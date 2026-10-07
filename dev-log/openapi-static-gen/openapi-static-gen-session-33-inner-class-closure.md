# OpenAPI static-gen — Session 33 pickup (BFS inner-class closure; `ClosureEntry.fqcn()`)

## Context

Session 32 dropped the unused `consumerControllerFqns` parameter from `ConsumerClosureWalker.walk(...)` and bounded the `findClassFile` jar-extract temp-file leak to the JVM's lifetime. The `:build-plugin:test` + `:examples:seashell-island:spring-service:build` chain was GREEN at the end of session 32.

The forms Session A (2026-09-01, see `dev-log/forms/2026-09-01-sdk-shape-fix.md`) added `@JsonTypeInfo` + `@JsonSubTypes` to the sealed `core.spring.form.model.ValueSource` so the four `ValueSource$*` inner records become a discriminated union on the wire. The forms side is correct (7 unit tests green). But after that change, the example `generateOpenApi` task regenerated a broken spec — six schemas (`FormDefinitionShellForm`, `FormFieldDefinition`, `ValueSource`, `Constraints`, `FormErrorResponse`, `FormConflictErrorResponse`) dropped out of `openapi.json`, regressing from 507 → 438 lines. The cause: when Springdoc's reflective extractor tried to load the four `@JsonSubTypes`-referenced inner records, the BFS-built child JVM classloader couldn't find them. The `ConsumerClosureWalker.walk(...)` BFS reached `ValueSource` (the interface) as a field type of `FormFieldDefinition.valueSource`, but it didn't expand the inner records declared inside the interface, so they never made it into the closure.

`ConsumerClosureWalkerTest.walk_printsFullClosure()` was the test the user expected to surface this — but it only asserted the three controllers were in the closure, not that the inner-class transitive refs were, so the broken spec only surfaced in the downstream `generateOpenApi` task. The user's session-A dev-log §1 listed this as a parked follow-up: "New `@JsonSubTypes` inner-class closure pickup session; the next session creates it."


## Diagnosis (one missing BFS phase, one diagnostic-data gap)

### Item 1: `ClassTypeRefs` doesn't read `PermittedSubclasses`, `NestMembers`, or class-level `@JsonSubTypes`

`javap -v` on `ValueSource.class` showed the class file carries three independent mechanisms naming its inner records:

- `PermittedSubclasses` attribute — emitted by `javac` for every `sealed` class. Lists `com/archipelago/core/form/model/ValueSource$FreeValue` etc. directly. Mandatory for sealed types.
- `NestMembers` attribute — emitted by `javac` for every nested class. Lists the same inner records.
- `@JsonSubTypes` annotation — the class-level Jackson annotation. Lists the same inner records inside an annotation array.

The BFS walked only supertype and method-signature refs (`ClassTypeRefs.walk(...)` phases 1 and 2). It never looked at class-level attributes that name inner classes, so a sealed type's permitted subclasses, a nest's nest members, and a Jackson discriminator's subtype set were all invisible to the walker.

### Item 2: the `ClasspathPaths.findClassFile` jar-extract branch makes the closure unidentifiable from the test output

The five pagination-library DTOs in the post-session-32 `walk_printsFullClosure` output appeared as:

```
[DTO] /var/folders/n8/.../T/openapi-consumer-class-12924939372287477889.class
```


## Fix (one new BFS phase + one diagnostic accessor)

### Item 1: `ClassTypeRefs` visitor gains a class-attribute walk (Phase 1b)

The session 28 visitor had two phases inside the class-level `accept(...)` callback: phase 1 (supertype walk, fired from `visit(...)`) and phase 2 (method-signature walk, fired from `visitMethod(...)`). Session 33 adds a third, **Phase 1b**, that fires from class-level attributes:

- `visitPermittedSubclass(String permittedSubclass)` — primary source. The compiler is required to emit `PermittedSubclasses` for sealed types; `Class.getPermittedSubclasses()` reads it. Picking it up makes the BFS correct by construction for any sealed type, with or without Jackson annotations.
- `visitNestMember(String nestMember)` — secondary. Broader than `PermittedSubclasses` (lists all nest members, not just permitted subclasses). The BFS's `ClasspathPaths.findClassFile` returns `null` for any FQCN that isn't on the classpath, so over-discovery is harmless — the walker just logs a WARN and skips.
- `visitAnnotation(String descriptor, boolean visible)` returning a non-null `AnnotationVisitor` for `Lcom/fasterxml/jackson/annotation/JsonSubTypes;` — Jackson-specific fallback. The returned visitor walks the `value` array; each `@JsonSubTypes$Type` has a `value` class ref (descriptor: `Lcom/...;`) and a `name` discriminator string. The class refs are added to the refs map; the discriminator strings are runtime data, not type refs, and are dropped.

All three sources add to the same `Map<String, Mode> refs` and dedupe on FQCN, so the priority order only affects BFS visit order, not the closure shape. The refs are added at `signatureRefMode = Mode.DTO`: an inner record is a sibling of a DTO, not a controller. The DTO getter rule then walks its record components on the next BFS step.

ASM 9.7.1 (the only ASM dep on the classpath, per `build-plugin/build.gradle`) supports all three callbacks. `visitPermittedSubclass` and `visitNestMember` are unconditional — they fire regardless of the `ClassReader.SKIP_CODE | SKIP_FRAMES | SKIP_DEBUG` skip-flags the second visitor uses.

The first-pass `cr.accept(...)` (the one that probes the class access flags for `isEnum` / `isRecord`) does not get the new callbacks. It's a pure flag-probe pass; the refs it builds are not used.

### Item 2: `ClosureEntry.fqcn()`

`ConsumerClosureWalker.ClosureEntry` gains a third field `String fqcn` and a third accessor `String fqcn()`. The walker already knows the FQCN — it's the worklist key — and now records it on every entry. The 2-arg constructor delegates to the new 3-arg constructor with a `null` FQCN for callers that pre-date the field; the only 2-arg callsite in the codebase (`ConsumerClosureWalker.java:212`) is updated to pass the real FQCN. `toString()` includes the FQCN.

`ClasspathPaths.findClassFile`'s jar-extract path is unchanged. The temp files still leak (bounded to the JVM's lifetime by the session 32 `deleteOnExit()`); the FQCN is the layer that lets the caller identify the class regardless of the temp-file name.

The Groovy task at `SpringOpenApiBaseTask.groovy:325-335` uses only `entry.file()` and `entry.mode()`. The new `entry.fqcn()` accessor is additive — the synthetic emitter doesn't need the FQCN (the file is enough), so the production code path is unaffected. The accessor is consumed by the test, the dev-log, and any future code that wants to know "what's in this entry?" without reading the file.
The file path is opaque — only the bytes identify which class it carries. A regression test that wants to assert "the BFS reaches `PaginationRequest`" cannot say so in code; it has to either read the file back with `ClassReader` (slow, ugly) or grep the test output (brittle). The user explicitly asked for an FQCN on the entry: "Perhaps we could add fully qualified class name to the `ConsumerClosureWalker.ClosureEntry` object to aid in debugging."

## What this session did NOT do (still parked)

- **`OpenApiTypescriptGenerator.typeForSchemaInline` doesn't handle `type: object + additionalProperties: $ref(X)`.** The Session A dev-log §2 names this as a separate leaf. It causes the SDK's `Record<string, never>` for `FormDefinitionShellForm.fields` and `FormFieldDefinition.ui`. Out of scope for this session — the form-model side is correct (the JSON wire shape is the real map); the SDK-side bug is a generator follow-up. Session 34+ candidate.
- **Composite-annotation support in `SpringWebMappingAnnotations`** (parked from session 30). Still parked.
- **Field-forwarding for record DTOs in `SyntheticClassEmitter`** (parked from session 30). Still parked — the synthetic's accessor + canonical-`<init>` surface is enough for Springdoc and Jackson.
- **Add multi-component + annotated-component cases to the `SyntheticClassEmitterTest` fixture library** (parked from session 30). Still parked.

## Build status

- `./gradlew :build-plugin:test` — **GREEN** (43 tests, +1; 0 failures). The 42-test session 32 baseline is unchanged; the new test `walk_includesInnerRecordsFromSealedInterface` (1.1s) is the regression guard for the Phase 1b expansion.
- `./gradlew :examples:seashell-island:spring-service:build` — **GREEN** end-to-end. The `:examples:seashell-island:spring-service:generateOpenApi` task that was RED mid-Session-A is back to GREEN; the resulting `openapi.json` is 517 lines (vs. 438 in the broken spec, vs. 507 in the pre-Session-A baseline), with all six previously-dropped schemas back, including `ValueSource` rendered as the discriminated union the Session A design intended:
    ```json
    "ValueSource" : {
      "discriminator" : { "propertyName" : "kind" },
      "properties" : { "kind" : { "type" : "string" } },
      "required" : [ "kind" ]
    }
    ```
- No fat-jar rebuild. No test-data regeneration (the wire shape is unchanged; the React SDK is the same).
- The diagnostic output of `ConsumerClosureWalkerTest.walk_printsFullClosure` is now self-describing: every line carries the FQCN alongside the file path, so the previously-mysterious `/var/folders/.../T/openapi-consumer-class-<random>.class` lines now read like `[DTO] com.archipelago.core.pagination.model.PaginationRequest -> /var/folders/.../T/openapi-consumer-class-<...>.class`. The five jar-extracted temp files in the post-session-32 output are `PaginationResponse`, `PaginationRequest`, `FilterCriteria`, `Operator`, `SortBy` (in BFS visit order). The 6th and 7th jar entries (`PaginationMapper`, `PaginationValidationException`) aren't reached by the BFS so don't get temp files.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ConsumerClosureWalker.java` | 2026-09-01 11:48 | Add `String fqcn` field + `fqcn()` accessor to `ClosureEntry`; new 3-arg constructor; 2-arg constructor delegates to 3-arg with `null` FQCN. Update the walker's only callsite to pass the real FQCN. Update the class-level Javadoc to mention the new accessor and the Phase 1b BFS expansion. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ClassTypeRefs.java` | 2026-09-01 11:48 | Add Phase 1b (class-attribute walk) to the second `cr.accept(...)` visitor: `visitPermittedSubclass`, `visitNestMember`, and class-level `visitAnnotation` returning a non-null `AnnotationVisitor` for `Lcom/fasterxml/jackson/annotation/JsonSubTypes;`. All three sources add to the same `Map<String, Mode> refs` at `Mode.DTO`. Update the class-level Javadoc to mention the new phase. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java` | 2026-09-01 11:48 | Update the `walk_printsFullClosure` print loop to include `entry.fqcn()` alongside the file path. Add a `containsFqcn(closure, fqcn)` helper mirroring `containsSuffix`. Add the new `walk_includesInnerRecordsFromSealedInterface` regression test that hand-rolls a sealed interface + an inner record in `tmp/openapi-closure-walker-fixtures/`, drives the BFS, and asserts the inner record's FQCN is in the closure. Add two ASM-emitted fixture helpers: `buildSealedInterfaceWithPermittedSubclass` (writes the `PermittedSubclasses` attribute via `ClassWriter.visitPermittedSubclass`) and `buildInnerRecordImplementingSealed` (a record with one component). |
| `dev-log/forms/2026-09-01-sdk-shape-fix.md` | 2026-09-01 11:48 | Update the "Recommended next steps" list and the deferred-update rows in the change log: the openapi-static-gen `@JsonSubTypes` inner-class closure pickup session (was the `(not yet) dev-log/openapi-static-gen/` row) is now resolved. Cross-reference the new session 33 dev-log. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-09-01 11:48 | Append a Session A row to the plan's change log + a one-line note that the openapi-static-gen follow-up has landed in session 33. |
| `dev-log/forms/README.md` | 2026-09-01 11:48 | Add a one-line chronology entry for Session A. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md` | 2026-09-01 11:48 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-09-01 11:48 | One-line chronology entry for session 33. |