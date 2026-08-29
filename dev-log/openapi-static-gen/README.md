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
