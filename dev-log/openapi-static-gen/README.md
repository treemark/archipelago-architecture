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
  next session's fix.
- `react-openapi-client-pickup.md` — research into the React client
  consumer side
