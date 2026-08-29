# core/spring/jpa

Vendor-neutral JPA conventions for the archipelago framework. The
JPA-flavoured counterpart of `core/spring/pagination`.

## Purpose

Defines the reusable, JPA-flavoured building blocks that every Spring
service in the archipelago should follow:

| Class | Role |
|-------|------|
| `ArchipelagoEntity` | `@MappedSuperclass` with UUID PK, UUID `@Version` (via `UuidVersionJavaType`), and `createdAt` / `updatedAt` auditing timestamps. Implements `Versioned` (from `core:spring`). |
| `UuidVersionJavaType` | Hibernate `VersionJavaType<UUID>` SPI — the missing piece that lets `ArchipelagoEntity` use a UUID version column without a `ClassCastException` at startup |
| `ArchipelagoJpaRepository` | Marker interface (`@NoRepositoryBean`) for framework-managed Spring Data JPA repositories |
| `JpaPaginationMapper` | `Page<T> → PaginationResponse<T>` adapter (replaces the one-liner in `core/spring/pagination/README.md`); also composes a JPA `Specification<T>` from a list of wire-level `FilterCriteria` and an optional `searchText` (Session C's type-ahead search) via a per-projection `ColumnResolver<T>` |
| `JpaConfiguration` | `@Configuration` enabling JPA auditing, transaction management, and repository scanning |
| `TestcontainersSupport` | Composed annotation bundling `@SpringBootTest` + `@Testcontainers` + `@AutoConfigureTestDatabase(NONE)` |
| `AbstractTestcontainersIT` | Base class alternative for tests that need shared fixture setup |

## Dependency policy

- **Depends on `core:spring` for the `Versioned` contract.**
  The `Versioned` marker interface is JPA-agnostic and
  lives in `core:spring`. `ArchipelagoEntity implements
  Versioned`; the JPA `@Version` integration (via
  `UuidVersionJavaType`) is this module's contribution
  on top of the JPA-agnostic contract. A future
  non-JPA persistence module (e.g. a Mongo or JDBC
  adapter) would also implement `Versioned` on its
  entities, and form DTOs that use that module's
  entities would work against them unchanged — the
  service tier's `entity.setVersion(form.getVersion())`
  is the same strongly-typed call regardless of which
  persistence engine backs the entity.
- **Vendor-neutral.** No JDBC driver, no `flyway-database-<vendor>`
  module, no `@Container PostgreSQLContainer`. The consuming service
  picks its own database.
- **Version-property driven.** No `io.spring.dependency-management`
  plugin. Spring Boot version is read from the framework-wide
  `spring-boot.version` Gradle property (set in `gradle.properties`).
  Flyway version is pinned via `flyway.version` with a documented
  default.
- **Shields consumers from the Hibernate 6.6 `jaxb-runtime`
  placeholder bug.** The `org.glassfish.jaxb:jaxb-runtime:0.0.1-SNAPSHOT`
  transitive that Hibernate's POM declares fails Gradle strict
  resolution on every consumer. The `exclude` lives on the dep
  declaration here, so any service that pulls in `:core:spring:jpa`
  is shielded automatically — no per-service workaround needed.
  See https://github.com/hibernate/hibernate-orm/issues/7300.
- **JPA-aware, persistence-engine-agnostic.** We depend on
  `spring-boot-starter-data-jpa` (which transitively brings Hibernate 6
  + `spring-data-commons`). We do not assume Postgres.
- **Pagination-aware.** We depend on `core:spring:pagination` (the
  JPA-free wire contract) and provide a JPA-side adapter. We do **not**
  reverse the dependency.

## What this module is NOT

- **Not a database driver.** The Postgres driver, MySQL driver, etc.
  stay in the consuming service's `build.gradle` as `runtimeOnly`.
- **Not a vendor-specific Flyway module.** `flyway-core` is wired
  here; `flyway-database-postgresql`, `flyway-database-mysql`, etc.
  stay in the consuming service.
- **Not a repository.** This lib provides the marker interface
  `ArchipelagoJpaRepository`. The actual repositories (`BeachRepository`,
  `OrderRepository`, ...) live in the consuming service.
- **Not an entity.** This lib provides the base classes. The actual
  entities live in the consuming service.
- **Not a JPA-flavoured pagination wire contract.** The pagination
  lib stays JPA-free. The JPA side adapts to it via
  `JpaPaginationMapper`.

## Usage

### 1. Add the dependency

```groovy
// In your spring-service's build.gradle
dependencies {
    implementation project(':core:spring:jpa')
    runtimeOnly 'org.postgresql:postgresql'                     // vendor driver
    implementation 'org.flywaydb:flyway-database-postgresql'    // vendor Flyway module
}
```

### 2. Extend the entity base

```java
@Entity
@Table(name = "beach")
public class Beach extends ArchipelagoEntity {
    private String name;
    private String region;
    // ... getters / setters via Lombok @Getter @Setter ...
}
```

> **Framework invariant:** UUID is the only supported
> `@Version` type. There is no `Long @Version` variant. The
> historical `LongVersionedEntity` (the `Long`-version
> counterpart of `ArchipelagoEntity`) was removed once
> `UuidVersionJavaType` shipped and every entity in the
> repository used `ArchipelagoEntity`. See
> `dev-log/forms-end-to-end-plan.md` "Concurrent cleanup:
> `LongVersionedEntity` removal" for the rationale. If a
> future caller needs a different version-column type, the
> framework's contract is `Versioned` + a fresh SPI
> implementation; the answer is not to reintroduce
> `LongVersionedEntity`.

### 3. Extend the repository marker

```java
public interface BeachRepository extends ArchipelagoJpaRepository<Beach> { }
```

### 4. Adapt JPA `Page` to the pagination contract

```java
@PostMapping("/api/beaches/page")
public PaginationResponse<BeachRow> page(@RequestBody PaginationRequest req) {
    Pageable pageable = PaginationMapper.toPageable(req);
    return JpaPaginationMapper.toResponse(beachRepository.findPage(pageable));
}
```

### 5. Write a Testcontainers integration test

```java
@TestcontainersSupport
class BeachRepositoryIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    BeachRepository repo;

    @Test
    void persistsAndReadsBack() {
        // ...
    }
}
```

## UUID `@Version` column

`ArchipelagoEntity` declares its `version` field as `UUID @Version`.
Hibernate 6 does **not** ship a `VersionJavaType<UUID>` out of the box
— only the integer / long / short / timestamp variants are recognised
by `EntityVersionMappingImpl` — so the lib ships
`UuidVersionJavaType` to supply the contract. It extends Hibernate's
own `UUIDJavaType` (so all the bind/extract and JdbcType-selection
behaviour is inherited unchanged) and adds the two
`VersionJavaType` methods plus a natural-order `Comparator<UUID>`.

The wiring on `ArchipelagoEntity` is:

```java
@Version
@JdbcTypeCode(SqlTypes.UUID)
@Type(UuidVersionJavaType.class)
@Column(name = "version", nullable = false, updatable = true)
private UUID version;
```

Version semantics: the field is seeded with a **UUIDv7**
(time-ordered) UUID on insert and replaced with a fresh UUIDv7 on
every update. UUIDv7 embeds a 48-bit Unix millisecond timestamp in
the high bits plus a synchronized per-instance monotonic counter, so
the resulting UUIDs are *lexicographically time-ordered* —
`a.compareTo(b) < 0` iff `a` was generated before `b`. The
generator (`com.fasterxml.uuid:java-uuid-generator`'s
`TimeBasedEpochGenerator`) is thread-safe and guarantees strictly
increasing UUIDs even within a single millisecond.

**Why v7, not v4 (random):** in a multi-master replication
topology, two nodes can write to the same row concurrently. The
conflict resolver needs a deterministic tie-breaker for "which
write wins"; with v4 the only tie-breaker is "whatever the
database wrote last," which gives the resolver no information.
With v7 the tie-breaker becomes
`MAX(version) GROUP BY row_id` and the comparison is meaningful.
The `java-uuid-generator` library is wired via Gradle `api` scope
on this lib (hard-coded `5.1.0`), so every consumer that extends
`ArchipelagoEntity` gets the right version of the right library
automatically — this is the framework's "opinionated full-stack
glue" positioning. See
`dev-log/pagination-table-skeleton.md` "Session 3" for the
rationale.

Migration path: the historical migration from `LongVersionedEntity`
(the `Long @Version` variant) to `ArchipelagoEntity` is
complete. The `Beach` and `SeaShell` entities in the pagination
example already extend `ArchipelagoEntity` (UUID version); the
`ExampleApplicationIT` asserts the version is a non-null UUID
that changes on update, not a monotonic `Long` counter. The
`bigint → uuid` Flyway migration is in `V2__version_to_uuid.sql`
in the example's migration set. No further migration work is
expected.

See `dev-log/pagination-table-skeleton.md` "Spec deviations —
@Version column type" for the upstream Hibernate issue and the
historical rationale for the `Long`-fallback design (which is
the design `UuidVersionJavaType` replaced).

## Auto-configuration

`JpaConfiguration` is registered via
`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`,
so it applies to every Spring Boot service that has
`spring-boot-starter-data-jpa` on the classpath (i.e. every consumer
of `:core:spring:jpa`). Callers that need to opt out can use
`@SpringBootApplication(exclude = JpaConfiguration.class)`.

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.
