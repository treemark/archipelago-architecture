# examples/pagination/spring-service

BFF for the standalone paginated-table example. A Spring Boot 3.4 +
PostgreSQL service that demonstrates the framework's
`core:spring:pagination` contract end-to-end.

## Domain

| Entity     | Table      | Notes                                                            |
|------------|------------|------------------------------------------------------------------|
| `Beach`    | `beach`    | UUID PK + UUID `@Version`. `name`, `region`.                     |
| `SeaShell` | `sea_shell`| UUID PK + UUID `@Version`. Many-to-one `Beach`. `Size` enum +    |
|            |            | `sizeDisplayOrder` companion column (populated by `@PrePersist`). |

`Size` is `SMALL(10)`, `MEDIUM(20)`, `LARGE(30)` — the integer is the
sort key, deliberately separated from the enum's `name()` so the
storage-layer sort order is decoupled from the enum's declaration
order.

## Schema

Owned by Flyway. `src/main/resources/db/migration/V1__init.sql` is the
source of truth. JPA runs in `ddl-auto: validate` (configured in
`application.yml`), so any entity ↔ schema drift fails at startup.

## Dependencies

- `archipelago.spring-service` (the BFF plugin) — applies Spring Boot
  Web + Actuator + Validation + Springdoc + Lombok, plus
  `spring-boot-starter-test`.
- `archipelago.spring-lib` (transitive) — Lombok, commons-lang3,
  Spring Boot starter, etc.
- The example adds: `spring-boot-starter-data-jpa`, `flyway-core` +
  `flyway-database-postgresql` (the Spring Boot 3.4 / Flyway 10 split
  artifact), `org.postgresql:postgresql` (runtimeOnly).
- Tests add: `spring-boot-testcontainers`, `testcontainers/junit-jupiter`,
  `testcontainers/postgresql`.

JPA + Flyway are deliberately **not** in `archipelago.spring-lib`
(not every spring library uses JPA). See
`build-plugin/.../spring/SpringLibPlugin.groovy`.

## Running locally

```bash
# Integration test (spins up a Testcontainers Postgres, runs Flyway,
# exercises JPA, tears down the container).
./gradlew :examples:pagination:spring-service:test

# Production-style run (requires a real Postgres on the configured
# URL; default is jdbc:postgresql://localhost:5432/pagination_example).
POSTGRES_URL=jdbc:postgresql://localhost:5432/pagination_example \
POSTGRES_USER=postgres POSTGRES_PASSWORD=postgres \
  ./gradlew :examples:pagination:spring-service:bootRun
```

## Why no controller yet

This session delivered entities + Flyway + the integration test only.
The `SeaShellRepository.findPage(...)` JPQL `SELECT new` join query,
the `SeaShellRow` projection, and the `SeaShellController` are
deferred to a follow-up session. They will be the "shape" the React UI
side consumes via the generated OpenAPI client.
