# Pagination table skeleton — session 1

## Summary

Started a full-stack paginated-table example anchored on the existing
`core/spring/pagination` skeleton. This first session delivered the
**JPA entities + Flyway migration + a Testcontainers-backed
integration test** for the standalone `examples/seashell-island/`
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
  `examples:seashell-island` subprojects. The `examples:seashell-island:react-ui`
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
- `examples/seashell-island/spring-service/build.gradle` excludes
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
- **`./gradlew :examples:seashell-island:spring-service:test` —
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
   com.archipelago.seashell.example.dto.SeaShellRow(s.id, s.species,
   s.color, s.size, s.discoveredAt, b.id, b.name, b.region) FROM
   SeaShell s JOIN s.beach b` plus a `countQuery` companion. Add a
   flat `SeaShellRow` DTO with a matching all-args constructor.
   **SHIPPED 2026-08-21** as part of the
   `dev-log/pagination/pagination-end-to-end-plan.md` Session 1 work, with
   these renames vs. the original spec: the projection class is
   `ShellRow` (not `SeaShellRow`), the projection is 5 fields
   (not 8 — drops the entity PK columns, which the UI never
   uses), and the JPQL is
   `SELECT new com.archipelago.seashell.example.shell.ShellRow(
   b.name, s.species, s.color, s.size, s.discoveredOn)
   FROM SeaShell s JOIN s.beach b` with
   `countQuery = "SELECT count(s) FROM SeaShell s"`. See
   `dev-log/pagination/pagination-end-to-end-plan.md` "Session 1 — progress".
3. **`SeaShellController`** — `@PostMapping("/api/seashells/page")`
   taking `PaginationRequest`, calling the repository, mapping the
   result via `PaginationMapper.toResponse(...)`, returning
   `PaginationResponse<SeaShellRow>`. Add Springdoc `@Operation` /
   `@Tag` annotations so the generated OpenAPI spec is meaningful.
   **SHIPPED 2026-08-21** as part of the
   `dev-log/pagination/pagination-end-to-end-plan.md` Session 1 work, with
   these renames vs. the original spec: the controller is
   `ShellPaginationController` (not `SeaShellController`), the
   path is `/api/seashell/page` (singular, no `s`), and the
   response uses `JpaPaginationMapper.toResponse(...)` (the
   single-line `core/spring/jpa` adapter) rather than the
   two-arg `PaginationMapper.toResponse(list, count)`. The
   controller also calls `response.setStart(request.getStart())`
   to populate the wire envelope's `start` field, since
   `JpaPaginationMapper` is intentionally request-agnostic. See
   `dev-log/pagination/pagination-end-to-end-plan.md` "Session 1 — progress".
4. **`SeaShellControllerIT`** — `MockMvc` test against the
   Testcontainers Postgres that POSTs a `PaginationRequest` with
   sort, asserts the sorted/paged JSON.
5. **`core/react/pagination` library** — generic MUI X DataGrid
   wrapper plus a structural `PaginatedTypes<TRow>` adapter (to and
   from MUI's `paginationModel` / `sortModel` / `rowCount`). No
   dependency on a specific generated client. **SHIPPED
   2026-08-23** as Session 3 of
   `dev-log/pagination/pagination-end-to-end-plan.md`. The new module
   ships `PaginatedTable<TRow>`, a pure `adapter.ts` (no React,
   no MUI runtime), 11 Vitest adapter cases + 3 RTL component
   cases, and a `pnpmTest` Gradle task aliased as `test`. The
   `tsconfig.build.json` excludes `src/test/**/*` and
   `vitest.config.ts` so the `tsc` build stays inside the
   `src/` rootDir; the test files are type-checked separately
   by Vitest + Vite. Verified green 3x in a row with
   `./gradlew :core:react:pagination:test :core:react:pagination:buildReactLib`.
   See `dev-log/pagination/pagination-core-react-pagination.md` for the
   full session log.
6. **`examples/seashell-island/react-ui`** — Vite + React + MUI, fetches
   via the generated OpenAPI client, renders `<PaginatedTable>`. Wire
   `examples:seashell-island:react-ui` into `settings.gradle` at this
   point. **SHIPPED 2026-08-23** — Session 4 of
   `dev-log/pagination/pagination-end-to-end-plan.md`; full log in
   `dev-log/pagination/pagination-consumer-react-ui.md`. Note: the
   numbering shifted; this entry's number is the **original**
   plan's (before Session 3 added the `core/react/pagination`
   library as a separate step).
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
| `settings.gradle` | 2026-08-05 14:02 | Wired `include("examples")`, `include("examples:seashell-island")`, `include("examples:seashell-island:spring-service")`. `react-ui` deliberately excluded. |
| `core/spring/pagination/build.gradle` | 2026-08-05 14:10 | Added `spring-data-commons` (JPA-free) for the `Pageable` and `Sort` types the mapper returns. Version derives from `spring-boot.version`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/exception/PaginationValidationException.java` | 2026-08-05 14:03 | New. Runtime exception for invalid `start`/`pageSize`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/PaginationRequest.java` | 2026-08-05 14:10 | Removed the pre-existing `List<FilterBy> filterBy` field and the stray `import javax.swing.text.DocumentFilter;` (pre-existing skeleton bugs that made the file non-compilable). Documented in javadoc. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/PaginationResponse.java` | 2026-08-05 14:03 | New. Generic `PaginationResponse<T> { List<T> items; long totalCount; }`. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/model/SortBy.java` | 2026-08-05 14:12 | Added Lombok `@Data`, `@NoArgsConstructor`, `@AllArgsConstructor` so the mapper's `getColumnName()` / `isAscending()` calls compile. |
| `core/spring/pagination/src/main/java/com/archipelago/core/pagination/mapper/PaginationMapper.java` | 2026-08-05 14:04 | New. JPA-agnostic static helpers `toPageable` and `toResponse`. |
| `core/spring/pagination/src/test/java/com/archipelago/core/pagination/mapper/PaginationMapperTest.java` | 2026-08-05 14:04 | New. JUnit unit tests for the mapper (no Spring context). 12 cases. |
| `core/spring/pagination/README.md` | 2026-08-05 14:08 | New. Documents the contract and the JPA-agnostic decision. |
| `examples/seashell-island/build.gradle` | 2026-08-05 14:02 | Pre-existing stub; already had `id 'archipelago.island'`. No change. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-08-05 14:14 | Added `core:spring:pagination`, `spring-boot-starter-data-jpa` (with `jaxb-runtime` excluded for the Hibernate 6.6 bug), `flyway-core`, `flyway-database-postgresql`, `postgresql` (runtimeOnly), Testcontainers deps. Configured the `test` task to include `*IT.class` so the Testcontainers integration test runs. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/Size.java` | 2026-08-05 14:05 | New. Enum with `displayOrder` int field. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/Beach.java` | 2026-08-05 14:18 | New. JPA entity. UUID PK via `@UuidGenerator`, **`Long` `@Version`** (deviation from the originally-specified UUID `@Version` — see "Spec deviations" above). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShell.java` | 2026-08-05 14:18 | New. JPA entity. UUID PK + `Long` `@Version`, `@ManyToOne Beach`, `Size` enum + `sizeDisplayOrder` companion column populated by `@PrePersist`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/BeachRepository.java` | 2026-08-05 14:06 | New. Spring Data `JpaRepository<Beach, UUID>`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-05 14:06 | New. Spring Data `JpaRepository<SeaShell, UUID>`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/ExampleApplication.java` | 2026-08-05 14:07 | New. `@SpringBootApplication` entry point. |
| `examples/seashell-island/spring-service/src/main/resources/db/migration/V1__init.sql` | 2026-08-05 14:19 | New. Creates `beach` and `sea_shell` tables (with `bigint` version columns and `integer` `size_display_order`), FK, indexes. Enables `pgcrypto` for `gen_random_uuid()`. |
| `examples/seashell-island/spring-service/src/main/resources/application.yml` | 2026-08-05 14:08 | New. Postgres datasource via env vars, JPA `validate`, Flyway enabled, open-in-view disabled, UTC time zone. |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/ExampleApplicationIT.java` | 2026-08-05 14:18 | New. Testcontainers Postgres; verifies migration, JPA validation, entity round-trip, `@PrePersist` callback, `Long` `@Version` advancement. |
| `examples/README.md` | 2026-08-05 14:08 | New. Top-level doc for the new `examples/` group. |
| `examples/seashell-island/README.md` | 2026-08-05 14:16 | New. Per-example doc; what it demonstrates, layout, status, run command, Docker requirement. |
| `examples/seashell-island/spring-service/README.md` | 2026-08-05 14:09 | New. Per-service doc; domain, schema, dependencies, run commands, why no controller yet. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-05 14:20 | This file. |

## Session 2 — UUID `@Version` SPI shipped (2026-08-06)

The first recommended next step from session 1 — "custom Hibernate
`JavaType<UUID>` for `@Version` optimistic locking" — has landed in
`core/spring/jpa`. The implementation is deliberately small (~30 LOC
of code in `UuidVersionJavaType` plus a single Hibernate annotation
on the existing `ArchipelagoEntity.version` field) because Hibernate
6 ships a fully-functional `UUIDJavaType` already; the only thing
missing is the `VersionJavaType<UUID>` contract that
`EntityVersionMappingImpl` requires.

Key design choices made this session:

- **Extend, don't reinvent.** `UuidVersionJavaType extends
  UUIDJavaType implements VersionJavaType<UUID>`. All the bind,
  extract, `getRecommendedJdbcType`, and `wrap`/`unwrap` behaviour
  is inherited from Hibernate's own `UUIDJavaType`; the class adds
  only the three methods the `VersionJavaType` interface needs
  (`seed`, `next`, `getComparator`) and a `static final INSTANCE`
  field. Total new code: ~30 LOC.
- **A `TypeContributor` IS required after all (correction to the
  original plan).** The plan started with the assumption that
  `@JdbcTypeCode(SqlTypes.UUID)` + ServiceLoader discovery would
  be enough. It isn't. The reason: Hibernate's `JavaTypeRegistry`
  defaults to `UUIDJavaType.INSTANCE` for the `UUID` class, and
  the version field's JavaType is looked up by Java class (not by
  JDBC type code) when `EntityVersionMappingImpl` does its
  `(VersionJavaType) javaType` cast. So even with the right
  `@JdbcTypeCode`, the registry still returns the un-extended
  `UUIDJavaType`, the cast still fails, and the application
  still ClassCastExceptions at startup. The fix is a small
  `UuidVersionTypeContributor` (10 LOC) that calls
  `typeContributions.contributeJavaType(UuidVersionJavaType.INSTANCE)`
  to override the default `UUID.class` registration. Discovered
  via `META-INF/services/org.hibernate.boot.model.TypeContributor`.
  The contributor is *applied to all UUID fields* in the app, not
  just `@Version` ones — the inherited `wrap`/`unwrap`/`bind`/
  `extract` behaviour is identical, so non-version UUID fields
  are unaffected; only the `VersionJavaType` methods (which they
  don't use) are new.
- **`@Version` advances by replacement, not increment.** UUIDs have
  no natural order or "next" value, so `next(current, ...)` returns a
  fresh `UUID.randomUUID()`. Collision probability between two such
  calls is on the order of 10⁻³⁶, which is several orders of
  magnitude below the collision probability of a single row over its
  lifetime. `seed(...)` for the initial value follows the same rule.
- **Tested at two levels.** 12 JUnit 4 cases in
  `UuidVersionJavaTypeTest`:
  - 10 unit cases verify (a) the class hierarchy, (b) the
    `VersionJavaType<UUID>` contract, (c) the natural-order
    `Comparator` (sign-sensitive on the MSB), (d) `seed` and
    `next` return non-null UUIDs, (e) `next` ignores its `current`
    argument, (f) `seed` and `next` produce distinct values,
    (g) `INSTANCE` is the same reference every time, and
    (h) the inherited `wrap`/`unwrap` round-trip is intact.
  - 2 integration cases boot a real Hibernate
    `StandardServiceRegistry` (H2 dialect, no connection), and
    confirm that (i) the `JavaTypeRegistry` returns
    `UuidVersionJavaType.INSTANCE` for `UUID.class` (i.e. the
    `TypeContributor` did its job) and (j) the contributor class
    itself is a real `TypeContributor`.
  No Spring, no actual database connection, no
  `SessionFactory`. End-to-end Postgres proof is in
  recommended next step #1.1.
- **Scope was deliberately split.** The example's `Beach` /
  `SeaShell` entities were **not** flipped in this session; that
  work needs a Testcontainers integration test (real
  Flyway + real Postgres + real Hibernate) to confirm the SPI
  works end-to-end, and that proof lives in its own commit / dev-log
  entry (see new "Recommended next step #1.1" below).
- **Two build hiccups, both fixed in this session.** (1) The
  initial plan's `@Type(UuidVersionJavaType.class)` annotation
  on the version field failed to compile — the modern
  `org.hibernate.annotations.Type` is typed for
  `Class<? extends UserType<?>>` and rejects a `JavaType<UUID>`
  subclass. Fixed by removing the annotation; the
  `TypeContributor` registers the type globally so no per-field
  annotation is needed. (2) The existing
  `testImplementation 'org.testcontainers:junit-jupiter'` line
  had no version; added `:1.20.4` to match the `compileOnly`
  line above it.

## Verification status (session 2)

- **`./gradlew :core:spring:jpa:test` — PASSED.** 12 tests, 0
  failures, 0 ignored, ~1.0s wall time. Most importantly, the
  `hibernateRegistryPicksUuidVersionJavaTypeForUuidClass` test
  passes — it boots a real Hibernate `StandardServiceRegistry`,
  the `TypeContributor` runs via `ServiceLoader`, and the
  `JavaTypeRegistry` returns our `UuidVersionJavaType.INSTANCE`
  for `UUID.class`. This is the end-to-end proof that the SPI
  is wired correctly at the Hibernate level, not just in the
  JVM.
- **No database or Docker required.** The integration test
  uses H2's `Dialect` only (no DataSource is opened) and the
  test suite is portable across dev machines.
- **The remaining work** for this SPI to be "done" is the
  Testcontainers integration test in the example
  (recommended next step #1.1) — but the SPI itself is ready
  for any consumer to extend `ArchipelagoEntity`.

## Recommended next steps (updated)

1. ✅ **Custom Hibernate `JavaType<UUID>` for `@Version` optimistic
   locking** — SHIPPED in `core/spring/jpa/entity/UuidVersionJavaType.java`
   and wired into `ArchipelagoEntity` (via `UuidVersionTypeContributor`
   + `@JdbcTypeCode(SqlTypes.UUID)`). Hibernate-side proof in
   `UuidVersionJavaTypeTest` (12 cases, all green — 10 unit, 2 that
   boot a real `StandardServiceRegistry` and assert the registry
   returns our type for `UUID.class`).
2. **1.1 — Migrate the pagination example to `ArchipelagoEntity`.**
   Switch `Beach` and `SeaShell` to extend `ArchipelagoEntity`
   (drop the inline `Long version` field), add a
   `V2__version_to_uuid.sql` migration that changes the `version`
   column from `bigint` to `uuid`, and update `ExampleApplicationIT`
   to assert the `UUID` version advances on update rather than the
   current `Long` advancement check. This is the integration-test
   proof that the SPI works against a real Hibernate + Postgres
   + Flyway stack, not just in unit tests.
3. **`SeaShellRepository.findPage(Pageable)`** — JPQL `SELECT new
   com.archipelago.seashell.example.dto.SeaShellRow(...)` plus a
   `countQuery` companion. Add a flat `SeaShellRow` DTO with a
   matching all-args constructor.
4. **`SeaShellController`** — `@PostMapping("/api/seashells/page")`
   taking `PaginationRequest`, calling the repository, mapping the
   result via `PaginationMapper.toResponse(...)`, returning
   `PaginationResponse<SeaShellRow>`. Add Springdoc `@Operation` /
   `@Tag` annotations so the generated OpenAPI spec is meaningful.
5. **`SeaShellControllerIT`** — `MockMvc` test against the
   Testcontainers Postgres that POSTs a `PaginationRequest` with
   sort, asserts the sorted/paged JSON.
6. **`core/react/pagination` library** — generic MUI X DataGrid
   wrapper plus a structural `PaginatedTypes<TRow>` adapter (to and
   from MUI's `paginationModel` / `sortModel` / `rowCount`). No
   dependency on a specific generated client. **SHIPPED
   2026-08-23** — see Session 3 of
   `dev-log/pagination/pagination-end-to-end-plan.md` and
   `dev-log/pagination/pagination-core-react-pagination.md`.
7. **`examples/seashell-island/react-ui`** — Vite + React + MUI, fetches
   via the generated OpenAPI client, renders `<PaginatedTable>`. Wire
   `examples:seashell-island:react-ui` into `settings.gradle` at this
   point. **SHIPPED 2026-08-23** — Session 4 of
   `dev-log/pagination/pagination-end-to-end-plan.md`; full log in
   `dev-log/pagination/pagination-consumer-react-ui.md`.
8. **Module Federation singleton entry** for `@mui/x-data-grid` —
   deferred until `federation-shared-config` lands. (Tracked
   separately in `atoll-open-questions.md` Q3.)
9. **Container image publishing** for the example's
   `spring-service` — not needed; the example is not deployed, only
   integration-tested. Document this in the example's README.
10. **Open questions** for the example, if any emerge: prefer
    seed-data (a `V3__seed.sql` migration, after the `V2` UUID
    version migration) once the controller exists, so the example
    works on a fresh `bootRun` with no additional setup.

## Change log (continued)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/UuidVersionJavaType.java` | 2026-08-06 11:18 | New. `extends UUIDJavaType implements VersionJavaType<UUID>`. Three methods (`seed`, `next`, `getComparator`) + `static final INSTANCE`. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/UuidVersionTypeContributor.java` | 2026-08-06 11:22 | New. `TypeContributor` that calls `contributeJavaType(UuidVersionJavaType.INSTANCE)` to override Hibernate's default `UUID.class → UUIDJavaType.INSTANCE` registration. Discovered via `META-INF/services`. |
| `core/spring/jpa/src/main/resources/META-INF/services/org.hibernate.boot.model.TypeContributor` | 2026-08-06 11:22 | New. ServiceLoader resource listing `com.archipelago.core.jpa.entity.UuidVersionTypeContributor`. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java` | 2026-08-06 11:18 | Added `@JdbcTypeCode(SqlTypes.UUID)` on the `version` field. Updated the class javadoc's "UUID optimistic-locking version" bullet to point at the new SPI. |
| `core/spring/jpa/src/test/java/com/archipelago/core/jpa/entity/UuidVersionJavaTypeTest.java` | 2026-08-06 11:25 | New. 12 JUnit 4 tests (no Spring, no Hibernate Session, no database). 10 unit cases verify the class hierarchy, the `VersionJavaType<UUID>` contract, the natural-order `Comparator` (sign-sensitive on the MSB), `seed`/`next` non-null, `next` ignores `current`, `seed` and `next` produce distinct values, `INSTANCE` is a singleton, and the inherited `wrap`/`unwrap` round-trip. 2 integration cases boot a real Hibernate `StandardServiceRegistry` (H2 dialect, no connection) and confirm the `JavaTypeRegistry` returns `UuidVersionJavaType.INSTANCE` for `UUID.class` (i.e. the `TypeContributor` did its job) and that the contributor class is a real `TypeContributor`. |
| `core/spring/jpa/build.gradle` | 2026-08-06 11:25 | Added `testImplementation 'org.mockito:mockito-core:5.14.2'` for the new unit test. Added explicit version (`:1.20.4`) to the pre-existing `testImplementation 'org.testcontainers:junit-jupiter'` line. Renamed the trailing comment to describe the actual runtime deps. |
| `core/spring/jpa/README.md` | 2026-08-06 11:20 | Added `UuidVersionJavaType` to the class summary table. Replaced the "Deferred work → UUID `@Version` column" section with a "UUID `@Version` column" section that documents the shipped SPI, the `@Version` wiring, the version semantics, and the migration path for existing `LongVersionedEntity` callers. Updated the "Usage → Extend the entity base" example to show `ArchipelagoEntity` as the default (with a note that `LongVersionedEntity` remains available). |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-06 11:26 | This file. Appended "Session 2 — UUID `@Version` SPI shipped" summary, marked recommended next step #1 as done, added #1.1 (migrate the example) as the next session, and added the change-log rows above. |

