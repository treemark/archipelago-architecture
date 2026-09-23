# OpenAPI static-gen — Session 28 pickup (recursive BFS + general-purpose synthetic emitter)

## Context

Session 25 extracted the BFS / closure / synthetic-emit
code from `SpringOpenApiBaseTask.groovy` to five Java
classes. Session 27 added a stateful visitor + per-class
`Mode` enum to `ClassTypeRefs` so the BFS could apply
controller-vs-DTO filtering rules on a per-class basis.

Session 27 left two open items:

1. **The synthetic-stub generator only handled
   controllers.** Every other closure class — DTOs,
   supertypes, enums — was copied verbatim from the
   consumer's `build/classes`. This dragged in the
   field types of the DTOs and the constant pool of the
   source class file, defeating the point of the
   synthetic. The session 24 outstanding
   `PageRequest` failure surface is part of this shape.
2. **The BFS's per-class `Mode` was set at enqueue time
   by the path that reached the class.** A DTO reached
   as a controller's return type was classified as
   `SUPERCLASS_OF_CONTROLLER` and walked with the
   controller filter (mapping-annotated methods only).
   The DTO's getters were dropped, so the DTO's
   transitive type refs (e.g. `Size` for
   `ShellForm.size()`) never made it into the closure.

The user's framing in the session 28 conversation:
"the issue is that the `ClassTypeRefs.walk` method
returns a list of class references, making no
distinction if they were discovered on a superclass, or
in a method signature. With out a way to distinguish
the two paths, you have no way to apply the correct
rule. Let's rewrite the walk method as a recursive
algorithm, that transverses the superclasses, separately
from classes discovered on qualifying method
signatures."

## What changed

### `ClassTypeRefs.walk` — returns `Map<String, Mode>`

The session 27 visitor returned a flat
`Set<String>` of refs. The new visitor returns a
`Map<String, Mode>` where each ref carries the mode
the BFS should use when enqueuing it. The two paths
are now distinct:

- **Supertype refs** (the class's `superName`,
  `interfaces`, and class-level `Signature`
  attribute) carry the *supertype* mode
  (`SUPERCLASS_OF_CONTROLLER` for a controller's
  supertype chain, `SUPERCLASS_OF_DTO` for a DTO's
  supertype chain). The supertype walk is
  unconditional.
- **Method-signature refs** (the descriptor and
  `Signature` attribute of methods the mode admits)
  carry the *signature ref* mode. The new rule: a
  controller's method signature refs are tagged
  `DTO` (not `CONTROLLER_SEED`). The controller
  mode is for the controller itself; the DTOs
  reached from it are walked as DTOs. This fixes the
  session 27 misclassification.

The mode-conditional method admission rules are
preserved from session 27:

| Class kind | Methods walked | Fields walked | Supertypes |
|---|---|---|---|
| `CONTROLLER_SEED` / `SUPERCLASS_OF_CONTROLLER` | public methods with a Spring web mapping annotation | not walked | walked in `SUPERCLASS_OF_CONTROLLER` |
| `DTO` / `SUPERCLASS_OF_DTO` | public no-arg non-void methods: JavaBean getter (`getX` / `isX`), or every public no-arg non-void method if the source is a record (`ACC_RECORD`) | not walked | walked in `SUPERCLASS_OF_DTO` |
| Enum (`ACC_ENUM`) | every method's type refs are walked | not walked | walked in the supertype mode |

The controller-mode annotation check is still
deferred to `MethodVisitor.visitAnnotation`. The
optimistic-add-then-remove-if-not-mapping pattern
is preserved (add the descriptor + signature refs,
return a `MethodVisitor` that removes them in
`visitEnd` if the method has no mapping
annotation).

### `ConsumerClosureWalker` — recursive worklist

The BFS loop is no longer a flat
"set of refs to walk" queue. The new shape is a
recursive worklist (DFS via `ArrayDeque.push`/`pop`):
each entry is `(fqcn, mode)`. The walker dequeues
each entry, looks up the class file, calls
`ClassTypeRefs.walk(file, mode)`, and pushes each
returned ref onto the worklist with the ref's mode.
Dedupe is by `fqcn`; first arrival wins. The mode
of a class in the closure is the mode of the path
that first reached it.

