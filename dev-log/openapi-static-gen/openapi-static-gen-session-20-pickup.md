# OpenAPI static-gen — Session 20 pickup (synthetic controller stub)

## Context

Session 19 ended with the bundled-base `generateOpenApi` task working for the
hello example (single controller, no third-party field types). Session 20 was
triggered by the pagination example failing with
`NoClassDefFoundError: com/archipelago/pagination/example/domain/SeaShellRepository`
at child-JVM startup — the `ShellPaginationController` has an
`@Autowired SeaShellRepository seaShellRepository;` field whose type isn't
on the child JVM's classpath.

This session explored three designs and converged on a fourth. The failed
attempts (documented below for the record) make the final design's rationale
clear.

## Failed attempt 1 — drop the closure's package filter, findClassFile != null

**Idea:** replace the Session 17 package-prefix closure filter with
"is the ref's `.class` file findable on the consumer's classpath?". This
would let the BFS pull in any in-project class (e.g.
`com.archipelago.core.pagination.model.PaginationRequest`) regardless of
package.

**What broke:** the new filter was too permissive. It accepted ANY class on
the consumer's runtime classpath, including types in resolved-jar entries
(100+ jars in `~/.gradle/caches/`). The BFS then walked the superclass
chain of `SeaShellRepository` and pulled in `JpaRepository`,
`PagingAndSortingRepository`, `CrudRepository`, `Repository` — all Spring
Data types. Once `Repository` was on the classpath, Spring Boot's
`JpaRepositoriesAutoConfiguration` fired (it's in the bundled fat jar's
`BOOT-INF/lib/spring-boot-autoconfigure-*.jar`) and tried to load
`AnnotationRepositoryConfigurationSource` (a Spring Data class NOT in
the bundled fat jar). The resulting `NoClassDefFoundError` failed the
child JVM. Worse than the original error — we had broken the
Session 17 autoconfig-isolation guarantee.

**Lesson:** the package filter wasn't arbitrary — it was the proxy for
"is this a project class, not a framework class". Replacing it with
"findClassFile != null" loses that property because the consumer's
`sourceSets.main.runtimeClasspath` is 100+ resolved jars, not just
project classes.

## Failed attempt 2 — catch NoClassDefFoundError in StubbingListableBeanFactory.createBean

**Idea:** let the original `SeaShellRepository` field-walk error happen,
catch it in the bundled base's `StubbingListableBeanFactory.createBean(...)`,
log it, and return a Mockito mock (or a `sun.misc.Unsafe.allocateInstance(...)`
proxy with null fields) so Spring's bean lifecycle can continue.

**Why we didn't pursue this:** the user pointed out the catch-and-mock
approach is heavy and surprising for what is fundamentally a clean
controller-class problem. Mockito adds a runtime dependency; `Unsafe` is
invasive; and the catch has to be replicated across multiple Spring
post-processors (`CommonAnnotationBeanPostProcessor`,
`AutowiredAnnotationBeanPostProcessor`, etc.). The cleaner fix is to
not have the field-walk error in the first place.

## Failed attempt 3 — add field types + their superclasses to the BFS

**Idea:** restore the field walk, walking field types AND their
superclass chains. This is what the user originally proposed
("field classes and their superclasses and interfaces"). The
motivation: `Class.getDeclaredFields()` on the controller needs the
field types to load successfully.

**What broke:** walking the field type's superclass chain brings in
`JpaRepository` (Spring Data). The bundled fat jar's
`spring-boot-autoconfigure-*.jar` contains
`JpaRepositoriesAutoConfiguration` (a `@Configuration` class with
`@Import(AnnotationRepositoryConfigurationSource.class)`).
The autoconfig class is processed unconditionally by Spring Boot's
component scan; the imported class
`AnnotationRepositoryConfigurationSource` is NOT in the bundled
fat jar's `BOOT-INF/lib/`; the resulting `NoClassDefFoundError` fails
the child JVM.

The user's prediction was: "This should not pull any autoconfiguration
classes, or cause unwanted dependencies on external services." But
the prediction was wrong: the field walk's superclass chain pulls in
Spring Data types, which trigger the JPA autoconfig that's already in
the bundled fat jar. The autoconfig-isolation guarantee from
Session 17 is broken.

