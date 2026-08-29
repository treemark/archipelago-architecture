# OpenAPI static-gen — Session 27 pickup (stateful visitor + per-class walk mode)

## Context

Session 25 split the BFS / closure walk / synthetic-emit code from
`SpringOpenApiBaseTask.groovy` to five Java classes in
`com.archipelago.plugins.spring`. Session 26 (not yet landed) is the
URLClassLoader-based filter against the bundled fat jar. This session
addresses the **other** class of closure-tightening: the BFS's
"controller vs. DTO" decision was made at the *outer* loop level
(`ConsumerClosureWalker.walk` selected one of two stateless helpers
based on `consumerControllerFqns.contains(fqcn)`), but the
*filtering rules* belong in the visitor itself. The session 24
"Attempt 2" experiment (walk only mapping-annotated methods) was
reverted because the underlying `ClassTypeRefs` helpers were too
coarse to express the rule properly. This session fixes that.

## What changed

### New file: `SpringWebMappingAnnotations.java`

Holds the six internal-form descriptors for Spring's web mapping
annotations (`@GetMapping`, `@PostMapping`, `@PutMapping`,
`@DeleteMapping`, `@PatchMapping`, `@RequestMapping`) and a
`Set<String> DESCRIPTORS` constant for the visitor's membership test.
No behaviour, just constants. Composite annotations
(e.g. `@ArchipelagoEndpoint` meta-annotating `@GetMapping`) are
intentionally not supported in this session.

### `ClassTypeRefs` — replaced the two public methods with a stateful visitor

The old `classTypeNames(File)` and
`classMethodSignatureAndSuperTypesOnly(File)` are gone. The new API
is:

```java
public static Set<String> walk(File classFile, Mode mode);
public static Set<String> walk(InputStream is, Mode mode);

public enum Mode {
    CONTROLLER_SEED,
    SUPERCLASS_OF_CONTROLLER,
    DTO,
    SUPERCLASS_OF_DTO
}
```

The visitor carries a `Mode` and applies the per-mode filtering
rule. The rules, by class kind:

| Class kind | Methods walked | Fields walked | Constructors | Lambdas / synthetic | Supertypes |
|---|---|---|---|---|---|
| **Controller seed** | only public methods with a Spring web mapping annotation | not walked | skipped | skipped | walked in `SUPERCLASS_OF_CONTROLLER` mode, recursively |
| **Superclass of controller** | same as seed | not walked | skipped | skipped | same, recursively |
| **DTO** (POJO or record) | public no-arg non-void methods that are either (a) a JavaBean getter (`getX`/`isX` for some X) **or** (b) record-class permissive pass (the class file has `ACC_RECORD` set) | not walked | skipped | skipped | walked in `SUPERCLASS_OF_DTO` mode, recursively |
| **Superclass of DTO** | same as DTO | not walked | skipped | skipped | same, recursively |

The two-flavour DTO rule is the spec's "option B" from the planning
conversation. Records get a permissive pass so their component
accessors (`name()`, `species()`, etc.) are walked; ordinary
classes that happen to expose a `helper()` method do *not* get a
permissive pass, because they don't carry `ACC_RECORD`. The cost is
that record classes also admit any other public no-arg non-void
method, but in practice record classes only have component
accessors and the canonical `equals` / `hashCode` / `toString`.

#### Why controller-mode refs are deferred to `MethodVisitor.visitEnd`

For controller modes, the mapping-annotation check is part of the
admission decision. ASM's call order for a method is:

```
ClassVisitor.visitMethod(...)  // returns MethodVisitor or null
MethodVisitor.visitAnnotation(...) x N
MethodVisitor.visitParameterAnnotation(...) x N
MethodVisitor.visitAnnotableParameterCount(...)
MethodVisitor.visitAttribute(...) x N
MethodVisitor.visitCode()       // only if !SKIP_CODE
... bytecode ...
MethodVisitor.visitMaxs(...)
MethodVisitor.visitEnd()
```

The visitor needs the type refs (params + return + signature) of
methods that pass the mapping-annotation check, and it needs to
*not* emit refs for methods that fail the check. The hook where
"all annotations have been visited and the admission decision is
final" is `MethodVisitor.visitEnd()` (called even with
`SKIP_CODE`). So for controller modes, the visitor captures the
params/return/signature in the outer `visitMethod` and emits them
in the inner `visitEnd` only if `currentMethodIsMapping` is true.
DTO modes emit eagerly because the shape check is sufficient.



### `ConsumerClosureWalker` — per-class mode decided at enqueue time

The walker no longer branches on
`consumerControllerFqns.contains(fqcn)` to select between two
helpers. It now records, for each enqueued FQCN, which `Mode` to
walk it in:

- Seeds are enqueued with `CONTROLLER_SEED`.
- A class first reached as a controller's supertype is recorded
  as `SUPERCLASS_OF_CONTROLLER`.
- A class first reached as a DTO is recorded as `DTO` (or
  `SUPERCLASS_OF_DTO` if reached via a DTO's supertype).
- First arrival wins: if a class is reached via multiple paths,
  the first enqueue's mode is used.

The mode is passed to `ClassTypeRefs.walk(file, mode)`. The
class-level `superName` ref is added by the visitor's `visit(...)`
callback, so the BFS naturally enqueues supertypes; their mode is
recorded based on the *current* class's mode at enqueue time
(controller-supertype vs. DTO-supertype).

## Closure size on the example

The closure for the pagination example (3 controllers +
transitive DTOs) is **9 files**, captured by
`walk_printsFullClosure` in the Gradle test run:

- 3 controllers (`ShellFormController`, `ShellPaginationController`,
  `HelloController`)
- 4 record DTOs in the example's own package (`BeachOption`,
  `ShellForm`, `ShellRow`, the inner `HelloController$HelloResponse`)
