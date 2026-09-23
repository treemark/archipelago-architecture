# OpenAPI static-gen — Session 29 pickup (regression fixes in `SyntheticClassEmitter`)

## Context

Session 28 left two latent bugs in `SyntheticClassEmitter` that the
session 28 unit tests didn't catch (all 12 cases used controllers
with one mapping method and DTOs with one constructor). The session
28 closure walk (`ConsumerClosureWalker.walk`,
`ClassTypeRefs.walk`) was correct end-to-end — the new test
`ConsumerClosureWalkerTest.walk_printsFullClosure` confirmed the
example consumer's 13-file closure was complete (3 controllers + 4
loose-class DTOs + 1 enum + 5 jar-extracted DTOs).

The newly generated OpenAPI spec for the pagination example
(`examples/seashell-island/spring-service/build/openapi/openapi.json`)
exposed the bugs as missing endpoints:

- `ShellFormController` had 7 mapping-annotated methods
  (`postSeashellForm`, `getSeashellFormById`, `putSeashellFormById`,
  `deleteSeashellFormById`, `postSeashellFormValidate`,
  `getSeashellFormMeta`, `getSeashellFormBeachTypeAhead`). Only
  the last (`type-ahead`) made it into the spec; the other 6 were
  dropped.
- `ShellPaginationController` had 1 mapping-annotated method
  (`postPage`). It did not make it into the spec at all.
- `HelloController` (bundled-base) was unaffected.

The session 28 `precomputeMappingMethods` only returned the **last**
mapping-annotated method of the source class, so the emitter's
`shouldEmitMethod` filter (a `Set<String>.contains(name:descriptor)`
membership check) dropped every earlier method. For
`ShellPaginationController` the source's last method was the
synthetic `lambda$postPage$0`, which has no mapping annotation, so
the set was empty and the controller's only endpoint was dropped.


## Diagnosis (two leaves)

### Leaf 1: `precomputeMappingMethods` `visitEnd` on the wrong visitor

`SyntheticClassEmitter.precomputeMappingMethods` carried per-method
state on the **ClassVisitor** (`currentName`, `currentDesc`,
`currentHasMapping`) and gated the set insertion on the
**ClassVisitor's own `visitEnd`** override. `ClassVisitor.visitEnd`
fires once, at class-end, when the fields still hold the identity
of the *last* `visitMethod` call. So the precomputed set ended up
with at most one entry (the last mapping-annotated method) and the
emitter dropped every earlier method.

The Javadoc on the method said "Pre-compute the set of declared
(name, descriptor) pairs whose method carries a Spring web
mapping annotation." — so the intent was clearly per-method, but
the implementation put the gate on the wrong visitor. The fix:
move `visitEnd` from the ClassVisitor to the MethodVisitor and
capture per-method state as `final` locals on the MethodVisitor.

This leaf alone would have fixed both `ShellFormController` and
`ShellPaginationController`. But unblocking them exposed the
second leaf.

### Leaf 2: `emitSynthetic` re-emits `<init>` for every declared constructor

`SyntheticClassEmitter.emitSynthetic`'s `visitMethod` had:

```java
if ("<init>".equals(name)) {
    // Drop the original constructor; re-emit a no-arg public <init>()V.
    return emitNoArgInit(cw);
}
```

`emitNoArgInit` always emits a no-arg `<init>()V`. For a class with
a single declared no-arg constructor (the case all session 28
tests covered) this is fine. For a Lombok-generated data class
like `com.archipelago.core.pagination.model.SortBy` — which has
both a no-arg `<init>()V` and a parameterised
`<init>(Ljava/lang/String;Z)V` — the synthetic ends up with two
identical no-arg `<init>()V` methods, and the JVM verifier rejects
the class file with:

```
java.lang.ClassFormatError: Duplicate method name "<init>" with
signature "()V" in class file com/archipelago/core/pagination/model/SortBy
```

The fix: gate the no-arg emit on a once-per-emit flag
(`noArgInitEmitted`); the first `<init>` visit emits the no-arg
constructor, every subsequent visit (no-arg or parameterised) is
silently dropped.

This bug pre-dated session 28, but the session 28 closure
walker's per-class `Mode` filter masked it. The session 24 BFS
walked the field types of all DTOs (not just getter return types),
which made the closure so large that `SortBy` was always in it,
but the corresponding synthetic had a different bug path that
hid this one. The session 28 BFS correctly reaches `SortBy` via
`PaginationRequest.getSortBys()`, but the broken controller
emitter dropped `postPage` first, so the child JVM never got
far enough to load `SortBy`'s synthetic and trip the
`ClassFormatError`.

## What changed

### `SyntheticClassEmitter.java` — two fixes in one file

1. `precomputeMappingMethods` (lines 355-415): moved the
   `visitEnd` override from the ClassVisitor to the
   MethodVisitor, captured `name` and `descriptor` as `final`
   locals in `visitMethod`, replaced the per-method
   ClassVisitor fields with a `final boolean[] hasMapping`
   local. The MethodVisitor's `visitEnd` now fires once per
   method, so the precomputed set contains every
   mapping-annotated method (or none, if there are none).

2. `emitSynthetic` (lines 158-178, 201-225): added a
   `noArgInitEmitted` flag on the ClassVisitor. The first
   `<init>` visit emits the no-arg constructor; subsequent
   `<init>` visits (no-arg or parameterised) return `null`
   and are dropped. The synthetic now has exactly one
   `<init>` regardless of how many constructors the source
   declared.

