# OpenAPI static-gen — Session 17 pickup (consumer-class closure)

## Context

Session 16 (`dev-log/openapi-hello-base-approach.md` Session 16)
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
the consumer's `com.archipelago.pagination.example.web.HelloController`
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
 * `com.archipelago.pagination.example.web` that reference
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

Controller: `com.archipelago.pagination.example.web.HelloController`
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
`com.archipelago.pagination.example.stubbing`) do NOT
match the suffix filter and are no longer picked up by
the scan. The transitive closure still finds them if
any controller field references them (it doesn't, today,
but the closure would handle that case correctly).

For the pagination example, after the suffix filter is
applied, the scan finds **1** class: `com.archipelago.pagination.example.web.HelloController`.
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
./gradlew :examples:pagination:spring-service:generateOpenApiDocsStaticFromBase --no-daemon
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
already implements per dev-log/openapi-static-gen-poc-pickup.md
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
| `dev-log/openapi-static-gen-session-17-pickup.md` | 2026-08-17 17:22 | New file. Documents (1) the user's out-of-band fix (delete the openAPI-service's `HelloController`), (2) the root cause of all three Session 16 follow-on issues (over-broad `configurations.runtimeClasspath` on the child JVM), (3) the Session 17 plan: drop `consumerRuntimeClasspath` entirely; replace with a transitive-closure walk that produces only the controller + DTO + superclass `.class` files needed for OpenAPI generation; add a name-suffix scan filter; delete the system-property belt; teach `StubbingOpenApiApplication` a new `--controller-classes-dir` arg; delete the now-dead Session 16 code. |