- 2 sibling-library types pulled from the pagination library
  jar via `ClasspathPaths.findClassFile` (which extracts jar
  entries to temp files)

Framework types (`ResponseEntity`, `PageRequest`, the Spring
Data `Repository` chain, etc.) are NOT in the closure. They
don't appear as DTO getter return types, and they aren't
supertypes of any walked type. The session 26
`URLClassLoader`-based filter (now session 28+) would have
been the defence-in-depth against a future consumer whose
DTO graph reintroduces a framework ref; the new mode-based
visitor is sufficient for the current example.

The session 25 README entry (the chronology bullet) says the
session 25 refactor produced a 175-file closure. That claim
was never verified end-to-end; the closest verified baseline
was the session 24 "176 -> 41" Attempt 2 figure, which was
on a different codebase state. The current 9-file number is
the first verified baseline for the per-mode visitor and
should be the regression target from here forward.

## What didn't change

- `SyntheticControllerClassEmitter` — unchanged. The emitter
  already drops fields, `<init>`, `<clinit>`, and the method
  bodies (re-emits `return null;` / `return;`). The BFS
  tightening doesn't require any emitter changes.
- `ConsumerClasspathScanner` — unchanged. The seed scan is
  correct (it finds the 3 controllers).
- `ClasspathPaths` — unchanged. The findClassFile filter is
  unchanged; it's still a classpath lookup, not a "is this type
  on the bundled fat jar" check (that's session 28).
- `SpringOpenApiBaseTask.groovy` — unchanged. It still calls
  `ConsumerClasspathScanner.scanForRestControllers(...)` then
  `ConsumerClosureWalker.walk(...)` then
  `SyntheticControllerClassEmitter.emit(...)` then forks the

## Test changes

`ConsumerClosureWalkerTest` gained two regression tests that
hand-roll fake class files via ASM and assert the per-mode
filtering rules directly:

- `dtoSkipsNonGetterMethods` — confirms that a plain POJO with a
  public `helper()` method that returns `test/Helper` does NOT
  have `test/Helper` in the walked refs when walked in `DTO`
  mode.
- `controllerSkipsNonMappingMethods` — confirms that a
  controller with a public `helper()` method that returns
  `String` does NOT have `java/lang/String` in the walked refs
  when walked in `CONTROLLER_SEED` mode.

The existing `walk_printsFullClosure` and
`scanFindsExactlyThreeControllers` tests still pass and are
re-purposed as the Session 27 baseline: the printed closure is
the expected 9-file set, the 3-controllers sanity test still
holds.

## Recommended next steps (session 28+)

1. **URLClassLoader filter in `ConsumerClosureWalker.walk(...)`**
   — the Session 24 outstanding recommendation and Session 26's
   promised next step. Build a `URLClassLoader` that mirrors
   the child JVM's `LaunchedClassLoader` by extracting the
   bundled fat jar to a temp dir and pointing at
   `BOOT-INF/lib/*.jar` + `BOOT-INF/classes/`. Use
   `findClass(fqcn)` per-query in the BFS enqueue check. This
   is now defence-in-depth — the mode filter already drops the
   framework types in the example consumer, but a consumer
   with a more complex DTO graph (e.g. a DTO that extends a
   Spring `@ResponseStatus` class) could re-introduce a
   framework ref.
2. **Investigate the `additionalProperties` error** (separate
   leaf; Springdoc → Jackson JSON pipeline issue; pre-existing;
   exposed by the earlier session 22/23 resolution).
3. **Composite-annotation support** in
   `SpringWebMappingAnnotations` — extend the visitor's
   mapping-annotation check to also accept user-defined
   annotations that meta-annotate one of the six Spring
   descriptors. This is a small ASM extension (a `ClassReader`
   walk on the annotation class to read its `@*Mapping`
   meta-annotation), but the use case (consumer-defined
   `@ArchipelagoEndpoint`) hasn't come up yet.
4. **Drop the `consumerControllerFqns` parameter** from
   `ConsumerClosureWalker.walk(...)`. The walker no longer uses
   it (the `modeByFqcn` map carries the role information per
   FQCN). Kept for this session for API compatibility; can be
   dropped once all callers are updated.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SpringWebMappingAnnotations.java` | 2026-08-29 19:30 | New. Holds the six internal-form descriptors for Spring's web mapping annotations. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ClassTypeRefs.java` | 2026-08-29 19:30 | Replaced `classTypeNames` and `classMethodSignatureAndSuperTypesOnly` with a stateful visitor + per-class `Mode` enum. New public API: `walk(File, Mode)`, `walk(InputStream, Mode)`. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ConsumerClosureWalker.java` | 2026-08-29 19:30 | Per-class `Mode` decided at BFS-enqueue time, recorded in `modeByFqcn`. First arrival wins. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java` | 2026-08-29 19:30 | Added `dtoSkipsNonGetterMethods` and `controllerSkipsNonMappingMethods` regression tests. Updated Javadoc to reference the Session 27 baseline (closure = 9 files for the pagination example). |
| `dev-log/openapi-static-gen/openapi-static-gen-session-27-pickup.md` | 2026-08-29 19:30 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-29 19:30 | One-line chronology entry for session 27. |

  child JVM. The walker now does the right thing internally.
- The Groovy `SpringOpenApiSyntheticClassTest.groovy` —
  unchanged. It tests the emitter, not the walker.

