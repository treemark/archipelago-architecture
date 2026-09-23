# core/spring/jpa skeleton

> **Status note (2026-08-06):** the "Recommended next steps" list at
> the bottom of this entry is now stale. The follow-up sessions all
> landed in `dev-log/pagination/pagination-table-skeleton.md`:
>
> - **#1 (refactor `examples/seashell-island/spring-service` to consume the lib)**
>   — SHIPPED in `pagination-table-skeleton.md` session 4.
> - **#2 (custom `VersionJavaType<UUID>` SPI)** — SHIPPED in session 2 of
>   the same dev-log; refined to UUIDv7 in session 3.
> - **#5 (unit test for `JpaPaginationMapper`)** — still unclaimed; the
>   lib's test coverage today is the 13 `UuidVersionJavaTypeTest` cases
>   only.
>
> For the current state of the JPA conventions lib (including the
> UUIDv7 `@Version` SPI, `ArchipelagoEntity`, `ArchipelagoJpaRepository`,
> `JpaPaginationMapper`, the V2 example migration, the per-consumer
> jaxb-runtime shield, and the `spring-boot-starter-data-jpa` `api`
> scope) see `pagination-table-skeleton.md` "Session 4" and the
> `core/spring/jpa/README.md`. A future session could merge the two
> dev-logs or repurpose this file as a pure module-history log.

## Summary

Created the `core/spring/jpa` module — the framework's vendor-neutral
JPA conventions library. This is the JPA-flavoured counterpart of
`core/spring/pagination` and the place where every Spring service
that uses JPA should source its entity base, repository base, JPA
configuration, and Testcontainers test-support.

**Scope of this session**: populated the lib's `build.gradle` and
`src/` tree, and updated the `core/spring/pagination/README.md`
footnote to point at the new `JpaPaginationMapper`. The
`examples/seashell-island/spring-service` refactor (switching its manual
JPA + Testcontainers + Flyway-core declarations for
`implementation project(':core:spring:jpa')`, and migrating the
`Beach` / `SeaShell` entities to extend the new base) is **deferred
to a follow-up session** — see "Recommended next steps" below.

### Key design decisions

- **Vendor-neutral.** No JDBC driver, no
  `flyway-database-<vendor>` module, no `@Container
  PostgreSQLContainer`. The lib wires `flyway-core` (vendor-agnostic)
  only. The Postgres driver + `flyway-database-postgresql` stay in
  `examples/seashell-island/spring-service/build.gradle`.
- **No `io.spring.dependency-management` plugin.** All Spring
  versions come from explicit `spring-boot.version` (now set to
  `3.4.5` in `gradle.properties` — previously commented out, so any
  consumer of the version would have fallen through to the plugin's
  hardcoded `'3.4.6'` default). Flyway version is pinned via
  `flyway.version` with a `10.20.0` default.
- **Two entity base classes** to paper over Hibernate 6's missing
  `VersionJavaType<UUID>` support:
  - `ArchipelagoEntity` — UUID PK + UUID `@Version` + timestamps.
    Declared as the long-term target. Currently non-functional
    (Hibernate throws `ClassCastException` at insert because
    `UUIDJavaType` is not a `VersionJavaType`).
  - `LongVersionedEntity` — UUID PK + `Long` `@Version` + timestamps.
    Works today. The pagination example's `Beach` / `SeaShell`
    entities are the first migration candidates.
  See `dev-log/pagination/pagination-table-skeleton.md` "Spec deviations — @Version
  column type" for the upstream Hibernate issue and the eventual SPI
  fix that lets the two bases collapse.
- **Pagination adapter lives here, not in the pagination lib.** The
  pagination lib stays JPA-agnostic. `JpaPaginationMapper` adapts
  `org.springframework.data.domain.Page<T>` to
  `com.archipelago.core.pagination.model.PaginationResponse<T>`.
- **Testcontainers support is composed, not opinionated.** A
  `@TestcontainersSupport` annotation bundles `@SpringBootTest` +
  `@Testcontainers` + `@AutoConfigureTestDatabase(NONE)`. The
  vendor container (`PostgreSQLContainer`, `MySQLContainer`, ...)
  stays in the consuming test, so the lib is genuinely
  vendor-neutral.