The deeper issue: the bundled fat jar's `BOOT-INF/lib/` is the
autoconfig surface. The Spring Boot 3.4 fat jar contains
`spring-boot-autoconfigure-3.4.5.jar`, which has 100+ `@Configuration`
classes including `JpaRepositoriesAutoConfiguration`. ANY of these can
fire if their `@Conditional` annotations match. Putting a class on the
child JVM's classpath that's a marker interface (e.g. Spring Data's
`Repository`) is enough to trigger some autoconfigs.

## Failed attempt 4 — tighten findClassFile to only match directory roots (not jar entries)

**Idea:** modify `findClassFile` to refuse jar extractions. The BFS
filter "findClassFile != null" would then be equivalent to "is this
class in a project-owned `build/classes/...` directory, not in a
resolved dep jar?". This would prevent `JpaRepository` from being
extracted (it lives in `spring-data-jpa.jar`).

**Why we didn't pursue this:** the user pushed back on
"filtering classes out of the BFS" as a design direction. The
synthetic-stub approach is cleaner: instead of trying to filter the
BFS, generate a clean stub class that has nothing the autoconfig
chain can latch onto. The user's exact words: "rather than just adding
the @RestController .class file to the openAPI jvm.. we could
dynamically generate a new class file based on the original
restcontroller class, that doesn't have any fields defined at all."

## Final design (Session 20+) — emit a synthetic stub class file

For each `@RestController` FQCN found by the scan, generate a
synthetic `.class` file at build time. Write the synthetic file to
the temp dir INSTEAD of the original. The synthetic class:

- Has the same package + simple name as the original (so Spring's
  bean registry sees it under the same FQCN; so
  `RequestMappingHandlerMapping` resolves the same paths).
- Carries the original's class-level annotations (`@RestController`,
  `@RequestMapping` if any).
- **Has no fields at all** — no `@Autowired`, no field types to fail
  on. `Class.getDeclaredFields()` returns an empty array.
- Has the same method signatures (parameters + return types) as the
  original — same descriptor strings, including generic-arg erasure.
- Carries the original's method-level annotations (`@GetMapping`,
  `@PostMapping`, etc.) — Springdoc reads these to populate the spec.
- Inherits from `Object` (no superclass walk) and implements no
  interfaces (no interface walk).
- Has no method bodies (the JVM can still load the class; bodies
  are irrelevant since Springdoc never invokes them).

### Why this is the right design

- **Eliminates the field-walk problem entirely.** The synthetic
  class has no fields, so `Class.getDeclaredFields()` returns an
  empty array — `NoClassDefFoundError` is impossible.
- **Eliminates the JPA-autoconfig problem entirely.** The synthetic
  class doesn't reference `JpaRepository` (superclass is `Object`,
  fields are empty), so `JpaRepositoriesAutoConfiguration` doesn't
  get triggered.
- **Eliminates the BFS closure design entirely (mostly).** The temp
  dir contains ONLY the synthetic class files (one per
  `@RestController` in the scan) plus the method-signature types
  referenced by those methods. We can:
  - **Drop the field walk** from the BFS (no more
    `classFieldsAndSuperTypes` helper needed).
  - **Revert the closure filter to the original Session 17 design**
    (package-prefix based, or whatever filter the original design
    used — the field walk was the only thing forcing the wider
    filter).
  - **Revert `findClassFile` to its original** (both directory and
    jar lookup branches).
- **Springdoc's spec is identical to what the original class would
  have produced.** The synthetic class has the same method
  signatures and the same method-level annotations, so
  `RequestMappingHandlerMapping` builds the same `RequestMappingInfo`
  for each method. The DTOs (e.g. `PaginationRequest`,
  `PaginationResponse<ShellRow>`) are pulled in via the
  method-signature BFS, same as before. The end-user-visible spec is
  identical.

### What needs to change

**One file in the build-plugin:**
`build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`.

1. **Add `emitSyntheticControllerClass(File originalClassFile, File outputFile)`** helper. Uses
   ASM's `ClassWriter` to generate the synthetic `.class` file:
   - Read the original with `ClassReader` + a `ClassVisitor` that
     records the class's access flags, internal name, class-level
     annotations, method access flags + names + descriptors +
     method-level annotations, and `Signature` attribute.
   - Emit a new class with `superName = "java/lang/Object"`,
     `interfaces = new String[0]`, no fields, methods with no
     bodies but full annotation preservation.

