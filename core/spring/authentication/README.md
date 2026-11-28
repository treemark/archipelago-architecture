# core/spring/authentication

The framework's provider-agnostic authentication aggregator. Owns
the contracts every authentication provider implements, the
Spring Security filter chain integration, and the typed exception
hierarchy. Knows about identity, **not** authorization.

## Purpose

This module is the framework's authentication core. Every
authentication provider — Google today, future Microsoft /
Auth0 / Cognito / etc. siblings — implements the
`AuthenticationProvider` SPI declared here and ships its own
auto-configuration that registers an `AuthenticationProvider`
bean via `ConditionalOnMissingBean`. The filter + entry-point
wiring lives here and is wired exactly once; provider modules
register providers, the aggregator wires the plumbing.

```
SPA ──► BFF (this lib)
        │
        ▼
 AuthenticationFilter ──► AuthenticationProvider (provided by
        │                  :google, :microsoft, ...)
        │
        ▼
 AuthPrincipalAuthentication ──► SecurityContextHolder
        │
        ▼
 Controller runs (auth done; authorization is a separate concern)
```

## What this module owns

| Class / interface | Role |
|-------------------|------|
| `spi.AuthenticatedUser` | The framework's principal abstraction. `record` with `id`, `provider`, `email`, `emailVerified`, `displayName`, `pictureUrl`, `attributes`. |
| `spi.AuthenticationProvider` | The provider seam. `String providerId()`, `boolean supports(String token)`, `AuthenticatedUser verify(String token) throws AuthenticationException`. |
| `security.AuthPrincipalAuthentication` | Spring Security `AbstractAuthenticationToken` carrying the `AuthenticatedUser` + granted authorities. |
| `security.AuthenticationEntryPoint` | Uniform `401 + {error: "unauthenticated", message, reason, timestamp}` writer. Implements Spring Security's `AuthenticationEntryPoint` interface. |
| `security.AuthenticationFilter` | `OncePerRequestFilter`. Reads `Authorization: Bearer <token>`, delegates to the first matching `AuthenticationProvider`, populates `SecurityContextHolder`. |
| `security.AuthenticationAutoConfiguration` | `@AutoConfiguration` wiring the entry point + filter. `@ConditionalOnMissingBean` on each so consumers can override. |
| `exception.AuthenticationException` | Typed root exception for all auth failures. |
| `exception.InvalidTokenException` | Signature / format / audience failure. |
| `exception.TokenExpiredException` | Clock-skew or genuine expiry. |
| `exception.ConfigurationException` | Missing or invalid auth config at startup. |
| `security.MeResponse` | DTO returned by `GET /api/auth/me`. Record with `id`, `provider`, optional `email`, `emailVerified`, `displayName`, `pictureUrl`, `attributes`. `@JsonInclude(NON_NULL)` — null fields are JSON-omitted. The shape is the cross-tier JSON contract with the React `AuthenticatedUser` interface in `core/react/authentication/src/types.ts`. |
| `security.MeController` | `@RestController` exposing `GET /api/auth/me`. Reads `SecurityContextHolder` populated by the framework's `AuthenticationFilter`. 401 when anonymous. Springdoc `@Tag("auth")` groups the path in the consumer-generated OpenAPI spec (RFC #4 in `dev-log/authentication/authentication-atoll-integration-plan.md` §"Risks"). |
| `security.MeAutoConfiguration` | `@AutoConfiguration` wiring `MeController` under `@ConditionalOnMissingBean` so a consumer can override the URL surface (e.g. prefix-mounted at `/shell/me`). |

## What this module is NOT

### Not authorization

Authentication proves **who** the caller is. Authorization decides
**what** the caller can do. The auth lib owns the former; the
latter belongs to a separate concern — typically a future
`:core:spring:authentication:rbac` module (deferred to a future
session).

This module does NOT ship:
- Roles, permissions, role-assignment tables
- `@RequiresRole` or any other authorization annotation
- A `RoleResolver` or any other role-resolution SPI
- Multi-tenancy scoping
- Tenant-aware principal resolution

If a consumer is tempted to add `getAuthorities()` returning roles
on `AuthPrincipalAuthentication`, that's the RBAC module's job —
not this lib's. The `AuthenticationFilter` populates an empty
authority collection today; a future RBAC module either:
- Replaces the filter with a subclass that delegates to a
  `RoleResolver`, or
- Adds a separate post-filter that resolves authorities from the
  populated `AuthenticatedUser`.

### Not a login controller

The framework validates tokens — it never issues them. The
authorization-code redirect flow that *initiates* a Google
sign-in lives client-side (the SPA) or in a future
`:core/react/authentication` module. The BFF's only job is to
verify the bearer token and populate the principal.

### Not session-cookie-based

Stateless Bearer tokens only. Adding session lookups here would
couple the auth lib to a session-store choice that doesn't exist
yet (per the atoll open question #4 — option B was rejected in
favor of option A's "JWT forwarded by the shell" semantics).

### Not JPA-aware

Identity is a runtime concept; persistence is downstream. The
auth lib never imports `jakarta.persistence.*`. The future RBAC
module's role tables may use JPA, but the auth lib itself stays
JPA-free.

### Not reactive

Servlet (Spring MVC) only — matches the rest of the framework
(`core/spring/web`). A future `auth-webflux` sibling can mirror
the contract.

## Architecture overview

```
SPA                          BFF (this lib)
 |                                  |
 |  Authorization: Bearer <token>   |
 |--------------------------------->|
 |                                  |
 |                       AuthenticationFilter
 |                                  |
 |                       AuthenticationProvider.verify(token)
 |                       (provided by sibling :google, :microsoft, ...)
 |                                  |
 |                       AuthenticatedUser
 |                                  |
 |                       SecurityContextHolder
 |                       .set(AuthPrincipalAuthentication)
 |                                  |
 |                       Controller runs
```

On verification failure:
```
 AuthenticationProvider.verify throws AuthenticationException
        │
        ▼
 AuthenticationFilter catches → AuthenticationEntryPoint.recordReason
        │
        ▼
 AuthenticationEntryPoint.commence → 401 + uniform envelope
```

## HTTP surface

The framework's auto-configured identity endpoint:

| Method | Path | Auth | Returns |
|--------|------|------|---------|
| `GET` | `/api/auth/me` | `Authorization: Bearer <jwt>` required (the framework's `AuthenticationFilter` runs first; anonymous requests get `401` before the controller runs). | `200` + `MeResponse` JSON; `401` + the framework's uniform `{error, message, reason, timestamp}` envelope on missing/invalid Bearer. |

### Why the auth filter protects `/api/auth/me`

The framework's `AuthenticationFilter` runs on every request,
including this one. When a request hits `/api/auth/me` without a
Bearer, the filter leaves `SecurityContextHolder` empty and Spring
Security's `ExceptionTranslationFilter` routes the unauthenticated
request through the framework's `AuthenticationEntryPoint` for a
uniform `401` envelope before `MeController` runs. With a valid
Bearer, the filter populates `SecurityContextHolder` with an
`AuthPrincipalAuthentication`; `MeController.me()` reads the
principal via `SecurityContextHolder.getContext().getAuthentication()`
and returns `MeResponse.from(user)`.

A consumer's `SecurityFilterChain` config typically whitelists
`/api/auth/**` only when the framework's filter is wired correctly
(see Session D — `examples/pacific-atoll/atoll-spring-service`'s
`PacificAtollSecurityConfig`). The endpoint should NOT be reachable
without authentication; an "anonymous `/api/auth/me`" service
would leak "127 anonymous users are currently connected" style
metadata that an authenticated caller can read about itself but
not about others.

### JSON shape (cross-tier contract)

The Jackson-serialized `MeResponse` payload is **field-for-field
identical** to the React-typed `AuthenticatedUser` interface in
`core/react/authentication/src/types.ts`. A SPA that reads
`GET /api/auth/me` sees the same keyed object it would read if it
derived an `AuthenticatedUser` client-side from a decoded JWT —
no field renaming, no claim re-mapping, no camelCase conversion.

Minimum viable payload (token issued only `sub`, no claims):

```json
{"id":"1234567890","provider":"google"}
```

Full payload (every claim surfaced):

```json
{
  "id":"1234567890",
  "provider":"google",
  "email":"alice@example.com",
  "emailVerified":true,
  "displayName":"Alice Example",
  "pictureUrl":"https://example.com/avatar.png",
  "attributes":{"locale":"en-US","hd":"example.com"}
}
```

**Tri-state `emailVerified`.** The field is `Boolean` (boxed) to
preserve the IdP's "did not assert" semantic. `null` over the wire
means "IdP did not assert the email"; never serialized as
`"emailVerified":false`. SPA-side: `if ("emailVerified" in user &&
user.emailVerified === true)` for strict-verified-only flows.

**`@JsonInclude(NON_NULL)`.** All optional fields are omitted from
JSON when null. Empty `attributes` map → field absent. SPA-side:
rely on the `"email" in user` idiom instead of
`user.email != null`.

### Static OpenAPI registration (consumer-side)

The framework's `:core:spring:authentication` library does NOT
apply the `archipelago.spring-service-openapi` plugin itself —
it's a library, not a service. To include `/api/auth/me` in the
static OpenAPI emission (`build/openapi/openapi.json` on the
`auth` tag), a consumer that depends on
`:core:spring:authentication:google` (or the aggregator directly)
must add the controller's package to the consumer's
`controllerPackages` list. Example for pac-atoll:

```groovy
// examples/pacific-atoll/atoll-spring-service/build.gradle
staticOpenApi {
    controllerPackages = [
        'com.archipelago.pacific.atoll',
        'com.archipelago.core.atoll.remotes',
        'com.archipelago.core.authentication.security'  // Session C
    ]
}
```

A second consumption point: a future `core:spring/web`'s standard
controller-package list (deferred to Session H) could lift the
registration into a default include — but until then every
consumer must add the package explicitly. The
`@Tag("auth")` annotation on `MeController` ensures springdoc
groups the path under the `auth` tag in the emitted spec.

### Override points

Both `MeController` and `AuthenticationAutoConfiguration` register
their beans under `@ConditionalOnMissingBean`, so a consumer can
override:

- **URL surface** — register a subclass of `MeController` with a
  different `@RequestMapping` (e.g. `/shell/auth` instead of
  `/api/auth`).
- **Response shape** — register a `@Bean MeResponse` factory
  (currently a static method on the DTO; a consumer wanting typed
  extension fields would contribute a Jackson `@JsonTypeInfo`
  polymorphism or a different DTO entirely).

## Usage

A consumer adds the provider sibling they want:

```groovy
// build.gradle
dependencies {
    api project(':core:spring:authentication:google')
}
```

And configures the provider in `application.yml`:

```yaml
archipelago:
  security:
    google:
      client-id: 123456789-abc.apps.googleusercontent.com
      allowed-issuers:
        - accounts.google.com
        - https://accounts.google.com
```

Controllers retrieve the principal via `Authentication`:

```java
@GetMapping("/api/billing/invoices")
public List<Invoice> listInvoices(Authentication authentication) {
    AuthenticatedUser user = (AuthenticatedUser) authentication.getPrincipal();
    // ...
}
```

The `AuthenticatedUser` is whatever the SPA sent via the Bearer
token. The `AuthenticationFilter` validates it before the
controller runs.

## Provider swapping

A future `:core:spring:authentication:microsoft` /
`:auth0` / `:cognito` / etc. implements the same
`AuthenticationProvider` SPI and ships its own auto-config +
provider-specific properties class. The shared contracts (this
module) stay unchanged. Consumers pick a provider by depending
on the appropriate sibling.

When multiple providers are on the classpath, the
`AuthenticationFilter` picks the first whose
`AuthenticationProvider.supports(token)` returns `true` (a cheap
format-only check). For a typical deployment with one provider,
this is a single comparison.

## Security model

The lib validates the token. It deliberately does NOT validate
authorization:

| Concern | Validated by |
|---------|--------------|
| Token signature | Provider-specific (e.g. `GoogleAuthenticationProvider` is JDK-only on `Signature.getInstance("SHA256withRSA")` + `java.net.http.HttpClient` for the JWKS fetch + Jackson for parse — Act H.4 dropped Nimbus; see `core/spring/authentication/google/README.md`) |
| Issuer (`iss`) | Each provider enforces its allowed issuers |
| Expiry (`exp`) | Provider's verifier |
| Audience (`aud`) | Provider-specific (only if configured) |
| User authorization | Future RBAC module — out of scope here |
| Tenant scoping | Future RBAC module — out of scope here |
| Token revocation | Out of scope — providers issue short-lived tokens; revocation is the SPA's responsibility (drop the cached token, re-auth) |

## Dependency rules

- **Leaf module for JPA.** Never imports `jakarta.persistence.*`.
- **Web-aware.** Declares `spring-boot-starter-security` on `api`
  scope — every consumer gets the framework's `AuthenticationFilter`,
  `AuthenticationEntryPoint`, and `AuthPrincipalAuthentication`
  types on its compile classpath. Same argument `core/spring/form`
  uses for `spring-boot-starter-web`.
- **HTTP-endpoint-aware.** Declares `api project(":core:spring:web")`
  to bring `spring-boot-starter-web` + springdoc (Session C).
  `GET /api/auth/me` is part of the framework's
  provider-agnostic identity HTTP surface — every consumer gets
  it via auto-configuration. Mirrors the `:core:spring:atoll`
  precedent, which also pulls `:core:spring:web` at `api` for
  its `GET /api/atoll/remotes` endpoint.
- **Lombok available.** Wired by `archipelago.spring-lib` via the
  parent `core/spring/build.gradle` aggregator. Do NOT re-declare
  Lombok.
- **Provider-agnostic.** No Google deps, no Auth0 deps, no
  Microsoft deps. Provider-specific deps live in
  `:core:spring:authentication:<provider>` siblings.

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.

## See also

- `documentation/architecture/fundamentals.md` — Framework values,
  specifically §"Vertical features and horizontal features"
  (authentication is a canonical horizontal) and §"Decoupled code
  over coupled code" (the SPI seam is the canonical example).
- `core/spring/authentication/google/README.md` — the first
  provider sibling. Demonstrates the SPI implementation pattern
  for any new provider.
- `core/spring/form/README.md` — the closest sibling pattern.
  Wire-shape-family ownership, `api`-scope web deps,
  `@AutoConfiguration` registration via `META-INF/spring/...imports`.
- `core/spring/jpa/README.md` — the JPA conventions lib whose
  auto-configuration pattern this module mirrors.
- `dev-log/atoll/atoll-open-questions.md` §4 — the shell BFF's
  open question about auth source, which this library resolves
  in favor of option A (JWT forwarded by the shell).
- `dev-log/authentication/authentication-foundation-plan.md` —
  this module's session-1 plan, design decisions, recommended
  next steps (including the deferred RBAC work).


