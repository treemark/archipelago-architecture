# core/spring

The shared Spring island aggregator. Owns the JPA-agnostic
base classes and contracts that every spring subproject
(`core:spring:jpa`, `core:spring:form`, `core:spring:web`,
`core:spring:authentication`, `core:spring:authentication:google`,
`core:spring:atoll`, ...) depends on. The module is a leaf in
the dependency graph — it has no JPA, no Web, no form-specific
concerns. Anything JPA-aware lives in `core:spring:jpa`; anything
Web/HTTP-aware lives in `core:spring:web`; anything
form-aware lives in `core:spring:form`; anything
auth-identity-aware lives in `core:spring:authentication` (with
the `:google` sibling providing IdP-specific verification); anything
atoll-shape BFF plumbing lives in `core:spring:atoll`.

## What this module owns

| Class / interface | Role |
|-------------------|------|
| `SpringLib` | Marker class. Reserved for shared Spring components, base configurations, and common utilities that don't fit any of the JPA / Web / Form siblings. |
| `Versioned` | Marker interface (`UUID getVersion()`, `void setVersion(UUID)`) for entities that carry the framework's optimistic-locking `@Version` column. JPA-agnostic: `core:spring:jpa`'s `ArchipelagoEntity` implements it; form DTOs `implements Versioned` directly (no form-specific sub-interface). |

## Why `Versioned` lives here

The framework has no other code that needs the
`Versioned` contract today. Promoting it to a new
Gradle module would add build-graph complexity
(modules include, settings, a separate `build.gradle`,
a separate `version` bump cycle, a separate README)
for a single interface. A future session that grows
the contract (e.g. a JPA-agnostic audit-timestamp
marker, or a non-UUID version column) can re-evaluate;
the package is small enough that the move is
mechanical.

The package — `com.archipelago.core.spring` — is the
archipelago's "shared Spring island base" namespace. New
JPA-agnostic, Web-agnostic, Form-agnostic classes that are
useful to more than one spring subproject belong here.

### What is intentionally NOT here

- **No applier helper.** Earlier sessions added a
  `VersionApplier` static utility that wrapped
  `setVersion(UUID)` in a runtime `instanceof Versioned`
  check, with the second parameter typed `Object` so
  the check could fire. That class is gone — see
  `dev-log/forms-end-to-end-plan.md` "Framework
  follow-up: remove `VersionApplier` /
  `FormVersioned` / `FormVersionApplier`" for the
  rationale. The compiler already knows the entity is
  `Versioned` (it `extends ArchipelagoEntity implements
  Versioned`); the call site can write
  `entity.setVersion(uuid)` directly. Helpers that
  hide a strongly-typed call behind a weakly-typed
  facade violate the framework's strong-typing value
  (see `documentation/architecture/fundamentals.md`
  §"Framework values" → "Strong typing over weak
  typing").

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
- `core:spring:form/README.md` — the form integration.
  Form DTOs `implements Versioned` directly; the
  service tier does the version copy on the entity
  (`entity.setVersion(form.getVersion())`) plus an
  explicit version-equality check that throws
  `ObjectOptimisticLockingFailureException` on
  mismatch. See the form README's "Optimistic
  locking" section for the full mechanism.
- `core:spring:authentication/README.md` — the
  provider-agnostic authentication aggregator (SPI +
  filter + entry point + typed exceptions + auto-configured
  `GET /api/auth/me`). Sibling
  `core:spring:authentication:google/README.md` is the
  first provider impl (Google ID-token verification).
  Both were lifted into `core/` per the Session-3 plan's
  horizontal-vs-vertical rule (see
  `dev-log/authentication/authentication-atoll-integration-plan.md`).
- `core:spring:atoll/README.md` — the atoll-shape BFF
  library (`IslandDescriptor` + `GET /api/atoll/remotes`
  auto-config). Sibling to the React-side
  `core:react:atoll`.
- `dev-log/forms-end-to-end-plan.md` "Framework
  follow-up: `Versioned` extracted to `core:spring`" —
  the rationale for the move.
- `dev-log/forms-end-to-end-plan.md` "Framework
  follow-up: remove `VersionApplier` /
  `FormVersioned` / `FormVersionApplier`" — the
  rationale for the removal of the helper classes.