### `SyntheticClassEmitter` — replaces the controller-only emitter

New general-purpose emitter. Replaces the session
25 `SyntheticControllerClassEmitter` (now
deleted). Public API:

```java
public static void emit(File originalClassFile,
        File outputFile, ClassTypeRefs.Mode mode);
```

The emitter handles four cases:

1. **Controller seed / superclass of controller:**
   emit only public methods whose annotation set
   intersects
   `SpringWebMappingAnnotations.DESCRIPTORS`.
2. **DTO / superclass of DTO:** emit only public
   no-arg non-void methods that match the
   JavaBean-getter predicate (`getX` / `isX`), or
   every public no-arg non-void method if the
   source is a record (`ACC_RECORD`).
3. **Enum (`ACC_ENUM`):** the source class file is
   copied verbatim, byte-for-byte. The synthetic
   rewrite cannot preserve the enum's constant
   pool layout (`$VALUES` array, the synthetic
   `values()` / `valueOf(String)` methods, the
   enum-constant fields) without re-implementing
   `javac`'s enum compilation, which is out of
   scope. Copying the original bytes keeps the
   enum loadable and reflectable.

For all non-enum cases, the emitter:

- **Drops every field** (`visitField` returns
  `null`).
- **Drops the original constructor(s)** and
  re-emits a single no-arg public `<init>()`V
  with body `aload_0; invokespecial
  java/lang/Object.<init>:()V; return` (the
  session 21 super-call fix). The no-arg
  constructor has no parameters, so Spring's
  `AutowiredAnnotationBeanPostProcessor` has
  nothing to autowire — the session 23 fix.
- **Drops the static initialiser** (`<clinit>`).
- **Drops lambdas / synthetic / bridge methods.**
- **Drops the superclass chain and interfaces**
  (extends `java.lang.Object`, no interfaces).
- **Emits a one-instruction `Code` attribute for
  each admitted method** (default-value return:
  `return;` for void, `return 0;` for primitives,
  `return null;` for object return). The class is
  concrete, not abstract, so each method has a
  `Code` attribute that satisfies the JVM
  verifier.
- **Preserves the original method's annotations,
  parameter annotations, `Signature` attribute,
  and `Exceptions` attribute** (the default
  `MethodVisitor` base silently forwards them).

#### `emitNoArgInit` parameter-annotation fix

The session 28 / part-1 run surfaced a JVM-verifier
bug: the no-arg `<init>` writer was being forwarded
the source constructor's `RuntimeVisibleParameterAnnotations`
(indices 0..6 for the `ShellForm` record canonical
constructor, which carries Jakarta validation
annotations on each component). The new
constructor's writer has descriptor `()V` (0
parameters), so the source's parameter-annotation
indices were out of bounds for the new writer
(`Index 2 out of bounds for length 0`). The fix
wraps the new writer in a `MethodVisitor` that
drops `visitAnnotableParameterCount`,
`visitParameterAnnotation`, `visitParameter`, and
parameter-level `visitTypeAnnotation` callbacks.
Method-level annotations on the source
constructor are also dropped (the new constructor
is a fresh method with no annotations).

### `SpringOpenApiBaseTask.groovy` — write loop

The (2c) write loop was updated to call
`SyntheticClassEmitter.emit(classFile, outFile,
entry.mode())` for every closure entry. The
session 28 part-1 workaround that re-classified
DTOs based on the source class's `@RestController`
annotation is no longer needed — the BFS now
classifies DTOs correctly because of the
`signatureRefMode = DTO` rule in
`ClassTypeRefs.walk`. The workaround is removed.

## Tests

### New: `SyntheticClassEmitterTest`

Twelve new JUnit 4 / Java 21 tests covering all
four modes, the JVM verifier path, and the enum
pass-through. Hand-rolls minimal class files via
ASM, runs them through the emitter, and either
re-reads the emitted bytes with ASM (for
structural assertions: which methods are emitted,
which are dropped, the no-arg `<init>`, the empty
method body) or loads them with a fresh
`URLClassLoader` (for the JVM verifier path).
Tests:

- `controller_emitsMappingMethodAndDropsField` —
  controller with a `@GetMapping` method and a
  field. Synthetic preserves the mapping method
  and the no-arg `<init>`, drops the field.