2. **In the temp-dir-write step** (currently `generate()`'s (2c) step,
   lines 311-333), intercept the case where the `.class` file's FQN
   matches a known controller FQCN (in `consumerControllerFqns`) and
   emit the synthetic version instead of copying the original.

3. **Revert the BFS back to the original Session 17 design.** The
   field walk is no longer needed; the synthetic class has no
   fields. The closure filter can be the original package-prefix
   filter, or the Session 19 design (whichever was in place before
   this session's experiments — review git history if uncertain).
   Remove the `classFieldsAndSuperTypes` helper added this session.
   Remove the `classMethodSignatureAndSuperTypes` helper if it
   wasn't in the original Session 17 design (it was added this
   session as a narrower alternative).

4. **Revert `findClassFile` to its original** (both directory and jar
   lookup branches). The original Session 17 design extracted from
   jars "for robustness" but the robustness wasn't load-bearing —
   the controller-package filter excluded all jar matches for the
   hello example, and the pagination example's framework types
   (now excluded by the synthetic-class approach) don't need to be
   on the child JVM's classpath.

### Implementation notes for the next session

- **ASM's `ClassWriter`** with `Opcodes.V21` (matches the project's
  Java version). The synthetic class is small (no method bodies, no
  fields) — generates in milliseconds.
