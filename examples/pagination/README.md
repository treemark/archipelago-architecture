# examples/pagination

Standalone paginated-table example. Demonstrates the framework's
`core:spring:pagination` contract (JPA-agnostic) wired into a real
Postgres database via Spring Data JPA and Flyway.

## What this example demonstrates

- A two-entity domain (one-to-many) — `Beach` and `SeaShell` — with
  UUID primary keys and UUID `@Version` optimistic-locking columns.
- A `Size` enum with a denormalised integer `displayOrder` companion
  column populated by a JPA `@PrePersist` callback.
- A Flyway migration (`V1__init.sql`) as the source of truth for the
  schema; JPA runs in `ddl-auto: validate` so any entity ↔ schema drift
  fails at startup.
- A Testcontainers-managed Postgres for integration tests — the same
  database the example targets in production.
- The framework's `PaginationRequest` / `PaginationResponse` /
  `PaginationMapper` contract (the eventual paginated REST endpoint
  will speak this shape end-to-end).

## Layout

```
examples/pagination/
├── README.md
├── build.gradle                            # applies id 'archipelago.island'
├── spring-service/                         # BFF (this session)
│   ├── build.gradle
│   ├── src/main/java/com/archipelago/pagination/example/
│   │   ├── ExampleApplication.java
│   │   └── domain/{Size,Beach,SeaShell,BeachRepository,SeaShellRepository}.java
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/migration/V1__init.sql
│   └── src/test/java/.../ExampleApplicationIT.java
└── react-ui/                               # scaffold; not yet built
    └── build.gradle
```

## Status

This session delivered the JPA entities + Flyway migration + the
Testcontainers integration test. The `SeaShellRepository.findPage(...)`
JPQL `SELECT new` join query, the `SeaShellRow` projection, the
`SeaShellController`, the generated OpenAPI spec, and the
`react-ui` page (with the MUI X DataGrid adapter) are all deferred to
follow-up sessions. See `dev-log/pagination-table-skeleton.md` for the
recommended next steps.

## Running the tests

```bash
# Verifies the migration, the entity mapping, the @PrePersist callback,
# the UUID @Version, and the basic JPA query path against a real Postgres.
./gradlew :examples:pagination:spring-service:test
```

**Requires Docker on the test host.** Testcontainers starts a
`postgres:16-alpine` container per test run, runs the Flyway migration
against it, and tears the container down on completion. On macOS, start
Docker Desktop (or `colima start`) before running the test. If the
Docker daemon is not running, the test will fail with a
`DockerClientProviderStrategy: IllegalStateException` — this is an
environment issue, not a code issue.

The `:core:spring:pagination` library tests do **not** require Docker
and run on any host.