- **Auto-configuration via Spring Boot's imports file.** The
  `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  file lists `JpaConfiguration` so the auditing / transaction /
  repository-scanning wiring applies to every consumer that pulls in
  `:core:spring:jpa`, without each service having to `@Import` it.
- **`@NoRepositoryBean` marker interface** for the framework's
  repositories. `ArchipelagoJpaRepository<T extends ArchipelagoEntity>`
  extends `JpaRepository<T, UUID>`. Future cross-cutting concerns
  (auditing, soft-delete, multi-tenancy) plug in via this seam.

### What landed

- `core/spring/jpa/build.gradle` — JPA starter (property-driven
  version), Flyway core, Testcontainers (test scope). Depends on
  `core:spring:pagination`.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java`
  — UUID PK + UUID `@Version` (deferred) + auditing timestamps.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/LongVersionedEntity.java`
  — UUID PK + `Long` `@Version` (works today) + auditing timestamps.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java`
  — `@NoRepositoryBean` marker interface.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java`
  — `Page<T> → PaginationResponse<T>` adapter.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/config/JpaConfiguration.java`
  — `@EnableJpaAuditing` + `@EnableTransactionManagement` +
  `@EnableJpaRepositories`. Registered as Spring Boot
  auto-configuration.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/testing/TestcontainersSupport.java`
  — composed annotation for JPA integration tests.
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/testing/AbstractTestcontainersIT.java`
  — base class alternative for tests with shared fixture setup.