- **Class-level annotations to preserve:** the ClassVisitor records
  the original's annotations via `visitAnnotation(descriptor,
  visible)`. The ClassWriter re-emits them. The most important one
  is `@RestController`; others (e.g. `@RequestMapping`,
  `@Api(tags = ...)`) should be preserved verbatim.
- **Method-level annotations to preserve:** the MethodVisitor
  records each `visitAnnotation(...)` call. The ClassWriter re-emits
  them. The most important ones are `@GetMapping`, `@PostMapping`,
  `@RequestMapping` (on the method), `@Operation` (Swagger
  annotation, if any), and any parameter annotations
  (`@PathVariable`, `@RequestParam`, etc.).
- **Method bodies:** emit no code. The MethodVisitor's
  `visitCode()`, `visitInsn(...)`, etc. are not called. The
  ClassWriter's `toByteArray()` produces a valid class file with
  empty method bodies (just `return null` for non-void methods,
  which the JVM accepts).
- **ClassWriter flags:** use `ClassWriter.COMPUTE_MAXS` (the
  ClassWriter auto-computes the `max_stack` and `max_locals`
  attributes from the emitted bytecode). For methods with no
  bytecode, this returns 0/0 which is valid.
- **The synthetic class's package layout** must match the original
  exactly (e.g. `com/archipelago/pagination/example/shell/`). The
  FQCN used as the bean name is the FQCN of the synthetic class.
  Spring's bean registry maps it correctly because we use the same
  internal name in the `visit(...)` callback.
- **The `Signature` attribute** on methods should be preserved (it's
  the source of generic-arg metadata). If the original method has
  `visitMethod(..., "()V", "(TPaginationRequest;)TPaginationResponse<TShellRow;>;", ...)`,
  the synthetic should preserve the same signature string. This
  ensures Springdoc sees the same generic types.

### Where the change lives

- **`build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`**:
  - Add `emitSyntheticControllerClass(File originalClassFile, File outputFile)` helper.
  - In the temp-dir-write step, intercept the controller FQN case.
  - **Revert** the BFS back to the original Session 17 design.
  - **Revert** `findClassFile` to its original (both directory and
    jar lookup branches).
  - Remove the Session 20 helpers (`classMethodSignatureAndSuperTypes`,
    `classFieldsAndSuperTypes`) if they weren't in the original
    Session 17 design.

- **`dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`** (this file —
  already created). Update with the implementation notes once
  landed.

- **`dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md`**:
  - Append a Session 20 change-log entry (one row: file changed,
    date/time, description).

### What does NOT change

- The bundled fat jar (`openAPI-service-0.0.1-main-SNAPSHOT.jar`).
- `StubbingOpenApiApplication`.
- `StubbingListableBeanFactory` (still a no-op pass-through).
- The consumer's `build.gradle`.
- The `controllerPackages` DSL.
- The classloader plumbing from Session 18.
- The `loader.path` system property + `--add-opens java.base/java.net=ALL-UNNAMED` jvmArg.

### READMEs scanned

- `build-plugin/README.md` (full, earlier reads).
- `core/spring/pagination/README.md` (full, earlier reads).
- `AGENTS.md` (root, full, earlier reads).
- The README files in `core/spring/jpa/`, `examples/pagination/`, and
  the root `README.md` are not on the code path of this change. The
  change is one new helper method + a conditional in the temp-dir-write
  step + a revert of the BFS back to the original Session 17 design,
  plus a dev-log update.

### Constraints extracted

- No changes to the bundled fat jar.
- No changes to `StubbingOpenApiApplication` or
  `StubbingListableBeanFactory`.
- No changes to the consumer's `build.gradle`.
- The synthetic class must have the same FQCN as the original
  controller (so Spring's bean registry maps it correctly).
- The synthetic class must have the same method signatures (so
  Springdoc's `RequestMappingHandlerMapping` produces the same
  `RequestMappingInfo`).
- The synthetic class's method-level annotations (`@GetMapping`,
  `@PostMapping`, etc.) must be preserved.

### Risk

Low. ASM's `ClassWriter` is well-tested and has been used in
production for years (it's what frameworks like Byte Buddy, cglib,
and Spring's `cglib` use for class generation). The synthetic class
is small (no method bodies, no fields) — it generates in
milliseconds. The build-plugin's compileGroovy task compiles the new
helper, and the build-plugin's jar task packages it. No new
dependencies needed (ASM is already on the classpath via the
existing `org.ow2.asm:asm:9.7.1` dep in `build-plugin/build.gradle`).

### Verification

After the fix, the lifecycle log should show:
- `SpringOpenApiBaseTask: matched 2 @RestController class(es) in packages [com.archipelago.pagination.example]: com.archipelago.pagination.example.shell.ShellPaginationController, com.archipelago.pagination.example.web.HelloController`.
- `SpringOpenApiBaseTask: emitted synthetic stub for com.archipelago.pagination.example.shell.ShellPaginationController (omitted N fields, dropped superclass chain)`.
- `SpringOpenApiBaseTask: emitted synthetic stub for com.archipelago.pagination.example.web.HelloController`.
- `SpringOpenApiBaseTask: wrote N .class file(s) to <tempDir>` (N includes the synthetic stubs + the DTOs).
- `[diag] RequestMappingHandlerMapping: 9 handlers` (or 8 + 2 consumer GET endpoints).
- `[diag] getBeansWithAnnotation(RestController.class): 3 beans` (or 2 + 1 consumer bean).
- `[diag] post-build OpenAPI.paths.size() = 2` (both `GET /api/hello` and the new `ShellPaginationController` path).
- `components.schemas.PaginationRequest`, `PaginationResponse`, `SortBy`, `FilterCriteria`, `Operator`, `ShellRow` all present.
- No `NoClassDefFoundError` in the log.
- No `JpaRepositoriesAutoConfiguration` log line.
- No `HikariDataSource` log line.

### Open follow-ons (out of scope for this fix; noted for the next session)

- Same as before: a Spock spec for `emitSyntheticControllerClass`; drop
  the `printDiagnostics` helper; investigate the `--add-opens` cost.
- A future improvement: make the synthetic-class generator
  configurable (e.g. let consumers opt in/out via the
  `staticOpenApi { }` DSL). For now, it's hard-coded to always emit
  the synthetic.

## Summary


## Session 22 follow-up

The synthetic-stub workaround fixes the consumer-class not-found
failure (a controller's `@Autowired` field type not on the
bundled-base classpath). It does **not** fix the auto-config
not-found failure — a different leaf of the same problem surface
(an auto-config on the bundled fat jar's classpath
`@Import`s a class that the bundled base does not ship). The
auto-config case surfaced on 2026-08-29 via a `./gradlew
assemble` from the repo root and reproduces on a clean `main`
without this session's work. The diagnosis, reproduction, and
three design options for the next session's fix are in
`dev-log/openapi-static-gen/openapi-static-gen-session-22-pickup.md`.
The fix is its own session; the synthetic-stub generator does
not need to be expanded.

The synthetic-stub approach is the cleanest fix: