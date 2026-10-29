# Session C — `:core:spring:authentication` learns `MeController`

## Summary

Session C of
[`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
adds `/api/auth/me` to the framework's auth
aggregator. The endpoint is the BFF-authoritative
read of the verified principal, and its DTO's JSON
shape mirrors the React-typed `AuthenticatedUser`
interface (and the JVM `AuthenticatedUser` record)
verbatim — the cross-tier JSON contract preserved
across the new Session A + B React-tier libs.

Scaffold landed today:

- `core/spring/authentication/src/main/java/com/archipelago/core/authentication/`
  - `security/MeResponse.java` — record DTO with
    `@JsonInclude(NON_NULL)`. Field-for-field mapped
    to the React `AuthenticatedUser` interface: `id`,
    `provider`, `email`?, `emailVerified`?,
    `displayName`?, `pictureUrl`?, `attributes`?.
    Static factory `MeResponse.from(AuthenticatedUser)`.
    Empty `attributes` coerced to `null` so the
    field is JSON-omitted (no trailing `"attributes":{}`).
  - `security/MeController.java` —
    `@RestController` at `@RequestMapping("/api/auth")`,
    `@GetMapping("/me")`. Reads
    `SecurityContextHolder` (populated by
    `AuthenticationFilter` after
    `AuthenticationProvider.verify` succeeds).
    Defensive 401 for custom filter configurations.
    `@Tag("auth")` annotation groups the path
    under the `auth` tag in consumer OpenAPI
    (RFC #4 verification).
  - `security/MeAutoConfiguration.java` —
    `@AutoConfiguration` registering
    `@Bean @ConditionalOnMissingBean MeController`.
- `core/spring/authentication/src/test/java/com/archipelago/core/authentication/`
  - `security/MeResponseTest.java` — **5 cases:**
    minimal JSON shape, full fields, empty-
    attributes coercion, `emailVerified`
    tri-state, cross-tier field-name contract.
  - `security/MeControllerTest.java` — **4 cases:**
    populated context (200 + JSON round-trip),
    empty context (401), anonymous token (401),
    non-`AuthenticatedUser` principal (401).
- `core/spring/authentication/.../AutoConfiguration.imports`
  — appended `MeAutoConfiguration` line.
- `core/spring/authentication/build.gradle` —
  added `api project(":core:spring:web")` to bring
  `spring-boot-starter-web` +
  `springdoc-openapi-starter-webmvc-ui` (RFC #4).
  Mirrors the atoll-module precedent.
- `core/spring/authentication/README.md` — added
  `MeResponse` / `MeController` / `MeAutoConfiguration`
  rows; new "HTTP surface" section documenting
  JSON shape, consumer-side `controllerPackages`
  registration, override points.
- `core/spring/README.md` — extended intro to
  name `core:spring:authentication` + `:google`
  alongside jpa/form/web (Risk #6); added
  See-also row.

## Design decisions specific to Session C

### Cross-tier JSON contract preservation

The DTO's JSON shape matches the React-typed
`AuthenticatedUser` interface in
`core/react/authentication/src/types.ts` and the
JVM `AuthenticatedUser` record in
`core/spring/authentication/.java`. Field-for-field:
`id`, `provider`, `email`?, `emailVerified`?,
`displayName`?, `pictureUrl`?, `attributes`?. The
SPA's chrome that reads `/api/auth/me` sees the
same keyed object it would see if it decoded a JWT
client-side. No field renaming, no camelCase
conversion, no claim re-mapping.

The `fieldNamesMatchReactAuthInterfaceNoAuthzKeys`
test enforces the contract on the JVM side: any
future drift fails fast.

### Auth lib does NOT own authorization

`MeResponse` carries identity only. No roles, no
permissions, no authority collection. The
authentication-≠-authorization split from
Foundation Session 1 is unbending: the future RBAC
module (`core:spring:authentication:rbac`) would
either extend this DTO with `authorities` or
ship a separate `/api/auth/authorities` endpoint.
The `fieldNamesMatch...NoAuthzKeys` test asserts
the absence of authz-shaped keys today.

## RFC #4 verification: Static OpenAPI emission

The framework's `:core:spring:authentication`
library does NOT apply
`archipelago.spring-service-openapi` itself — it's
a library, not a service. The emission test lives
at the consumer level: Session D's pac-atoll BFF
extends its `staticOpenApi { controllerPackages }`
list with
`com.archipelago.core.authentication.security`.
The README's "Static OpenAPI registration"
section spells this out; Session D is mechanical.

## Build verification

`:core:spring:authentication:test` — **9 tests
pass cleanly (5 MeResponseTest + 4 MeControllerTest)**.
First tests in this lib since Session 1.
`:core:spring:authentication:google:test` —
18 tests still pass (no regression). Both example
BFFs (pac-atoll, seashell) compile clean against
the new dep ripple.

## Recommended next steps

- **Session D** — Pac-atoll BFF picks up
  `:core:spring:authentication:google`; lands
  `SecurityFilterChain`; `controllerPackages`
  extended with
  `com.archipelago.core.authentication.security`
  for RFC #4. IT test catalogue: 200 on a
  self-signed test ID token (with mock JWKS);
  `401` on malformed / missing / expired Bearer;
  200 on `GET /api/auth/me` with valid Bearer;
  response body's `id` / `provider` keys match
  the SPA's `AuthenticatedUser` interface.
- **Risk verification:**
  - RFC #4 (OpenAPI emission) — covered in
    Session D's wire-up.
  - RFC #6 (`core/spring/README.md` bookkeeping)
    — landed in this session.
- **Risk 5 (RBAC remains out of scope):**
  Confirmed via the
  `fieldNamesMatch...NoAuthzKeys` test.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/spring/authentication/build.gradle` | 2026-10-29 13:00 | New: `api project(":core:spring:web")`. Brings `spring-boot-starter-web` + springdoc transitively for `MeController`'s `@RestController` + RFC #4 static OpenAPI emission. Adds testImplementation for spring-boot-test / spring-test / servlet-api. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeResponse.java` | 2026-10-29 13:00 | New: record DTO. `@JsonInclude(NON_NULL)`, static `from(AuthenticatedUser)` factory. JSON shape mirrors React `AuthenticatedUser` interface verbatim. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeController.java` | 2026-10-29 13:00 | New: `@RestController` `@RequestMapping("/api/auth")` `@GetMapping("/me")`. Reads `SecurityContextHolder` populated by `AuthenticationFilter`. Springdoc `@Tag("auth")`. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeAutoConfiguration.java` | 2026-10-29 13:00 | New: `@AutoConfiguration` registering `@Bean @ConditionalOnMissingBean MeController`. |
| `core/spring/authentication/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-29 13:00 | Appended: `com.archipelago.core.authentication.security.MeAutoConfiguration` line. |
| `core/spring/authentication/src/test/java/com/archipelago/core/authentication/security/MeResponseTest.java` | 2026-10-29 13:00 | New: 5 cases. |
| `core/spring/authentication/src/test/java/com/archipelago/core/authentication/security/MeControllerTest.java` | 2026-10-29 13:00 | New: 4 cases. |
| `core/spring/authentication/README.md` | 2026-10-29 13:00 | Updated: 3 rows in "What this module owns"; new "HTTP surface" section. |
| `core/spring/README.md` | 2026-10-29 13:00 | Updated: intro lists `core:spring:authentication` + `:google`; See-also entry (Risk #6). |
| `dev-log/authentication/atoll-integration-session-c-spring-authentication-me-controller.md` | 2026-10-29 13:00 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 13:00 | Appended: 11 Session-C rows to the Change log (this session's files). |