## Session 3 — UUIDv7 for multi-master replication (2026-08-06)

Session 2 shipped the `UuidVersionJavaType` SPI using
`UUID.randomUUID()` (v4) for the version value. This session
swaps the version value to **UUIDv7** (time-ordered) so that
multi-master replication conflict resolvers have a meaningful
tie-breaker.

### Why v4 was the wrong choice

The session-2 SPI used `UUID.randomUUID()`, which produces a v4
UUID whose bits carry no information about when the UUID was
created. In a multi-master replication topology, two nodes can
write to the same row concurrently; the conflict resolver needs a
deterministic tie-breaker for "which write wins." With a v4
version column the only tie-breaker is "whatever the database
wrote last," which is fragile under clock skew and gives the
resolver no information to work with.

### Why v7 is the right choice

UUIDv7 (RFC 9562 §4.4) embeds a 48-bit Unix millisecond
timestamp in the high bits plus a synchronized per-instance
monotonic counter. The result is a UUID that is
*lexicographically time-ordered*: `a.compareTo(b) < 0` iff
`a` was generated before `b`, even across processes and machines
(modulo wall-clock skew, which the database's own commit
timestamp also reflects). The conflict resolver's tie-breaker
becomes `MAX(version) GROUP BY row_id` and the comparison is
meaningful.

