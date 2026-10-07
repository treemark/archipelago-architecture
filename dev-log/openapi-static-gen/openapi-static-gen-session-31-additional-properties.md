# OpenAPI static-gen — Session 31 pickup (`additionalProperties` `$ref` in `FormDefinition<F>.fields`)

## Context

Session 30 fixed the long-standing "record DTOs come back with empty
schemas" regression: the synthetic's `superName` was hard-coded to
`java/lang/Object`, violating `ClassWriter`'s `Record`-attribute
invariant. The override `visitRecordComponent` + the canonical-`<init>`
addition resolved the introspection, so `FormDefinitionShellForm`,
`FormFieldDefinition`, and `ValueSource` now have full `properties`
blocks in the spec.

But the fix surfaced a **second-order failure**: the openapi-service
child JVM could not re-deserialise its own emitted spec back into
an `OpenAPI` POJO. The stack was:

```
com.fasterxml.jackson.databind.JsonMappingException:
  additionalProperties must be either a Boolean or a Schema instance
  at [Source: REDACTED; line: 1, column: 6465]
  (through reference chain: ... Schema["properties"]
   -> LinkedHashMap["fields"] -> Schema["additionalProperties"])
Caused by: java.lang.IllegalArgumentException:
  additionalProperties must be either a Boolean or a Schema instance
  at io.swagger.v3.oas.models.media.Schema.setAdditionalProperties(Schema.java:1284)
```

The build status pre-session-31 on the example pagination OpenAPI
task was **RED**. Post-session-31: **GREEN**.

## Diagnosis (one leaf, exact)

`StubbingOpenApiApplication.main(...)` (the openAPI-service example's
`main(...)`, which the build-plugin's `SpringOpenApiBaseTask` forks
in a child JVM) does the following at session 30's HEAD:

1. `byte[] specBytes = openApiResource.openapiJson(req, "", locale);`
   — the Springdoc web layer's serialised JSON, fully valid
   OpenAPI 3.1.
2. `OpenAPI openApi = readMapper.readValue(specBytes, OpenAPI.class);`
   — re-deserialise back into a POJO, so the YAML side-output can
   render through swagger-core's `Yaml.pretty()` and the
   path-count diagnostic can log.
3. `jsonMapper.writeValue(jsonPath, openApi);` — re-serialise the
   POJO to `openapi.json`.
4. `Yaml.pretty().writeValueAsString(openApi);` — emit the YAML.

Step 2 was the failure. The emitted JSON is well-formed OpenAPI 3.1
(I verified by hand; the spec is also parseable by swagger-parser
2.1.22, the same library the React-side uses). The problem is
**purely in the POJO round-trip**: Jackson sees

```
"additionalProperties": { "$ref": "..." }
```

on the `FormDefinitionShellForm.properties.fields` schema, and
because the swagger-models `Schema.additionalProperties` field is
typed `Object`, Jackson's default for `Object` is the "untyped"
deserialiser, which produces a `LinkedHashMap`. The swagger-models
setter then enforces its type contract
(`instanceof Boolean || instanceof Schema`) and throws
`IllegalArgumentException`.

The exact line in swagger-models 2.2.22 (`javap -c` confirmed):

```
public void setAdditionalProperties(java.lang.Object);
  Code:
     0: aload_1
     1: ifnull        28
     4: aload_1
     5: instanceof    #85    // class java/lang/Boolean
     8: ifne          28
    11: aload_1
    12: instanceof    #76    // class io/swagger/v3/oas/models/media/Schema
    15: ifne          28
    18: new           #86    // class java/lang/IllegalArgumentException
    22: ldc           #87    // String additionalProperties must be either
                              // a Boolean or a Schema instance
    24: invokespecial #88
    27: athrow
    28: ...
```

The dev-log session 30 "Recommended next steps" #1 had three
options on the table:

> (a) make the synthetic's component accessors not just
>     return-types but also parameter-types so Springdoc fully
>     resolves the `Map` key/value types — **recommended**
> (b) post-process the Springdoc-emitted JSON to coerce the
>     broken `additionalProperties` value
> (c) drop `FormDefinition<ShellForm>` from the BFS closure
>     (treat `FormDefinition` as framework-only)

