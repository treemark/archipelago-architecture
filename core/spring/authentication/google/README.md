# core/spring/authentication/google

Provider-specific Google ID-token validator. Implements the
`AuthenticationProvider` SPI declared in the framework's auth
aggregator (`core/spring/authentication`).

## Purpose

This module is the **first** provider-specific authentication
sibling under the framework's authentication aggregator. It
contributes only the Google-specific bits:
`GoogleAuthenticationProvider` (validates Google-issued ID
tokens via Nimbus JOSE+JWT's `DefaultJWTProcessor`) and
`GoogleAuthenticationProperties` (binds `archipelago.security.google.*`
config). It depends on `:core:spring:authentication` for the SPI,
the filter, the entry point, and the typed exception hierarchy.

```
┌─────────────────────────────────┐
│ core:spring:authentication      │ ← framework's auth contracts
│  AuthenticationProvider (SPI)   │   (filter, entry point, exceptions)
└──────────────┬──────────────────┘
               │ api
               ▼
┌─────────────────────────────────┐
│ core:spring:authentication/google│ ← THIS MODULE
│  GoogleAuthenticationProvider    │   implements SPI for Google
│  GoogleAuthenticationProperties │   binds archipelago.security.google.*
│  GoogleAuthenticationAutoConfig  │   registers the provider bean
└─────────────────────────────────┘
```

## What this module owns

| Class | Role |
|-------|------|
| `GoogleAuthenticationProvider` | Implements `AuthenticationProvider`. Verifies Google ID tokens (signature + `iss` + `exp` + optional `aud`) on Java SE (`java.security.Signature("SHA256withRSA")` + `java.net.http.HttpClient` for the Google JWKS fetch + `ObjectMapper` for parse). **Act H.4**: dropped the third-party `nimbus-jose-jwt` dep that Act H.2 had swapped in for the prior `com.google.auth.oauth2.TokenVerifier` (which rejected real Google JWTs via a `-`-in-signature `DecodingException` in `google-http-client:1.47.0`'s `BaseEncoding.base64()`); Act H.3 then surfaced an Nimbus-internal `XDH AlgorithmParametersSpi` defect that reinforced the third-party-verifier-is-brittle lesson. A `public static forStaticKeysTest(properties, keys)` factory is the test seam — IT/UT fixtures construct the provider with a static-key map and skip the live HTTP JWKS fetch. Maps verified claims → `AuthenticatedUser`. `providerId()` returns `"google"`. |
| `GoogleAuthenticationProperties` | `@ConfigurationProperties("archipelago.security.google")` — `clientId` (the `aud` to enforce when set) + `allowedIssuers` (default both Google issuer forms). |
| `GoogleAuthenticationAutoConfiguration` | `@AutoConfiguration` binding the properties + registering `GoogleAuthenticationProvider` as an `AuthenticationProvider` bean via `@ConditionalOnMissingBean(AuthenticationProvider.class)`. |
| `config.GoogleAuthenticationConfigurationResponse` | Record DTO carrying `googleClientId` — the single POJO served at `GET /api/auth/google/config` so the SPA can mount the `<GoogleAuthProvider>` with the BFF's bound value. |
| `config.GoogleAuthenticationConfigurationController` | `@RestController` exposing `GET /api/auth/google/config` so the SPA reads `googleClientId` from the BFF (no auth config string reaches TypeScript). Migrated from `:core:spring:atoll` in Session I; the controller is provider-specific, hence this lib's home. |
| `config.GoogleAuthenticationConfigurationAutoConfiguration` | `@AutoConfiguration` wiring the controller via `@Value`-bound constructor; `@ConditionalOnMissingBean` so consumers can override the URL surface. |

## What this module is NOT

- **Not the framework's auth contracts.** `AuthenticationProvider`,
  `AuthenticatedUser`, `AuthenticationFilter`,
  `AuthenticationEntryPoint`, the typed exceptions — all live in
  `:core:spring:authentication`. This module only **consumes**
  those types; it does not redefine them.
- **Not RBAC.** Roles, permissions, multi-tenancy — separate
  concern, deferred to a future session. See
  `dev-log/authentication/authentication-foundation-plan.md` for
  the boundary call.
- **Not a login controller.** This session ships the *validation*
  side of OAuth. The SPA initiates the Google authorization-code
  flow client-side and forwards the resulting ID token as a
  Bearer token. A future `:core/react/authentication` module can
  wrap that SPA-side flow; out of scope here.
- **Not session-cookie-based.** Stateless Bearer tokens only.

## Relationship to the framework's auth aggregator

`:core:spring:authentication` declares the SPI + wires the
framework's `AuthenticationFilter` and `AuthenticationEntryPoint`
exactly once. This module adds one bean — the
`AuthenticationProvider` implementation — and lets the aggregator's
filter discover it via the standard `@Component` / `@Bean`
mechanism.

Adding `:microsoft` or `:auth0` follows the same shape:
1. New module `:core:spring:authentication:<provider>`.
2. Implements `AuthenticationProvider`.
3. `api project(':core:spring:authentication')` for the
   framework contracts.
4. `@ConditionalOnMissingBean(AuthenticationProvider.class)`
   on the provider bean declaration so a consumer that brings
   their own implementation overrides the default cleanly.
5. Listed in `:provider`'s
   `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.

## Provider-swapping precedent

When the second provider lands (e.g. `:core:spring:authentication:microsoft`),
the aggregator's `AuthenticationFilter` will pick the first
provider whose `AuthenticationProvider.supports(token)` returns
`true`. With one provider on the classpath, the iteration is a
single comparison. With multiple providers, the cheap
format-only check (`supports`) is used to dispatch to the right
verifier without doing any cryptographic work for the wrong one.

## Security model

| Concern | Validated by |
|---------|--------------|
| Token signature | `GoogleAuthenticationProvider` on Java SE (`Signature.getInstance("SHA256withRSA")`) against the JWT header's `kid` resolved against the cached JWKS at `https://www.googleapis.com/oauth2/v3/certs` (RFC 7515 §3.1 URL-safe base64 — accepts real-Google `-`-byte signatures). 5-minute JWKS cache TTL; one forced refresh on `kid` miss before unknown-key error. |
| Issuer (`iss`) | `GoogleAuthenticationProvider` (allowed issuers config) |
| Expiry (`exp`) | `GoogleAuthenticationProvider` (manual `Instant` check for typed exception) |
| Audience (`aud`) | `GoogleAuthenticationProvider` — only enforced when `archipelago.security.google.client-id` is set |
| User authorization | Out of scope — future RBAC module |
| Tenant scoping | Out of scope — future RBAC module |
| Token revocation | Out of scope — Google ID tokens are short-lived; revocation is the SPA's responsibility |

## Dependency rules

- **Depends on `:core:spring:authentication`** (declared `api`)
  for the SPI, the filter, the entry point, and the typed
  exceptions.
- **No Spring Security / Jakarta Servlet re-declaration** — both
  are transitive `api` from the framework's auth aggregator.
  Verified via `./gradlew :core:spring:authentication:google:dependencies`.
- **`spring-web` annotations in use but not re-declared** —
  the `GoogleAuthenticationConfigurationController` (and any
  future `@RestController` this lib ships) consumes
  `@RestController`, `@RequestMapping`, `@GetMapping` from
  `spring-web.jar`. Those come transitively from the auth
  aggregator's `api project(":core:spring:web")`. No
  re-declaration is needed here.
- **No RBAC deps.** Authorization is a separate concern.
- **No JPA deps.** Provider-specific leaf lib; persistence is the
  consumer's choice.

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.

## See also

- `core/spring/authentication/README.md` — the framework's auth
  aggregator. Owns the SPI, the filter, the entry point, and the
  typed exception hierarchy.
- `documentation/architecture/fundamentals.md` — Framework
  values, specifically §"Decoupled code over coupled code" (the
  SPI seam is the canonical pattern).
- `core/spring/form/README.md` — the closest sibling pattern for
  provider-agnostic vs provider-specific split.
- `core/spring/jpa/README.md` — the JPA conventions lib whose
  auto-configuration pattern this module mirrors.
- `dev-log/atoll/atoll-open-questions.md` §4 — the shell BFF's
  open question about auth source, which this library resolves
  in favor of option A (JWT forwarded by the shell).
- `dev-log/authentication/authentication-foundation-plan.md` —
  this session's plan, design decisions, recommended next steps.

