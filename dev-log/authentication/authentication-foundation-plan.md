# Authentication foundation — Session 1

## Summary

Session 1 of the authentication work. Created two modules:

- `:core:spring:authentication` — the framework's
  **provider-agnostic** authentication aggregator. Owns the
  `AuthenticationProvider` SPI, `AuthenticatedUser` record,
  `AuthenticationFilter` (Spring Security `OncePerRequestFilter`),
  `AuthenticationEntryPoint` (uniform `401` writer), the typed
  exception hierarchy, and a single auto-configuration that
  wires the framework's plumbing once.

- `:core:spring:authentication:google` — the **first** provider
  sibling. Contributes only `GoogleAuthenticationProvider` (the
  Google ID-token verifier using
  `com.google.auth.oauth2.TokenVerifier`),
  `GoogleAuthenticationProperties`, and a thin
  `GoogleAuthenticationAutoConfiguration` that registers the
  provider bean.

The boundary between the two modules follows the framework's
"type at high levels, feature at low levels" organization
(`documentation/architecture/fundamentals.md` §"Functional
Organization"): the framework's auth contracts are at the
`core:spring:authentication` level; provider-specific
implementations live one level down.

### Authentication ≠ authorization

The auth lib does **not** own role-based access control,
multi-tenancy, or any other authorization concern. The user
explicitly framed the boundary this way:

> Authentication is who the caller is (username/password/forgot
> pass/etc). Authorization is RBAC, multi-tenancy, roles, etc.

A first cut of this session's work conflated the two (an
earlier draft shipped `RoleResolver`, `RequiresRole`,
`RequiresRoleAspect`, `DefaultRoleResolver` from
`:google`). The user flagged this and the dev-log was
rewritten with the correct boundary: those classes were
**deleted entirely** and deferred to a future RBAC session.

The auth lib is therefore deliberately incomplete on the
authorization axis — it ships a SPI seam (`AuthenticationProvider`
+ `AuthenticatedUser`) and nothing else. Adding roles,
permissions, or tenancy is a separate concern that will land
in a future module (likely `:core:spring:authentication:rbac`
or wherever RBAC naturally fits the framework's layout when
that work is picked up).

### Module shape after the restructure

```
core:spring:authentication          ← framework's auth contracts
   spi/
     AuthenticatedUser
     AuthenticationProvider
   security/
     AuthPrincipalAuthentication
     AuthenticationEntryPoint
     AuthenticationFilter
     AuthenticationAutoConfiguration
   exception/
     AuthenticationException + 3 subtypes
The dependency direction is one-way: `:google` depends on
`:authentication`. The future `:microsoft` / `:auth0` /
`:cognito` siblings will follow the same shape (implement the
SPI, depend on `:authentication`, ship their own auto-config).

### Key design decisions

- **Aggregator from day one.** The framework's auth contracts
  live in `:core:spring:authentication`, not under a provider
  sibling. A future `:microsoft` module would have had to
  depend on `:google` to access the contracts otherwise —
  backwards dependency graph. The first cut of this session
  parked the contracts in `:google`; the user flagged this
  during the second review pass and the structure was
  refactored before the build was called done.

- **`AuthenticationEntryPoint` (renamed from
  `AuthenticationEntryPointImpl`).** In the new module it IS
  the framework's contract, not "one implementation among
  others." Consumer override goes through
  `@ConditionalOnMissingBean` on the auto-configuration bean
  declaration. The rename also avoids a Spring Security naming
  collision (their interface is also
  `AuthenticationEntryPoint`); we use FQN in the `implements`
  clause. The class Javadoc explains the trade-off.

- **`AuthenticationProvider` SPI is the provider seam.** The
  `supports(token)` / `verify(token)` split lets the
  `AuthenticationFilter` dispatch to the right verifier without
  doing any cryptographic work for the wrong provider. When
  exactly one provider is on the classpath (the typical case),
  the iteration is a single comparison.

- **Stateless Bearer tokens only.** The filter deliberately
  does NOT maintain a session, look up a session store, or
  set any cookies. Per the atoll open-question #4 ("JWT
  forwarded by the shell" is the cleanest fit for the
  framework's operational-independence value), this session
  ships the validation side of OAuth — the SPA initiates the
  Google flow client-side and forwards the resulting ID token
  as `Authorization: Bearer <jwt>`.

- **Google `aud` enforcement is opt-in via config.** If
  `archipelago.security.google.client-id` is unset, the
- **No JPA, no web deps beyond the servlet API.** Mirrors the
  established sibling pattern (e.g. `core/spring/jpa` for JPA,
  `core/spring/web` for OpenAPI). Identity is a runtime
  concept; persistence is downstream. Authorization roles,
  when they land, may use JPA — but the auth lib itself stays
  JPA-free.

### Architecture overview

```
SPA                          BFF
 |                                  |
 |  Authorization: Bearer <token>   |
 |--------------------------------->|
 |                                  |
 |                       AuthenticationFilter (in :authentication)
 |                                  |
 |                       AuthenticationProvider (provided by sibling
 |                       :google, :microsoft, :auth0, ...)
 |                                  |
 |                       AuthenticatedUser (in :authentication)
 |                                  |
 |                       SecurityContextHolder
 |                       .set(AuthPrincipalAuthentication)
 |                                  |
 |                       Controller runs
 AuthenticationEntryPoint.commence → 401 + uniform envelope