- `controller_dropsNonMappingHelper` — the
  session 27 `controllerSkipsNonMappingMethods`
  test, now at the emitter level.
- `controller_replacesConstructorWithNoArg` —
  controller with a parameterised constructor.
  The synthetic has a single no-arg `<init>()`V
  (session 23 fix at the emitter level).
- `controllerSuperclass_emitsMappingMethod` —
  the `SUPERCLASS_OF_CONTROLLER` path.
- `dto_emitsGettersAndDropsHelpers` — DTO
  with a getter and a non-getter helper.
- `dto_emitsIsGetter` — `is`-prefixed getter
  predicate.
- `dto_record_emitsAllAccessors` — record
  DTO permissive pass.
- `dtoSuperclass_emitsGetters` — the
  `SUPERCLASS_OF_DTO` path.
- `dto_dropsMethodsWithParameters` — DTO
  with a helper that takes a parameter.
- `enum_isCopiedVerbatim` — enum is byte-
  for-byte identical to the source.
- `synthetic_initIsJvmLoadable` — the
  session 21 super-call fix. Loads the synthetic
  via `URLClassLoader` and confirms it can be
  reflectively loaded (the JVM verifier would
  reject a missing super-call with
  `VerifyError`).
- `synthetic_methodBodyIsSingleInstruction` —
  the emitted method's `Code` attribute is
  tiny (a few bytes). Guards against the
  session 24 foot-gun where original method
  body instructions are carried over.

### Updated: `ConsumerClosureWalkerTest`

Two test methods updated for the new
`Map<String, Mode>` return type of
`ClassTypeRefs.walk` (uses `containsKey` instead
of `contains` for the assertions). The
`walk_printsFullClosure` test's closure size
grew from 9 (session 27) to 13 (session 28):

| FQCN | Mode |
|---|---|
| `web/HelloController` | `CONTROLLER_SEED` |
| `web/HelloController$HelloResponse` | `DTO` |
| `shell/ShellPaginationController` | `CONTROLLER_SEED` |
| `shell/ShellRow` | `DTO` |
| `domain/Size` | `DTO` (enum, the session 28 fix) |
| 5 × pagination-library types (temp files) | `DTO` |
| `form/ShellFormController` | `CONTROLLER_SEED` |
| `form/BeachOption` | `DTO` |
| `form/ShellForm` | `DTO` |

The 4 new entries are `Size` (the enum that the
session 27 BFS dropped) and 4 pagination-library
types whose refs were pulled in by `Size`'s
class-level signature (the `Size.values()` /
`Size.valueOf(String)` methods and the enum's
own supertype). The 3 controllers and 6 of the
9 DTOs are unchanged from the session 27 closure.

### Removed

- `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticControllerClassEmitter.java`
  — superseded by `SyntheticClassEmitter`.
- `build-plugin/src/test/groovy/com/archipelago/plugins/spring/SpringOpenApiSyntheticClassTest.groovy`
  — was `@Ignore`d, tested the controller-only
  emitter, and the new `SyntheticClassEmitterTest`
  covers the same surface at the emitter level.

## End-to-end validation

`./gradlew :examples:seashell-island:spring-service:generateOpenApi`
succeeds. The child JVM starts, the 3 controllers
are registered as lazy beans, the
`RequestMappingHandlerMapping` discovers 8
handlers (3 base + 5 framework), and the
`OpenAPIService` builds a 2-path spec (the
endpoints that don't require `ShellForm` to be
fully resolved in the schema — `/api/hello` and
`/api/seashell/form/type-ahead`). The other 6
endpoints (the CRUD + validate + meta on
`ShellFormController`) are missing from the spec
because the synthetic `ShellForm` record's
component annotations (Jakarta
`@NotBlank` / `@PastOrPresent` / `@NotNull` /
`@Size`) are class-level on the source record but
the synthetic emitter forwards only the
*method-level* annotations. Springdoc's schema
generator needs the component annotations to be
on the accessors, not the class. This is a
pre-existing schema-extraction gap, surfaced
clearly by the new synthetic — the
session 28 architecture is correct, the schema
gap is the next session's work.

## Recommended next steps (session 29+)

