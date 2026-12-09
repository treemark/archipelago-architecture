# openapi-static-gen

JVM-side TypeScript / OpenAPI client generator. Replaces the earlier
`pnpm run generate:api` (Hey API) workflow with in-Gradle Velocity
rendering.

## Chronology (abbreviated)

- `openapi-hello-base-approach.md` — hello-base server approach
- `openapi-json-null-stripping.md` — JSON null-stripping behaviour
- `openapi-static-gen-poc.md` — initial proof of concept
- `openapi-static-gen-poc-pickup.md` — PoC pickup / refinement
- `openapi-static-gen-session-17-pickup.md` — session 17
- `openapi-static-gen-session-20-pickup.md` — session 20
- `openapi-static-gen-session-21-pickup.md` — session 21
- `openapi-static-gen-session-22-pickup.md` — session 22
  pickup: `./gradlew assemble` from root fails because
  `JpaRepositoriesAutoConfiguration` is on the bundled-base
  child JVM's classpath and `@Import`s
  `RepositoryConfigurationSource` (not on the bundled base).
  Pre-existing on `main`; the synthetic-stub workaround from
  session 20 fixes a different leaf of the same problem
  surface. Diagnosis + reproduction + design options for the
  next session's fix. Resolution (2026-08-29): auto-config
  exclusion in `examples/openAPI-service/src/main/resources/application.properties`;
  new `copyBundledJarToBuildPlugin` task; regression guard
  in `StubbingOpenApiApplication.assertJpaAutoConfigExcluded()`.
  Discovered adjacent issue: session 20 synthetic-stub
  generator's coverage gap for constructor-injected
  dependencies (a follow-on for session 23 — the new
  `ShellFormController` constructor-injects `ShellFormService`,
  which the synthetic doesn't neutralise). The original
  `NoClassDefFoundError: RepositoryConfigurationSource`
  failure no longer reproduces.
- `openapi-static-gen-session-23-pickup.md` — session 23:
  follow-up to session 22. The user reopened the original
  failure with the hypothesis that the synthetic-stub
  generator should have been the fix, not the autoconfig
  exclusion. The investigation partially confirmed
  (constructor-injection leaf: synthetic now drops
  `<init>` and `<clinit>`) and partially refuted (JPA
  autoconfig leaf is independent of the synthetic; the
  session 22 autoconfig exclusion remains the correct
  fix for that leaf). Both fixes are now in place. The
  new constructor-dropping branch eliminates the
  `UnsatisfiedDependencyException: ...ShellFormService`
  failure. New failure surface exposed for session 24:
  Springdoc's `PageableOpenAPIConverter` requires
  `PageRequest` (Spring Data Commons, not on the bundled
  classpath) — a third autoconfig-not-found leaf with
  the same shape as the JPA leaf.
- `openapi-static-gen-session-24-pickup.md` — session 24:
  follow-up to session 23. The user reopened the
  `PageRequest` investigation with the hypothesis that the
  consumer classpath closure is over-broad (the BFS
  walks field types of non-controller classes, dragging
  in `SeaShellRepository` via `ShellFormService`'s
  field, which pulls in the entire Spring Data
  supertype chain). The diagnostic confirmed the root
  cause (closure was 176 files including 22+ Spring
  Data / framework types). Four BFS approaches were
  tried (skip `<init>`/non-public, add endpoint-only
  controller helper, pre-scan fat jar for FQCNs, use a
  `URLClassLoader`); the last (user's suggestion) was
  identified as the cleanest path forward but not
  implemented before the session was stopped. All
  experimental changes were reverted; the file is back
  to session 23's HEAD. The investigation also
  discovered a latent bug in the session 23
  synthetic-stub generator: the original method body
  instructions and synthetic methods (e.g. lambdas)
  are included in the synthetic's constant pool, and
  the JVM verifier checks unreachable code — this
  causes `NoClassDefFoundError` at class-load time
  when the BFS is tightened. A separate
  `additionalProperties` error was also exposed (a
  Springdoc/JSON pipeline issue, not a BFS issue).
  Recommended next steps: implement the
  `URLClassLoader`-based BFS filter, re-apply the
  synthetic-stub generator fixes, then investigate
  the `additionalProperties` error as a separate leaf.
- `react-openapi-client-pickup.md` — research into the React client
  consumer side
- `openapi-static-gen-session-25-pickup.md` — session 25:
  pure refactor. Extracted the reflection / walking /
  synthetic-class generation logic from
  `build-plugin/src/main/groovy/.../SpringOpenApiBaseTask.groovy`
  (~1200 lines) into five new Java classes in
  `com.archipelago.plugins.spring`:
  `ClasspathPaths` (string/path utilities + FQCN lookup),
  `ClassTypeRefs` (ASM byte-walk for type references),
  `ConsumerClasspathScanner` (finds @RestController
  classes), `ConsumerClosureWalker` (BFS closure walker),
  `SyntheticControllerClassEmitter` (synthetic-stub
  generator). Plus a tiny `WarnLog` functional interface
  so the Java code can emit WARN messages without taking
  a Gradle or SLF4J dependency. The Groovy task is now
  ~400 lines and is strictly Gradle plumbing (task inputs,
  lifecycle, `project.javaexec` fork). Behaviour is
  preserved end-to-end: the consumer task still matches
  3 controllers and produces a 175-file closure (the
  same session 24 over-broad-BFS baseline); the
  `PageRequest` failure surface is unchanged because
  that is a separate leaf (the next session will swap
  the BFS filter for a `URLClassLoader` against
  `BOOT-INF/lib/*.jar` per the session 24
  recommendation).
- `openapi-static-gen-session-26-pickup.md` — session 26:
  regression guard for the upcoming `URLClassLoader`
  swap. Added a JUnit 4 / Java 21 test at
  `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java`
  that drives the BFS over the pagination example's
  compiled classes + the pagination library jar
  (the same shape the real Gradle task's
  `consumerClasspath` has) and prints the full
  closure. The captured baseline is 20 files: 3
  controllers + 11 example supporting types + 6
  pagination-library types (extracted from the jar
  to temp files by `ClasspathPaths.findClassFile`).
  This is the diff target the next session's
  `URLClassLoader` work will be measured against.
  Uses `ProjectBuilder.builder().build()` +
  `project.files(...)` (same idiom as the existing
  `PublishUtilsTest`). Skips via `Assume.assumeTrue`
  when the example or the library jar are missing.
- `openapi-static-gen-session-27-pickup.md` — session 27.
- `openapi-static-gen-session-28-pickup.md` — session 28:
  recursive BFS + general-purpose synthetic emitter.
  `ClassTypeRefs.walk` returns `Map<String, Mode>`
  (separates supertype refs from method-signature
  refs). `ConsumerClosureWalker` is now a
  recursive worklist with first-arrival-wins
  dedupe. `SyntheticClassEmitter` replaces
  `SyntheticControllerClassEmitter` and handles
  all four modes + enum pass-through. The
  `Size` enum is now in the BFS closure (was
  dropped by the session 27 controller filter).
  `emitNoArgInit` parameter-annotation leak
  fixed. Schema-extraction completeness for
  record DTOs is the next item.
- `openapi-static-gen-session-29-pickup.md` — session 29:
  two regression fixes in `SyntheticClassEmitter`
  that the session 28 unit tests didn't catch
  (all 12 cases used single-method controllers and
  single-ctor DTOs). Fix 1: `precomputeMappingMethods`
  put its `visitEnd` on the ClassVisitor (fires once
  at class-end with the last method's identity) instead
  of the MethodVisitor; the precomputed mapping set
  ended up with the last method only, so the emitter
  dropped every earlier mapping-annotated method.
  Affected `ShellFormController` (7 → 1 endpoint) and
  `ShellPaginationController` (1 → 0 endpoints). Fix 2:
  `emitSynthetic` re-emitted a no-arg `<init>()V` for
  every declared constructor; Lombok-style data classes
  with both a no-arg and a parameterised `<init>`
  (e.g. `SortBy`) ended up with two identical
  `<init>()V` methods and failed the JVM verifier
  with `ClassFormatError: Duplicate method name
  "<init>"`. Two new regression tests added
  (`controller_emitsAllMappingMethods`,
  `dto_emitsSingleNoArgInitWhenMultipleConstructors`).
  Spec file size 90 → 459 lines; 7 consumer paths
  now in the OpenAPI spec.
- `openapi-static-gen-session-27-pickup.md` — session 27:
  the BFS-closure filtering changes that were reverted
  in session 24 (Attempt 2) and parked. Replaces
  `ClassTypeRefs.classTypeNames` and
  `classMethodSignatureAndSuperTypesOnly` with a single
  stateful visitor + per-class `Mode` enum
  (`CONTROLLER_SEED`, `SUPERCLASS_OF_CONTROLLER`, `DTO`,
  `SUPERCLASS_OF_DTO`). Visitor rules: controllers walk
  only public methods with a Spring web mapping
  annotation (deferred to `MethodVisitor.visitEnd` so
  the annotation check has a chance to gate the type
  refs); DTOs walk only public no-arg non-void methods
  that are either a JavaBean getter (`getX`/`isX`) or
  a record-class accessor (records get a permissive
  pass via the `ACC_RECORD` flag). `ConsumerClosureWalker`
  now records a `Mode` per enqueued FQCN; first arrival
  wins. Two new regression tests (`dtoSkipsNonGetterMethods`,
  `controllerSkipsNonMappingMethods`) hand-roll fake
  class files via ASM and assert the per-mode rules.
  Closure size for the example consumer is 9 files
  (the session 27 baseline, captured by
  `walk_printsFullClosure`): 3 controllers + 5
  record DTOs + 1 sibling-library type. Framework
  types (`ResponseEntity`, `PageRequest`, Spring
  Data `Repository` chain) are gone because they
  no longer appear as DTO getter return types or
  as supertypes of any walked type. The session
  26 `URLClassLoader` work is still on the list
  (now session 28+), but is now defence-in-depth,
  not a requirement.
- `openapi-static-gen-session-30-record-attribute.md` — session 30:
  the `Record` attribute was being silently dropped
  from the synthetic (the emitter hard-coded
  `superName = java/lang/Object`, which violates
  `ClassWriter`'s record-superclass invariant).
  Override `visitRecordComponent` in
  `emitSynthetic`; when `isRecord`, set the
  synthetic's `superName` to `java/lang/Record` and
  update the no-arg `<init>` to call
  `Record.<init>:()V`. Also emit the canonical
  record constructor via new `emitCanonicalInit`
  (Jackson's `JDK14Util.findCanonicalRecordConstructor`
  looks it up by descriptor; without it Springdoc
  swallows the schema). Two new regression
  tests: `dto_record_preservesRecordAttribute`
  and `dto_record_preservesComponentAnnotations`.
  Test count 14 → 16. Side effect: the now-full
  record schemas expose a latent
  `additionalProperties` deserialization error
  (Jackson rejects the Springdoc-emitted JSON for
  the `FormDefinition<F>.fields` Map value);
  parked from session 28, now a hard build
  failure. **Build status on the example
  pagination OpenAPI task: RED** (was GREEN
  pre-session-30). The session 30 test
  suite is green; the example needs the
  additionalProperties follow-on to go green
  again.
- `openapi-static-gen-session-31-additional-properties.md` — session
  31: the `additionalProperties: {$ref: ...}` shape in
  `FormDefinitionShellForm.fields` couldn't survive the
  `StubbingOpenApiApplication` `OpenAPI`-POJO round-trip
  (Jackson + swagger-models `Schema.setAdditionalProperties`
  rejects a bare-`$ref` Object as neither `Boolean` nor
  `Schema`). Fix: drop the round-trip; parse the
  `openapiJson(...)` bytes to a `JsonNode` and write the tree
  to `openapi.json` + `openapi.yaml` (the spec is
  well-formed OpenAPI 3.1; the round-trip was only ever
  needed for a path-count diagnostic log). Bonus fix:
  `OpenApiTypescriptGenerator.pickFirstSchema` now returns
  `null` for empty-content responses (Springdoc 2.x's
  representation of `ResponseEntity<Void>.noContent()`);
  the template's `typeForSchemaInline(null)` already emits
  the `never` sentinel. Test data refresh: 4 React-side
  tests + 5 golden files regenerated to match the now-7-path
  / 13-schema spec; the retired `getShell` operation is
  removed from the assertions. **Build status: GREEN**
  on `:build-plugin:test` (41 tests) and
  `:examples:seashell-island:spring-service:build` (including
  `generateOpenApi` + the `ShellPaginationControllerIT`).
- `openapi-static-gen-session-32-cleanups.md` — session
  32: two parked-items cleanup. (1) Drop the unused
  `consumerControllerFqns` parameter from
  `ConsumerClosureWalker.walk(...)` — the walker has not
  consulted it since the session 27 per-class
  `ClassTypeRefs.Mode` refactor (the Javadoc said
  "Kept for API compatibility"). Updates the Java
  walker, the Groovy call site, and the test; removes
  the dead `LinkedHashSet` / `Set` imports in the test.
  (2) Add `tmp.deleteOnExit()` to the jar branch of
  `ClasspathPaths.findClassFile` — the extracted
  `openapi-consumer-class-*.class` files were never
  deleted pre-session-32, accumulating over the lifetime
  of the Gradle daemon and the IDE process; the leak is
  now bounded to the JVM's lifetime. As a side cleanup,
  convert the `JarFile` + `InputStream` resources to
  try-with-resources. One new regression test
  (`walkRegistersDeleteOnExitForJarExtractedFiles`)
  counts `openapi-consumer-class-*.class` files
  before/after two walks as a source-level guard
  for the `deleteOnExit()` call. **Build status: GREEN**
  on `:build-plugin:test` (42 tests, +1) and
  `:examples:seashell-island:spring-service:build`.
  (The first-attempt per-walk temp-dir design for
  item #2 was rolled back mid-session: it broke the
  Groovy `entry.file()` consumer with an NPE at
  `SpringOpenApiBaseTask.groovy:329`. The
  `deleteOnExit()` approach is the simpler shape and
  matches the dev-log parked-item #4 recommendation
  verbatim.)
- `openapi-static-gen-session-33-inner-class-closure.md` — session
  33: pickup from the forms Session A
  (`dev-log/forms/2026-09-01-sdk-shape-fix.md`) that
  added `@JsonTypeInfo` + `@JsonSubTypes` to the
  sealed `core.spring.form.model.ValueSource`. The
  BFS was not expanding inner-class refs (sealed
  `PermittedSubclasses`, nest `NestMembers`, or
  class-level `@JsonSubTypes`), so the four
  `ValueSource$*` inner records never made it into
  the closure, and the example `generateOpenApi`
  task regenerated a broken spec (six schemas
  dropped, including the new
  `ValueSource` discriminated union). Fix: teach
  `ClassTypeRefs.walk(...)` a new Phase 1b that
  reads the three class-attribute sources in
  priority order and adds the inner-class refs at
  `Mode.DTO`. As a side improvement, add `fqcn` +
  `fqcn()` to `ConsumerClosureWalker.ClosureEntry`
  so the test output and the dev-log can identify
  the previously-mysterious
  `/var/folders/.../T/openapi-consumer-class-<random>.class`
  jar-extract temp files by their FQCN. One new
  unit test
  (`walk_includesInnerRecordsFromSealedInterface`)
  that hand-rolls a sealed interface + an inner
  record in
  `tmp/openapi-closure-walker-fixtures/` — decoupled
  from the real `core.spring.form.model.ValueSource`
  class so a BFS regression surfaces here before
  it surfaces in the example's `generateOpenApi`
  integration test. **Build status: GREEN** on
  `:build-plugin:test` (43 tests, +1) and
  `:examples:seashell-island:spring-service:build`
  (including the now-correct `ValueSource`
  discriminated union in the spec — 517 lines,
  up from 438 in the broken spec, vs. 507 in the
  pre-Session-A baseline). The
  `type: object + additionalProperties: $ref(X)`
  generator follow-up (Session A §2) is still
  parked; session 34+ candidate.
- `openapi-static-gen-session-34-child-jvm-skip.md` —
  session 34: skip synthetic-stub emission for types
  the child JVM already has on its classpath. The
  user reported noisy `omitted fields, dropped
  superclass chain` log lines for framework types like
  `org.springframework.http.ResponseEntity` that the
  BFS visits as DTO / superclass refs. The session 24
  parked `URLClassLoader` filter was a BFS-side
  variant; the session 34 design is the
  **emitter-side** variant the user described. New
  `ChildJvmClasspath` Java helper opens the bundled
  fat jar with a standard `JarFile`, extracts every
  `BOOT-INF/lib/*.jar` entry to a per-instance temp
  file (with `deleteOnExit()`, mirroring the session 32
  `findClassFile` jar-branch pattern), and builds a
  plain `URLClassLoader` over the extracted file URLs.
  The per-entry emission loop in
  `SpringOpenApiBaseTask.groovy` consults the helper
  and skips the synthetic-stub write for types the
  helper recognises. **First attempt (using Spring
  Boot's public `LaunchedClassLoader` + `Archive` API
  per the user's Q6) failed in production** with
  `java.net.MalformedURLException: unknown protocol:
  nested` from `JarUrlConnection.<clinit>` — the
  `Handlers.register()` call doesn't actually clear the
  JVM's URL stream handler cache in the long-lived
  Gradle daemon worker, and `JarUrlConnection.<clinit>`
  constructs a sentinel `URL("jar:", null, 0, "nested:!/",
  ...)` that requires the `nested:` protocol handler.
  The plain `URLClassLoader` approach (this dev-log's
  second attempt) avoids the whole `LaunchedClassLoader`
  chain by consuming standard `file:` URLs with the
  JVM's built-in `jar:` handler. **Build status:
  GREEN** on `:build-plugin:test` (125 tests, +6) and
  `:examples:seashell-island:spring-service:build`
  (including `generateOpenApi` + the
  `ShellPaginationControllerIT` integration test).
  The generated `openapi.json` is **byte-identical** to
  the session 33 output (517 lines, `ValueSource`
  discriminated union intact, all 7 paths populated).
  The change is observable only in the lifecycle log
  (26 synthetic stubs emitted, 26 framework types
  skipped) and the temp-dir contents (smaller).
  BFS-side `URLClassLoader` filter remains parked
  (defence-in-depth).
- `openapi-static-gen-session-35-library-typed-wrapper-pickup.md`
  — session 35: **library-owned typed wrapper** as a
  workaround for the library-side generation gap. The
  `archipelago.react-typescript-client` plugin emits
  type-safe SDKs into per-consumer `src/api/generated/`,
  but its spec-consumption direction (a producer-side BFF
  `producerProject`) is incompatible with library-side
  consumers in `core/react/*` (the lib cannot reference a
  consumer in `examples/` — consumer-isolation principle —
  and the JVM-side lib has no Spring Boot fat jar to fork).
  Decision: the lib ships a hand-rolled typed wrapper
  (`getGoogleAuthConfig()` from
  `core/react/authentication/google`, served at
  `GET /api/auth/google/config`). Trade-offs captured in
  the file's ##Trade-offs table; JVM-side `*:openapi-emitter`
  plugin extension is a future, out-of-scope hand-off. The
  protocollable companion work is at
  `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md`.
- `untrack-generated-ts-client.md` — the Seashell
  `src/api/generated/default/services/*.gen.ts` files were tracked (committed in
  the same commit that added the ignore rule), so every `clean` reported them as
  deletions; untracked with `git rm --cached`.

