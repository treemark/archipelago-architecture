# examples/seashell-island/spring-service

BFF for the standalone paginated-table example. A Spring Boot 3.4 +
PostgreSQL service that demonstrates the framework's
`core:spring:pagination` contract and `core:spring:jpa` conventions
end-to-end.

## Domain

| Entity     | Table      | Notes                                                            |
|------------|------------|------------------------------------------------------------------|
| `Beach`    | `beach`    | UUID PK + UUIDv7 `@Version` (via `ArchipelagoEntity` + `UuidVersionJavaType`). `name`, `region`. |
| `SeaShell` | `sea_shell`| UUID PK + UUIDv7 `@Version` (via `ArchipelagoEntity`). Many-to-one `Beach`. `Size` enum + `sizeDisplayOrder` companion column (populated by `@PrePersist`). |

Both entities extend `com.archipelago.core.jpa.entity.ArchipelagoEntity`,
the framework-wide `@MappedSuperclass` that contributes the UUID PK, the
UUID `@Version` (populated by `core:spring/jpa`'s
`UuidVersionJavaType` SPI), and the `createdAt` / `updatedAt` auditing
timestamps (populated by Spring Data JPA's auditing listener, enabled by
`core/spring/jpa`'s auto-configured `JpaConfiguration`).

`Size` is `SMALL(10)`, `MEDIUM(20)`, `LARGE(30)` — the integer is the
sort key, deliberately separated from the enum's `name()` so the
storage-layer sort order is decoupled from the enum's declaration
order.

## Schema

Owned by Flyway. The source of truth is split across two migrations
under `src/main/resources/db/migration/`:

- `V1__init.sql` — creates the `beach` and `sea_shell` tables (with
  `bigint` `version` columns — the original choice before the
  `UuidVersionJavaType` SPI was available), the FK, and the supporting
  indexes. Enables `pgcrypto` for `gen_random_uuid()`.
- `V2__version_to_uuid.sql` — switches the optimistic-locking
  `version` column from `bigint` to `uuid`, matching the
  `ArchipelagoEntity` contract. See
  `dev-log/pagination-table-skeleton.md` "Session 4" for the rationale.

JPA runs in `ddl-auto: validate` (configured in `application.yml`),
so any entity ↔ schema drift fails at startup.

## Dependencies

- `archipelago.spring-service` (the BFF plugin) — applies Spring Boot
  Web + Actuator + Validation + Springdoc + Lombok, plus
  `spring-boot-starter-test`.
- `archipelago.spring-lib` (transitive) — Lombok, commons-lang3,
  Spring Boot starter, etc.
- `:core:spring:jpa` — the framework's vendor-neutral JPA conventions
  (entity base, repository marker, JPA-side pagination adapter,
  auditing + transaction config, Testcontainers support). Replaces
  the manual `spring-boot-starter-data-jpa` + `flyway-core`
  declarations that lived in this `build.gradle` before the refactor.
- `:core:spring:pagination` — the JPA-agnostic pagination contract.
  Also pulled in transitively by `:core:spring:jpa`, but kept
  explicit so the service's dep graph is readable without chasing
  transitive chains.
- The example adds (vendor-specific, deliberately kept here):
  `flyway-database-postgresql` (the Spring Boot 3.4 / Flyway 10
  vendor-split artifact), `org.postgresql:postgresql` (runtimeOnly).
- Tests add: `spring-boot-testcontainers`, `testcontainers/junit-jupiter`,
  `testcontainers/postgresql`.

JPA + Flyway are deliberately **not** in `archipelago.spring-lib`
(not every spring library uses JPA). See
`build-plugin/.../spring/SpringLibPlugin.groovy`.

## Running locally

```bash
# Integration test (spins up a Testcontainers Postgres, runs Flyway,
# exercises JPA, tears down the container).
./gradlew :examples:seashell-island:spring-service:test

# Production-style run (requires a real Postgres on the configured
# URL; default is jdbc:postgresql://localhost:5432/seashell_island_example).
POSTGRES_URL=jdbc:postgresql://localhost:5432/seashell_island_example \
POSTGRES_USER=postgres POSTGRES_PASSWORD=postgres \
  ./gradlew :examples:seashell-island:spring-service:bootRun
```

## Endpoints

| Method | Path           | Purpose                                            |
|--------|----------------|----------------------------------------------------|
| GET    | `/api/hello`   | Smoke-test greeting; identifies the BFF. Used to verify the static OpenAPI spec generator (`archipelago.spring-service-openapi`) produces a non-empty `paths` block. |

The `SeaShellRepository.findPage(...)` JPQL `SELECT new` join query,
the `SeaShellRow` projection, and the `SeaShellController` are
still deferred to a follow-up session — they will be the "shape"
the React UI side consumes via the generated OpenAPI client. The
`HelloController` is intentionally a no-dependency placeholder so
the static spec task has something to scan today.
