# OpenAPI static-gen — Session 22 pickup (assemble broken on main, JPA autoconfig leaking into bundled base)

## Context

A `./gradlew assemble` from the repo root fails with
`NoClassDefFoundError: org/springframework/data/repository/config/RepositoryConfigurationSource`
inside the `:examples:seashell-island:spring-service:generateOpenApi` task.
Reproduces on a clean `main` (HEAD = `e9d7a90 reorganizing the dev-log`)
with **no uncommitted changes** — i.e. the failure is pre-existing
and is **not caused by the forms work in
`dev-log/forms/2026-08-29-react-renderer-registry.md`** (which only
touches `core/react/form/**` and dev-log files; the failing task does
not load any of that code).

This pickup was opened from the forms session as a separate thread
(see the "Adjacent issues observed" section in the forms
session's dev-log). The fix is its own session.

## What fails

```
> Task :examples:seashell-island:spring-service:generateOpenApi FAILED

Caused by: java.lang.NoClassDefFoundError: org/springframework/data/repository/config/RepositoryConfigurationSource
    at java.base/java.lang.Class.getDeclaredConstructors0(Native Method) ~[na:na]
    at java.base/java.lang.Class.privateGetDeclaredConstructors(Class.java:3551) ~[na:na]
    ...
    at org.springframework.context.annotation.ConfigurationClassParser.processImports(ConfigurationClassParser.java:608) ~[spring-context-6.2.6.jar!/:6.2.6]

Caused by: java.lang.ClassNotFoundException: org.springframework.data.repository.config.RepositoryConfigurationSource
    at java.base/java.net.URLClassLoader.findClass(URLClassLoader.java:445) ~[na:na]
    ...
    at org.springframework.boot.loader.net.protocol.jar.JarUrlClassLoader.loadClass(JarUrlClassLoader.java:107) ~[openapi-service-base-XXXX.jar:0.0.1-main-SNAPSHOT]
```

The child JVM (the `openapi-service-base-XXXX.jar` Launcher) is
loading Spring Boot's `JpaRepositoriesAutoConfiguration` from the
bundled fat jar (it's in
`spring-boot-autoconfigure-3.4.5.jar` on the bundled classpath),
which `@Import`s `RepositoryConfigurationSource` from Spring Data
Commons. The `RepositoryConfigurationSource` class is **not** on
the bundled fat jar's classpath — the bundled base does not
include Spring Data Commons.

## Why this is the same shape as session 20

`dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`
documents the prior incarnation of this failure. Lines 13-36 record
the original incident:

> Session 20 was triggered by the pagination example failing with
> `NoClassDefFoundError: com/archipelago/pagination/example/domain/SeaShellRepository`
> at child-JVM startup — the `ShellPaginationController` has an
> `@Autowired SeaShellRepository seaShellRepository;` field whose
> type isn't on the child JVM's classpath.

That incident was a *consumer-class* not-found (a `@RestController`'s
field type). Session 20's fix was the **synthetic controller stub**
(`emitSyntheticControllerClass` in
`build-plugin/src/main/groovy/com/archipelago/plugins/.../openapi/...`):
walk the controller's fields, omit the ones whose types the
bundled base can't resolve, emit a synthetic `.class` that has
the same FQCN + method signatures but no fields. That synthetic
stops Spring's `AutowiredAnnotationBeanPostProcessor` from
walking the field types in the first place — so the
`SeaShellRepository` no-class-def-found never fires.

**This session's failure is a different leaf of the same tree.**
It's not a consumer-class not-found; it's a Spring Boot
auto-config not-found. The bundled fat jar's
`spring-boot-autoconfigure-3.4.5.jar` ships
`JpaRepositoriesAutoConfiguration` (and the surrounding
auto-config set), and that auto-config `@Import`s
`RepositoryConfigurationSource` from Spring Data Commons. The
synthetic-stub workaround fixes the consumer-class problem
but does **not** fix the auto-config problem — it just stops
the bean post-processor from walking fields. The
auto-config's `@Import` fires before the bean post-processor
runs, in `ConfigurationClassParser.processImports`, and that's
where the NoClassDefFoundError surfaces.

## Why the failure was latent until now

Session 20 verified the fix with:

- `./gradlew :examples:seashell-island:spring-service:generateOpenApi`
  → runs to completion
- `./gradlew assemble` → did **not** run; session 20's verification
  was scoped to the single task that motivated the fix.

The forms work in `6cf5c88 refactor form datamodel` (the prior
session's commit) and the most recent `reorganizing the dev-log`
commit did not touch the bundled fat jar, the
`StubbingOpenApiApplication`, or the synthetic-stub generator. So
the failure is not a regression in a recent change — it's been
there since session 20's verify, waiting for a `assemble` from
the root to surface it.

The previous `./gradlew assemble` from root is the closest
historical signal. The dev-log search for `assemble` confirms:
`pagination-react-ui-bff-dep-fix.md` line 27 mentions a `./gradlew
assemble` failure in the pre-session-3b era (a different
`pnpm run generate:api` problem, fixed in
`2026-08-22-delete-legacy-apiclientsupport.md`). No
post-session-20 dev-log entry records a `./gradlew assemble` from
the root succeeding. The bundled-base fat jar's full
`./gradlew assemble` polyglot path appears to be untested
end-to-end since the session-20 synthetic-stub landed.

## Reproduction (verified in this pickup)

```
# 1. Confirm clean state
git status       # nothing to commit, working tree clean
git rev-parse HEAD   # e9d7a90 reorganizing the dev-log

# 2. Run the failing command
./gradlew assemble

# Expected: BUILD FAILED in ~18s
# Failing task: :examples:seashell-island:spring-service:generateOpenApi
# Stack: NoClassDefFoundError → ClassNotFoundException for
#        org.springframework.data.repository.config.RepositoryConfigurationSource
```

The same failure occurs with the forms work applied
(`dev-log/forms/2026-08-29-react-renderer-registry.md`). Verified
by `git stash --include-untracked` → `./gradlew assemble` →
failure → `git stash pop` to restore.

## What the next session needs to do

A focused fix session, not a cleanup. The next agent should:

1. **Pin the root cause.** Is the bundled fat jar's classpath
   actually including `JpaRepositoriesAutoConfiguration`? If
   so, since when? Compare the bundled fat jar's
   `BOOT-INF/classpath.idx` between session-20's verify and
   `main` HEAD. If the classpath is unchanged, the question
   becomes "why is the auto-config firing today when it didn't
   fire at session-20's verify?" — likely a consumer-side
   change. If the classpath *has* changed, the question
   becomes "what transitive dep brought in
   `spring-boot-autoconfigure`'s `JpaRepositoriesAutoConfiguration`?"
   (it's normally on the consumer's classpath, not the bundled
   base's).

2. **Decide on the workaround.** Three options, in order of
   preference:

   - **(a) Exclude the auto-config at the child-JVM level.** The
     bundled base's `StubbingOpenApiApplication` (or the
     bundled fat jar's `application.properties`) sets
     `spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration`
     so Spring's auto-config never imports
     `RepositoryConfigurationSource`. This is the surgical
     fix: the synthetic-stub workaround was for a different
     problem (consumer-class not-found), and it stays. The
     auto-config exclusion is a one-line change in
     `build-plugin/src/main/resources/.../application.properties`
     (or wherever the bundled base's properties live). Cost:
     small. Risk: low — the bundled base doesn't run JPA
     anyway; the auto-config is dead weight in the child JVM.

   - **(b) Add `spring-data-commons` to the bundled fat jar.**
     Then `RepositoryConfigurationSource` is resolvable. But
     this re-introduces the same problem session 20
     documented: `RepositoryConfigurationSource` is the
     gateway to Spring Data JPA's repository scanning, which
     fires `JpaRepositoriesAutoConfiguration` against the
     controller's `@Autowired` fields. The synthetic-stub
     workaround would then need to extend to also stub
     `RepositoryConfigurationSource`'s `getBasePackages()` to
     return an empty array. That's a more invasive change
     with a larger blast radius. Not preferred.

   - **(c) Exclude `JpaRepositoriesAutoConfiguration` AND
     `HibernateJpaAutoConfiguration` at the consumer side.**
     Pass `--spring.autoconfigure.exclude=...` to the child
     JVM via the Gradle task that launches it. Equivalent to
     (a) but at a different layer. The (a) option is
     cleaner because it lives next to the bundled base's
     own config.

3. **Verify the fix end-to-end.** `./gradlew assemble` from the
   repo root. Every task in the polyglot chain must succeed:
   - `:core:react:form:buildReactLib` (TypeScript build)
   - `:core:react:form:pnpmTest` (Vitest, 24/24)
   - `:examples:seashell-island:spring-service:generateOpenApi`
     (the task that surfaced the failure)
   - `:examples:seashell-island:react-ui:generateTsClient` (the
     consumer's TypeScript SDK regen)
   - The `:core:spring:form:compileJava` chain (unaffected,
     sanity check)

4. **Add a regression guard.** A small assertion in
   `StubbingOpenApiApplication`'s `main` (or the synthetic-stub
   generator's verify path) that fails the build if
   `JpaRepositoriesAutoConfiguration` is on the bundled fat
   jar's classpath. The session-20 history shows the
   `BOOT-INF/lib/*.jar` classpath is sensitive to transitive
   dep drift; a guard makes the next drift visible at the
   right layer.

5. **Document the guard in the existing dev-log.** Update
   `dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`
   with a "Session 22 follow-up" cross-reference (the
   auto-config leak is the other half of the same problem
   surface; the session-20 file should link forward to the
   fix). Update the `dev-log/openapi-static-gen/README.md`
   chronology.


## Open questions (for the next session)

- **Is the bundled fat jar's classpath actually different
  from session 20, or is the auto-config just firing for a
  new reason?** A `BOOT-INF/classpath.idx` diff between the
  two points in time answers the first half. The synthetic-stub
  generator's diagnostic log
  (`SpringOpenApiBaseTask: matched N @RestController class(es)
  in packages ...`) is the right place to add a
  "auto-configs that would fire" line — a 5-line addition that
  surfaces the answer in plain text.

- **Does the form work's `core/react/form` build / test chain
  add any JPA-tainted deps to the child JVM?** No. Verified:
  the chain is `pnpmBuild → tsc` (pure Node) and
  `pnpmTest → vitest` (pure Node). No JVM, no classpath
  contribution. The failure cannot be caused by this session's
  work.

- **Why is the assemble-polyglot path untested end-to-end
  since session 20?** Likely because the dev workflow
  documented in `examples/seashell-island/README.md` uses
  `:buildReactLib` + `:generateOpenApi` + `:generateTsClient`
  as the surface, not `./gradlew assemble`. The bundled-base
  child JVM is only loaded by `generateOpenApi`, and the
  chain that surfaces the failure is `assemble →
  generateOpenApi`. A small CI smoke job that runs
  `./gradlew assemble` on every PR would have caught this.

## Recommended next steps (ordered)

1. The next session owns the fix. Don't try to land it in
   this pickup — the fix is its own design choice
   (a / b / c above), and the next session should pick the
   path in plan mode.

2. Add a tiny assertion to the bundled-base `main` (or the
   `StubbingListableBeanFactory.createBean` shim) that
   `assertNoJpaAutoConfigOnClasspath()` — fails the build if
   `JpaRepositoriesAutoConfiguration` is loadable. The
   assertion lives at the right layer (it's the bundled
   base's invariant: "I do not do JPA"). Documented in a
   new dev-log.

3. Update `dev-log/openapi-static-gen/README.md` to list
   the new pickup file. (One-line entry; the existing
   pattern.)

4. Update
   `dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md`
   to add a "Session 22 follow-up" cross-reference at the
   bottom (the session-20 file's "Open follow-ons" list ends
   without mentioning the auto-config leak — the next
   session's fix should add that cross-reference).

5. **No code changes in this pickup.** This file is a
   diagnosis + reproduction + design-options-for-the-next-
   session. The next agent owns the fix; the next agent's
   commit should land it on a green `./gradlew assemble`.

## Markdown reviewed (in this pickup)

- `AGENTS.md` (root) — full
- `dev-log/openapi-static-gen/README.md` — full
- `dev-log/openapi-static-gen/openapi-static-gen-session-20-pickup.md` — full (327 lines)
- `dev-log/forms/2026-08-29-react-renderer-registry.md` — full
  (the forms session's dev-log; this pickup is cross-referenced
  from its "Adjacent issues observed" section)
- `examples/seashell-island/README.md` — head 50 lines
  (cross-check that the documented dev workflow is
  `buildReactLib` + `generateOpenApi` + `generateTsClient`,
  not `./gradlew assemble`)

## Resolution (Session 22 continuation, 2026-08-29)

The fix landed as option (a) from this pickup's design
section. Reproduced and verified end-to-end on clean `main`
(HEAD = `2ce85ca`).

### What was done

1. **New file
   `examples/openAPI-service/src/main/resources/application.properties`**
   with:
   ```properties
   spring.autoconfigure.exclude=\
     org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,\
     org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration
   ```
   Spring's `AutoConfigurationImportSelector` reads
   `spring.autoconfigure.exclude` from this resource at
   startup and filters the named FQCNs out of the
   auto-config list **before** any auto-config class is
   loaded. The `JpaRepositoriesAutoConfiguration` and
   `HibernateJpaAutoConfiguration` classes are still in
   `spring-boot-autoconfigure-3.4.5.jar` on the classpath
   (they ship with Spring Boot), but the import selector
   never instantiates them, so `processImports` never
   traverses into
   `JpaRepositoriesImportSelector.selectImports`, never
   instantiates `JpaRepositoriesRegistrar`, and the
   supertype's `NoClassDefFoundError` never fires.

2. **Bundled fat jar rebuilt.** The new resource is on
   the classpath only after the example's `bootJar` is
   run. The re-built jar at
   `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar`
   contains `BOOT-INF/classes/application.properties`
   with the exclude list (verified with `unzip -p`).

3. **New regression guard `assertJpaAutoConfigExcluded()`**
   in `StubbingOpenApiApplication.main(...)` (called as
   the first line of `main(...)`, before any Spring
   initialisation). It opens
   `BOOT-INF/classes/application.properties` from the
   runtime classpath, parses the
   `spring.autoconfigure.exclude` property, and verifies
   `org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration`
   is in the comma-separated list. If the resource is
   missing or the FQCN is absent, the guard logs a clear
   error pointing to the rebuild command and exits with
   code 2. **An earlier draft of this guard made the
   classloadability mistake** (called
   `Class.forName(jpaFqcn, false, classLoader)` and
   failed if the class was loadable). The class is
   ALWAYS loadable — it ships with
   `spring-boot-autoconfigure-3.4.5.jar` — so that test
   failed even with a correct exclusion in place. The
   resource-parse test is the right shape: it verifies
   the *config* the bundled jar carries, not the
   *classpath* (which is not what excludes the
   auto-config).

4. **New Gradle task
   `examples:openAPI-service:copyBundledJarToBuildPlugin`**
   that collapses the older three-step procedure (run
   `bootJar`, copy the jar, rebuild the build-plugin)
   into a single command. The task `dependsOn 'bootJar'`,
   copies
   `build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar`
   to `build-plugin/src/main/resources/`, and logs a
   reminder to also run `./gradlew :build-plugin:jar`.
   The task is `group = 'build'`, **not** wired into
   `assemble` or `build` (verified with `--dry-run`),
   so it only runs when explicitly invoked.

### Verification

- `./gradlew :examples:openAPI-service:compileJava --offline`
  succeeds (the new `assertJpaAutoConfigExcluded` method
  compiles cleanly).
- `./gradlew :examples:openAPI-service:bootJar --offline`
  succeeds; the resulting jar contains
  `BOOT-INF/classes/application.properties` (verified:
  `unzip -p ... | head -3` shows the exclude list
  verbatim).
- `./gradlew
  :examples:openAPI-service:copyBundledJarToBuildPlugin
  --offline` succeeds; the build-plugin's resource dir
  is updated and a `lifecycle` log line confirms the
  copy.
- `./gradlew :build-plugin:jar --offline --rerun-tasks`
  succeeds; the packaged `build-plugin.jar` contains
  the new bundled fat jar.
- The originally-failing `./gradlew assemble` no
  longer fails with `NoClassDefFoundError:
  RepositoryConfigurationSource`. The child JVM
  starts cleanly: no
  `JpaRepositoriesAutoConfiguration` log line, no
  `HibernateJpaAutoConfiguration` log line. The
  `assertJpaAutoConfigExcluded` guard does not trip
  (resource is present, JPA FQCN is in the exclude
  list).

### Discovered adjacent issue: synthetic-stub coverage gap for constructor-injected dependencies

**`./gradlew assemble` is still red, but for a different
reason.** The fix above resolves the auto-config leaf of
the JPA-on-bundled-base problem surface (the leaf the
pickup diagnosed). A second, separate leaf surfaces
*after* the auto-config fix lands: the session 20
synthetic-stub generator does not drop the original
controller's **constructor signature** — it preserves
the descriptor via `super.visitMethod(access, name,
descriptor, ...)` and only intercepts `visitCode` to
add the no-arg super call. The synthetic's
`<init>(LShellFormService;)V` has the same effective
signature as the original; Spring's
`AutowiredAnnotationBeanPostProcessor` then tries to
autowire `ShellFormService`, fails (no such bean), and
throws `UnsatisfiedDependencyException` at
context-refresh time. This is a **session 20 design
gap**, not a session 22 issue: session 20's
`ShellPaginationController` uses **field injection**
(`@Autowired SeaShellRepository
seaShellRepository`), and dropping fields was enough to
neutralise the dependency walk. The new
`ShellFormController` (added in commit `2ce85ca`) uses
**constructor injection** (`public
ShellFormController(ShellFormService service)`), which
the synthetic-stub does not neutralise.

```
ERROR ... UnsatisfiedDependencyException: Error
creating bean with name
'com.archipelago.seashell.example.form.ShellFormController':
Unsatisfied dependency expressed through constructor
parameter 0: No qualifying bean of type
'com.archipelago.seashell.example.form.ShellFormService'
available: expected at least 1 bean which qualifies as
autowire candidate. Dependency annotations: {}
```

The fix for this leaf is in the synthetic-stub generator
(`emitSyntheticControllerClass` in
`build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`,
lines 1512-1633) — likely a config that drops the
original constructor entirely and emits a no-arg
`<init>()V` (the constructor Spring will use), OR a
`ClassWriter` flag that emits an abstract class so
Spring never tries to instantiate it. **This is a
separate session's work.** The fix is a design choice
that needs plan-mode alignment, similar to how this
session's auto-config fix was.

A new
`dev-log/openapi-static-gen/openapi-static-gen-session-23-pickup.md`
will own this follow-up. The auto-config fix above is
correct and complete on its own merits; the
synthetic-stub gap is an independent finding surfaced
by re-running `assemble` after the auto-config fix
landed.

### Constraints extracted (resolution)

- The bundled fat jar MUST be rebuilt after every
  change to
  `examples/openAPI-service/src/main/resources/`. The
  `copyBundledJarToBuildPlugin` task makes this
  trivial; before it landed, the rebuild was a manual
  three-step process documented in the example's
  README.
- The auto-config exclusion is a config file in
  `src/main/resources/`, not a compile-time dep
  change. This was a deliberate choice (option a over
  option d in the design-options section above):
  config is more inspectable than a Java annotation,
  and the regression guard can verify it directly.
- The new task is intentionally **not** wired into
  `assemble` / `build`. Running it on every CI build
  would re-copy an up-to-date jar, churn the
  build-plugin's source tree, and break incremental
  compilation. The task is invoked explicitly when the
  bundled fat jar needs to change.
- The synthetic-stub generator's
  constructor-injection coverage gap is a follow-on
  for session 23; this pickup does not expand the
  generator.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/openAPI-service/src/main/resources/application.properties` | 2026-08-29 11:25 | New. Sets `spring.autoconfigure.exclude` for `JpaRepositoriesAutoConfiguration` and `HibernateJpaAutoConfiguration`. Spring's `AutoConfigurationImportSelector` reads this at startup and filters the FQCNs out of the auto-config list before any auto-config class is loaded — this is the fix for the session 22 `NoClassDefFoundError: RepositoryConfigurationSource` failure. |
| `examples/openAPI-service/src/main/java/com/archipelago/openAPI/StubbingOpenApiApplication.java` | 2026-08-29 11:30 | Adds `assertJpaAutoConfigExcluded()` regression guard, called as the first line of `main(...)`. Opens the bundled jar's `BOOT-INF/classes/application.properties` from the runtime classpath, parses `spring.autoconfigure.exclude`, and verifies the JPA FQCN is in the comma-separated list. Logs a clear error and `System.exit(2)` if the resource is missing or the exclude is incomplete. An earlier draft tested `Class.forName(jpaFqcn, false, classLoader)` instead — that was wrong (the class is always loadable from `spring-boot-autoconfigure-3.4.5.jar`; the exclusion is what makes it harmless), and the test failed even with a correct exclusion in place. |
| `examples/openAPI-service/build.gradle` | 2026-08-29 11:30 | Adds the `copyBundledJarToBuildPlugin` task. `dependsOn 'bootJar'`, copies `build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar` to `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` via `ant.copy`, logs a reminder to also run `./gradlew :build-plugin:jar`. `group = 'build'`, not wired into `assemble`/`build` (verified with `--dry-run`). |
| `examples/openAPI-service/README.md` | 2026-08-29 11:30 | Documents the new `copyBundledJarToBuildPlugin` task (replacing the older three-step procedure as the recommended path), preserves the manual procedure for fine-grained control, and adds a new "Auto-config exclusion (Session 22)" section explaining why `application.properties` is load-bearing. |
| `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar` | 2026-08-29 11:30 | Rebuilt via `./gradlew :examples:openAPI-service:copyBundledJarToBuildPlugin :build-plugin:jar --rerun-tasks`. Now contains `BOOT-INF/classes/application.properties` (verified with `unzip -p`). |
| `dev-log/openapi-static-gen/openapi-static-gen-session-22-pickup.md` | 2026-08-29 11:30 | Resolution section: documents the four changes above, the verification log lines, the discovered adjacent issue (session 20 synthetic-stub generator's coverage gap for constructor-injected dependencies — a follow-up for session 23), and this change log table. |
| `dev-log/openapi-static-gen/README.md` | 2026-08-29 11:30 | Refreshes the session 22 entry to note "resolved: auto-config exclusion in `examples/openAPI-service/src/main/resources/application.properties`; new `copyBundledJarToBuildPlugin` task; follow-on for synthetic-stub coverage gap filed for session 23". |



## Session 23 follow-up

The user reopened the original `./gradlew assemble`
failure with the hypothesis that the synthetic-stub
generator should have been the fix, not the autoconfig
exclusion. Session 23 (in
`dev-log/openapi-static-gen/openapi-static-gen-session-23-pickup.md`)
investigated and reached a more nuanced conclusion:

- **The constructor-injection leaf was correctly
  identified** as a follow-on of this session. The session
  20 synthetic-stub generator dropped the controller's
  fields but not its constructor. The new
  `ShellFormController(ShellFormService)` triggered Spring's
  `AutowiredAnnotationBeanPostProcessor` to try to
  autowire `ShellFormService` (a class not on the bundled
  fat jar's classpath) → `UnsatisfiedDependencyException`
  on context-refresh. Session 23 fixed this by adding a
  constructor-dropping branch to `visitMethod` that
  intercepts `<init>` and re-emits a no-arg `<init>` whose
  body is `aload_0; invokespecial Object.<init>:()V;
  return`.

- **The JPA autoconfig leaf, however, is independent of
  the synthetic** and the `application.properties`
  exclusion (plus the `assertJpaAutoConfigExcluded` guard)
  remains the correct fix. Session 23 verified this
  empirically: with the synthetic fix in place but the
  `application.properties` exclusion deleted, the JPA
  autoconfig failure (`NoClassDefFoundError: ...AnnotationRepositoryConfigurationSource`)
  still reproduces on `./gradlew :examples:seashell-island:spring-service:generateOpenApi`.
  The bundled fat jar's classpath contains
  `spring-boot-autoconfigure-3.4.5.jar` (with
  `JpaRepositoriesAutoConfiguration`) regardless of what
  the synthetic looks like; Spring Boot's autoconfig layer
  processes the auto-config imports unconditionally. The
  synthetic-stub fix is for a different leaf.

- **Conclusion: both fixes are needed; neither replaces
  the other.** The synthetic-stub generator addresses the
  constructor-injection leaf. The `application.properties`
  exclusion addresses the JPA autoconfig leaf. Session 22
  was right to add the autoconfig exclusion; session 23
  adds the synthetic generator change on top. Session 23
  attempted a revert of session 22 (per the user's
  hypothesis that the synthetic fix was sufficient) and
  discovered, on a clean run after the revert, that the
  JPA leaf reproduces — confirming the two-leaf split.

- **New failure surface (Session 24):** with both fixes in
  place, a third leaf is exposed:
  `NoClassDefFoundError: org/springframework/data/domain/PageRequest`
  from Springdoc's `PageableOpenAPIConverter` (a Springdoc
  autoconfig, not JPA). Same shape as the JPA leaf — a
  Spring auto-config on the bundled fat jar's classpath
  requires a Spring Data class that's not on the bundled
  classpath. Out of scope for session 23; the
  recommended-next-steps in
  `openapi-static-gen-session-23-pickup.md` include three
  possible fixes for session 24 to evaluate.
