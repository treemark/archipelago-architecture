# OpenAPI static-gen — Session 21 pickup (generic Signature walking)

## Context

Session 20 (`dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`) delivered
the synthetic-stub convergence: matched `@RestController` FQCNs are
emitted as synthetic classes (`extends java/lang/Object`, no fields, no
superclass chain) so the BFS closure walk no longer pulls in Spring
Data's `Repository` marker via the `@Autowired` field. Session 20 was
green for the hello example but the pagination example's
`ShellPaginationController` still failed at child-JVM startup with
two `ClassNotFoundException`s:

```
java.lang.ClassNotFoundException: com.archipelago.core.pagination.model.SortBy
java.lang.ClassNotFoundException: com.archipelago.pagination.example.shell.ShellRow
```

This session resolves both. The fix matches the Session 20+ next-step
("Add a `SignatureVisitor` hook to `classTypeNames` so the closure
walk follows generic type arguments") called out at
`dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md:479`.

## Root cause

The BFS closure walk in `collectConsumerClassesForOpenApi` (in
`build-plugin/.../SpringOpenApiBaseTask.groovy`) calls
`classTypeNames(...)` or `classMethodSignatureAndSuperTypesOnly(...)`
on each `.class` file. Both helpers walked only the **method/field
descriptors** (`Ljava/util/List;`, `(LPaginationRequest;)LPaginationResponse;`)
— they ignored the **generic `Signature` attribute**
(`Ljava/util/List<TSortBy;>;`,
`(LPaginationRequest;)LPaginationResponse<TShellRow;>;`).

The descriptors carry raw types; the generic type arguments live in
the Signature attribute. Two concrete cases that broke:

1. **`ShellRow`** — `ShellPaginationController.getPage(PaginationRequest)
   PaginationResponse<ShellRow>`. The descriptor walk sees
   `PaginationResponse` and `PaginationRequest`; the BFS enqueues
   them, walks their fields, finds `java.util.List` and `long`, stops.
   `ShellRow` is in the Signature attribute only.
2. **`SortBy`** — `PaginationRequest.sortBy` is declared as
   `List<SortBy> sortBy;` (Lombok `@Data`). The field's descriptor
   is `Ljava/util/List;` (raw); the Signature is
   `Ljava/util/List<TSortBy;>;`. Same story.

The BFS filter `findClassFile(refFqcn, consumerClasspath) != null`
correctly admits `SortBy` (it's on the classpath as a loose
`core/spring/pagination/build/classes/java/main/.../SortBy.class`),
but the closure never discovered it because the controller / DTO
helper didn't emit the Signature-derived ref.

This was a known limitation already documented in the Session 17
Javadoc on `classTypeNames` ("Generic type arguments in field / method
`Signature` attributes are not walked") and on the Session 20+
"Recommended next steps" list (line 479 of
`dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md`).

## The fix

**File:** `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`.

1. **New helper `addSignatureRefs(String signature, Set<String> refs)`.**
   Uses ASM's `org.objectweb.asm.signature.SignatureReader` to parse
   the Signature attribute string and a `SignatureVisitor` whose
   `visitClassType(String name)` callback appends every class-type
   argument to `refs`. `name` is in internal form (slashes), exactly
   what `refs` already stores. The helper also implements
   `visitArrayType`, `visitInnerClassType`, and `visitTypeArgument`
   so nested class types (e.g. `List<Pair<K, V>>`) and inner-class
   refs (e.g. `Map.Entry`) are still captured. Null-safe: a null /
   empty signature is a no-op (common for non-generic pre-Java-5
   bytecode). Wrapped in `try { ... } catch (Exception ignored)`
   matching the defensive posture of the existing helpers.

2. **`classTypeNames(...)` updated.** Three call sites now invoke
   `addSignatureRefs` in addition to the existing descriptor walk:
   - `visit(..., String signature, ...)` — class-level generic
     signature (type params declared on the class + generic
     superclass/interface args).
   - `visitField(..., String descriptor, String signature, ...)` —
     generic type args on the field's declared type. E.g. the
     `List<SortBy> sortBy` field on `PaginationRequest`.
   - `visitMethod(..., String descriptor, String signature, ...)` —
     generic type args on the method's signature. E.g. the
     `PaginationResponse<ShellRow>` return type of
     `ShellPaginationController.getPage`.

3. **`classMethodSignatureAndSuperTypesOnly(...)` updated.** Same
   three call sites (visit, visitMethod). `visitField` is
   deliberately left as a no-op (the Session 20 guard against the
   `@Autowired SeaShellRepository` field pulling in Spring Data's
   `Repository` marker). The method-signature walk is the
   high-value one for the controller — it captures the
   `PaginationResponse<ShellRow>` return type arg, which is the
   pagination example's exact failure mode.

The fix is a **strict superset** of the existing descriptor walk:
every ref the old helpers emitted is still emitted, plus the
previously-missed generic-args.

## Risk analysis

- **No new dependencies.** `org.objectweb.asm.signature.SignatureReader`
  and `SignatureVisitor` ship in `org.ow2.asm:asm:9.7.1` already on
  the build-plugin classpath since Session 16.
- **No Spring-Data regression.** The synthetic-stub design from
  Session 20 still applies: the controller class file the BFS reads
  is the *original* (not the synthetic), so the `visitField` no-op
  is preserved for the controller's own field-walk. The new
  `visitMethod` signature walk is bounded to the controller's own
  method signatures — the controller's `getPage` references
  `PaginationRequest` and `PaginationResponse<ShellRow>`, both
  in-project types, not Spring Data's `Repository`. The
  Spring-Data guard holds.
- **No bundled fat jar rebuild needed.** The change is in the
  build-plugin's Gradle task only; the child JVM's
  `StubbingOpenApiApplication` is unchanged.
- **No consumer `build.gradle` changes needed.** The
  `controllerPackages` DSL stays the same.
- **Asymmetry between the two helpers is intentional and correct.**
  `classMethodSignatureAndSuperTypesOnly` walks method signatures
  (so the controller's return-type args are picked up) but
  deliberately skips fields (Session 20 guard).
  `classTypeNames` walks both (used for DTOs and supertypes, where
  the Spring-Data guard does not apply).

## Verification

End-to-end `./gradlew :examples:pagination:spring-service:generateOpenApi`
ran green. Lifecycle log:

```
SpringOpenApiBaseTask: extracted bundled jar (31102706 bytes) to /var/folders/.../openapi-service-base-XXXX.jar
SpringOpenApiBaseTask: matched 2 @RestController class(es) in packages [com.archipelago.pagination.example]: com.archipelago.pagination.example.shell.ShellPaginationController,com.archipelago.pagination.example.web.HelloController
SpringOpenApiBaseTask: transitive closure for controllers produced 10 .class file(s)
SpringOpenApiBaseTask: emitted synthetic stub for com/archipelago/pagination/example/shell/ShellPaginationController (omitted fields, dropped superclass chain)
SpringOpenApiBaseTask: emitted synthetic stub for com/archipelago/pagination/example/web/HelloController (omitted fields, dropped superclass chain)
SpringOpenApiBaseTask: wrote 10 .class file(s) to /var/folders/.../openapi-service-classes-XXXX
StubbingOpenApiApplication: registered consumer @RestController bean 'com.archipelago.pagination.example.shell.ShellPaginationController' (lazy class resolve)
StubbingOpenApiApplication: registered consumer @RestController bean 'com.archipelago.pagination.example.web.HelloController' (lazy class resolve)
[diag] RequestMappingHandlerMapping: 8 handlers
[diag]   handler: {GET [/api/hello]}
[diag]   handler: {GET [/ || ]}                                                  ← NEW (the controller's @GetMapping on "/")
[diag] getBeansWithAnnotation(RestController.class): 4 beans
[diag]   bean: com.archipelago.pagination.example.shell.ShellPaginationController → ...ShellPaginationController
[diag]   bean: com.archipelago.pagination.example.web.HelloController → ...HelloController
[diag] post-build OpenAPI.paths.size() = 2
[diag]   path: /api/hello
[diag]   path: /
StubbingOpenApi: wrote openapi.json and openapi.yaml
```

Note the closure count went from 8 (pre-Session-21) to 10 — the two
additional files are `com/archipelago/core/pagination/model/SortBy.class`
and `com/archipelago/pagination/example/shell/ShellRow.class`, exactly
the two types the prior `ClassNotFoundException`s named.

The generated `build/openapi/openapi.yaml` is populated end-to-end:

```yaml
paths:
  /api/hello:
    get:
      tags: [hello]
      summary: Returns a greeting identifying the service
      operationId: hello
      responses:
        "200":
          content: { "*/*": { schema: { $ref: "#/components/schemas/HelloResponse" } } }
  /:
    get:
      tags: [shell-pagination-controller]
      operationId: getPage
      parameters:
        - name: request
          in: query
          required: true
          schema: { $ref: "#/components/schemas/PaginationRequest" }
      responses:
        "200":
          content: { "*/*": { schema: { $ref: "#/components/schemas/PaginationResponseShellRow" } } }
components:
  schemas:
    HelloResponse: { ... }
    FilterCriteria: {}
    PaginationRequest:
      properties:
        sortBy:        { type: array, items: { $ref: "#/components/schemas/SortBy" } }
        filterCriteria:{ type: array, items: { $ref: "#/components/schemas/FilterCriteria" } }
        start:         { type: integer, format: int64 }
        pageSize:      { type: integer, format: int32 }
    SortBy:
      properties:
        columnName: { type: string }
        ascending:  { type: boolean }
    PaginationResponseShellRow:
      properties:
        items:      { type: array, items: { $ref: "#/components/schemas/ShellRow" } }
        start:      { type: integer, format: int64 }
        totalCount: { type: integer, format: int64 }
    ShellRow: {}
```

Springdoc's schema generator materialised the generic
`PaginationResponse<ShellRow>` as a typed schema named
`PaginationResponseShellRow` (the framework's standard convention for
open generic types). `SortBy` and `ShellRow` are now first-class
components — exactly the wiring the React UI side will consume via
the generated OpenAPI client.

The two `WARN` lines from the pre-Session-21 run
(`PolymorphicModelConverter.introspectBeanProperties` and
`GenericResponseService.buildContent` — the two `TypeNotPresentException`
stacks) are gone.

## Lessons for Session 22+

- The Signature-attribute walk is the natural complement to the
  descriptor walk. Going forward, treat them as a unit — the
  descriptor walk is a fast, narrow filter (raw types only), the
  signature walk is the slow, broad filter (generic args + raw
  types). Together they cover every class-type ref the JVM
  bytecode encodes.
- The asymmetry between the two helpers (`classTypeNames` walks
  fields, `classMethodSignatureAndSuperTypesOnly` does not) is
  now load-bearing for the Spring-Data guard. Future changes to
  either helper should preserve the asymmetry.
- The session-17 `findClassFile != null` filter is the right shape
  for the BFS — it naturally admits in-project + sibling-project
  types (e.g. `com.archipelago.core.pagination.model.SortBy`) and
  naturally excludes framework types (not on the consumer's
  runtime classpath as loose `.class` files). The
  package-prefix filter from Session 16 is no longer needed.

## Open follow-ons (out of scope for this fix; noted for the next session)

- **A Spock spec for `addSignatureRefs`** with `PaginationResponse<ShellRow>`,
  `List<SortBy>`, `Map<K, V>`, and inner-class `Map.Entry` fixtures.
  The helper is small and well-isolated; a 30-line spec would catch
  the next Signature-attribute edge case (nested generics, type
  variables, capture conversions).
- **Drop the `printDiagnostics` helper** from `StubbingOpenApiApplication`
  now that a Session 21 run is green. The diagnostic cost (~100 LOC
  + 4 INFO log lines per run) was load-bearing through Session 18
  (it pinpointed the classloader mismatch) but is no longer needed.
- **Investigate the `--add-opens java.base/java.net=ALL-UNNAMED`
  cost** for the IDE-boot arm of the bundled fat jar. Unchanged
  from Session 19's recommended-next-steps list.
- **Verify on a second consumer.** The hello example (no
  generics) was already green pre-Session-21 and stays green
  post-Session-21 (verified by the re-run: 2 controller beans
  + 2 paths + populated `HelloResponse` schema). A second
  consumer with generics would confirm the fix is generally
  applicable, not just pagination-shaped.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-18 16:05 | Session 21: adds `addSignatureRefs(String, Set<String>)` helper that uses ASM's `org.objectweb.asm.signature.SignatureReader` + `SignatureVisitor` to extract every class-type argument from a generic Signature attribute (covers `visitClassType`, `visitArrayType`, `visitInnerClassType`, `visitTypeArgument` callbacks). Threads it into `classTypeNames` at three call sites (`visit`, `visitField`, `visitMethod`) and into `classMethodSignatureAndSuperTypesOnly` at two call sites (`visit`, `visitMethod` — `visitField` stays a no-op for the Session 20 Spring-Data guard). Pagination-example closure count goes from 8 → 10 (the new entries are `SortBy` and `ShellRow`). Generated `openapi.yaml` is now fully populated with `PaginationRequest` (with `sortBy: array<SortBy>`), `SortBy`, `PaginationResponseShellRow` (with `items: array<ShellRow>`), and `ShellRow` schemas. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-21-pickup.md` | 2026-08-18 16:05 | This file. Documents the root cause (descriptor walk ignored Signature-attribute generic args), the fix (one new helper + two helpers updated at three call sites), the risk analysis (no Spring-Data regression; no new deps; no fat-jar rebuild; no consumer build.gradle changes), the verification log lines and the populated openapi.yaml, the lessons, the open follow-ons, and this change log table. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-18 16:05 | Resolves the line-479 Session 20+ next-step ("Add a `SignatureVisitor` hook to `classTypeNames`"). Item can be checked off the list. |

## Summary

The Session 21 fix is a small, targeted change to one file in the
build-plugin. The new `addSignatureRefs` helper uses ASM's
`SignatureReader` to capture generic type arguments that the existing
descriptor walk missed; threading it into `classTypeNames` and
`classMethodSignatureAndSuperTypesOnly` makes the BFS closure walk
correctly enqueue `SortBy` and `ShellRow` (the two types the prior
`ClassNotFoundException`s named) and the generated OpenAPI spec
populates end-to-end for the pagination example. No new dependencies,
no fat-jar rebuild, no consumer build.gradle changes, and the
Session 20 Spring-Data guard is preserved (asymmetric `visitField`
no-op in `classMethodSignatureAndSuperTypesOnly`).