### `SyntheticClassEmitterTest.java` — two new regression tests

1. `controller_emitsAllMappingMethods`: builds a controller
   with two `@GetMapping` methods (`getFirst`, `getSecond`,
   each returning a distinct response type), runs it through
   `SyntheticClassEmitter.emit(... CONTROLLER_SEED)`, and
   asserts both methods are in the synthetic with their
   `@GetMapping` annotations preserved. Under the broken
   `precomputeMappingMethods` this fails with
   `getFirst must be present, was: [<init>, getSecond]`.

2. `dto_emitsSingleNoArgInitWhenMultipleConstructors`:
   builds a DTO with a no-arg `<init>()V` and a
   parameterised `<init>(Ljava/lang/String;)V`
   (mirroring the shape of a Lombok-generated data class
   like `SortBy`), runs it through
   `SyntheticClassEmitter.emit(... DTO)`, and asserts the
   synthetic has exactly one no-arg `<init>` and no
   parameterised `<init>`. Under the broken
   `emitSynthetic` the synthetic had two no-arg `<init>`s
   and failed the JVM verifier.

Both tests pass after the fixes. The existing 12 tests continue
to pass. Test count is now 14 (`SyntheticClassEmitterTest`).

## Verification

`./gradlew :build-plugin:test --tests "com.archipelago.plugins.spring.SyntheticClassEmitterTest" --rerun-tasks` —
14/14 pass.

`./gradlew :build-plugin:test --tests "com.archipelago.plugins.spring.ConsumerClosureWalkerTest" --rerun-tasks` —
4/4 pass. Closure size unchanged (13 files). Closure composition
unchanged (3 controllers + 4 loose-class DTOs + 1 enum + 5
jar-extracted DTOs).

`./gradlew :examples:seashell-island:spring-service:generateOpenApi --rerun-tasks` —
succeeds. Pre-fix the spec had 2 paths (`/api/hello` and
`/api/seashell/form/type-ahead`); post-fix it has 7
consumer paths plus the bundled `/api/hello`:

```
[diag] post-build OpenAPI.paths.size() = 7
[diag]   path: /api/seashell/form
[diag]   path: /api/seashell/form/{id}      (GET + PUT + DELETE)
[diag]   path: /api/seashell/form/meta
[diag]   path: /api/seashell/form/type-ahead
[diag]   path: /api/seashell/form/validate
[diag]   path: /api/seashell/page
[diag]   path: /api/hello
```

Spec file size: 90 → 459 lines. The 5 jar-extracted DTOs
(`PaginationRequest`, `PaginationResponse`, `FormIntent`,
`FormDefinition`, `TypeAheadResponse`) are now loadable on the
child JVM's classpath, Springdoc can introspect the controller
methods' return types and parameters in full, and the schema

## Recommended next steps (session 30+)

1. **Drop the `consumerControllerFqns` parameter** from
   `ConsumerClosureWalker.walk(...)`. The walker no longer
   uses it (the `modeByFqcn` map carries the role info per
   FQCN). Parked from session 27 / 28; safe to drop now that
   the regression-fix session is over.
2. **`URLClassLoader` filter** in
   `ConsumerClosureWalker.walk(...)` — the session 24
   outstanding recommendation, parked from session 26. Now
   defence-in-depth, since the per-class `Mode` filter
   already drops the framework types in the example
   consumer. A consumer with a more complex DTO graph
   (e.g. a DTO that extends a Spring `@ResponseStatus`
   class) could re-introduce a framework ref.
3. **Clean up the jar-branch temp-file leak** in
   `ClasspathPaths.findClassFile` (lines 177-198 of
   `ClasspathPaths.java`). Every jar-resolved FQCN creates
   a new `File.createTempFile("openapi-consumer-class-",
   ".class")` and never deletes it. After one BFS run
   there are 5+ files in `/var/folders/.../T/`; they
   eventually get OS-reaped but pollute the closure
   printout and can mask new temp-file bugs. Add a
   shutdown hook or track them in a `List<File>` that the
   call site cleans up.
4. **Composite-annotation support** in
   `SpringWebMappingAnnotations` (parked from session 27
   / 28). For `@ArchipelagoEndpoint`-style user-defined
   annotations that meta-annotate `@GetMapping` etc.
5. **Add multi-method + multi-ctor cases to the
   `SyntheticClassEmitterTest` fixture library** at the
   top of the test file. The session 28 tests were
   single-method / single-ctor throughout, which is
   exactly the surface that hid both regressions in this
   session. Future additions should default to the more
   representative shapes.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SyntheticClassEmitter.java` | 2026-08-30 20:01 | Fix 1: moved `visitEnd` from `precomputeMappingMethods`'s ClassVisitor to its MethodVisitor; replaced per-method fields with `final` locals. Fix 2: added `noArgInitEmitted` flag in `emitSynthetic` so the no-arg `<init>` is emitted only on the first `<init>` visit; subsequent `<init>` visits (no-arg or parameterised) are silently dropped. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/SyntheticClassEmitterTest.java` | 2026-08-30 20:01 | Added `controller_emitsAllMappingMethods` (regression test for fix 1) and `dto_emitsSingleNoArgInitWhenMultipleConstructors` (regression test for fix 2). Added `buildControllerWithTwoMappingMethods` and `buildDtoWithTwoConstructors` fixture helpers. Test count: 12 → 14. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-29-pickup.md` | 2026-08-30 20:01 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-30 20:01 | One-line chronology entry for session 29. |
extraction for the form/pagination DTOs works end-to-end.
