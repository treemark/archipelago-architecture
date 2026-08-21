# examples/pagination

Standalone paginated-table example. Demonstrates the framework's
`core:spring:pagination` contract (JPA-agnostic) wired into a real
Postgres database via `core:spring:jpa` (Spring Data JPA + Flyway) and
`core:spring:pagination`'s `PaginationRequest` / `PaginationResponse` /
`PaginationMapper` contract.

## What this example demonstrates

- A two-entity domain (one-to-many) — `Beach` and `SeaShell` — with
  UUID primary keys, UUIDv7 `@Version` optimistic-locking columns
  (via the `ArchipelagoEntity` base class and `core:spring/jpa`'s
  `UuidVersionJavaType` SPI), and `createdAt` / `updatedAt` auditing
  timestamps populated by Spring Data JPA's auditing listener
  (enabled by `core:spring/jpa`'s auto-configured `JpaConfiguration`).
- A `Size` enum with a denormalised integer `displayOrder` companion
  column populated by a JPA `@PrePersist` callback.
- A Flyway migration pair (`V1__init.sql` + `V2__version_to_uuid.sql`)
  as the source of truth for the schema. JPA runs in
  `ddl-auto: validate` so any entity ↔ schema drift fails at startup.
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
│   │   └── db/migration/{V1__init.sql,V2__version_to_uuid.sql}
│   └── src/test/java/.../ExampleApplicationIT.java
└── react-ui/                               # scaffold; not yet built
    └── build.gradle
```

## Status

This session delivered the JPA entities + Flyway migrations (V1 + V2)
+ the Testcontainers integration test, the BFF pagination
controller, the `findPage` repository query, and the flat
`ShellRow` projection. The
`examples/pagination:spring-service` BFF now exposes
`POST /api/seashell/page` (body: a framework
`PaginationRequest`) which returns a framework
`PaginationResponse<ShellRow>`.

Remaining work for the example: the controller IT (asserts the
end-to-end shape against the Testcontainers Postgres — the Session
2 deliverable), the `core/react/pagination` shared library (Session
3), and the consumer page that renders the data in an MUI X DataGrid
(Session 4). See `dev-log/pagination-end-to-end-plan.md` for the
five-session plan.

## Running the tests

```bash
# Verifies the V1 + V2 migrations, the entity mapping, the @PrePersist
# callback, the UUIDv7 @Version (via UuidVersionJavaType), the auditing
# timestamps, and the basic JPA query path against a real Postgres.
./gradlew :examples:pagination:spring-service:test
```

**Requires Docker on the test host.** Testcontainers starts a
`postgres:16-alpine` container per test run, runs the Flyway
migrations against it, and tears the container down on completion.
On macOS, start Docker Desktop (or `colima start`) before running the
test. If the Docker daemon is not running, the test will fail with a
`DockerClientProviderStrategy: IllegalStateException` — this is an
environment issue, not a code issue.

The `:core:spring:pagination` library tests do **not** require Docker
and run on any host.

## Local Postgres (docker compose)

For running the spring-service against a real Postgres without
Testcontainers (e.g. when iterating with `./gradlew ... :bootRun`),
start the included `docker-compose.yaml`:

```bash
cd examples/pagination
docker compose up -d            # start on localhost:5432
# ... ./gradlew :examples:pagination:spring-service:bootRun ...
docker compose down             # stop (keeps data in named volume)
docker compose down -v          # stop + drop the named volume
```

The compose defaults (`postgres` / `postgres` /
`pagination_example` on port `5432`) match
`spring-service/src/main/resources/application.yml` exactly, so
`bootRun` connects with no `POSTGRES_*` env-var overrides. The
integration tests above still use Testcontainers and do not touch
this compose service.
