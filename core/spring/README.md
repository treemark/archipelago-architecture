# core/spring

The shared Spring island aggregator. Owns the JPA-agnostic
base classes and contracts that every spring subproject
(`core:spring:jpa`, `core:spring:form`, `core:spring:web`,
...) depends on. The module is a leaf in the dependency
graph — it has no JPA, no Web, no form-specific concerns.
Anything JPA-aware lives in `core:spring:jpa`; anything
Web/HTTP-aware lives in `core:spring:web`; anything
form-aware lives in `core:spring:form`.

## What this module owns

| Class / interface | Role |
|-------------------|------|
| `SpringLib` | Marker class. Reserved for shared Spring components, base configurations, and common utilities that don't fit any of the JPA / Web / Form siblings. |
| `Versioned` | Marker interface (`UUID getVersion()`, `void setVersion(UUID)`) for entities that carry the framework's optimistic-locking `@Version` column. JPA-agnostic: `core:spring:jpa`'s `ArchipelagoEntity` implements it; `core:spring:form`'s `FormVersionApplier` requires it on the entity side of the form-update path. |
| `VersionApplier` | Static utility. The single line (`applyVersion(newVersion, entity)`) any service tier calls before `save` to make the optimistic lock fire. Throws `IllegalStateException` if the entity is not `Versioned`. The form lib's `FormVersionApplier` is a one-line forwarder on top of this. |

## Why these classes live here (not in a dedicated `core/spring/versioned` module)

The framework has no other code that needs the
`Versioned` / `VersionApplier` pair today. Promoting them
to a new Gradle module would add build-graph complexity
(modules include, settings, a separate `build.gradle`, a
separate `version` bump cycle, a separate README) for a
single interface and a single static utility. A future
session that grows the contract (e.g. a JPA-agnostic
audit-timestamp marker, or a non-UUID version column) can
re-evaluate; the package is small enough that the move is
mechanical.

The package — `com.archipelago.core.spring` — is the
archipelago's "shared Spring island base" namespace. New
JPA-agnostic, Web-agnostic, Form-agnostic classes that are
useful to more than one spring subproject belong here.

## Dependency rules

- **Leaf module.** No deps on `core:spring:jpa`,
  `core:spring:web`, `core:spring:form`, or any other
  spring subproject. The dependency direction is one-way:
  children depend on this module, never the other way
  around.
- **JPA-agnostic.** The `Versioned` interface does not
  reference any `jakarta.persistence.*` type. The JPA
  integration (`@Version`, `UuidVersionJavaType`,
  `ArchipelagoEntity`) is the consuming `core:spring:jpa`
  module's responsibility.
- **Web-agnostic.** No `org.springframework.web.*` imports
  here; HTTP concerns belong in `core:spring:web` or
  `core:spring:form`.
- **Lombok available.** The aggregator's
  `allprojects { apply plugin: 'archipelago.spring-lib' }`
  applies Lombok + `spring-boot-starter` to this module and
  every subproject, so this module's classes can use
  Lombok annotations freely.

## See also

- `core:spring:jpa/README.md` — the JPA integration
  (`ArchipelagoEntity implements Versioned`,
  `UuidVersionJavaType`).
- `core:spring:form/README.md` — the form integration
  (`FormVersioned` is a sub-interface of `Versioned`;
  `FormVersionApplier` is a one-line forwarder on top of
  `VersionApplier`).
- `dev-log/forms-end-to-end-plan.md` "Framework
  follow-up: `Versioned` extracted to `core:spring`" —
  the rationale for the move.