```

## Recommended next steps

- **Future session B (RBAC)**: Build the role-based access
  control module (likely `:core:spring:authentication:rbac`).
  The auth lib's `AuthenticationFilter` populates an empty
  authority collection today; the RBAC module either replaces
  the filter with a subclass that delegates to a `RoleResolver`,
  or adds a separate post-filter that resolves authorities
  from the populated `AuthenticatedUser`. The SPI shape is
  intentionally not pre-defined here — a fresh design session
  for RBAC will pick the right seam without being constrained
  by the auth lib's earlier draft.

- **Future session C (atoll shell wiring)**: Replace
  `atoll-spring-service`'s hard-coded
  `CurrentUserController.me()` placeholder with a real lookup
  from `SecurityContextHolder` (the framework's
  `AuthPrincipalAuthentication`). This resolves the atoll
  open question #4 in favor of option A (JWT forwarded by the
  shell).

- **Future session D (SPA-side sign-in helper)**:
  `:core/react/authentication` — wraps the Google
  authorization-code redirect + ID-token acquisition so
  consumers don't reinvent it. Out of scope for the auth lib;
  belongs in the React ecosystem.
- **Add a token-verification integration test**: pin a real
  Google ID token (or a self-signed test JWT with a real
  signature) into `GoogleAuthenticationProviderTest` so the
  cryptographic path is exercised end-to-end. Optional —
  Google's own test suite covers `TokenVerifier` and the
  message-string error mapping is fragile but isolated.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-09-22 16:06 | Added `include("core:spring:authentication")` before the `:google` include (Gradle requires parents before children). |
| `core/spring/authentication/build.gradle` | 2026-09-22 16:06 | New: framework's auth aggregator. `api spring-boot-starter-security`, `compileOnly jakarta.servlet-api`. No Google deps, no RBAC deps. |
| `core/spring/authentication/README.md` | 2026-09-22 16:06 | New: aggregator README. Explicit "What this module is NOT — Not authorization" section names the boundary call. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/spi/AuthenticatedUser.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/spi/AuthenticationProvider.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthPrincipalAuthentication.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthenticationEntryPoint.java` | 2026-09-22 16:06 | Renamed from `AuthenticationEntryPointImpl` (was the framework's contract — "Impl" suffix removed). Javadoc explains the Spring Security naming collision and the FQN `implements` workaround. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthenticationFilter.java` | 2026-09-22 16:06 | Moved from `:google`. Two Javadoc + constructor-type cleanups: removed the "future RBAC module's RoleResolver" sentence (RBAC is no longer this lib's concern) and changed `AuthenticationEntryPointImpl` → `AuthenticationEntryPoint`. |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/google/AuthenticationFilterIntegrationTest.java` | 2026-09-22 16:06 | New: replaces the previous `AuthenticationFilterTest` that lived under `:google`'s `security/` test package (deleted). Lives under `:google`'s `google/` test package because the SPI is exercised with a Google test fake. Tests pass-through / verify / 401 / malformed-header / whitespace-token paths. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/spi/RoleResolver.java` | 2026-09-22 16:06 | **Deleted.** RBAC concern, deferred to a future session. The user's framing was explicit: authentication ≠ authorization. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/spi/DefaultRoleResolver.java` | 2026-09-22 16:06 | **Deleted.** Same. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/role/RequiresRole.java` | 2026-09-22 16:06 | **Deleted.** Same. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/role/RequiresRoleAspect.java` | 2026-09-22 16:06 | **Deleted.** Same. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/security/SecurityAutoConfiguration.java` | 2026-09-22 16:06 | **Deleted.** Replaced by the split between `AuthenticationAutoConfiguration` (in `:authentication`) and `GoogleAuthenticationAutoConfiguration` (in `:google`). |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/spi/DefaultRoleResolverTest.java` | 2026-09-22 16:06 | **Deleted.** RBAC concern. |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/security/AuthenticationFilterTest.java` | 2026-09-22 16:06 | **Deleted.** Replaced by `AuthenticationFilterIntegrationTest` in the `:google` test package. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/security/AuthPrincipalAuthentication.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/security/AuthenticationEntryPointImpl.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved + renamed to `:authentication/AuthenticationEntryPoint.java`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/security/AuthenticationFilter.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/exception/AuthenticationException.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/exception/InvalidTokenException.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/exception/TokenExpiredException.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/exception/ConfigurationException.java` | 2026-09-22 16:06 | **Deleted (from :google).** Moved to `:authentication`. |
| `dev-log/authentication/README.md` | 2026-09-22 16:06 | Updated chronology to reflect the structural change (the file was originally written for the pre-restructure layout). |
| `dev-log/authentication/authentication-foundation-plan.md` | 2026-09-22 16:06 | Rewrote entirely. The previous version described the pre-restructure shape (RBAC mixed into `:google`); this version describes the actual final shape with the explicit "Authentication ≠ authorization" framing the user requested. |

| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthenticationAutoConfiguration.java` | 2026-09-22 16:06 | Renamed from `SecurityAutoConfiguration`. Stripped the `RoleResolver` / `DefaultRoleResolver` bean declarations and the `RoleResolver` import. Renamed the entry-point bean method to `authenticationEntryPoint` for consistency. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/exception/AuthenticationException.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/exception/InvalidTokenException.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/exception/TokenExpiredException.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/exception/ConfigurationException.java` | 2026-09-22 16:06 | Moved from `:google`. No content change. |
| `core/spring/authentication/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-09-22 16:06 | New: single line registering `AuthenticationAutoConfiguration`. |
| `core/spring/authentication/google/build.gradle` | 2026-09-22 16:06 | Rewrote header comment to reflect provider-specific role. Replaced direct `spring-boot-starter-security` + `jakarta.servlet-api` deps with `api project(':core:spring:authentication')` (transitively provides both). Added `testImplementation jakarta.servlet-api` for the filter integration test. |
| `core/spring/authentication/google/README.md` | 2026-09-22 16:06 | Rewrote to be provider-scoped. New sections: "Relationship to the framework's auth aggregator" (the dependency graph), "Provider-swapping precedent" (how `:microsoft` / `:auth0` siblings land), "What this module is NOT" (explicit list including "not the framework's auth contracts"). |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/GoogleAuthenticationAutoConfiguration.java` | 2026-09-22 16:06 | New: provider-specific auto-config. Binds `GoogleAuthenticationProperties` and registers `GoogleAuthenticationProvider` as an `AuthenticationProvider` bean via `@ConditionalOnMissingBean(AuthenticationProvider.class)`. |
| `core/spring/authentication/google/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-09-22 16:06 | Updated to register `GoogleAuthenticationAutoConfiguration` (was `SecurityAutoConfiguration`). |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/google/GoogleAuthenticationProviderTest.java` | 2026-09-22 16:06 | Migrated from JUnit Jupiter to JUnit 4 (matches the rest of the framework's `core/spring/*` test surface). Removed obsolete `IdTokenVerifier` reference in Javadoc. Fixed all `assertEquals` / `assertNull` / `assertTrue` argument orders to JUnit 4 conventions. |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/google/AuthenticationFilterIntegrationTest.java` | 2026-09-22 16:06 | New: replaces the previous `AuthenticationFilterTest` that lived under `:google`'s `security/` test package (deleted). Lives under `:google`'s `google/` test package because the SPI is exercised with a Google test fake. Tests pass-through / verify / 401 / malformed-header / whitespace-token paths. |


- **Future session E (multi-`aud`)**: Extend
  `GoogleAuthenticationProperties.allowedAudiences` to a
  `List<String>` when a real multi-tenant use case arrives.
  Today the audience is enforced as a single string match
  (when `client-id` is configured).

- **Future session F (additional providers)**: A
  `:core:spring:authentication:microsoft` or
  `:core:spring:authentication:auth0` module, following the
  same shape as `:google`. Verifies the SPI is genuinely
  provider-agnostic — if it isn't, the second provider
  surfaces whatever hidden assumptions the first one made.

- **Verify locally**: `./gradlew :core:spring:authentication:build
  :core:spring:authentication:google:build`. 18 unit tests
  pass; both modules build clean. The session did not
  integrate the module into any example service yet — that's
  intentional, integration belongs in a follow-up session
  that exercises the full path end-to-end (the atoll shell
  wiring is the natural integration test).

- **Add a token-verification integration test**: pin a real
  Google ID token (or a self-signed test JWT with a real
  signature) into `GoogleAuthenticationProviderTest` so the
  cryptographic path is exercised end-to-end. Optional —
  Google's own test suite covers `TokenVerifier` and the
  message-string error mapping is fragile but isolated.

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

  provider still validates signature + `iss` + `exp` but skips
  audience checking. Setting it pins the audience to that
  single client ID — multi-audience flows are deferred to a
  follow-up session.

- **No RBAC plumbing ships.** All `RoleResolver`,
  `RequiresRole`, `RequiresRoleAspect`, and `DefaultRoleResolver`
  classes from the earlier draft of this session were deleted
  entirely. The user's framing was explicit: authentication
  proves who you are; authorization decides what you can do;
  mixing them in the auth lib violated the framework's
  "single responsibility over class overloading" value
  (`documentation/architecture/fundamentals.md`).

- **No JPA, no web deps beyond the servlet API.** Mirrors the
  established sibling pattern (e.g. `core/spring/jpa` for JPA,
  `core/spring/web` for OpenAPI). Identity is a runtime
  concept; persistence is downstream. Authorization roles,
  when they land, may use JPA — but the auth lib itself stays
  JPA-free.


core:spring:authentication/google    ← provider-specific sibling
   google/
     GoogleAuthenticationProvider
     GoogleAuthenticationProperties
   GoogleAuthenticationAutoConfiguration
```

The dependency direction is one-way: `:google` depends on
`:authentication`. The future `:microsoft` / `:auth0` /
`:cognito` siblings will follow the same shape (implement the
SPI, depend on `:authentication`, ship their own auto-config).
