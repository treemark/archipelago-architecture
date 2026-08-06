# Pagination table skeleton — session 1

## Summary

Started a full-stack paginated-table example anchored on the existing
`core/spring/pagination` skeleton. This first session delivered the
**JPA entities + Flyway migration + a Testcontainers-backed
integration test** for the standalone `examples/pagination/`
reference island. The React UI side, the `SeaShellController`, the
`SeaShellRow` projection, and the JPQL `SELECT new` join query are
all deferred to follow-up sessions — per the user's "let's start
simple, and just define the JPA entities and flyway first" decision.

Key choices made this session:

- **PostgreSQL for both the example and its test**, per the "same DB
  in tests and examples as we would in production" direction.
  Production runs against a real Postgres (URL/credentials via env
  vars); tests use Testcontainers to spin up a fresh `postgres:16-alpine`
  per run. JPA + Flyway were deliberately *not* added to
  `archipelago.spring-lib` (they live in the example's
  `build.gradle`).
- **UUID primary keys** on every entity (per the user's spec).
  Hibernate 6's `@UuidGenerator` fills the `@Id` at insert.
- **`Size` enum with a denormalised `sizeDisplayOrder` integer
  companion column** (Postgres `integer` / `int4`), populated by a
  JPA `@PrePersist` callback. The storage-layer sort order is
  decoupled from the enum's declaration order, and gaps in the
  `displayOrder` values (10/20/30) leave room to insert new sizes
  between existing ones without renumbering.
- **`@Version` column is `Long` (Hibernate's standard), not `UUID`**
  (see "Spec deviations" below).
- **Flyway owns the schema** (`V1__init.sql`), JPA runs in
  `ddl-auto: validate`. Drift surfaces at startup.
- **Settings.gradle** wired `include("examples")` and the
  `examples:pagination` subprojects. The `examples:pagination:react-ui`
  directory is left as an orphan scaffold (its `build.gradle` was
  already on disk from earlier work) — it will be wired in a future
  session.
- **`core/spring/pagination` extended** with `PaginationResponse<T>`,
  `PaginationMapper` (JPA-agnostic, converts `PaginationRequest` to
  Spring `Pageable` and adapts a list+totalCount to a
  `PaginationResponse`), and `PaginationValidationException`. The
  mapper is unit-tested with plain JUnit (no Spring context).

## Spec deviations (and why)

### `@Version` column type: `Long` instead of `UUID`

The user originally requested a **UUID `@Version` column for
optimistic locking** on every JPA entity. Hibernate 6 does **not**
support this out of the box: its `EntityVersionMappingImpl`
constructor (line 92) casts the version's `JavaType` to
`VersionJavaType`, and only `IntegerJavaType`, `LongJavaType`,
`ShortJavaType`, and `TimestampJavaType` ship as `VersionJavaType`
subclasses. `UUIDJavaType` does not extend `VersionJavaType`, so
the cast fails with `ClassCastException`.

Implementing a `UserType<UUID>` that extends
`AbstractBasicJavaType<UUID>` *and* implements the `VersionJavaType`
contract — then registering it via Hibernate 6's
`org.hibernate.boot.model.TypeContributor` SPI — is feasible but
~50–100 lines of new framework code. The cleanest version of that
work belongs in a new `core/spring/uuid-version` library, not in
the pagination example. We therefore:

- Kept the `@Id` as a UUID (the user's spec).
- Used `Long` for the `@Version` field (the JPA standard, the
  Hibernate default, the only "works out of the box" option).
- Documented the deferred follow-up in this entry, in the entity
  javadocs, and in the migration's header comment.

The `Long` `@Version` is a perfectly fine choice for optimistic
locking; the original `UUID` requirement is preserved as a feature
request for a future session.

### `size_display_order` column type: `integer` (not `smallint`)

Postgres's `smallint` (int2) is the natural fit for the value
range (10/20/30), but JPA's `Integer` ↔ `integer` (int4) mapping
is what Hibernate's schema validator expects. Using `smallint` on
the DB side and `Integer` on the JPA side would fail
`ddl-auto: validate` with `wrong column type encountered`.
Switched to `integer` (int4) — same end behaviour, no validation
drift.

## Post-plan skeleton fixes (encountered while running the build)

- The pre-existing skeleton `PaginationRequest.java` referenced an
  undefined `FilterBy` class and had a stray `import
  javax.swing.text.DocumentFilter;` line. Removed the
  `filterBy` field (filtering is a separate concern, deferred) and
  the bogus import. Documented in the file's javadoc.
- The pre-existing `SortBy.java` had no Lombok annotation, so the
  mapper's `getColumnName()` / `isAscending()` calls didn't compile.
  Added `@Data`, `@NoArgsConstructor`, `@AllArgsConstructor`.
- `core/spring/pagination/build.gradle` was empty. Added
  `org.springframework.data:spring-data-commons` (the JPA-free
  transitive that supplies `Pageable` and `Sort`) so the mapper
  compiles without forcing JPA into the framework's shared lib.
  Version derives from `spring-boot.version` (Spring Data 2024.0.x
  matches Spring Boot 3.4.x).
- `examples/pagination/spring-service/build.gradle` excludes
  `org.glassfish.jaxb:jaxb-runtime` from `spring-boot-starter-data-jpa`
  as a workaround for a Hibernate 6.6 + Gradle resolution bug
  (Hibernate's POM declares the dep with a placeholder
  `0.0.1-SNAPSHOT` version that doesn't exist on Maven Central).
  See https://github.com/hibernate/hibernate-orm/issues/7300.
- The `test` task is configured to include `*IT.class` so the
  Testcontainers integration test (`ExampleApplicationIT`) is
  actually picked up by the standard `test` task (the default
  include pattern is `*Test` / `*Tests`).

## Verification status (final)

- **`./gradlew :core:spring:pagination:test` — PASSED.** All 12
  `PaginationMapperTest` cases pass against a plain JUnit JVM
  (no Spring context).
- **`./gradlew :examples:pagination:spring-service:test` —
  PASSED.** 2 tests, 0 failures, 0 errors. The Testcontainers test
  spins up a real `postgres:16-alpine` container, runs Flyway,
  validates the JPA entity schema, persists a `Beach` and a
  `SeaShell`, reads them back, confirms the `@PrePersist`-populated
  `sizeDisplayOrder` column, and confirms the `Long` `@Version`
  advances on update.

Requires Docker on the test host. The build itself (compile +
classpath resolution) does not require Docker; only the
`testRuntimeClasspath` of the example does.

## Recommended next steps

The natural follow-up sessions, in order:

1. **Custom Hibernate `JavaType<UUID>` for `@Version` optimistic
   locking** — implement a `UserType<UUID>` that extends
   `AbstractBasicJavaType<UUID>` AND implements
   `VersionJavaType<UUID>`, register it via a
   `TypeContributor`, and use it from the entities (replace `Long`
   with `UUID` on the version field, change the migration to
   `uuid` for the version column). Lives in a new
   `core/spring/uuid-version` library.
2. **`SeaShellRepository.findPage(Pageable)`** — JPQL `SELECT new
   com.archipelago.pagination.example.dto.SeaShellRow(s.id, s.species,
   s.color, s.size, s.discoveredAt, b.id, b.name, b.region) FROM
   SeaShell s JOIN s.beach b` plus a `countQuery` companion. Add a
   flat `SeaShellRow` DTO with a matching all-args constructor.
3. **`SeaShellController`** — `@PostMapping("/api/seashells/page")`
   taking `PaginationRequest`, calling the repository, mapping the
   result via `PaginationMapper.toResponse(...)`, returning
   `PaginationResponse<SeaShellRow>`. Add Springdoc `@Operation` /
   `@Tag` annotations so the generated OpenAPI spec is meaningful.
4. **`SeaShellControllerIT`** — `MockMvc` test against the
   Testcontainers Postgres that POSTs a `PaginationRequest` with
   sort, asserts the sorted/paged JSON.
5. **`core/react/pagination` library** — generic MUI X DataGrid
   wrapper plus a structural `PaginatedTypes<TRow>` adapter (to and
   from MUI's `paginationModel` / `sortModel` / `rowCount`). No
   dependency on a specific generated client.
6. **`examples/pagination/react-ui`** — Vite + React + MUI, fetches
   via the generated OpenAPI client, renders `<PaginatedTable>`. Wire
   `examples:pagination:react-ui` into `settings.gradle` at this
   point.
7. **Module Federation singleton entry** for `@mui/x-data-grid` —
   deferred until `federation-shared-config` lands. (Tracked
   separately in `atoll-open-questions.md` Q3.)
8. **Container image publishing** for the example's
   `spring-service` — not needed; the example is not deployed, only
   integration-tested. Document this in the example's README.
9. **Open questions** for the example, if any emerge: prefer
   seed-data (a `V2__seed.sql` migration) once the controller
   exists, so the example works on a fresh `bootRun` with no
   additional setup.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-08-05 14:02 | Wired `include("examples")`, `include("examples:pagination")`, `include("examples:pagination:spring-service")`. `react-ui` deliberately excluded. |
| `core/spring/pagination/build.gradle` | 2026-08-05 14:10 | Added `spring-data-commons` (JPA-free) for the `Pageable` and `Sort` types the mapper returns. Version derives from `spring-boot.version`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/exception/PaginationValidationException.java` | 2026-08-05 14:03 | New. Runtime exception for invalid `start`/`pageSize`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/PaginationRequest.java` | 2026-08-05 14:10 | Removed the pre-existing `List<FilterBy> filterBy` field and the stray `import javax.swing.text.DocumentFilter;` (pre-existing skeleton bugs that made the file non-compilable). Documented in javadoc. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/PaginationResponse.java` | 2026-08-05 14:03 | New. Generic `PaginationResponse<T> { List<T> items; long totalCount; }`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/SortBy.java` | 2026-08-05 14:12 | Added Lombok `@Data`, `@NoArgsConstructor`, `@AllArgsConstructor` so the mapper's `getColumnName()` / `isAscending()` calls compile. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/mapper/PaginationMapper.java` | 2026-08-05 14:04 | New. JPA-agnostic static helpers `toPageable` and `toResponse`. |
| `core/spring/pagination/src/test/java/com/archipelago/core/pagination/mapper/PaginationMapperTest.java` | 2026-08-05 14:04 | New. JUnit unit tests for the mapper (no Spring context). 12 cases. |
| `core/spring/pagination/README.md` | 2026-08-05 14:08 | New. Documents the contract and the JPA-agnostic decision. |
| `examples/pagination/build.gradle` | 2026-08-05 14:02 | Pre-existing stub; already had `id 'archipelago.island'`. No change. |
| `examples/pagination/spring-service/build.gradle` | 2026-08-05 14:14 | Added `core:spring:pagination`, `spring-boot-starter-data-jpa` (with `jaxb-runtime` excluded for the Hibernate 6.6 bug), `flyway-core`, `flyway-database-postgresql`, `postgresql` (runtimeOnly), Testcontainers deps. Configured the `test` task to include `*IT.class` so the Testcontainers integration test runs. |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/domain/Size.java` | 2026-08-05 14:05 | New. Enum with `displayOrder` int field. |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/domain/Beach.java` | 2026-08-05 14:18 | New. JPA entity. UUID PK via `@UuidGenerator`, **`Long` `@Version`** (deviation from the originally-specified UUID `@Version` — see "Spec deviations" above). |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShell.java` | 2026-08-05 14:18 | New. JPA entity. UUID PK + `Long` `@Version`, `@ManyToOne Beach`, `Size` enum + `sizeDisplayOrder` companion column populated by `@PrePersist`. |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/domain/BeachRepository.java` | 2026-08-05 14:06 | New. Spring Data `JpaRepository<Beach, UUID>`. |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-05 14:06 | New. Spring Data `JpaRepository<SeaShell, UUID>`. |
| `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/ExampleApplication.java` | 2026-08-05 14:07 | New. `@SpringBootApplication` entry point. |
| `examples/pagination/spring-service/src/main/resources/db/migration/V1__init.sql` | 2026-08-05 14:19 | New. Creates `beach` and `sea_shell` tables (with `bigint` version columns and `integer` `size_display_order`), FK, indexes. Enables `pgcrypto` for `gen_random_uuid()`. |
| `examples/pagination/spring-service/src/main/resources/application.yml` | 2026-08-05 14:08 | New. Postgres datasource via env vars, JPA `validate`, Flyway enabled, open-in-view disabled, UTC time zone. |
| `examples/pagination/spring-service/src/test/java/com/archipelago/pagination/example/ExampleApplicationIT.java` | 2026-08-05 14:18 | New. Testcontainers Postgres; verifies migration, JPA validation, entity round-trip, `@PrePersist` callback, `Long` `@Version` advancement. |
| `examples/README.md` | 2026-08-05 14:08 | New. Top-level doc for the new `examples/` group. |
| `examples/pagination/README.md` | 2026-08-05 14:16 | New. Per-example doc; what it demonstrates, layout, status, run command, Docker requirement. |
| `examples/pagination/spring-service/README.md` | 2026-08-05 14:09 | New. Per-service doc; domain, schema, dependencies, run commands, why no controller yet. |
| `dev-log/pagination-table-skeleton.md` | 2026-08-05 14:20 | This file. |