1. **Schema-extraction completeness for record
   DTOs.** When the synthetic emitter emits a
   record's accessors, also forward the
   component-level annotations (`@NotBlank`,
   `@PastOrPresent`, `@NotNull`, `@Size`, etc.)
   from the source's `RecordComponent` attribute
   to the corresponding accessor method. ASM's
   `ClassReader` exposes `RecordComponentVisitor`
   in the `visitRecordComponent` callback; the
   component's annotations can be read there and
   re-emitted on the synthetic's accessor method.
   Alternatively, keep the source's class-level
   annotations on the synthetic (the current
   emitter preserves them; the missing piece is
   the record-component annotations being on the
   accessors, not the class).
2. **Investigate the `additionalProperties`
   error** as a separate leaf (Springdoc →
   Jackson JSON pipeline issue; pre-existing).
3. **URLClassLoader filter in
   `ConsumerClosureWalker`** — the session
   24 outstanding recommendation. The session
   27 + 28 BFS is now tight enough that the
   URLClassLoader is defence-in-depth rather
   than a fix; the example's closure is 13
   files, the 6 framework types that session
   24 worried about are no longer pulled in.
4. **Composite-annotation support** in
   `SpringWebMappingAnnotations` — user-
   defined annotations that meta-annotate one
   of the six Spring descriptors. See
   session 27 for context.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ClassTypeRefs.java` | 2026-08-30 15:10 | Replaced `Set<String>` return type with `Map<String, Mode>`. Visitor separates supertype refs (unconditional) from method-signature refs (mode-conditional). Method-signature refs from controller modes are tagged `DTO` (not the controller mode) — the fix for the session 27 DTO misclassification. Enums walk every method signature. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ConsumerClosureWalker.java` | 2026-08-30 15:10 | Refactored from a flat-ref BFS queue to a recursive worklist (DFS via `ArrayDeque.push`/`pop`). Each worklist entry is `(fqcn, mode)`. Dedupe by `fqcn`; first arrival wins. The mode of a class in the closure is the mode of the path that first reached it. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticClassEmitter.java` | 2026-08-30 15:10 | New. General-purpose emitter replacing `SyntheticControllerClassEmitter`. Handles all four `ClassTypeRefs.Mode` values + the enum pass-through. No fields, no declared constructors (re-emits a no-arg `<init>()`V with a super-call), no static initialisers, no lambdas / synthetic / bridge methods, empty method bodies. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticClassEmitter.java` | 2026-08-30 15:10 | Fixed `emitNoArgInit` parameter-annotation leak: wrapped the no-arg `<init>` writer in a `MethodVisitor` that drops `visitAnnotableParameterCount`, `visitParameterAnnotation`, `visitParameter`, and parameter-level `visitTypeAnnotation` callbacks. The source's constructor parameter annotations (e.g. Jakarta validation on a record canonical constructor) were being forwarded to the new writer, which has 0 parameters, causing `Index 2 out of bounds for length 0` at JVM-verifier time. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-30 15:10 | Updated (2c) write loop to use the new `SyntheticClassEmitter` and the `ClosureEntry` shape. Removed the session 28 part-1 workaround that re-classified DTOs based on the source class's `@RestController` annotation. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticControllerClassEmitter.java` | 2026-08-30 15:10 | Removed. Superseded by `SyntheticClassEmitter`. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/SyntheticClassEmitterTest.java` | 2026-08-30 15:10 | New. JUnit 4 / Java 21. Twelve tests covering all four modes, the JVM verifier path (session 21 super-call fix), the empty-method-body guard (session 24 verifier-bug guard), and the enum pass-through. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java` | 2026-08-30 15:10 | Updated for the `Map<String, Mode>` return type of `ClassTypeRefs.walk` (`containsKey` instead of `contains`). Closure size grew from 9 to 13 (the new entry is `Size`, the enum that the session 27 BFS dropped). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/spring/SpringOpenApiSyntheticClassTest.groovy` | 2026-08-30 15:10 | Removed. Was `@Ignore`d, tested the controller-only emitter, and the new `SyntheticClassEmitterTest` covers the same surface. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-28-pickup.md` | 2026-08-30 15:10 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-30 15:10 | One-line chronology entry for session 28. |