- `core/spring/jpa/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
  — registers `JpaConfiguration` for auto-config opt-in.
- `core/spring/jpa/README.md` — module documentation.
- `gradle.properties` — `spring-boot.version=3.4.5` uncommented
  (was previously a comment, so all version reads fell through to
  the plugin's `'3.4.6'` hardcoded default).
- `settings.gradle` — `include("core:spring:jpa")` added.
- `core/spring/pagination/README.md` — the "one-liner in the caller"
  footnote updated to point at `JpaPaginationMapper`.

## Post-plan skeleton fixes (encountered while running the build)

### 1. `TestcontainersSupport` referenced test-scope classes from `src/main/java`

First compile attempt failed with
`package org.springframework.boot.test.autoconfigure.jdbc does not exist`
and two sibling errors for `@SpringBootTest` and
`org.testcontainers.junit.jupiter.Testcontainers`. Root cause: the
test-support annotations live in `src/main/java` (so they can be
referenced as public API by consumers), but the deps
(`spring-boot-test`, `spring-boot-test-autoconfigure`, Testcontainers)
were only declared in `testImplementation` — i.e. on the test
classpath, not the main classpath.

Fix: added the three deps as `compileOnly` (not `implementation`).
Consumers do **not** transitively drag `spring-boot-test` +
Testcontainers onto their own main classpath — the leak the choice
of `compileOnly` avoids. The `testImplementation` block is kept
for the lib's own future tests (none yet; the deferred
`JpaPaginationMapperTest` is the obvious first user).

### 2. `JpaPaginationMapper` assumed an all-args constructor

`PaginationResponse` is a `@Data` Lombok class with non-final
fields; Lombok does **not** generate an all-args constructor in
that case. The mapper tried
`new PaginationResponse<>(content, totalCount)` and failed with
`cannot infer type arguments for PaginationResponse<> ... actual
and formal argument lists differ in length`. Fixed by using the
no-args constructor + setters, with a one-line comment documenting
why the all-args form was avoided. The Javadoc example block in
the same file was kept as the public API (it shows the
`JpaPaginationMapper.toResponse(...)` call, which is the public
contract; only the *internal* constructor call changed).

### 3. `JpaConfiguration` had a dead static block

Earlier draft included a `static { ... }` block that touched
`ConditionalOnMissingBean` / `ConditionalOnProperty` class names
in a no-op fashion (a cargo-cult trick to suppress "unused import"
warnings). The block was removed; the imports were also removed
since neither annotation is actually applied to anything in the
file. The Javadoc note about *why* the auditing class is not
`@ConditionalOnMissingBean`-ed is preserved in the class-level
comment.

### 4. `archipelago.spring-lib` re-declared `src/main/resources`, breaking `processResources`

First full `assemble` run failed with
`Entry META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports is a duplicate but no duplicate handling strategy has been set`.
Root cause: `SpringLibPlugin.apply` re-declared `src/main/resources`
as a `srcDir` (line 35 of the old plugin source) on top of the
default that `java-library` already provides. This was a latent
bug that the other Spring libs (pagination, logger, monitor, form,
authentication/google) never surfaced because they all have empty
`src/main/resources/` directories. The new `core/spring/jpa` lib
is the first `archipelago.spring-lib` consumer to ship a
non-empty `src/main/resources/`, and the duplicate-strategy
default (`EXCLUDE`) was not enough for the duplicate to resolve
silently.

Fixed by removing the redundant `sourceSets { main { ... } }`
block in `SpringLibPlugin` (it was a no-op for `src/main/java`
and harmful for `src/main/resources`). The fix mirrors the
analogous comment in `SpringServicePlugin.apply` ("Intentionally
NOT redeclaring the default source dirs"). A long-form Javadoc
note was added in the plugin explaining the bug, the trigger
condition (non-empty `src/main/resources/`), and the gotcha
("Do not add the re-declaration back without also setting a
`duplicatesStrategy` on `processResources`").

Regression-checked by assembling all five other Spring libs
(logger, form, monitor, authentication/google, pagination) and
running the pagination test suite (12 mapper cases) — all green.
The plugin fix is therefore a safe no-op for existing consumers.

## Verification status (final)

- **`./gradlew :core:spring:jpa:compileJava` — PASSED.** All
  7 main-source files compile cleanly against Spring Boot 3.4.5
  + Hibernate 6 + Spring Data JPA.
- **`./gradlew :core:spring:jpa:assemble` — PASSED.** The
  `AutoConfiguration.imports` file is processed correctly and
  the jar is built.
- **`./gradlew :core:spring:pagination:test` — PASSED.** All 12
  existing `PaginationMapperTest` cases still pass after the
  `SpringLibPlugin` source-set fix (regression check).
- **Sibling libs unaffected** — `:core:spring:logger`,
  `:core:spring:form`, `:core:spring:monitor`,
  `:core:spring:authentication:google` all assemble cleanly
  after the plugin change.

The lib ships unverified at runtime (no test suite of its own
yet). The deferred work item #5 below covers the obvious first
test (`JpaPaginationMapperTest`, mirrors the existing pagination
mapper test).

## Recommended next steps

1. **Refactor `examples/seashell-island/spring-service` to consume the
   new lib.** Drop the manual `spring-boot-starter-data-jpa`,
   `flyway-core`, and Testcontainers lines from
   `examples/seashell-island/spring-service/build.gradle` and replace them
   with `implementation project(':core:spring:jpa')`. The Postgres
   driver + `flyway-database-postgresql` stay (vendor-specific). The
   `Beach` and `SeaShell` entities migrate to
   `extends LongVersionedEntity`. Run
   `./gradlew :examples:seashell-island:spring-service:test` to verify a
   green build (requires Docker for the Testcontainers Postgres).
2. **Implement the custom `VersionJavaType<UUID>` SPI.** ~50–100 LOC
   in this lib. Once it lands, `LongVersionedEntity` becomes
   redundant and every consumer can collapse to
   `extends ArchipelagoEntity`. Track the upstream Hibernate issue
   referenced in the pagination-table-skeleton dev-log.
3. **Wire `JpaConfiguration` into `archipelago.spring-service` as an
   opt-in default** (e.g. `id 'archipelago.spring-service'` auto-imports
   it, but `@SpringBootApplication(exclude = JpaConfiguration.class)`
   is always available). Defer until a second consumer validates the
   design.
4. **Vendor-specific Testcontainers base classes** (e.g.
   `PostgresTestcontainersSupport`, `MysqlTestcontainersSupport`).
   Defer until a second vendor appears.
5. **Add a small unit test for `JpaPaginationMapper`** (mirrors the
   existing `PaginationMapperTest` shape). Easy to do, was deferred
   only because the lib ships unverified this session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `gradle.properties` | 2026-08-06 11:00 | Uncommented `spring-boot.version=3.4.5`. Previously a comment, so all version reads fell through to the plugin's `'3.4.6'` hardcoded default. |
| `settings.gradle` | 2026-08-06 11:00 | Added `include("core:spring:jpa")` after the existing `include("core:spring:pagination")` line. |
| `core/spring/jpa/build.gradle` | 2026-08-06 11:00 | Replaced the stale pagination-stub content with the real JPA conventions build: `archipelago.spring-lib` plugin, `core:spring:pagination` project dep, `spring-boot-starter-data-jpa` (version from property), `flyway-core` (version from property with default), Testcontainers test deps. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java` | 2026-08-06 11:01 | New. `@MappedSuperclass` with UUID PK (`@UuidGenerator`), UUID `@Version` (deferred), `createdAt` / `updatedAt` auditing. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/LongVersionedEntity.java` | 2026-08-06 11:01 | New. Same as `ArchipelagoEntity` but with `Long` `@Version` (works in Hibernate 6 today). |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java` | 2026-08-06 11:01 | New. `@NoRepositoryBean` marker interface extending `JpaRepository<T, UUID>`. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java` | 2026-08-06 11:01 | New. `Page<T> → PaginationResponse<T>` static adapter. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/config/JpaConfiguration.java` | 2026-08-06 11:02 | New. `@EnableJpaAuditing` + `@EnableTransactionManagement` + `@EnableJpaRepositories`. Registered as Spring Boot auto-configuration. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/testing/TestcontainersSupport.java` | 2026-08-06 11:02 | New. Composed annotation: `@SpringBootTest` + `@Testcontainers` + `@AutoConfigureTestDatabase(NONE)`. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/testing/AbstractTestcontainersIT.java` | 2026-08-06 11:02 | New. Base class alternative for tests with shared fixture setup. |
| `core/spring/jpa/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-08-06 11:02 | New. Registers `JpaConfiguration` for auto-config opt-in. |
| `core/spring/jpa/README.md` | 2026-08-06 11:02 | New. Module doc: purpose, dependency policy, what it's not, usage, deferred UUID `@Version` work, auto-config notes, versioning. |
| `core/spring/pagination/README.md` | 2026-08-06 11:02 | Updated the "one-liner in the caller" footnote to point at `JpaPaginationMapper` in the JPA lib. |
| `dev-log/core/core-spring-jpa-skeleton.md` | 2026-08-06 11:02 | This file. |
| `core/spring/jpa/build.gradle` | 2026-08-06 11:04 | Added `compileOnly` deps for `spring-boot-test`, `spring-boot-test-autoconfigure`, and `org.testcontainers:junit-jupiter` so the test-support annotations (shipped in `src/main/java` for use as public API) compile. Test scope remains `testImplementation` for the lib's own future tests. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java` | 2026-08-06 11:05 | Switched the response construction to no-args ctor + setters. `PaginationResponse` is a `@Data` class with non-final fields, so Lombok does not generate an all-args constructor. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/config/JpaConfiguration.java` | 2026-08-06 11:03 | Removed the dead `static { }` block and the unused `ConditionalOnMissingBean` / `ConditionalOnProperty` imports (cargo-cult from the initial draft). Javadoc note preserved. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringLibPlugin.groovy` | 2026-08-06 11:06 | Removed the redundant `sourceSets { main { ... } }` re-declaration. The `java-library` plugin already registers `src/main/java` and `src/main/resources`; re-declaring the resources dir made `processResources` fail on the first non-empty `src/main/resources/` consumer (the new `core/spring/jpa` lib). Mirrors the analogous comment already present in `SpringServicePlugin`. |
| `dev-log/core/core-spring-jpa-skeleton.md` | 2026-08-06 11:07 | Appended a "Post-plan skeleton fixes" section and a "Verification status (final)" section documenting the four build-time fixes and the green regression check across all five other Spring libs + the pagination test suite. |
| `dev-log/core/core-spring-jpa-skeleton.md` | 2026-08-06 12:32 | Added the "Status note (2026-08-06)" blockquote at the top, pointing readers at `pagination-table-skeleton.md` sessions 2, 3, and 4 for the current state of the JPA conventions lib. The five-item "Recommended next steps" list at the bottom of this entry is now stale and intentionally not updated — the accurate source of truth is the other dev-log. |
