# OpenAPI static-gen — Session 24 pickup (BFS over-broad closure investigation)

## Context

Session 23 ended with two fixes in place: the session 22
`JpaRepositoriesAutoConfiguration` exclude and the session 23
synthetic-stub constructor drop. With both fixes, a third
leaf was exposed: `NoClassDefFoundError:
org/springframework/data/domain/PageRequest` from Springdoc's
`PageableOpenAPIConverter` on the bundled fat jar's classpath.

The user reopened the investigation with a new hypothesis: the
consumer classpath closure is over-broad. The BFS in
`build-plugin/src/main/groovy/.../SpringOpenApiBaseTask.groovy`
walks field types of non-controller classes (e.g. service
classes), which drags in `SeaShellRepository` (a field of
`ShellFormService`), whose Spring Data supertype chain
(`JpaRepository`, `ListPagingAndSortingRepository`,
`PagingAndSortingRepository`, `Pageable`, `Page`, `Sort`,
`PageRequest`) then gets included in the closure. The user's
intent: "pull the absolute minimal number of classes needed to
generate the OpenAPI spec" — only the controllers + their
method-signature types + their supertypes. Constructors and
fields are Spring DI, not part of the wire schema.

## What was confirmed this session

1. **`ShellFormService` is not referenced in any controller's
   method signature or in any DTO's getter/setter.** Verified by
   reading all three controllers (`ShellFormController`,
   `ShellPaginationController`, `HelloController`) and all DTOs
   in the consumer's `form/`, `shell/`, `web/` packages. The only
   places `ShellFormService` appears are: (a) the
   `ShellFormController` field, (b) the
   `ShellFormController(ShellFormService service)` constructor
   parameter, and (c) method bodies (`service.create(form)`, etc.).
   The endpoint method signatures (parameter types + return
   types) never reference `ShellFormService`. The BFS dragging
   it in is a pure artifact of walking the controller's
   `<init>` parameter list.

2. **The diagnostic (enqueue-point + post-BFS dump) confirmed
   the over-broad closure.** With session 23's code (no BFS
   changes), the closure was **176 `.class` files**, including
   `ShellFormService`, `BeachRepository`, `SeaShellRepository`,
   `JpaRepository`, `ListPagingAndSortingRepository`,
   `PagingAndSortingRepository`, `Pageable`, `Page`, `Sort`,
   `Page`, `Example`, `KeysetScrollPosition`, `ScrollPosition`,
   `MimeType`, `HttpRange`, `Resource`, `ResourceRegion`, etc.
   The chain was: `ShellFormController` `<init>` →
   `ShellFormService` field walk → `BeachRepository` +
   `SeaShellRepository` → their Spring Data supertype chain.

3. **The `PageRequest` error is from the bundled fat jar's
   classpath, not the consumer's.** The bundled fat jar
   (`openAPI-service-0.0.1-main-SNAPSHOT.jar`) contains
   `springdoc-openapi-starter-common-2.8.8.jar` which has
   `SpringDocPageableConfiguration` (with `@ConditionalOnClass(
   Pageable.class)`). The configuration class's constant pool
   references `PageRequest`. When the child JVM tries to load
   `SpringDocPageableConfiguration`, the JVM resolves the
   constant pool and fails with `NoClassDefFoundError:
   PageRequest` (because `spring-data-commons-*.jar` is NOT in
   the bundled fat jar). This is independent of the consumer
   classpath closure.

