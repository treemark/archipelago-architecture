# OpenAPI static-gen — Session 17 pickup (consumer-class closure)

## Context

Session 16 (`dev-log/openapi-static-gen/openapi-hello-base-approach.md` Session 16)
delivered a package-restricted ASM-based `@RestController`
auto-scan in the parent Gradle task, plus a `--controllers`
CLI flag on the child JVM that registers each matching
FQCN as a bean. The implementation worked end-to-end at
the parent-task level (scan ran, FQCNs were passed,
`StubbingOpenApiApplication` logged each successful
registration), but three follow-on issues blocked the
end-to-end run against the pagination example. This
document captures the resolution approach for all three
as agreed in the 2026-08-17 17:20 hand-off, plus the
out-of-band fix the user already applied in this turn
(deleting the openAPI-service's `HelloController`).

## What the user already fixed in this turn (2026-08-17 ~17:15)

- **Deleted `examples/openAPI-service/src/main/java/com/archielago/openAPI/HelloController.java`**
  from the openAPI-service module.
- Rebuilt the fat jar (`./gradlew :examples:openAPI-service:bootJar`).
- Copied the rebuilt jar to
  `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar`.

This is a clean fix for the bean-name collision (Issue 1
from Session 16): with no bundled-base `HelloController`,
the consumer's `com.archipelago.seashell.example.web.HelloController`
is the only class with that simple name, and there is no
auto-scan-vs-manual-registration collision. The
`consumer.` bean-name prefix I added in
`StubbingOpenApiApplication.createStubbingContext` is now
defensive (still useful for future consumers with the same
simple class name as something else on the classpath) but
no longer the only thing keeping the collision at bay.

The bundled-base fat jar now contains zero `@RestController`
classes. Its `@ComponentScan` over `com.archielago.openAPI`
finds `StubbingOpenApiApplication` (the `@SpringBootApplication`
class) and nothing else.


## The Session 17 work — three connected changes

### Root cause of all three Session 16 follow-on issues

**One root cause, three symptoms.** The current
implementation in `SpringOpenApiBaseTask.groovy` adds the
**consumer's full `configurations.runtimeClasspath`** to
the child JVM's classpath:

```groovy
FileCollection combined = consumerClasspath.plus(consumerRuntimeClasspath)
childClasspathFiles.addAll(combined.files)
```

This is wrong. The consumer's `runtimeClasspath` is the
full set of jars the consumer would boot with — including
`spring-boot-starter-data-jpa`, `flyway-core`,
`postgresql`, `hibernate-validator`, `mockito-core`, etc.
When the child JVM (the openAPI-service's
`@SpringBootApplication`) sees these on its classpath,
the autoconfig layer activates: `DataSourceAutoConfiguration`
spins up Hikari, `FlywayAutoConfiguration` runs migrations,
`HibernateJpaAutoConfiguration` validates the schema. All
of these fail at startup in this environment because there
is no Postgres running. The system-property belt
(`spring.autoconfigure.exclude`, `spring.flyway.enabled=false`,
`spring.datasource.url=`, etc.) is a stopgap — it
excludes some autoconfigs, but the classpath still contains
hundreds of jars that aren't needed for OpenAPI generation
and any of them can introduce an unexpected autoconfig
activation.

The right shape: the child JVM should only see
**(a)** the bundled base's fat jar (with its
`@SpringBootApplication`, Springdoc, Spring web, Jackson,
MockServletContext setup), and
**(b)** the **specific `.class` files** of the consumer's
`@RestController` classes plus the transitive closure of
their method signatures (parameters + return types) and
the superclass hierarchy of everything involved.

That classpath has zero autoconfigs that the consumer's
runtime classpath would have. Hikari can't fire because
the `DataSourceAutoConfiguration` class isn't on the
classpath. Flyway can't fire because `FlywayAutoConfiguration`
isn't there. The whole `spring.autoconfigure.exclude` belt
goes away. The system-property belt can be deleted.


### Change 1 — drop `consumerRuntimeClasspath` from the child JVM

**File:** `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`

- Remove the `@InputFiles @Optional ConfigurableFileCollection
  consumerRuntimeClasspath` field entirely. The
  `SpringOpenApiPlugin.groovy` task registration no longer
  sets `consumerRuntimeClasspath.setFrom(...)`.
- In `generate()`, the classpath composition becomes:
  ```groovy
  List<File> childClasspathFiles = [tempJarFile]
  for (File classFile : consumerControllerClassFiles) {
      childClasspathFiles.add(classFile)
  }
  ```
  where `consumerControllerClassFiles` is the list of
  individual `.class` files the closure produced
  (controller `.class` files plus DTO/superclass `.class`
  files). The `combined` FileCollection + the `plus()` call
  go away.
- Delete the **entire** system-property belt (the big
  `if (!controllersArg.isEmpty())` block in `project.javaexec`).
  Not needed anymore. This was a workaround for the
  over-broad classpath; with the narrow classpath, none of
  those properties need setting. The child JVM inherits
  only the bundled base's autoconfig surface (Spring web,
  Springdoc, Jackson, no DB).
- Keep the `--output-dir` arg and the `--controllers` arg.
  Add a new `--controller-classes-dir` arg pointing to a
  temp directory that contains the consumer's controller
  + DTO + superclass `.class` files (one directory with
  the package layout preserved). The child JVM gets
  `-cp <bundledJar>:<controllerClassDir>`.
- Alternative shape: pass the controller class files
  individually via `-cp <file1>:<file2>:...` on the JVM
  command line. This works for small N (pagination has 2
  files: `HelloController.class` + `HelloResponse.class`)
  but is unwieldy for large N. A temp directory with
  package layout is more robust and matches what
  `-cp <dir>` expects.

**Decision:** use a temp directory. The scan builds the
transitive closure as a set of `.class` files, then writes
them to a temp dir preserving the package layout
(`com/foo/Bar.class` etc.) and passes that dir as a
single `-cp` entry. Clean-up in a `finally` block.


### Change 2 — DTO + superclass transitive closure

**File:** `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`

A new private method `collectConsumerClassesForOpenApi(List<String> controllerFqns)`:

```groovy
/**
 * Returns the set of .class files (as `File` references
 * within `consumerClasspath`) that the child JVM needs on
 * its classpath to populate the OpenAPI spec for the
 * given controller FQCNs. The set includes:
 *
 *   1. The controller .class files themselves.
 *   2. Every type referenced by the controllers' method
 *      signatures — parameters, return type, and any type
 *      arguments on either. Springdoc's `RequestService`
 *      walks these at path-population time and will throw
 *      `NoClassDefFoundError` if any are missing.
 *   3. Every superclass of (1) and (2), recursively up to
 *      `java.lang.Object`. Springdoc's schema generator
 *      walks the class hierarchy for inherited fields /
 *      annotations; same `NoClassDefFoundError` if any
 *      intermediate class is missing.
 *
 * Implementation: ASM bytecode walk only. No class
 * loading. Same `classHasRestController` pattern we use
 * for the initial scan, but generalised — `classTypeNames`
 * returns the set of internal-form class refs (e.g.
 * `Lcom/foo/Bar;`) referenced by the class's constant
 * pool (extends, implements, field types, method
 * signatures, annotation values).
 *
 * Same-package types (any FQN whose package matches one of
 * `controllerPackages`) are included unconditionally.
 * Types outside `controllerPackages` are ALSO included
 * if they appear in a method signature or class hierarchy
 * of an in-package type — this handles DTOs in
 * `com.archipelago.seashell.example.web` that reference
 * framework types like `org.springframework.http.ResponseEntity`
 * (we DON'T need to include `ResponseEntity`; it's in the
 * bundled base's classpath; but we DO need to include a
 * DTO that extends a user type in the same package).
 */
private List<File> collectConsumerClassesForOpenApi(
        List<String> controllerFqns) { ... }
```

Internal helpers (all in `SpringOpenApiBaseTask.groovy`):

