# OpenAPI static-gen — Session 22 pickup (assemble broken on main, JPA autoconfig leaking into bundled base)

## Context

A `./gradlew assemble` from the repo root fails with
`NoClassDefFoundError: org/springframework/data/repository/config/RepositoryConfigurationSource`
inside the `:examples:pagination:spring-service:generateOpenApi` task.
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
> Task :examples:pagination:spring-service:generateOpenApi FAILED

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

- `./gradlew :examples:pagination:spring-service:generateOpenApi`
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
# Failing task: :examples:pagination:spring-service:generateOpenApi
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
   - `:examples:pagination:spring-service:generateOpenApi`
     (the task that surfaced the failure)
   - `:examples:pagination:react-ui:generateTsClient` (the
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
  documented in `examples/pagination/README.md` uses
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
- `examples/pagination/README.md` — head 50 lines
  (cross-check that the documented dev workflow is
  `buildReactLib` + `generateOpenApi` + `generateTsClient`,
  not `./gradlew assemble`)

## Constraints extracted

- **No edits to the bundled fat jar in this pickup.** The
  fix is its own session.
- **No edits to the synthetic-stub generator.** Session 20's
  workaround is correct for the consumer-class not-found
  problem; it does not need to be expanded.
- **No edits to the consumer BFF** (the form controller or
  the pagination controller). The failure is in the
  bundled-base child JVM, not the consumer code.
- **The forms work is green** — 24/24 tests pass;
  `core/react/form:assemble` succeeds; the failing task
  does not load any forms-library code.