### Implementation

The change is small and surgical:

- `UuidVersionJavaType.seed(...)` and `next(...)` now delegate to a
  shared, thread-safe `TimeBasedEpochGenerator` from
  `com.fasterxml.uuid:java-uuid-generator` 5.1.0. The generator
  is the canonical Java UUID library (~10 years old, on Maven
  Central) and is what we use for the
  `Generators.timeBasedEpochGenerator()` call.
- A single `private static final TimeBasedEpochGenerator V7` per
  JVM. Per-call construction would defeat the generator's
  monotonic counter (each fresh instance would see a "new
  millisecond" and reset its entropy).
- The class javadoc now documents the v7 choice, the
  multi-master rationale, and the generator's contract
  (synchronized, monotonic, `IllegalStateException` if a single
  process generates more than 2^16 UUIDs in one millisecond).

### Dependency policy (the design decision)

`com.fasterxml.uuid:java-uuid-generator:5.1.0` is wired via
Gradle `api` scope (not `implementation`), so every consumer of
`:core:spring:jpa` that extends `ArchipelagoEntity` gets the
right version of the right library automatically. The
user-facing rationale: this framework is "opinionated full-stack
glue that fills the gaps between Spring / React / Redis / Postgres
/ Kafka" — same positioning as the other `api` deps in
`archipelago.spring-lib` (commons-lang3, snakeyaml,
jackson-dataformat-xml, symplegit, spring-boot-starter). Single
version pinned by the framework, zero-friction consumer adoption,
Gradle's `api` resolution forces version alignment if a consumer
adds the lib for an unrelated reason.

**Why not a Gradle property** for the version (the question I
raised in the session-3 plan and the user corrected me on):
`spring-boot.version` and `flyway.version` earn their property
place because they coordinate *many* transitive versions
(Spring Data, Jackson, Hibernate, Flyway plugins). `java-uuid-generator`
has no such fanout; the BOM-style "promote a single library"
pattern doesn't apply. Hard-coded `5.1.0` is consistent with
how single-artifact deps without a transitive fanout should be
declared. Consumers who really need a different version can
override in their own `dependencies` block (Gradle's resolution
will then fail fast if it conflicts with our `api` declaration,
which is the right safety net).

### Test additions

Added one new test that exercises the v7-specific property
that the multi-master tie-breaker depends on:

- **`versionIsLexicographicallyTimeOrdered()`** — generate
  1000 UUIDs back-to-back (alternating `seed` and `next`),
  assert each is strictly greater than the previous under
  `UUID.compareTo`. The test fails loud if a future refactor
  ever swaps the generator for a non-monotonic one.

The 12 existing tests continue to pass without changes — v7's
monotonic counter makes their assertions *more* true, not less.

### Verification status (session 3)

- **`./gradlew :core:spring:jpa:test` — PASSED.** 13 tests,
  0 failures, 0 ignored, 1.12s wall time. The new
  `versionIsLexicographicallyTimeOrdered()` test exercises the
  1000-iteration loop and confirms every generated UUIDv7 is
  strictly greater than the previous one — the property the
  multi-master conflict resolver depends on.
- The existing `hibernateRegistryPicksUuidVersionJavaTypeForUuidClass`
  test still passes: the `TypeContributor` runs, the
  `JavaTypeRegistry` returns `UuidVersionJavaType.INSTANCE`
  for `UUID.class`, and Hibernate's `(VersionJavaType) javaType`
  cast succeeds. The v7 swap is invisible to that path
  because the `JavaType<UUID>` contract is unchanged; only the
  values `seed`/`next` produce are different.

### Recommended next steps (updated)

1. ✅ **Custom Hibernate `JavaType<UUID>` for `@Version` optimistic
   locking** — SHIPPED (session 2) and now using UUIDv7 (session 3).
2. **1.1 — Migrate the pagination example to `ArchipelagoEntity`.**
   Same as before; unchanged. The example integration test is
   still the deferred proof that the SPI works against a real
   Hibernate + Postgres + Flyway stack, with the v7 values
   visible in the persisted rows.
3. **`SeaShellRepository.findPage(Pageable)`** — unchanged.
4. **`SeaShellController`** — unchanged.
5. **`SeaShellControllerIT`** — unchanged.
6. **`core/react/pagination` library** — unchanged.
7. **`examples/seashell-island/react-ui`** — unchanged.
8. **Module Federation singleton entry** for `@mui/x-data-grid` —
   unchanged.
9. **Container image publishing** for the example's
   `spring-service` — unchanged.
10. **Seed data migration** — unchanged (renumbered to
    `V3__seed.sql` in the session-2 list; the new session-3
    UUIDv7 version doesn't add a migration).

## Change log (continued)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/UuidVersionJavaType.java` | 2026-08-06 12:07 | Swapped `UUID.randomUUID()` for `V7.generate()` via `com.fasterxml.uuid.Generators.timeBasedEpochGenerator()`. Added a shared, thread-safe `private static final TimeBasedEpochGenerator V7` field. Class javadoc rewritten to document UUIDv7, the multi-master conflict-resolution rationale, and the generator's contract. |
| `core/spring/jpa/src/test/java/com/archipelago/core/jpa/entity/UuidVersionJavaTypeTest.java` | 2026-08-06 12:08 | Added `versionIsLexicographicallyTimeOrdered()` test (1000-iteration loop, asserts every UUID is strictly greater than the previous). All 12 pre-existing tests continue to pass without changes. |
| `core/spring/jpa/build.gradle` | 2026-08-06 12:08 | Added `api 'com.fasterxml.uuid:java-uuid-generator:5.1.0'` (hard-coded version, with a comment explaining the `api`-not-`implementation` choice and the framework-as-glue rationale). |
| `core/spring/jpa/README.md` | 2026-08-06 12:08 | Replaced the v4 "Version semantics" paragraph in the "UUID `@Version` column" section with a v7-aware paragraph that documents the time-ordered semantics, the multi-master tie-breaker, and the `api`-scoped dep. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-06 12:09 | This file. Appended "Session 3 — UUIDv7 for multi-master replication" summary (rationale, implementation, dep policy, test additions, verification status, updated recommended next steps, and the change-log rows above). |

## Session 4 — Example migrated to `ArchipelagoEntity` (2026-08-06)

The deferred follow-up from session 1's "Recommended next step #1.1" — and the explicit "Recommended next step #1" from the older `dev-log/core/core-spring-jpa-skeleton.md` — has landed in this session. The pagination example now consumes `:core:spring:jpa` end-to-end and the entities extend `ArchipelagoEntity` (UUID PK + UUIDv7 `@Version` via `UuidVersionJavaType` + auditing timestamps).

### What landed

- **The example service consumes the JPA lib** instead of redeclaring JPA / Flyway / Testcontainers deps. The `spring-boot-starter-data-jpa` comes transitively via `implementation project(':core:spring:jpa')`. The vendor-specific bits (`flyway-database-postgresql`, `org.postgresql:postgresql`, the Testcontainers vendor container) stay in the consumer — the lib is intentionally vendor-neutral.
- **The `jaxb-runtime` exclude moved from the example to the lib.** The Hibernate 6.6 + Gradle placeholder-bug workaround now lives on the dep declaration in `:core:spring:jpa/build.gradle`, so every consumer is shielded automatically. The per-service exclude that used to be in the example's `build.gradle` is gone (it became a no-op anyway once the dep moved to the lib).
- **`spring-boot-starter-data-jpa` is now `api` scope in the JPA lib** (was `implementation`). The JPA API (`jakarta.persistence.*`) is part of the lib's public contract — `ArchipelagoEntity` is a `@MappedSuperclass`, `ArchipelagoJpaRepository<T extends ArchipelagoEntity>` exposes the type bound, every consumer entity will reference `jakarta.persistence.*` annotations. With `api`, the JPA types land on every consumer's compile classpath automatically; with `implementation`, every consumer would have to redeclare the dep (defeating the point of a conventions lib). Sibling Spring libs (logger, form, monitor, authentication/google) assemble cleanly post-promote — they're a no-op for them since they don't depend on the JPA lib.
- **`@EqualsAndHashCode(of = "id")` moved to `ArchipelagoEntity`** (was on the subclass). Lombok's per-class processing can't see inherited fields, so `@EqualsAndHashCode(of = "id")` on a subclass was generating a warning ("This field does not exist") and producing an `equals`/`hashCode` that didn't include `id`. Moving the annotation to the parent (where the `id` field is declared) lets Lombok see the field, generates correct ID-based equality on the parent, and the subclass inherits it via standard Java bytecode semantics. The subclass annotations are gone.
- **`@NoArgsConstructor` added to `Beach` and `SeaShell`.** Java constructors are not inherited — `ArchipelagoEntity`'s `protected @NoArgsConstructor` exists on the parent only. Hibernate's `EntityInstantiatorPojoStandard` requires a no-args constructor on the concrete entity class, and `@AllArgsConstructor` on the subclass generates an all-args constructor only. Without an explicit `@NoArgsConstructor` on the subclass, Hibernate's read path (`findById`, `findAll`, JPQL `SELECT`) throws `InstantiationException: No default constructor for entity`. The first test run exposed this at `findById(shell.getId())`.
- **`Beach` and `SeaShell` extend `ArchipelagoEntity`** (UUID PK + UUIDv7 `@Version` + `createdAt`/`updatedAt` auditing). The inline `@Id`, `@Version`, `@UuidGenerator` Lombok, and the manual `Long @Version` field are gone. The `@PrePersist` callback on `SeaShell` for `sizeDisplayOrder` is preserved.
- **Repositories extend `ArchipelagoJpaRepository<T>`** (the framework's `@NoRepositoryBean` marker). Public API is identical to the prior `extends JpaRepository<T, UUID>`.
- **`V2__version_to_uuid.sql` migration** drops the `bigint version` column on both tables and adds a `uuid version` column with a `gen_random_uuid()` default, **plus** the `created_at` and `updated_at` `timestamptz` columns that `ArchipelagoEntity` contributes. (V1 only had the `version` column; the auditing columns are new in V2.) A fresh example has no data to backfill, so the migration is drop + add rather than `ALTER COLUMN ... TYPE` — the semantics change (monotonically-incrementing `Long` → lexicographically-time-ordered `UUIDv7`) is lossy for a direct type conversion. A real consumer with existing rows would need a per-row backfill migration (assigning UUIDv7 to each row, populating auditing columns from the row's last-update timestamp) — that is a consumer concern, not this example's.
- **IT (`ExampleApplicationIT`) updated to UUID semantics + auditing assertions.** The `assertEquals(0L, beachVersionAfterInsert)` check is now `assertNotNull(beachVersionAfterInsert)`. The `assertTrue(shellVersionAfterUpdate > shell.getVersion())` check is now `assertNotEquals(shellVersionBeforeUpdate, shellVersionAfterUpdate)` (UUID versions don't "increment"; they get replaced with a fresh UUIDv7). Two new auditing sanity checks verify `createdAt` / `updatedAt` are populated on insert and `updatedAt` is on-or-after `createdAt` after an update. The "Long @Version is a deviation from spec" Javadoc framing is gone — the deviation is resolved.

### Post-plan build fixes (encountered while running the build)

Seven build errors surfaced during verification, all fixed in this session:

1. **`flyway-database-postgresql: not found`** — the example's `build.gradle` declared the dep without a version (the prior `flyway-core` dep nearby was versionless, leaning on Spring Boot's BOM; the BOM is no longer applied to the example since `:core:spring:jpa` owns the JPA-side deps). Fixed by pinning the version via the same `flyway.version` Gradle property the JPA lib reads (default 10.20.0).
2. **`jakarta.persistence.*` not found at consumer compile time** — `spring-boot-starter-data-jpa` was declared as `implementation` in the JPA lib, so the JPA API wasn't transitive. Fixed by promoting to `api` scope (the design decision documented above).
3. **`springBootVersion` not defined** in the example's `build.gradle` — the testcontainers + spring-boot-testcontainers lines referenced a local variable that only existed in the JPA lib's build script. Fixed by re-reading the property in the example's script.
4. **Test classpath missing JUnit Jupiter + spring-boot-test + spring-test** — the `archipelago.spring-service` plugin's `configureDependencies` delegates to `SpringLibPlugin.configureDependencies`, which only adds JUnit 4 (`testImplementation 'junit:junit:4.12'`) and never had the spring-boot-test starter. The JPA lib deliberately does not propagate spring-boot-test as `api` (it would leak Testcontainers + spring-boot-test onto every consumer's main classpath). Fixed by adding `testImplementation "org.springframework.boot:spring-boot-starter-test:${springBootVersion}"` to the example, plus pinning `org.testcontainers:junit-jupiter:1.20.4` and `org.testcontainers:postgresql:1.20.4` (the prior build.gradle had no versions on those two, leaning on the BOM that no longer applies).
5. **`postgresql: not found`** (test runtime) — the `runtimeOnly 'org.postgresql:postgresql'` line had no version for the same BOM-not-applied reason. Fixed by pinning `42.7.4` (the version Spring Boot 3.4 ships via its BOM).
6. **Schema-validation: missing column [created_at] in table [beach]** — V2 only changed the `version` column; it didn't add the `created_at` and `updated_at` columns that `ArchipelagoEntity` declares. Fixed by adding them to V2 as `timestamptz NOT NULL DEFAULT now()`. The DEFAULT is a safe placeholder for a fresh example; the auditing listener overwrites it at insert / update time. A real consumer with existing rows would need a per-row backfill.
7. **`No default constructor for entity 'SeaShell'`** at `findById(shell.getId())` — `ArchipelagoEntity`'s `protected @NoArgsConstructor` is on the parent, and Java constructors are not inherited. `@AllArgsConstructor` on the subclass generates an all-args constructor only. Fixed by adding `@NoArgsConstructor` to both subclasses (Lombok generates a public no-args alongside `@AllArgsConstructor`).

### Verification status (session 4)

- **`:core:spring:jpa:assemble` — PASSED.** All 7 main-source files compile cleanly against Spring Boot 3.4.5 + Hibernate 6.6.13 + Spring Data JPA 3.4.5. The `AutoConfiguration.imports` file is processed correctly and the jar is built.
- **`:core:spring:jpa:test` — PASSED.** 13 tests, 0 failures, 0 ignored (the 12 pre-existing `UuidVersionJavaTypeTest` cases plus the v7 monotonicity test).
- **`:core:spring:pagination:test` — PASSED.** 12 tests, 0 failures. The mapper regression-check is green.
- **`:examples:seashell-island:spring-service:test` — PASSED.** 2 tests, 0 failures, 0 errors. The Testcontainers Postgres spins up, Flyway runs V1 + V2, the JPA schema-validation accepts the entity mappings, the `Beach` and `SeaShell` entities persist and read back correctly, the `@PrePersist`-populated `sizeDisplayOrder` column is set, the UUIDv7 `@Version` is assigned on insert and changes on update, and the auditing timestamps are populated. **This is the end-to-end proof that the `UuidVersionJavaType` SPI works against a real Hibernate + Postgres + Flyway stack**, not just in the unit tests of session 2.
- **Sibling Spring libs unaffected** — `:core:spring:logger`, `:core:spring:form`, `:core:spring:monitor`, `:core:spring:authentication:google` all assemble cleanly after the JPA starter's scope was promoted from `implementation` to `api`. The `api` promote is a no-op for them since none depend on `:core:spring:jpa`.
- **Docker required** for the example IT (`postgres:16-alpine` per `Testcontainers`). The JPA + pagination lib tests do not require Docker.

### Migration-path impact (the `LongVersionedEntity` question)

`LongVersionedEntity` (the `Long @Version` variant of `ArchipelagoEntity`) is **not** removed by this session. The reasoning:

1. The class is part of `:core:spring:jpa`'s public API; removing it would be a breaking change for any consumer that might already extend it (none ship today, but the API contract matters regardless).
2. Some real-world consumers may prefer Hibernate's standard `Long` version column (smaller storage, faster indexes, monotonically-incrementing tie-breaker semantics that the v7 SPI was specifically built to upgrade away from).
3. The class is the documented migration fallback for any consumer where the UUID-version SPI is not appropriate (e.g. legacy DB schemas that can't easily be re-migrated).

`LongVersionedEntity` ships in the lib but is no longer used by any example or test in this repo. A future session could remove it once the team is confident no consumer needs it.

### A note on `dev-log/core/core-spring-jpa-skeleton.md`

This dev-log entry was created by the **session that built `:core:spring:jpa`** and its "Recommended next step #1" was the one this session just completed. The older dev-log is two sessions out of date on the specific topic of this work (sessions 2 and 3 of `pagination-table-skeleton.md` are both about work `core-spring-jpa-skeleton.md` describes as "deferred" — that work has all landed). A future session could amend `core-spring-jpa-skeleton.md` to point at `pagination-table-skeleton.md` for the current state, or merge the two. Not done in this session — the user's ask was "the next step defined here" (the step), and the step is now landed.

### Recommended next steps (updated)

1. ✅ **Refactor `examples/seashell-island/spring-service` to consume the new lib** — SHIPPED in this session.
2. ✅ **Migrate the pagination example to `ArchipelagoEntity`** — SHIPPED in this session. The example is now on `ArchipelagoEntity` end-to-end; the V2 migration handles the version-column type change; the IT asserts UUID semantics.
3. **`SeaShellRepository.findPage(Pageable)`** — JPQL `SELECT new com.archipelago.seashell.example.dto.SeaShellRow(...)` plus a `countQuery` companion. Add a flat `SeaShellRow` DTO with a matching all-args constructor. Unchanged from prior sessions.
4. **`SeaShellController`** — `@PostMapping("/api/seashells/page")` taking `PaginationRequest`, calling the repository, mapping the result via `JpaPaginationMapper.toResponse(...)`, returning `PaginationResponse<SeaShellRow>`. Add Springdoc `@Operation` / `@Tag` annotations so the generated OpenAPI spec is meaningful. Unchanged.
5. ✅ **`SeaShellControllerIT`** — `MockMvc` test against the Testcontainers Postgres that POSTs a `PaginationRequest` with sort, asserts the sorted/paged JSON. **SHIPPED in Session 2 of `pagination-end-to-end-plan.md`** (renamed to `ShellPaginationControllerIT`; matches the Session 1 controller rename).
6. **`core/react/pagination` library** — generic MUI X DataGrid wrapper plus a structural `PaginatedTypes<TRow>` adapter (to and from MUI's `paginationModel` / `sortModel` / `rowCount`). No dependency on a specific generated client. **SHIPPED 2026-08-23** — Session 3 of `dev-log/pagination/pagination-end-to-end-plan.md`; full log in `dev-log/pagination/pagination-core-react-pagination.md`.
7. **`examples/seashell-island/react-ui`** — Vite + React + MUI, fetches via the generated OpenAPI client, renders `<PaginatedTable>`. Wire `examples:seashell-island:react-ui` into `settings.gradle` at this point. **SHIPPED 2026-08-23** — Session 4 of `dev-log/pagination/pagination-end-to-end-plan.md`; full log in `dev-log/pagination/pagination-consumer-react-ui.md`.
8. **Module Federation singleton entry** for `@mui/x-data-grid` — deferred until `federation-shared-config` lands. (Tracked separately in `atoll-open-questions.md` Q3.) Unchanged.
9. **Container image publishing** for the example's `spring-service` — not needed; the example is not deployed, only integration-tested. Unchanged.
10. **Seed data migration** — `V3__seed.sql` once the controller exists, so the example works on a fresh `bootRun` with no additional setup. Unchanged.
11. **Add a small unit test for `JpaPaginationMapper`** — mirrors the existing `PaginationMapperTest` shape. Was the only `:core:spring:jpa` class without a test after the lib shipped; still unclaimed. Easy to do, low priority.
12. **Vendor-specific Testcontainers base classes** (e.g. `PostgresTestcontainersSupport`, `MysqlTestcontainersSupport`) in `:core:spring:jpa`. Defer until a second vendor appears. Unchanged.
13. **Amend or merge `dev-log/core/core-spring-jpa-skeleton.md`** — its "Recommended next steps" list is now stale (sessions 2, 3, and 4 have all landed). Either point it at `pagination-table-skeleton.md` for the current state, or merge the two dev-logs. Low priority, doc-only.

## Change log (continued)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/jpa/build.gradle` | 2026-08-06 12:35 | Moved the `org.glassfish.jaxb:jaxb-runtime` exclude from the example to the lib (Hibernate 6.6 + Gradle placeholder-bug workaround now travels with the dep declaration). Added a new bullet to the lib's "Dependency policy" comment block explaining the design. Promoted `spring-boot-starter-data-jpa` from `implementation` to `api` scope (the JPA API is part of the lib's public contract). |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java` | 2026-08-06 12:40 | Added Lombok `@EqualsAndHashCode(of = "id")` at the parent class level. The annotation on the subclass (`@EqualsAndHashCode(of = "id")` on `Beach` / `SeaShell`) was generating a Lombok warning because Lombok's per-class processing can't see inherited fields, and the resulting `equals`/`hashCode` didn't include `id`. Moving the annotation to the parent fixes both. |
| `core/spring/jpa/README.md` | 2026-08-06 12:35 | Added a new bullet to the "Dependency policy" section documenting that the lib shields consumers from the Hibernate 6.6 jaxb-runtime placeholder bug. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-08-06 12:35 | Replaced the manual JPA + Flyway + Testcontainers declarations with `implementation project(':core:spring:jpa')` (the JPA starter + Flyway core + Testcontainers support now come transitively). Kept the vendor-specific bits: `implementation 'org.flywaydb:flyway-database-postgresql'` (pinned via `flyway.version` property), `runtimeOnly 'org.postgresql:postgresql:42.7.4'` (pinned explicitly since the BOM no longer applies), and the `testImplementation` Testcontainers vendor dep `org.testcontainers:postgresql:1.20.4`. Added `testImplementation "org.springframework.boot:spring-boot-starter-test:${springBootVersion}"` (the `archipelago.spring-service` plugin's `configureDependencies` only adds JUnit 4, not Jupiter — consumers that use Jupiter must wire the starter themselves). Pinned `org.testcontainers:junit-jupiter:1.20.4` (was unversioned). |
| `examples/seashell-island/spring-service/src/main/resources/db/migration/V2__version_to_uuid.sql` | 2026-08-06 12:35 | New. Drops the `bigint version` column on `beach` and `sea_shell`; adds a `uuid version` column with a `gen_random_uuid()` default; adds the `created_at` and `updated_at` `timestamptz` columns that `ArchipelagoEntity` contributes. The auditing columns are new in this migration (V1 didn't have them). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/Beach.java` | 2026-08-06 12:40 | Refactored to `extends ArchipelagoEntity`. Removed the inline `@Id`, `@Version`, `@UuidGenerator`, and the manual `Long @Version` field. Kept `@Getter @Setter` on the subclass (Lombok at the parent level only generates accessors for the parent's fields; subclass fields need their own). Added `@NoArgsConstructor` (Hibernate requires a no-args constructor on the concrete entity class, and Java constructors are not inherited from the parent's `protected @NoArgsConstructor`). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShell.java` | 2026-08-06 12:40 | Same refactor as `Beach.java` plus preservation of the `@PrePersist` callback for `sizeDisplayOrder`, the `Size` enum, the `discoveredAt` field, and the `@ManyToOne Beach` relationship. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/BeachRepository.java` | 2026-08-06 12:40 | Changed `extends JpaRepository<Beach, UUID>` to `extends ArchipelagoJpaRepository<Beach>`. Public API unchanged. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/SeaShellRepository.java` | 2026-08-06 12:40 | Same. |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/ExampleApplicationIT.java` | 2026-08-06 12:40 | Updated version assertions to UUID semantics (non-null on insert, `assertNotEquals` on update instead of `assertEquals(0L, ...)` and `assertTrue(... > ...)`). Added auditing sanity checks (`createdAt` / `updatedAt` non-null after persist; `updatedAt` on-or-after `createdAt` after an update). Updated the Javadoc to drop the "Long @Version is a deviation from spec" framing. |
| `examples/seashell-island/README.md` | 2026-08-06 12:40 | Updated the "What this example demonstrates" section to drop the "Long @Version is a deviation" framing — the example is now on `ArchipelagoEntity` end-to-end. Updated the "Layout" to reference both V1 and V2 migrations. |
| `examples/seashell-island/spring-service/README.md` | 2026-08-06 12:40 | Updated the "Domain" table to note that entities extend `ArchipelagoEntity` and that the `version` column is UUIDv7 (via `UuidVersionJavaType`). Updated the "Schema" section to reference the V2 migration. Updated the "Dependencies" section to mention `:core:spring:jpa` and explain the JPA + Flyway + Testcontainers refactor. |
| `dev-log/pagination/pagination-table-skeleton.md` | 2026-08-06 12:40 | This file. Appended "Session 4 — Example migrated to `ArchipelagoEntity`" summary (what landed, post-plan build fixes, verification status, migration-path impact on `LongVersionedEntity`, a note on `dev-log/core/core-spring-jpa-skeleton.md`, updated recommended next steps, and the change-log rows above). |