The diagnosis showed **all three were framed on a wrong
hypothesis**: the spec itself is fine. The Springdoc-emitted
`"additionalProperties": { "$ref": "..." }` is valid OpenAPI 3.1
(any downstream OpenAPI tool handles it). The failure is in the
**openapi-service's own re-deserialise step**, which adds no
value (the spec is already a fully-formed JSON that could be
written to disk directly).


## Fix

### 1. `StubbingOpenApiApplication.java` — drop the readValue

Replace the `readValue(specBytes, OpenAPI.class)` round-trip with
a `readTree(specBytes)` to a `JsonNode`. The `JsonNode` has no
`Schema`-instance constraint on `additionalProperties` (it's
untyped), so the JSON passes through unchanged. Write the
`JsonNode` to `openapi.json` (preserving the existing
`INDENT_OUTPUT` + `NON_NULL` setup) and to `openapi.yaml` via
`io.swagger.v3.core.util.Yaml.pretty().writeValueAsString(tree)`
(unchanged from the previous code, just operating on a `JsonNode`
instead of an `OpenAPI` POJO). The path-count diagnostic moves
from `openApi.getPaths().keySet()` to `specTree.get("paths")
.fieldNames()`.

The `OpenAPI` import is now unused (only the `openApi` local was
the reference) and is removed from the import block. (The file
has duplicate import blocks — a pre-existing oddity — so the
remaining duplicate is harmless; the compiler treats it as a
no-op.) The `OpenAPI` POJO class is still on the classpath for
the `OpenApiWebMvcResource` type the main bean factory uses.

### 2. `OpenApiTypescriptGenerator.pickFirstSchema` — empty-content response

Surfaced during the test-failure cascade after the round-trip
fix. The new spec has a `delete` operation whose response has
**no `content` field** (Springdoc 2.x's representation of a
`ResponseEntity<Void>.noContent()` controller method):

```json
"200": { "description": "OK" }
```

The previous `pickFirstSchema` implementation did
`return resp.content.values().iterator().next()` on a
content-empty response, throwing `NoSuchElementException` at
the Velocity template's `pickFirstSchema` invocation. Fix:
guard for the empty-content case and return `null`, which the
template's `typeForSchemaInline(null)` already handles by
emitting the `never` sentinel (the openapi-typescript v7
representation of "no body"). Documented inline with the
Springdoc-2.x-quirk rationale.

### 3. Test data refresh