4. **The session 23 synthetic-stub generator has a latent bug.**
   The original controller's method body instructions
   (`getfield`, `invokevirtual`, `checkcast`, etc.) are
   included in the synthetic's constant pool, even though the
   synthetic's own method body is just `aload_0; aconst_null;
   areturn`. The JVM verifier checks ALL bytecode
   (reachable or not), so the original body's type references
   (`SeaShellRepository`, `SeaShell`, `Pageable`, etc.) cause
   `NoClassDefFoundError` at class-load time when those types
   are not on the child JVM's classpath. Also: the original
   controller may have synthetic methods (e.g.
   `lambda$postPage$0` with descriptor
   `(LSeaShell;)LShellRow;`) that the synthetic preserves —
   the JVM's `Class.getDeclaredMethods0` (called by Spring's
   `AutowiredAnnotationBeanPostProcessor.checkLookupMethods`)
   resolves those methods' parameter/return types and fails
   with `NoClassDefFoundError: SeaShell` even though the method
   body is unreachable. Also: the original method's exception
   table references labels in the dropped body, causing
   `ClassFormatError: Illegal exception table range`.

## What was tried this session (all reverted)

The session explored three BFS changes, all of which were
applied to `SpringOpenApiBaseTask.groovy` and then reverted at
session end. The git state is back to session 23's HEAD; the
session 23 file is the working baseline for the next session.

### Attempt 1: drop `<init>`, `<clinit>`, and non-public
methods from `classMethodSignatureAndSuperTypesOnly`

Changed the BFS to skip `<init>`, `<clinit>`, and non-public
methods. This prevented `ShellFormService` from being enqueued
via the controller's constructor, and prevented internal helpers
from being walked. Effect: `SeaShell` and `PageRequest` stopped
appearing in the closure enqueue list. But the BFS still walked
`ShellFormService`'s fields (via `classTypeNames` for
non-controllers), so `BeachRepository` and `SeaShellRepository`
were still enqueued, dragging in the Spring Data supertype
chain. Inadequate.

### Attempt 2: add `classEndpointMethodSignaturesAndSuperTypesOnly`
for controllers + skip fields for non-controllers

Added a new helper that walks only methods annotated with a
Spring web mapping annotation (`@PostMapping`, `@GetMapping`,
`@PutMapping`, `@DeleteMapping`, `@PatchMapping`,
`@RequestMapping`). Used for controllers. For non-controllers,
used the modified `classMethodSignatureAndSuperTypesOnly`
(which now skips `<init>` and non-public). Effect: closure
dropped from 176 to 41 files. `ShellFormService` was no longer
enqueued (not a method parameter of any endpoint). `ResponseEntity`
and 21 of its supertype chain classes were still enqueued
(because `ResponseEntity` is a return type of multiple
endpoints). Inadequate — framework types were still pulled in.

### Attempt 3: scan the bundled fat jar for FQCNs (incomplete)

Added `scanBundledJarForFqns(File)` that builds a `Set<String>`
of every FQCN in the bundled fat jar, then used `bundledJarFqns.
contains(refFqcn)` as the primary BFS filter. First
implementation only scanned the fat jar's top-level entries
and missed classes inside `BOOT-INF/lib/*.jar` nested entries
(scan reported only 101 FQCNs instead of ~3000-5000). Then
tried to fix by extracting nested jars to temp files and
scanning them — but the user correctly pointed out this is
reinventing what a `URLClassLoader` already does. Abandoned
before completion.

### Attempt 4 (user's suggestion): use a `URLClassLoader`

The user suggested constructing a `URLClassLoader` on the
parent JVM that mirrors the child JVM's `LaunchedClassLoader`,
then calling `findClass(fqcn)` per-query instead of pre-scanning
FQCNs. This is cleaner and correct (handles nested jars
natively). Not implemented — the user stopped the session
before we got to the classloader implementation.

### Synthetic-stub generator changes (reverted)

While iterating on the BFS, also made these changes to the
synthetic generator to work around the latent bug from
finding #4:

- Drop original method body instructions (all `visitXxxInsn`
  callbacks no-op'd).
- Drop exception table entries (`visitTryCatchBlock` no-op'd).
- Drop synthetic methods (`ACC_SYNTHETIC` flag check, return
  null from `visitMethod` without calling `super.visitMethod`).

These are all needed if the BFS is tightened (because the
synthetic would otherwise carry unreachable-but-verified type
references). Should be re-applied alongside any future BFS
tightening.

## Outstanding questions (for session 25)

1. **The `additionalProperties` error** (exposed after the
   `PageRequest` error was resolved by the autoconfig
   skip) is a **separate leaf** from the BFS/synthetic
   work. It's in the Springdoc → Jackson JSON pipeline
   (`StubbingOpenApiApplication.java:410`):
   `FormDefinition.fields.additionalProperties must be either
   a Boolean or a Schema instance`. The `FormDefinition`
   record's `Map<String, FormFieldDefinition> fields` field
   is the trigger. Springdoc generates a `$ref` for
   `additionalProperties` but the Swagger `Schema` class
   doesn't accept a string for `additionalProperties`. This
   is a pre-existing issue, hidden behind the `PageRequest`
   error in session 23.

2. **The user suspects** the `additionalProperties` and
   `PageRequest` errors might be caused by generating
   synthetic versions of types that should be filtered out.
   **This session confirmed the theory is wrong** — the
   diagnostic shows only the 3 controllers are syntheticized.
   The DTOs (including `FormDefinition`) are the original
   `.class` files copied to the temp dir.

3. **The "minimal closure" intent** needs clarification. The
   user said: "pull the absolute minimal number of classes
   needed to generate the OpenAPI spec" — controllers +
   their method-signature types + their supertypes. But
   `ResponseEntity` (a return type of multiple endpoints) is
   not a DTO — it's a framework wrapper. Should it be in the
   closure? Springdoc handles `ResponseEntity` natively (it
   unwraps the inner type for the spec), so the
   `ResponseEntity` class doesn't need to be on the
   classpath for spec generation. A `URLClassLoader`-based
   filter (the user's suggested approach) would correctly
   skip `ResponseEntity` (it's on the bundled fat jar's
   classpath) and keep only the consumer DTOs.

4. **The classloader-based approach** (user's suggestion from
   attempt 4) is the cleanest path forward. Build a
   `URLClassLoader` on the parent JVM that points at the
   bundled fat jar's `BOOT-INF/lib/*.jar` entries, use
   `findClass(fqcn)` per-query in the BFS enqueue check.
   This replaces the FQCN-set approach with Java's built-in
   classpath resolution (handles nested jars, META-INF,
   multi-release jars, etc. for free).

## Recommended next steps (session 25)

1. **Implement the classloader-based BFS filter** (user's
   suggestion from attempt 4). `buildChildJvmClasspathClassloader(
   File bundledJarFile)` extracts the fat jar to a temp
   directory and constructs a `URLClassLoader` from
   `BOOT-INF/lib/*.jar` + `BOOT-INF/classes/`. The BFS uses
   `findClass(fqcn)` to skip classes already on the child
   JVM's classpath.

2. **Re-apply the synthetic-stub generator fixes** (drop
   original body instructions, exception table entries,
   synthetic methods). These are needed because the BFS
   tightening will cause the synthetic to reference types
   not on the classpath.

3. **Re-verify the diagnostic output** — confirm the closure
   now contains only consumer DTOs (no `ResponseEntity`, no
   Spring Data interfaces, no `ShellFormService`).

4. **Investigate the `additionalProperties` error** as a
   separate leaf. Options:
   - Fix the Springdoc/JSON pipeline to handle `$ref` for
     `additionalProperties`.
   - Syntheticize `FormDefinition` (drop the `Map` field) so
     Springdoc sees only the method signatures, not the
     fields.
   - Use a different Springdoc configuration to avoid the
     `Map`-as-schema issue.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-29 14:30 | Session 24: all experimental changes reverted. File is back to session 23's HEAD. No code change persisted. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-24-pickup.md` | 2026-08-29 14:30 | This file. Documents the session 24 investigation: (1) the BFS over-broad closure root cause, (2) the synthetic-stub generator latent bug, (3) the four approaches tried (all reverted), (4) the outstanding questions, (5) the recommended next steps for session 25. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-29 14:30 | New session 24 entry added to the chronology. |