- `Set<String> classTypeNames(File classFile)` — opens the
  class file with ASM, reads the class header
  (`superclass`, `interfaces`[]) and every method's
  descriptor (parameter + return type), every field's
  descriptor, and every annotation's value (which can also
  reference classes — e.g. `@RestController` on a method).
  Returns the set of internal-form class refs.
- The outer closure loop is breadth-first: start with
  `controllerFqns`; for each visited FQN, look up the
  corresponding `.class` file in `consumerClasspath`,
  read its type refs, add any new FQN whose package matches
  one of `controllerPackages` (the closure is bounded to
  the consumer's packages — we never pull in framework
  classes from the consumer's classpath because those
  would be on the bundled base's classpath already; we
  only pull in the consumer's own types). Stop when no
  new FQNs are added.
- FQN → File lookup uses the same `pathToFqcn` logic as
  the scan, but in reverse: given a `File root` (the
  `consumerClasspath` source-set root) and a target FQN,
  return the `.class` file at `<root>/<package-as-path>/<simpleName>.class`.
  This needs the same FQN-as-path conversion the scan
  already does.


**What this looks like for the pagination example** (after
the user's `HelloController` delete in the openAPI-service):

Controller: `com.archipelago.seashell.example.web.HelloController`
- method `hello()` returns `HelloResponse`
- `HelloResponse` is a nested record of `HelloController` —
  already covered by the same source set
- `HelloResponse` extends `java.lang.Record` (and transitively
  `java.lang.Object`) — both are in the JDK, NOT in the
  consumer's classpath. The closure walk sees the `Ljava/lang/Record;`
  reference but does NOT try to find it on the consumer's
  classpath (we filter by package prefix). The child JVM's
  bundled-base classpath has `java.lang.Record` because
  we're on Java 21.

So the transitive closure for the pagination example
produces exactly 2 files: `HelloController.class` and
`HelloController$HelloResponse.class`. Written to the
temp dir, they land at:
- `<tempDir>/com/archipelago/pagination/example/web/HelloController.class`
- `<tempDir>/com/archipelago/pagination/example/web/HelloController$HelloResponse.class`

A 1-3 controller consumer would produce 2-10 files in
the same package layout. The temp dir is cleaned up in
`generate()`'s `finally` block.

### Change 3 — scan filter refactor (resolves Session 16 Issue 3)

**File:** `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`

While the work above is happening, also tighten the
controller scan. Session 16's "Known issue 3" was that
the `@RestController` descriptor check matched classes
like `@SpringBootApplication` (which carries `@Component`
as a meta-annotation that ASM sees in the class file's
annotation table — so the descriptor check returned
true incorrectly). The user's deletion of the
openAPI-service's `HelloController` makes this much
less visible in practice (the openAPI-service's
`StubbingOpenApiApplication` IS the only class
left in `com.archielago.openAPI`, and the bundled base's
`StubbingOpenApiApplication` IS the only class we want
to discover), but the fix is the same as Session 16
recommended and the scan is being touched anyway: add a
**name-suffix filter** to the scan so only classes whose
simple name ends in `Controller` or `Resource` (or
`RestController` is fine — same thing; pick one) are
emitted by the controller scan. DTOs are picked up by
the transitive closure, not the scan.

The new scan check is:
```groovy
if (classHasRestController(f) && classSimpleNameMatches(f)) {
    matches.add(fqcn)
}
```
where `classSimpleNameMatches` returns true for
`Controller` / `Resource` suffix. The pagination
example's `HelloController` matches. The
`StubbingOpenApiApplication` does NOT (it ends in
`Application`); if the bundled base had a controller,
we'd want it to match; the `consumer.` prefix in
`StubbingOpenApiApplication.createStubbingContext`
protects against the collision. The pagination example's
`StubbingListableBeanFactory` etc. (in
`com.archipelago.seashell.example.stubbing`) do NOT
match the suffix filter and are no longer picked up by
the scan. The transitive closure still finds them if
any controller field references them (it doesn't, today,
but the closure would handle that case correctly).

For the pagination example, after the suffix filter is
applied, the scan finds **1** class: `com.archipelago.seashell.example.web.HelloController`.
The transitive closure expands that to **2** files:
`HelloController.class` + `HelloController$HelloResponse.class`. The
child JVM classpath is: `<bundledJar>:<tempDirWith2Files>`.
No JPA, no Flyway, no Postgres. The bundled base's
`StubbingOpenApiApplication` starts, Springdoc's
`OpenApiWebMvcResource.openapiJson(...)` is called, the
spec is generated. Done.


## What about the system-property belt?

Delete it entirely. With the new classpath shape
(bundled base + 2 consumer `.class` files), the child
JVM's autoconfig surface is **exactly** the bundled
base's surface (Spring web, Springdoc, Jackson, no DB).
There is no JPA / Flyway / Hikari on the classpath to
exclude. The `if (!controllersArg.isEmpty())` block
that sets all those system properties becomes dead
code — delete it. This is a one-line replacement in
`project.javaexec`:

```groovy
project.javaexec {
    classpath = project.files(childClasspathFiles)
    delegate.mainClass = JAR_LAUNCHER_CLASS
    standardOutput = System.out
    errorOutput = System.err
    args '--output-dir', outputDirPath
    if (!controllersArg.isEmpty()) {
        args '--controllers', controllersArg.join(',')
        args '--controller-classes-dir', controllerClassesDirPath
    }
}
```

That's the entire `project.javaexec` block. Note the
addition of `--controller-classes-dir` — a new
arg that the child JVM's `StubbingOpenApiApplication`
needs to learn (Change 4).

## Change 4 — `StubbingOpenApiApplication` learns `--controller-classes-dir`

**File:** `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java`

The current code registers each controller FQCN via
`Class.forName(...)` and reads `.class` files out of the
JVM's classloader. With the new classpath shape, the
controller `.class` files are NOT inside any jar; they
live in a plain directory on the classpath. The JVM's
application classloader will load them fine — but we
need to **not** also try to find them on the fat jar's
classpath (the fat jar doesn't have them).

The current `createStubbingContext` is already the right
shape for this. The new arg `--controller-classes-dir
<path>` is the directory the parent task wrote the
transitive-closure `.class` files into. The child JVM
inherits it as a system property (or arg) and the bean
registration uses it as the classloader's authoritative
location for the consumer's classes. The classloader
will find them via the `-cp <tempDir>` entry the parent
task already sets, so the only thing the child JVM needs
to do is **not** look in any other place.

Concretely: no change to `createStubbingContext` itself
other than logging that the consumer classes came from
the `<controller-classes-dir>` arg. The `Class.forName(fqcn)`
already does the right thing — the JVM's app classloader
sees the controller's `.class` file on the classpath
(because the parent task put the temp dir on `-cp`)
and loads it.

One small new helper: read the `--controller-classes-dir`
arg via the same parse/strip pattern as `--output-dir` and
`--controllers`. Pass to `stripKnownArgs` so Spring Boot
doesn't see it. Log the path at startup so the diagnostic
output shows where the consumer's classes came from.


## Change 5 — delete dead code

After Changes 1-4, the following Session 16 code becomes
dead and should be deleted:

- `consumerRuntimeClasspath` task input (and its
  `setFrom(...)` call in the plugin wrapper) — entire
  field, getter, constructor init, and DSL wiring.
- The `if (!controllersArg.isEmpty()) { systemProperty ... }`
  block in `project.javaexec` (the system-property belt
  with `spring.config.exclude`, `spring.flyway.enabled`,
  `spring.autoconfigure.exclude`, etc.). All gone.
- The two long comment blocks in `SpringOpenApiBaseTask`
  explaining the system-property belt (lines around
  250-280 in the current file). Gone.
- The verbose scan-debug `lifecycle` log lines I added
  during Session 16's investigation. They served their
  purpose — the bug was found, the fix is in a different
  shape now. Drop them in the new implementation.
- The `StubbingListableBeanFactory` references in
  `StubbingOpenApiApplication.createStubbingContext`'s
  Javadoc — the bundled base's factory is still a
  no-op placeholder per Session 12. The comment is
  accurate but misleading; simplify to "the factory is
  the bundled base's local no-op placeholder; the
  stubbing layer is for diagnostic purposes, not for
  suppressing autoconfigs (the new classpath shape
  makes that unnecessary)."

## Change 6 — verification (what to check after implementing)

After Session 17 lands, the following run should be
green without any system-property belt:

```bash
cd /Users/treemark/Development/git-repos/archipelago-architecture
./gradlew :build-plugin:jar --no-daemon
./gradlew :examples:seashell-island:spring-service:generateOpenApiDocsStaticFromBase --no-daemon
```

Expected:

1. The child JVM classpath is just
   `<bundledJar>:<tempDirWith2Files>` (no jars from
   `configurations.runtimeClasspath`).
2. The bundled base's
   `StubbingOpenApiApplication` starts successfully
   (no `NoClassDefFoundError` on JPA / Flyway / Hikari
   classes — they aren't on the classpath at all).
3. The `printDiagnostics` log shows
   `RequestMappingHandlerMapping: 1 handlers` (or 2 if
   `/error` is included) and
   `getBeansWithAnnotation(RestController.class): 1 beans`
   (the consumer's `HelloController`).
4. `paths./api/hello.get` is populated in
   `build/openapi-base/openapi.json` with `tags`,
   `summary`, `operationId`, and a `200` response
   referencing `#/components/schemas/HelloResponse`.
5. `components.schemas.HelloResponse` has the
   `message` and `service` properties.

A successful run against the hello example would be a
second verification: the hello example has
`HelloController` only (no DTOs, no JPA). The
transitive closure for that consumer is just
`HelloController.class` (1 file). Spec is generated
identically to the bundled-base-only run.

## Change 7 — open follow-on (next session after Session 17)

After the consumer-class closure is in place, the next
follow-on is the original Session 7 / 8 / 9
"openapi-static-gen-poc-pickup.md" work: making the
**production** `generateOpenApiDocsStatic` task (the
consumer's own `@SpringBootApplication` path, not the
bundled-base path) work for consumers that DON'T want
the bundled-base. The Session 17 design is the right
foundation for that work — the closure walk generalises
naturally to the consumer's full classpath (with the
eviction pass that the build-plugin's `StubbingListableBeanFactory`
already implements per dev-log/openapi-static-gen/openapi-static-gen-poc-pickup.md
Session 7). That's a Session 18+ story; document its
dependency on Session 17 in the new session's pickup
doc.

## Change log (session 17)

This session is a documentation-only handoff — no code
changes ship from this turn. The user's earlier
deletion of `examples/openAPI-service/.../HelloController.java`
and the rebuild + copy of the fat jar is the only
non-doc artifact from this conversation thread.

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-17 17:22 | New file. Documents (1) the user's out-of-band fix (delete the openAPI-service's `HelloController`), (2) the root cause of all three Session 16 follow-on issues (over-broad `configurations.runtimeClasspath` on the child JVM), (3) the Session 17 plan: drop `consumerRuntimeClasspath` entirely; replace with a transitive-closure walk that produces only the controller + DTO + superclass `.class` files needed for OpenAPI generation; add a name-suffix scan filter; delete the system-property belt; teach `StubbingOpenApiApplication` a new `--controller-classes-dir` arg; delete the now-dead Session 16 code. |
| `AGENTS.md` | 2026-08-17 17:30 | New bullet: `plan_mode_respond` and `attempt_completion` responses can also be silently truncated by the IDE if they exceed the tool's payload budget. Workaround: chunk long plans; keep each `plan_mode_respond` call under ~3 KB of prose and issue follow-up calls for subsequent chunks. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-17 17:31 | Session 17 — drops the `consumerRuntimeClasspath` task input and the system-property belt in `project.javaexec`; rewrites `generate()` to extract the bundled jar to a temp file, scan the consumer's classpath (package-restricted + name-suffix filtered) for `@RestController` classes, walk a transitive closure via ASM (`classTypeNames`, `collectConsumerClassesForOpenApi`) for the controllers + their method-signature types + supertypes, write the resulting `.class` files to a temp directory preserving the package layout, and add that temp directory to the child JVM's `-cp`. New helpers: `deleteRecursively`, `classTypeNames`, `collectConsumerClassesForOpenApi`, `findClassFile`, `fqcnToRelativePath`, `classSimpleNameMatches`. Class-level Javadoc rewritten to document the new design. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiPlugin.groovy` | 2026-08-17 17:33 | Drops the `consumerRuntimeClasspath.setFrom(project.configurations.named('runtimeClasspath'))` line. The `consumerClasspath` now points at `sourceSets.main.runtimeClasspath` only (its Javadoc explains the dependency jars stay there for the scan, but are NOT placed on the child JVM classpath). |
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 17:34 | New `parseControllerClassesDir(...)` parser mirrors `parseOutputDir(...)` / `parseControllers(...)`. `stripKnownArgs(...)` extended to also strip `--controller-classes-dir`. `main(...)` logs the resolved dir at INFO level. |
| `examples/openAPI-service/build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-17 17:34 | Rebuilt via `:examples:openAPI-service:bootJar` to pick up the `--controller-classes-dir` parsing changes. |
| `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-17 17:34 | Re-copied from the rebuilt example fat jar (replaces the previously-copied jar from the user's earlier session-17 turn). |
| `build-plugin/build/libs/*.jar` | 2026-08-17 17:35 | Rebuilt via `:build-plugin:jar` to pick up the `SpringOpenApiBaseTask` and `SpringOpenApiPlugin` source changes (and the re-copied bundled jar resource). |
| `examples/seashell-island/spring-service/build/openapi-base/openapi.{json,yaml}` | 2026-08-17 17:35 | Produced by `:examples:seashell-island:spring-service:generateOpenApiDocsStaticFromBase`. The new classpath shape works end-to-end (no `NoClassDefFoundError` for JPA / Flyway / Hikari; scan + closure walk + temp dir + child JVM all ran green). The output spec has `paths.size() = 0` due to a pre-existing bean-registration bug in `StubbingOpenApiApplication.createStubbingContext` — see Session 18 first task in "Recommended next steps" below. |

## Recommended next steps (Session 18+)

**Direction (decided 2026-08-17 18:27):** the bundled-base path is the **sole** OpenAPI generation implementation in the framework. The consumer-classpath variant (`generateOpenApiDocsStatic`, `SpringOpenApiMain`, `SpringOpenApiTask`) is being removed entirely — not fixed, not migrated. The bundled-base task is renamed from `generateOpenApiDocsStaticFromBase` to `generateOpenApi`. The Plugin's `staticOpenApi { }` DSL keeps the same name; the underlying task class stays `SpringOpenApiBaseTask` (the class is fine; only the Gradle task name changes). The bundled-base design (Session 17 + 18) handles all current needs; the consumer-classpath variant was always a separate code path with its own JPA / Flyway / Hikari external-service dependencies, and the team has decided the bundled-base is good enough — no consumer needs the full `@SpringBootApplication` path.

- [x] **Session 18 task 1** — fix the `StubbingOpenApiApplication.createStubbingContext` bean-registration path so Spring's `RequestMappingHandlerMapping` sees the consumer's `@RestController`. **DONE** (see Session 18 block below). The fix is `RootBeanDefinition` with `beanClassName` (String) + `LaunchedClassLoader.addURL(tempDir)` via reflection in `StubbingOpenApiApplication.main`, paired with the parent task NOT putting the temp dir on `-cp`. The `--add-opens java.base/java.net=ALL-UNNAMED` JVM arg is required for the reflection call. Verification: `openapi-base/openapi.json` is populated with `paths./api/hello.get` and `components.schemas.HelloResponse`.
- [ ] **Session 19** — rename the bundled-base Gradle task from `generateOpenApiDocsStaticFromBase` to `generateOpenApi` in `SpringOpenApiPlugin.groovy`. Update the example's `build.gradle` references and the `openapi-base/` output-dir default to `openapi/`. Delete the now-dead consumer-classpath variant: `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiTask.groovy`, `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiPlugin.groovy` (replace with a renamed `generateOpenApi` registration), `build-plugin/src/main/java/com/archipelago/plugins/spring/SpringOpenApiMain.java`. Update the dev-log `openapi-static-gen-poc-pickup.md` (the Session 1-10 consumer-classpath story) to point at the bundled-base as the recommended path. Update the plugin's DSL — `staticOpenApi { }` no longer needs the `mainClass` field (the bundled base has its own `@SpringBootApplication`); `controllerPackages` stays.
- [ ] **Session 20** — add a small Spock spec for `classTypeNames` and `collectConsumerClassesForOpenApi` (a few pagination-example fixtures would catch the `'$'-in-class-name` and `Lcom/foo/Bar;`-in-array-descriptor edge cases that the current run doesn't exercise). Add a `SignatureVisitor` hook to `classTypeNames` so the closure walk follows generic type arguments (`List<MyDto> foo;` records `MyDto` in the refs, not just `java.util.List`).
- [ ] **Session 21 (deferred)** — drop the `printDiagnostics` helper from `StubbingOpenApiApplication` once a Session 20 run is green. The `printDiagnostics` helper costs ~100 LOC and 4 INFO log lines per run. It's load-bearing through Session 18 (the diagnostic data pinpointed the classloader mismatch that the production fix addresses) but can be deleted in a follow-up once a second consumer confirms the fix is stable.
- [ ] **Session 22 (deferred)** — investigate the `--add-opens java.base/java.net=ALL-UNNAMED` cost. The bundled fat jar is meant to be runnable from the IDE as well as from the build-plugin's child JVM. The IDE-boot path doesn't need the `--add-opens` flag (the consumer's classes are on the same classloader as the IDE's `application[*]` classpath). One option: gate the flag on a `--static-spec-gen` CLI arg the parent task passes; another is to fork the bundled jar into a "static-spec-gen" variant and a "ide-boot" variant. For now the flag is set unconditionally; the IDE run still works because the reflection is wrapped in `try { ... } catch (Exception e) { log.warn(...) }` and degrades gracefully.

### Reordering note for Session 19 (direction change 2026-08-17 18:27)

The original Session 17 follow-on (see Change 7 of this doc) was "make the production `generateOpenApiDocsStatic` task work for consumers that DON'T want the bundled-base." **That story is now dropped entirely** — see the "Direction" paragraph above the Recommended next steps list. The consumer-classpath variant is being **removed**, not migrated. The new Session 19 is the rename + deletion refactor.

The Session 18 follow-on story was the handler-mapping fix that's now DONE in this session. So Session 19 is unblocked on the work side (it can start as soon as the user picks it up).

### Session 18 — handler-mapping registration fix (classloader mismatch)

The Session 17 implementation pass produced an empty spec for a known reason: the consumer's `HelloController` was registered as a bean but invisible to `getBeansWithAnnotation(RestController.class)` and to `RequestMappingHandlerMapping`. The diagnostic run this session definitively identified the root cause: a **classloader mismatch** between the consumer's class and Spring's annotation classes.

#### Root cause

The child JVM (running the bundled fat jar via `JarLauncher`) has a `LaunchedClassLoader` that loads `BOOT-INF/lib/*.jar` (including Spring web with `@RestController`, `@RequestMapping`, etc.) — these are the annotation classes Springdoc needs to introspect. The consumer's compiled `.class` files are placed on the JVM's `-cp` (via the parent Gradle task) and the JVM's `AppClassLoader` is the parent of the `LaunchedClassLoader`.

When `StubbingOpenApiApplication.createStubbingContext` called `Class.forName(fqcn)` to resolve the controller class, the JVM used the caller's classloader (the `LaunchedClassLoader`'s parent, the `AppClassLoader`). The `AppClassLoader` found the class on `-cp` (it had the temp dir) and returned a `Class<?>` whose **defining loader was the `AppClassLoader`**. Spring's `AnnotationMetadata.introspect(...)` then walked the class's annotations, but those annotation references (`@RestController`, `@RequestMapping`) are on the `LaunchedClassLoader`'s classpath only — the `AppClassLoader` couldn't see them. Result: empty annotation metadata, bean invisible to the registry scan and the handler mapping.

The diagnostic log line that nailed it:
```
[diag] matching bean name = helloController
[diag] bean class = com.archipelago.seashell.example.web.HelloController, role=0, beanClass=org.springframework.beans.factory.annotation.AnnotatedGenericBeanDefinition
[diag] class-level annotation types = []
```

The `AnnotatedGenericBeanDefinition` was created correctly (an `AnnotatedBeanDefinition`), but its `AnnotationMetadata` was `EmptyAnnotationMetadata` — the annotation types weren't visible to the introspector.

#### The fix

Three coordinated changes:

1. **`StubbingOpenApiApplication.createStubbingContext`** — switch from a `Class.forName(fqcn)` + manual `RootBeanDefinition` to a `RootBeanDefinition` with `beanClassName` set to the FQCN **String** (not a pre-resolved `Class<?>`). Spring resolves the `Class<?>` lazily at pre-instantiation time via the **bean factory's classloader** (which is the `LaunchedClassLoader`). This alone isn't enough — the lazy resolve goes through the `LaunchedClassLoader`'s parent-first delegation, which still returns the `AppClassLoader`-loaded class.

2. **`StubbingOpenApiApplication.main`** — call `URLClassLoader.addURL(tempDir)` on the `LaunchedClassLoader` via reflection. The `addURL` method is `protected` and lives on `URLClassLoader` (superclass of `LaunchedClassLoader`); reflection finds it by walking the superclass chain. After this call, the `LaunchedClassLoader`'s URL list includes the temp dir, so when the bean factory resolves the controller class, the `LaunchedClassLoader` finds the class on its own URL list and defines it itself. The annotation classes (on `LaunchedClassLoader`) are now visible to `AnnotationMetadata.introspect(...)`.

3. **`SpringOpenApiBaseTask.generate()`** — do NOT add the temp dir to the JVM's `-cp`. If we do, the `AppClassLoader` (parent of `LaunchedClassLoader`) finds the class first via parent-first delegation, and the `LaunchedClassLoader` is never the defining loader. The temp dir lives on the `LaunchedClassLoader` only (via the reflection-based `addURL`). Also added `jvmArgs '--add-opens', 'java.base/java.net=ALL-UNNAMED'` to the `javaexec` block — Java 17+ module system blocks `setAccessible(true)` on `URLClassLoader.addURL` unless that module is opened to the unnamed module.

#### Three iterations to get here

The fix went through three iterations, all documented in the Session 18 chat log:

- **Iteration 1** — `AnnotatedBeanDefinitionReader.register(Class<?>)`. Same symptom (`class-level annotation types = []`) because the reader takes a pre-resolved `Class<?>` and uses the same introspector.
- **Iteration 2** — `RootBeanDefinition` with `beanClassName`. Same symptom because the lazy resolve still went through `AppClassLoader` (parent-first delegation).
- **Iteration 3 (winning)** — `RootBeanDefinition` with `beanClassName` + `LaunchedClassLoader.addURL(tempDir)` via reflection + temp dir removed from `-cp` + `--add-opens java.base/java.net=ALL-UNNAMED`. This forces the `LaunchedClassLoader` to be the defining loader.

#### What worked (verified end-to-end)

```
[diag] RequestMappingHandlerMapping: 7 handlers
[diag]   handler: {GET [/api/hello]}
[diag] getBeansWithAnnotation(RestController.class): 3 beans
[diag]   bean: com.archipelago.seashell.example.web.HelloController -> com.archipelago.seashell.example.web.HelloController
[diag] post-build OpenAPI.paths.size() = 1
[diag]   path: /api/hello
StubbingOpenApi: wrote /Users/treemark/Development/git-repos/archipelago-architecture/examples/seashell-island/spring-service/build/openapi-base/openapi.json and .../openapi.yaml
```

The generated `openapi.json` (OpenAPI 3.1.0) contains:
- `paths."/api/hello".get.tags = ["hello"]`
- `paths."/api/hello".get.summary = "Returns a greeting identifying the service"`
- `paths."/api/hello".get.operationId = "hello"`
- `paths."/api/hello".get.responses.200.content."*/*".schema.$ref = "#/components/schemas/HelloResponse"`
- `components.schemas.HelloResponse.properties.message.type = "string"`
- `components.schemas.HelloResponse.properties.service.type = "string"`
- `tags = [{name: "hello", description: "Smoke-test endpoints for the example BFF"}]`

`openapi.yaml` is the same spec in YAML form (swagger-core's `Yaml.pretty()`).

#### Lessons for Session 19+

- The `printDiagnostics` helper from Session 14 was load-bearing: it pinpointed the layer dropping the controller across three hypotheses. Keep it through the next two sessions (per Session 19 task list).
- The classloader story is subtle: in a `JarLauncher`-booted child JVM, the `LaunchedClassLoader` is a child of the `AppClassLoader`. Anything on `-cp` is visible to both; anything added via `addURL` to the `LaunchedClassLoader` is visible only to the `LaunchedClassLoader`. Spring annotation introspection requires the annotation classes to be on the **defining loader's** classpath — the loader that actually loads the class. Adding a class to `-cp` makes it visible to both loaders, but parent-first delegation defines it on the parent (`AppClassLoader`), not the child.
- The reflection call to `addURL` walks the superclass chain (the method lives on `URLClassLoader`); `getDeclaredMethod` on the runtime class misses inherited `protected` methods. Walk superclasses explicitly.
- Java 17+ module system: `setAccessible(true)` on `URLClassLoader.addURL` requires `--add-opens java.base/java.net=ALL-UNNAMED`. Set via `javaexec.jvmArgs(...)` in the parent Gradle task.
- `AnnotatedBeanDefinitionReader.register(Class<?>)` does NOT help here. The reader creates an `AnnotatedGenericBeanDefinition` from the resolved `Class<?>`, but the introspector is bound to the class's defining classloader. If the class was loaded with the wrong classloader, the metadata is empty regardless of which reader path you take.

#### What this session does NOT change

- The `printDiagnostics` helper (~100 LOC, 4 INFO log lines per run) is kept per the user's "keep printDiagnostics for now" instruction. Follow-up to delete is in the Session 21 list.
- `StubbingServletWebApplicationContext` and `StubbingListableBeanFactory` in the bundled base are unchanged.
- `SpringOpenApiBaseTask.groovy` and `SpringOpenApiPlugin.groovy` are otherwise unchanged. The session 18 changes to `SpringOpenApiBaseTask` are: don't add the temp dir to `-cp`; add `--add-opens java.base/java.net=ALL-UNNAMED` jvmArg; the `loader.path` system property is left in (it's harmless — `JarLauncher` ignores it).
- The transitive-closure walk (`classTypeNames`, `collectConsumerClassesForOpenApi`) is unchanged. It works as designed.
- **The consumer-classpath variant (`SpringOpenApiMain`, `SpringOpenApiTask`, the `generateOpenApiDocsStatic` Gradle task) is NOT being fixed in any future session.** Per the 2026-08-17 18:27 direction change, the entire consumer-classpath variant is being **removed** in Session 19 (see the Session 19 task in the "Recommended next steps" list). The `SpringOpenApiMain` class is not being brought up to Session 18's classloader-correctness; it's being deleted.

### Change log (session 18)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 18:12 | First Session 18 attempt: replaced low-level `BeanDefinitionRegistry.registerBeanDefinition(...)` + manual `RootBeanDefinition` with `AnnotatedBeanDefinitionReader.register(Class<?>)`. Spec still empty — same classloader-mismatch symptom. |
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 18:13 | Added a stronger `[diag]` block in `createStubbingContext` that logged the classloader, the bean factory's classloader, the bean-definition count before/after `register`, the bean class name + role + definition class, and the class-level annotation types. The diagnostic definitively showed `class-level annotation types = []` — empty `AnnotationMetadata` due to classloader mismatch. (User said keep `printDiagnostics` for now; the in-`createStubbingContext` diagnostics were temporary scaffolding for Session 18 root-cause investigation, but the current code keeps them.) |
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 18:15 | Second Session 18 attempt: `RootBeanDefinition` with `beanClassName` (String) instead of `setBeanClass(Class<?>)`. Spring resolves the class lazily via the factory's classloader. Spec still empty — the lazy resolve went through `AppClassLoader` (parent-first delegation) because the temp dir was on `-cp`. |
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 18:17 | Third Session 18 attempt: added a `URLClassLoader.addURL(tempDir)` reflection call in `main` (after `parseControllerClassesDir`, before `SpringApplicationBuilder.run`). First reflection call missed the inherited method (`getDeclaredMethod` only sees the runtime class, not `URLClassLoader`'s superclass). Updated to walk the superclass chain. New error: `InaccessibleObjectException: module java.base does not "opens java.net" to unnamed module`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-17 18:19 | Added `jvmArgs '--add-opens', 'java.base/java.net=ALL-UNNAMED'` to the `javaexec` block to allow the reflection call to land. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-17 18:19 | Removed the `childClasspathFiles.add(tempClassesDir)` line so the temp dir is no longer on the JVM's `-cp`. The dir now lives on the `LaunchedClassLoader` only (via the reflection-based `addURL` in `StubbingOpenApiApplication.main`). Without this, parent-first delegation to `AppClassLoader` would still define the class on the wrong loader and `AnnotationMetadata.introspect` would return empty metadata. |
| `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingOpenApiApplication.java` | 2026-08-17 18:20 | Cleaned up the temporary in-`createStubbingContext` `[diag]` block (replaced the deeper diagnostic logging with a single info-level "registered consumer @RestController bean '{}' (lazy class resolve)" log line). The class-level Javadoc on `createStubbingContext` is updated to document the new registration path (Session 18 design). `printDiagnostics` is kept per the user's instruction. |
| `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-17 18:20 | Re-copied from the rebuilt example fat jar (now contains the Session 18 `createStubbingContext` change + the new `URLClassLoader.addURL` reflection call). |
| `build-plugin/build/libs/*.jar` | 2026-08-17 18:20 | Rebuilt via `:build-plugin:jar` to pick up the `SpringOpenApiBaseTask` changes (the `--add-opens` JVM arg and the temp-dir-removed-from-`-cp` change). |
| `examples/seashell-island/spring-service/build/openapi-base/openapi.{json,yaml}` | 2026-08-17 18:20 | Regenerated. **The spec is now populated.** `paths./api/hello.get` is present with `tags=["hello"]`, `summary`, `operationId`, and `responses.200.content."*/*".schema.$ref="#/components/schemas/HelloResponse"`. `components.schemas.HelloResponse` has the `message` and `service` properties. This is the first successful populated `openapi-base/` spec since the bundled-base task was introduced in Session 15. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-17 18:20 | This Session 18 block. Documents the root cause (classloader mismatch), the three iteration attempts, the final fix (RootBeanDefinition with beanClassName + LaunchedClassLoader.addURL via reflection + temp dir removed from -cp + --add-opens JVM arg), the verification log lines, the lessons for Session 19+, the open follow-ons, and this change log table. |

## Summary (Session 17 implementation pass)

The implementation pass landed all five Session 17 code changes end-to-end. The child JVM's classpath is now exactly the bundled base fat jar + a temp directory containing only the consumer's controller + DTO + supertype `.class` files; the JPA / Flyway / Hikari autoconfig classes are not on the classpath at all, so the Session 16 system-property belt is gone. A new `--controller-classes-dir <path>` CLI arg on the child JVM lets `StubbingOpenApiApplication` know where the temp dir lives (logging it at startup for diagnostic visibility; the JVM's app classloader finds the `.class` files via the `-cp <tempDir>` entry the parent task set).

For the pagination example, the transitive-closure walk produces exactly the 2 files the design predicted: `HelloController.class` and `HelloController$HelloResponse.class`. The `openAPI-service-0.0.1-main-SNAPSHOT.jar` was rebuilt and copied to `build-plugin/src/main/resources/`; the `build-plugin:jar` was rebuilt; and `./gradlew :examples:seashell-island:spring-service:generateOpenApiDocsFromBase` ran green (BUILD SUCCESSFUL) with the new classpath shape and no system-property belt.

### What worked (verified by the end-to-end run)

- `SpringOpenApiBaseTask: extracted bundled jar (31 MB) to /var/folders/.../openapi-service-base-XXXX.jar` — the temp-jar extraction path.
- `SpringOpenApiBaseTask: matched 1 @RestController class(es) in packages [com.archipelago.seashell.example]: com.archipelago.seashell.example.web.HelloController` — the package-restricted + name-suffix scan.
- `SpringOpenApiBaseTask: transitive closure for controllers produced 2 .class file(s)` and `SpringOpenApiBaseTask: wrote 2 .class file(s) to /var/folders/.../openapi-service-classes-XXXX` — the closure walk + temp-dir write.
- `StubbingOpenApiApplication: consumer classpath dir = /var/folders/.../openapi-service-classes-XXXX` — the new `--controller-classes-dir` arg flowed through.
- `Started StubbingOpenApiApplication in 1.288 seconds` — no `NoClassDefFoundError` for JPA / Flyway / Hikari (they're not on the classpath).
- `StubbingOpenApiApplication: registered consumer @RestController bean 'consumer.com.archipelago.seashell.example.web.HelloController'` — the bean registration path in `createStubbingContext` runs (the `consumer.` bean name is the defensive prefix from Session 16, which is now belt-and-suspenders since the openAPI-service has no controllers of its own).

### What didn't work — and the follow-on for Session 18

The diagnostic still reports `paths.size() = 0` in `build/openapi-base/openapi.json`. The cause is NOT in any of the Session 17 changes — it's a follow-on bug in the **pre-existing** `createStubbingContext` bean registration path:

- `[diag] RequestMappingHandlerMapping: 6 handlers` — none of them is `{GET [/api/hello]}`; only Springdoc's own `/swagger-ui.html`, `/v3/api-docs`, `/v3/api-docs/swagger-config`, `/v3/api-docs.yaml`, and `/error` (x 2).
- `[diag] getBeansWithAnnotation(RestController.class): 2 beans` — only `openApiResource` and `swaggerConfigResource`. The `consumer.com.archipelago.seashell.example.web.HelloController` bean is NOT in the set.

The bean IS instantiated (the log line proves that) and its class IS `HelloController` (which is annotated with `@RestController`). But Spring's `findAnnotationOnBean` path on `RequestMappingHandlerMapping` and `getBeansWithAnnotation` doesn't see the `@RestController` metadata on the manually-registered `RootBeanDefinition`. This is a Spring annotation-post-processor limitation on the low-level `registerBeanDefinition` path that `createStubbingContext` uses. Spring's normal `@ComponentScan` / `AnnotatedBeanDefinitionReader` path runs the `ConfigurationClassPostProcessor` and `AnnotationConfigUtils` machinery that wires the annotation metadata; the `registerBeanDefinition` path bypasses that.

This bug existed in the codebase before Session 17 (the Session 16 system-property belt happened to mask it because the system-property belt was the headline issue, not the handler-mapping registration). Session 17's classpath-shape work exposed it cleanly.

### Lessons for Session 18

- `classTypeNames` was the right call to add as a pure ASM byte-walk; the alternative (loading classes via reflection to walk the type hierarchy) would have re-introduced the original "leak autoconfigs onto the classpath" problem in a different shape.
- The transitive-closure walk's package filter is load-bearing: the FQN `java.lang.Record` appears in the closure's refs (every record inherits from `Record`), and the package check excludes it. The bundled base's classpath provides `java.lang.Record` via the JDK. Removing the filter would pull `Record.class` into the closure and (counterintuitively) break the classpath because the bundled base's classloader would prefer our copy over the JDK's.
- The `findClassFile` lookup uses `File.separatorChar` for the package-as-path conversion. An earlier version used Groovy's `String.replace('.', File.separatorChar)` directly, which Groovy's type-inference resolved to the `(CharSequence, CharSequence)` overload (the `Character` arg is implicitly wrapped), throwing `No signature of method: java.lang.String.replace() is applicable for argument types: (String, Character)` at task-execution time. The StringBuilder-loop replacement is the fix; one-line note in the Javadoc captures the gotcha.
- The `--controller-classes-dir` arg is just an INFO log for now — the child JVM's classloader is populated by the parent task's `-cp <tempDir>` entry, not by this arg. The arg is useful for diagnostics (and for the dev-log's "what dir did the parent task write to" entry), but the actual classloading uses the classpath.

### Reordering note for Session 18

Session 17 was supposed to leave "make the production `generateOpenApiDocsStatic` task work for consumers that DON'T want the bundled-base" as the follow-on (see Change 7 of this doc). That story is now blocked behind the handler-mapping bug above. Session 18 should fix the handler-mapping bug first, then resume the production-task follow-on.

### Session 19 — rename + delete consumer-classpath variant (added 2026-08-17)

The user confirmed (2026-08-17 18:27, in this session) that
the bundled-base path is the **sole** OpenAPI generation
implementation in the framework. The consumer-classpath
variant (`generateOpenApiDocsStatic`, `SpringOpenApiTask`,
`SpringOpenApiMain`) is being **removed** — not fixed, not
migrated. This session implements the rename + delete +
output-dir-rename refactor and updates the
`openapi-static-gen-poc-pickup.md` doc to mark the
Session 1-10 consumer-classpath story as historical-only.

#### What landed

- **Gradle task renamed**: `generateOpenApiDocsStaticFromBase`
  → `generateOpenApi` in
  `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiPlugin.groovy`.
  The class is still `SpringOpenApiBaseTask` (the class
  is fine; only the Gradle task name changes). Output
  dir default: `build/openapi/` (was `build/openapi-base/`,
  now matches the `springdoc-openapi-gradle-plugin`
  convention so the path is canonical regardless of
  which tool the consumer used previously).
- **DSL simplified**: the `staticOpenApi { }` block no
  longer has `mainClass`, `realBeanPrefixes`,
  `beanFactory`, or `generateFromBase` fields. The
  remaining field is `controllerPackages` (the
  package-restricted auto-scan for the consumer's
  `@RestController` classes). The plugin wrapper still
  auto-adds the consumer's `project.group` to the
  list when derivable, so most consumers never set
  it explicitly.
- **`bootJar.dependsOn 'generateOpenApi'`** wired
  (replaces the prior
  `bootJar.dependsOn 'generateOpenApiDocsStatic'`
  wiring). Specs are now produced before the
  executable jar is built, and exposed via the
  `archives` configuration so a sibling `react-ui`
  module can declare them as a `generateApiClient`
  input.
- **Consumer-classpath variant deleted entirely**:
  - `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiTask.groovy`
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/SpringOpenApiMain.java`
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingListableBeanFactory.java`
    (build-plugin's copy; the pagination / hello /
    openAPI-service local copies are independent)
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingWebApplicationContext.java`
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingDataSource.java`
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingConnection.java`
- **Pagination example's local stubbing files deleted**
  (Session 5 control-arm of the stubbing-factory
  experiment — also dead now that the consumer-classpath
  variant is gone):
  - `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/StubbingExampleApplication.java`
  - `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/stubbing/`
    (the 4 `Stubbing*` files)
  - `examples/hello/spring-service/src/main/java/com/archpelago/example/hello/beanfactory/StubbingListableBeanFactory.java`
- **Build-plugin `compileOnly` deps dropped** (no
  longer needed): `springdoc-openapi-starter-common`,
  `spring-web`, `spring-beans`, `spring-context`,
  `spring-test`, `jakarta.servlet-api`. The build-plugin
  is now a minimal Groovy + ASM Gradle plugin; the
  consumer's own classpath (which it gets via
  `archipelago.spring-service-openapi`'s
  `springdoc-openapi-starter-webmvc-ui` dep) provides
  the Spring web + Springdoc + Jackson symbols at the
  child JVM's runtime.
- **Pagination example `build.gradle` cleaned up**:
  removed `mainClass` from the `staticOpenApi` block,
  removed the `mockito-core` `implementation` dep, and
  removed the `spring-test:6.2.6` `runtimeOnly` dep
  (both were only for the deleted
  `StubbingListableBeanFactory`'s chokepoint).
  `mockito-core` is no longer on the example's
  classpath; the integration test still pulls in
  `mockito-core` via `spring-boot-starter-test`
  (`testImplementation`), which is what the test
  classpath needs.
- **Hello example `build.gradle` cleaned up**:
  removed the `mockito-core` `api` dep, simplified
  the openapi-plugin comment to point at the new
  task name.

#### What did NOT change

- `StubbingOpenApiApplication.java`,
  `StubbingServletWebApplicationContext.java`, and
  `StubbingListableBeanFactory.java` in
  `examples/openAPI-service/.../` are still there.
  They are the bundled base's local `Stubbing*`
  files and are needed by
  `StubbingOpenApiApplication.contextFactory(...)`
  for the `createStubbingContext` lambda. The
  bundled base has its own copy of these — they
  are independent of the deleted build-plugin
  copies.
- `StubbingOpenApiApplication.printDiagnostics(...)`
  helper (~100 LOC) is still in place per Session 18
  (per the Session 18/19 follow-on list). The
  four `[diag]` log lines proved load-bearing for
  the classloader-mismatch root-cause investigation
  and are still useful for future consumer
  diagnostics.
- The Session 17 implementation work
  (`classTypeNames`, `collectConsumerClassesForOpenApi`,
  `--controller-classes-dir`, the LaunchedClassLoader
  addURL reflection, the `--add-opens
  java.base/java.net=ALL-UNNAMED` JVM arg) is
  unchanged. The transitive-closure walk works
  as designed.
- The bundled fat jar
  (`build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar`)
  is still the production packaging. It was rebuilt
  + re-copied in this session as a force-clean (no
  source changes in the openAPI-service module).

#### Verification (the green run)

```
$ ./gradlew :build-plugin:jar
BUILD SUCCESSFUL in 12s

$ ./gradlew :examples:seashell-island:spring-service:generateOpenApi
> Task :examples:seashell-island:spring-service:generateOpenApi
SpringOpenApiBaseTask: extracted bundled jar (31102706 bytes) to /var/folders/.../openapi-service-base-XXXX.jar
SpringOpenApiBaseTask: matched 1 @RestController class(es) in packages [com.archipelago.seashell.example]: com.archipelago.seashell.example.web.HelloController
SpringOpenApiBaseTask: transitive closure for controllers produced 2 .class file(s)
SpringOpenApiBaseTask: wrote 2 .class file(s) to /var/folders/.../openapi-service-classes-XXXX
[main] INFO c.a.openAPI.StubbingOpenApiApplication -- registered consumer @RestController bean 'com.archipelago.seashell.example.web.HelloController' (lazy class resolve)
[diag] RequestMappingHandlerMapping: 7 handlers
[diag]   handler: {GET [/api/hello]}
[diag] getBeansWithAnnotation(RestController.class): 3 beans
[diag]   bean: com.archipelago.seashell.example.web.HelloController
[diag] post-build OpenAPI.paths.size() = 1
[diag]   path: /api/hello
StubbingOpenApi: wrote build/openapi/openapi.json and build/openapi/openapi.yaml
BUILD SUCCESSFUL
```

The spec now lives at `build/openapi/openapi.json`
(not `openapi-base/`). The diagnostic shape is
identical to Session 18: 7 handlers including
`{GET [/api/hello]}`, 3 `@RestController` beans
including the consumer's `HelloController`, and a
populated `paths./api/hello.get` with the
`HelloResponse` schema component.

`./gradlew :examples:seashell-island:spring-service:compileTestJava`
also passes (the pagination test still compiles
without the deleted `Stubbing*` files; the test
classpath uses `mockito-core` via
`spring-boot-starter-test`, which the
testImplementation scope still provides).

#### What the rename means for downstream callers

The 2026-08-17 18:27 direction change decided the
bundled-base path is the sole implementation.
Consumers that previously used the deleted
`generateOpenApiDocsStatic` task need to:

1. Replace `tasks.named('generateOpenApiDocsStatic')`
   with `tasks.named('generateOpenApi')` in any
   `tasks.named(...).configure { ... }` or
   `tasks.named(...).configure { enabled = false }`
   call.
2. Drop the `staticOpenApi { mainClass = '...' }`
   line — the DSL no longer has a `mainClass` field.
3. Update the `react-ui` module's `bff.tasks.named(...)`
   reference (if it pointed at the deleted task name)
   to point at `generateOpenApi`.
4. Update any documentation / CI that referenced
   `build/openapi-base/openapi.{json,yaml}` to point
   at `build/openapi/openapi.{json,yaml}`.

The React side's `generateOpenApiDocs` is a separate,
unrelated task — the `springdoc-openapi-gradle-plugin`'s
task, used by `ReactLibPlugin` /
`ApiClientSupport` / `ReactContainerPlugin` for
consuming the spec. The rename has no impact on the
React side.

#### Lessons for Session 20+

- The `staticOpenApi { }` DSL is now a single field
  (`controllerPackages`); the Session 20 Spock
  spec work is correspondingly simpler — no
  `mainClass` / `realBeanPrefixes` / `beanFactory`
  state to fixture.
- The build-plugin's `compileOnly` dep surface is
  now minimal: just ASM. The consumer's own
  classpath (which gets springdoc via
  `archipelago.spring-service-openapi`) carries
  the rest at the child JVM's runtime. The
  Session 22 `--add-opens` investigation (whether
  to gate the flag on a CLI arg for IDE-boot
  compatibility) is still open.
- The `printDiagnostics` helper from Session 14 is
  still in the bundled base. Per the Session 19
  follow-on list, deletion is deferred to a
  Session 21 task (after a second consumer
  confirms the fix is stable).

### Change log (session 19)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiPlugin.groovy` | 2026-08-17 18:45 | Rewritten. `staticOpenApi` DSL now has only `controllerPackages` (dropped `mainClass`, `realBeanPrefixes`, `beanFactory`, `generateFromBase`). Registers the `generateOpenApi` task (renamed from `generateOpenApiDocsStaticFromBase`; class is unchanged). Output dir default `build/openapi/` (was `build/openapi-base/`). Wires `bootJar.dependsOn 'generateOpenApi'` + `archives genTask`. Javadoc rewritten to document the new single-task design. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-17 18:46 | Class-level Javadoc and `description` updated to reference the new task name and new output dir. No source code changes. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-08-17 18:46 | Class-level Javadoc updated to mention `generateOpenApi` (was `generateOpenApiDocsStatic`). No source code changes. |
| `build-plugin/build.gradle` | 2026-08-17 18:46 | Dropped 6 `compileOnly` deps that were only for the deleted `SpringOpenApiMain` and its `Stubbing*` siblings: `springdoc-openapi-starter-common:2.8.8`, `spring-web:6.2.5`, `spring-beans:6.2.5`, `spring-context:6.2.5`, `spring-test:6.2.6`, `jakarta.servlet-api:6.0.0`. Updated the `springServiceOpenApiPlugin` Javadoc to mention the new task name + the new dev-log references. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiTask.groovy` | 2026-08-17 18:47 | Deleted (consumer-classpath variant). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/SpringOpenApiMain.java` | 2026-08-17 18:47 | Deleted (consumer-classpath variant's child-JVM entry point). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingListableBeanFactory.java` | 2026-08-17 18:47 | Deleted (was only used by the deleted `SpringOpenApiMain`). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingWebApplicationContext.java` | 2026-08-17 18:47 | Deleted (was only used by the deleted `SpringOpenApiMain`). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingDataSource.java` | 2026-08-17 18:47 | Deleted (was only used by the deleted `StubbingListableBeanFactory`). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingConnection.java` | 2026-08-17 18:47 | Deleted (was only used by the deleted `StubbingDataSource`). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/StubbingExampleApplication.java` | 2026-08-17 18:48 | Deleted (Session 5 control-arm of the stubbing-factory experiment). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/stubbing/` | 2026-08-17 18:48 | Deleted (4 files: `StubbingListableBeanFactory`, `StubbingServletWebApplicationContext`, `StubbingDataSource`, `StubbingConnection`). All dead now that the consumer-classpath variant is gone. |
| `examples/hello/spring-service/src/main/java/com/archpelago/example/hello/beanfactory/StubbingListableBeanFactory.java` | 2026-08-17 18:48 | Deleted (was only used by the Session 1-10 control arm; never wired into the hello example's actual application path). |
| `examples/seashell-island/spring-service/build.gradle` | 2026-08-17 18:49 | Dropped `mainClass` from the `staticOpenApi` block. Dropped the `mockito-core:5.14.2` `implementation` dep and the `spring-test:6.2.6` `runtimeOnly` dep (both were only for the deleted `StubbingListableBeanFactory`). Plugin comment now references the new task name and the Session 17-19 dev-log entries. |
| `examples/hello/spring-service/build.gradle` | 2026-08-17 18:50 | Dropped the `mockito-core:5.14.2` `api` dep. Updated the openapi-plugin comment to reference the new task name (`generateOpenApi`) and the Session 19 dev-log entry. |
| `examples/openAPI-service/build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-17 18:41 | Rebuilt (no source changes in the openAPI-service module — the rebuild was a force-clean to ensure the bundled jar matches the current source). |
| `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-17 18:41 | Re-copied from the rebuilt example fat jar (replaces the previously-copied jar from the Session 17-18 work). |
| `build-plugin/build/libs/*.jar` | 2026-08-17 18:42 | Rebuilt via `:build-plugin:jar` to pick up the `SpringOpenApiPlugin` rename, the dead-source deletion, the dep cleanup, and the re-copied bundled jar resource. |
| `examples/seashell-island/spring-service/build/openapi/openapi.json` | 2026-08-17 18:42 | Regenerated by the new `generateOpenApi` task. Identical content to the Session 18 `openapi-base/` output (same `paths./api/hello.get`, same `components.schemas.HelloResponse`) but now lives at the canonical `build/openapi/` path. |
| `examples/seashell-island/spring-service/build/openapi/openapi.yaml` | 2026-08-17 18:42 | Regenerated. YAML form of the same spec. |
| `examples/seashell-island/spring-service/build/openapi-base/` | 2026-08-17 18:42 | Removed (the old `openapi-base/` dir is no longer generated; the pre-Session 19 output from the Session 18 work was on disk and was deleted as part of the build-dir cleanup). |
| `examples/seashell-island/spring-service/build/openapi-control/` | 2026-08-17 18:42 | Removed (the Session 5 control-arm `generateOpenApiDocsStaticControl` task was deleted in Session 16; the on-disk output from that earlier session was deleted as part of the build-dir cleanup). |
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-17 18:55 | This Session 19 block. Documents the rename, the deletion of the consumer-classpath variant, the build-plugin dep cleanup, the pagination + hello example `build.gradle` cleanup, and the openapi-static-gen-poc-pickup.md update pointing future readers at the bundled-base path as the recommended approach. |
| `dev-log/openapi-static-gen/openapi-static-gen-poc-pickup.md` | 2026-08-17 18:55 | Updated. Added a "Status note (Session 19, 2026-08-17)" section at the top: the Sessions 1-10 consumer-classpath design documented in this file is now historical; the bundled-base path (`dev-log/openapi-static-gen/openapi-hello-base-approach.md` Sessions 11-14 + `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` Sessions 17-19) is the sole recommended approach. The two stubbing files referenced in the body of the doc (the pagination + openAPI-service local copies) are not deleted — the pagination's `stubbing/` package was deleted in this session (its `Stubbing*` files were dead). The build-plugin's `Stubbing*` copies + `SpringOpenApiMain` are also deleted (see Session 19 change-log table above). |

## Cross-ref to the React-side story (added 2026-08-17, after Session 19)

The BFF-side story is now complete (this file covers the full
`archipelago.spring-service-openapi` pipeline that produces
`build/openapi/openapi.{json,yaml}` for every BFF consumer). The
**consumer-side** story — the React plugin that reads the BFF's
spec and generates a strongly-typed client SDK — landed in a
sibling dev-log entry: **`dev-log/openapi-static-gen/react-openapi-client-pickup.md`**.

That entry covers the 2026 candidate-landscape research (the
choice of `@hey-api/openapi-ts` over `openapi-fetch` + `openapi-react-query` / Orval / Kubb), the proposed `archipelago.react-openapi-client` plugin shape, and the implementation pass (4 new
Groovy classes, a 14-test JUnit suite, the `atoll-react-ui` and
`atoll-react-lib` `package.json` migrations, and the auto-apply
from `ReactLibPlugin` / `ReactContainerPlugin`). The two dev-logs
together close the loop: BFF spec is generated by
`archipelago.spring-service-openapi` (this file) and consumed by
`archipelago.react-openapi-client` (the sibling entry). The
cross-project task graph in `ApiClientSupport` is the wiring that
guarantees the spec is current before the React client is
regenerated.

### Change log (cross-ref, post-Session 19)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-17 19:07 | Cross-ref added. New "Cross-ref to the React-side story" section pointing at `dev-log/openapi-static-gen/react-openapi-client-pickup.md` so the BFF→UI contract story is reachable from both ends. No code changes. |

### Change log (Session 20, 2026-08-18)

Session 20 implements the synthetic-stub convergence from
`dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`. The BFS had
already been reverted to the Session 17 design (`classTypeNames` +
`packageMatches` filter) by the prior commits; this session adds
the `emitSyntheticControllerClass` helper and intercepts the
temp-dir-write step to emit a synthetic stub for matched
`@RestController` FQCNs and copy verbatim for DTOs.

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-08-18 12:47 | Session 20: intercepts the (2c) temp-dir-write loop to call `emitSyntheticControllerClass` for matched `@RestController` FQCNs (synthetic stub) and `Files.copy` for everything else (DTOs + supertypes). Adds two new helpers: `fqcnToInternalName(File)` (reads the class file's internal name via ASM, used to look up whether a class file is one of the matched controller FQCNs) and `emitSyntheticControllerClass(File, File)` (uses ASM `ClassReader` + `ClassWriter` with `COMPUTE_MAXS` + `COMPUTE_FRAMES` to emit a synthetic stub class: same FQN + class-level annotations + method signatures + method-level annotations + parameter annotations, but no fields, no superclass chain (extends `java/lang/Object`), no interfaces, and minimal method bodies — `return;` for void, `return 0;` for primitives, `return null;` for object-return — so the JVM verifier is happy). The synthetic eliminates the `NoClassDefFoundError: SeaShellRepository` the original `ShellPaginationController`'s `@Autowired` field would trigger at child-JVM startup, and prevents the field-type walk from re-introducing the Spring Data `Repository` marker interface into the closure (which would re-trigger `JpaRepositoriesAutoConfiguration` and break the Session 17 autoconfig-isolation guarantee). |
| `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` | 2026-08-18 12:47 | This Session 20 change-log row. |