The build-plugin's React-side tests had been frozen against
the session 22-23-era spec. Once the spec is freshly emitted
(7 paths, 13 schemas, 13-value `operator` enum, the form
controller's CRUD), five tests need updates:

- `SwaggerOpenApiParserTest.parsesPaginationBffFixture`:
  paths.size 3 → 7, schemas.size 6 → 13, schema-name set
  expanded to include `ShellForm`, `BeachOption`,
  `TypeAheadResponseBeachOption`, `Constraints`,
  `FormDefinitionShellForm`, `FormFieldDefinition`,
  `ValueSource`. The `getShell`-specific assertions
  (path + query + header params) migrate to
  `getSeashellFormById` (the form controller's read; same
  path-only shape, same required-entry invariant).
- `SwaggerOpenApiParserTest.enumOnFilterCriteriaOperatorIsCollected`:
  enum size 7 → 13 (the operator set expanded in an
  earlier session; the old golden fixture was frozen at 7
  and the test passed by accident).
- `OpenApiTypescriptGeneratorGoldenTest.operationsGetShellParametersHasRealTypes`:
  migrates from `getShell` (path + query + header + cookie)
  to `putSeashellFormById` (path + header). The migration
  keeps the kebab-case-header-name and required-path-entry
  invariants the original test was a regression net for.
- `PerTagGeneratorSmokeTest.seashellServiceClassHasExpectedShape`:
  the `seashell` tag now has one operation (`postPage`),
  not two (the `getShell` was retired when the form
  controller became the single read surface). The test
  removes the `getShell` / `GetShellInit` / `GetShellResponse`
  / `client.GET` / `path: init.path,` assertions and adds
  `assertFalse` mirrors to catch any future regression
  that re-introduces them.
- Golden fixture regeneration: the
  `PerTagGeneratorSmokeTest.dumpOutputForGoldenRegen`
  test was extended to also regenerate
  `pagination-bff.openapi.d.ts.golden` (which the
  `OpenApiTypescriptGeneratorGoldenTest.generatesByteIdenticalOutput`
  reads against). The other four goldens
  (`services.hello.gen.ts.golden`,
  `services.seashell.gen.ts.golden`,
  `services.index.ts.golden`, `types.gen.ts.golden`)
  were already regenerated by the test's pre-session-31
  body.

### 4. Build steps

The `StubbingOpenApiApplication.java` fix requires the
`openapi-service` jar to be rebuilt + copied to the
`build-plugin/src/main/resources/` bundled jar location.
The standard sequence (the one the existing README documents):

```
./gradlew :examples:openAPI-service:bootJar
./gradlew :examples:openAPI-service:copyBundledJarToBuildPlugin
```

### 5. React-side template fixes (surfaced by end-to-end build)

The end-to-end build
(`./gradlew :examples:seashell-island:react-ui:pnpmBuild`)
exposed two additional template / type-system bugs in
the generated SDK that the unit tests didn't catch. Both
are in the per-tag services template (`services.gen.ts.vm`):

- **Bracket-access bug.** The query/header/cookie block
  rendered as `init.options.${tsPropertyAccess($p.name)}`,
  producing `init.options.query` for identifier names
  (valid TS) and `init.options.["X-Archipelago-Form-Intent"]`
  for kebab-case names (invalid TS — the dot-then-bracket
  is rejected as a parse error). Fixed by switching to
  `init.options?.${tsPropertyAccess($p.name)}` — optional
  chaining with bracket access works for both forms, and
  the implicit nullish guard from `?.` makes the outer
  `init.options !== undefined && ...` check redundant.
  The `tsPropertyAccess(...)` Groovy helper's docstring
  was updated to reflect the "no leading dot" contract.
  (The old test suite didn't catch this because no
  kebab-case-name parameter appeared in any operation
  that was end-to-end type-checked; the React UI's
  `getShell`-era tests only asserted on the
  `.d.ts.golden`, not the `.gen.ts` output.)
- **No-body response bug.** Springdoc 2.x's
  `ResponseEntity<Void>.noContent()` representation
  (`{ "200": { "description": "OK" } }` with no
  `content`) propagates through openapi-fetch as
  `response: never` (or `Promise<{ data: never; ... }>`).
  The template's previous
  `if (!response.data) throw response.error; return response.data as $alias;`
  block had two TS issues against `response: never`: (a)
  `response.data` doesn't exist on `never` (TS2339), and
  (b) for `Promise<never>` return types, a reachable
  end-of-function is a TS2534 error. Fixed by branching
  on a new `$hasBody` flag (true when the 200-response
  has a `$ref` schema): for body responses, the same
  `if (!response.data) ...` block; for no-body
  responses, just `await response;` and let the
  function end. The function's return type changes from
  `Promise<never>` to `Promise<void>` for the no-body
  case (the `$respType` default flips from `"never"` to
  `"void"`), which TypeScript accepts as a reachable
  end-of-function.

These two fixes were not in the original session 31
plan but were needed to take the React UI build from
"openapi.json gets written" to "openapi.json + SDK
type-check". They're documented inline in the
template and the `tsPropertyAccess` helper's Javadoc.

## What this session did NOT do (still parked)

From the session 30 "Recommended next steps" list:

- **#2: Drop the now-unused `consumerControllerFqns` parameter
  from `ConsumerClosureWalker.walk(...)`.** Still parked. The
  `modeByFqcn` map carries the role info per FQCN; safe to drop
  now that the record fix is in. (The `consumerControllerFqns`
  parameter is now confirmed unused by the session 27 refactor.)
- **#3: `URLClassLoader` filter in `ConsumerClosureWalker.walk(...)`.**
  Still parked. Defence-in-depth — the per-class `Mode` filter
  already drops the framework types in the example consumer.
- **#4: Clean up the jar-branch temp-file leak in
  `ClasspathPaths.findClassFile`.** Still parked.
- **#5: Composite-annotation support in `SpringWebMappingAnnotations`.**
  Still parked. For `@ArchipelagoEndpoint`-style user-defined
  annotations that meta-annotate `@GetMapping` etc.
- **#6: Field-forwarding for record DTOs.** Out of scope for
  session 31; the synthetic's accessor + canonical-`<init>`
  surface is enough for Springdoc's component extractor and
  for Jackson. Same justification as the session 30
  recommendation.
- **#7: Add multi-component + annotated-component cases to the
  `SyntheticClassEmitterTest` fixture library.** Still parked.
  The session 30 fixture was sufficient; the session 31 fix
  lives outside the synthetic generator entirely.

## Build status

- `./gradlew :build-plugin:test` — **GREEN** (41 tests, 0 failures).
- `./gradlew :examples:seashell-island:spring-service:build` — **GREEN**
  (includes the `generateOpenApi` task that was RED pre-session-31
  + the `ShellPaginationControllerIT` integration test).
- `./gradlew :examples:openAPI-service:bootJar` — **GREEN** (the
  diagnostic change in `StubbingOpenApiApplication.java` builds
  clean).
- `./gradlew :examples:seashell-island:react-ui:pnpmBuild` — **GREEN**
  (TypeScript SDK generated by the React template type-checks
  after the bracket-access + no-body-response fixes; the
  `pnpm run build` step compiles cleanly).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/openAPI-service/src/main/java/com/archipelago/openAPI/StubbingOpenApiApplication.java` | 2026-08-30 17:07 | Drop the `readValue(specBytes, OpenAPI.class)` POJO round-trip in `main(...)`. The round-trip was added in session 14 so the YAML side-output could render through swagger-core's `Yaml.pretty()`; the diagnostic-only path-count log used the same POJO. Replaced with `readTree(specBytes)` → `JsonNode` → write to `openapi.json` (with `INDENT_OUTPUT` + `NON_NULL`) and `openapi.yaml` (via `Yaml.pretty().writeValueAsString(tree)`). Path-count log now reads off the `JsonNode`. Removed the now-unused `import io.swagger.v3.oas.models.OpenAPI;` (kept the duplicate-import-block quirk alone — pre-existing). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | 2026-08-30 17:10 | `pickFirstSchema(...)` returns `null` when the response has no `content` field (Springdoc 2.x's `ResponseEntity<Void>.noContent()` representation). The previous `.values().iterator().next()` threw `NoSuchElementException` once the form controller's `deleteSeashellFormById(...)` joined the spec. `typeForSchemaInline(null)` already emits the `never` sentinel, so the template needs no change. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/generator/OpenApiTypescriptGenerator.groovy` | 2026-08-30 17:13 | `tsPropertyAccess(...)` Javadoc updated to reflect the "no leading dot" contract. The actual fix is in the template (next row); this is a docstring-only edit. |
| `build-plugin/src/main/resources/typescript/services.gen.ts.vm` | 2026-08-30 17:13 | Two template fixes: (a) the query/header/cookie param blocks now render `init.options?.${tsPropertyAccess($p.name)}` instead of `init.options.${tsPropertyAccess($p.name)}` — optional chaining works for both identifier-valid and kebab-case names; the old dot-then-bracket form was a parse error for `X-Archipelago-Form-Intent`-style names. (b) New `$hasBody` flag (true when the 200-response has a `$ref` schema) gates the response-handling block: body responses still get `if (!response.data) throw response.error; return response.data as $alias;`; no-body responses get just `await response;` and let the function end. The `$respType` default flipped from `"never"` to `"void"` so the no-body function can have a reachable end. Both fixes are necessary for the React UI's `pnpm run build` (tsc) to succeed. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.json` | 2026-08-30 17:08 | Regenerated from the now-passing `generateOpenApi` task. 7 paths, 13 schemas, 13-value `operator` enum. Replaces the session 22-era 3-path / 6-schema fixture. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.openapi.d.ts.golden` | 2026-08-30 17:11 | Regenerated from `PerTagGeneratorSmokeTest.dumpOutputForGoldenRegen` (extended to also emit this file). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.hello.gen.ts.golden` | 2026-08-30 17:11 | Regenerated by `dumpOutputForGoldenRegen`. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.seashell.gen.ts.golden` | 2026-08-30 17:11 | Regenerated. The new `seashell` tag has a single operation (`postPage`); the old `getShell` is gone. |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.services.index.ts.golden` | 2026-08-30 17:11 | Regenerated. Three services now (`hello`, `seashell`, `SeaShellForm`). |
| `build-plugin/src/test/resources/typescript/fixtures/pagination-bff.types.gen.ts.golden` | 2026-08-30 17:11 | Regenerated. 13 schemas; new `FormDefinition*` / `ShellForm` / `BeachOption` / `TypeAheadResponse*` / `Constraints` types added. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/SwaggerOpenApiParserTest.groovy` | 2026-08-30 17:12 | `parsesPaginationBffFixture`: paths.size 3 → 7, schemas.size 6 → 13, schemas set expanded (ShellForm, BeachOption, TypeAheadResponseBeachOption, Constraints, FormDefinitionShellForm, FormFieldDefinition, ValueSource). The `getShell`-specific assertions (path + query + header params) migrate to `getSeashellFormById` (path-only). `enumOnFilterCriteriaOperatorIsCollected`: enum size 7 → 13 (the operator set expanded in an earlier session; the test was passing-by-accident against the old golden fixture). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/OpenApiTypescriptGeneratorGoldenTest.groovy` | 2026-08-30 17:13 | `operationsGetShellParametersHasRealTypes` migrates from `getShell` (path + query + header + cookie) to `putSeashellFormById` (path + header). The kebab-case header-name and required-path-entry invariants the test was a regression net for are preserved. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/typescript/PerTagGeneratorSmokeTest.groovy` | 2026-08-30 17:13 | `seashellServiceClassHasExpectedShape` removes the now-defunct `getShell` / `GetShellInit` / `GetShellResponse` / `client.GET` / `path: init.path,` assertions and adds `assertFalse` mirrors to catch any future regression that re-introduces them. `dumpOutputForGoldenRegen` extended to also regenerate `pagination-bff.openapi.d.ts.golden` (the previous test only regenerated the four per-tag service goldens). |
| `examples/seashell-island/react-ui/src/api/generated/default/services/SeaShellForm.gen.ts` | 2026-08-30 17:14 | Regenerated by `./gradlew :examples:seashell-island:react-ui:generateTsClient` after the template fixes. Now type-checks under `tsc` (the previous generated file had `init.options.["X-Archipelago-Form-Intent"]` parse errors and `response.data`-on-`never` access errors). |
| `examples/seashell-island/react-ui/src/api/generated/default/services/{hello,seashell,index}.ts` | 2026-08-30 17:14 | Regenerated as a side effect of the template change. (Single-operation services are unchanged in shape but regenerated for consistency.) |
| `examples/seashell-island/react-ui/src/api/generated/default/{default.d.ts,types.gen.ts}` | 2026-08-30 17:14 | Regenerated to match the new spec. |
| `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-30 17:07 | Rebuilt from the `StubbingOpenApiApplication.java` change via `./gradlew :examples:openAPI-service:bootJar :examples:openAPI-service:copyBundledJarToBuildPlugin`. The build-plugin task loads this jar at runtime via `getResource(...)`; the `generateOpenApi` task now succeeds. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-31-additional-properties.md` | 2026-08-30 17:18 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-30 17:18 | One-line chronology entry for session 31. |



