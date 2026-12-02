# Session D — Pac-atoll BFF picks up `:authentication:google`

## Summary

Session D of
[`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
wires the framework's authentication libraries into
[`examples/pacific-atoll/atoll-spring-service/`](../../examples/pacific-atoll/atoll-spring-service/).
This is the consumer-side wiring half of the atoll's
horizontal auth concern — the BFF picks up
`:core:spring:authentication` (SPI + filter + entry point +
`MeController`) + `:core:spring:authentication:google`
(Google ID-token verification), declares its own
`SecurityFilterChain` ahead of Spring Security's default
chain, exposes `GET /api/auth/me`, and gates every
`/api/**` route on `authenticated()`. The IT exercises the
production cryptographic verification path against a
self-signed test JWT (RSA keypair pinned via
`TokenVerifier.Builder#setPublicKey(PublicKey)`,
short-circuiting the JWKS HTTPS round-trip per
the user's real-JWKS choice).

Scaffold landed today:

- [`examples/pacific-atoll/atoll-spring-service/build.gradle`](../../examples/pacific-atoll/atoll-spring-service/build.gradle) —
  appended `api project(":core:spring:authentication")` +
  `api project(":core:spring:authentication:google")`. The
  `:google` dep activates
  `GoogleAuthenticationAutoConfiguration` via its
  `imports` entry; the consumer's Java code never imports
  a provider-specific class. Extended
  `staticOpenApi { controllerPackages }` to include
  `com.archipelago.core.authentication.security` so the
  static walker picks up `MeController` (RFC #4).
- [`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`](../../examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml) —
  appended `archipelago.security.google.*` block with
  defaults commented out. `client-id` enforces audience in
  production; `allowed-issuers` defaults to Google's
  two-form pair (defensive copy in
  `GoogleAuthenticationProperties`'s compact constructor).
- **NEW**
  [`examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java`](../../examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java) —
  declares the atoll's `SecurityFilterChain` bean.
  Stateless (`csrf().disable()` +
  `sessionCreationPolicy(STATELESS)`); inserts
  `AuthenticationFilter` before
  `UsernamePasswordAuthenticationFilter.class`; routes
  the entry point. Whitelist:
  `/actuator/health`, `/v3/api-docs/**`,
  `/swagger-ui/**`, `/swagger-ui.html` — `permitAll()`.
  Everything else (`/api/atoll/remotes`, `/api/auth/**`,
  `anyRequest()`) — `authenticated()`. The `ApiAuthLive`
  default is deliberately `authenticated()` (NOT
  `denyAll()` as in the seashell Session A spec —
  pac-atoll has live endpoints now).
- **NEW**
  [`examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java`](../../examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java) —
  6 IT cases. All pass through the production
  cryptographic path: a test RSA keypair is generated
  on class init; the test `AuthenticationProvider`
  pins the public key on `TokenVerifier` via the 1.39.0
  `setPublicKey(PublicKey)` seam (real RSA / issuer /
  expiry checks, no JWKS HTTPS round-trip). Test
  provider registered as `@Primary`, which yields to the
  framework's `@ConditionalOnMissingBean(AuthenticationProvider.class)`
  guard on the auto-configured
  `GoogleAuthenticationProvider`. Spring won't double-register.
- `examples/pacific-atoll/atoll-spring-service/build/openapi/openapi.yaml`
  + `openapi.json` — now emit `/api/auth/me` under the
  `auth` tag with a `MeResponse` schema reference, alongside
  the existing `/api/atoll/remotes`.
- [`examples/pacific-atoll/README.md`](../../examples/pacific-atoll/README.md)
  — Status block + Subsequent-sessions checklist
  updated; Session D check-marked.
- [`examples/pacific-atoll/atoll-spring-service/README.md`](../../examples/pacific-atoll/atoll-spring-service/README.md) —
  new "Auth wiring (Session D)" section enumerating the
  five file-level moves; new "Auth setup for production"
  section documenting the `client-id` requirement;
  "Build wiring" + "See also" extended.

## Design decisions specific to Session D

### Real-JWKS test seam (user's choice)

The framework's `GoogleAuthenticationProvider` validates
Bearer tokens against Google's published JWKS at
`https://www.googleapis.com/oauth2/v3/certs`. The IT has
two options for a self-signed token:

1. **`@TestConfiguration` `FakeProvider`** — mirrors
   `AuthenticationFilterIntegrationTest`'s approach in
   `:google`'s test scope. Hand-written `verify()` returns
   a hard-coded `AuthenticatedUser`. ~30 LOC; the cheapest
   path.
2. **Real cryptographic path via
   `com.google.auth.oauth2.TokenVerifier.Builder#setPublicKey(PublicKey)`
   (1.39.0 public API)** — generate an RSA keypair at
   class init, pin the public key on the verifier, sign
   the test JWT with the matching private key +
   `SHA256withRSA`. RSA signature / issuer / expiry run
   through the same Google `TokenVerifier` code that
   production uses; only the JWKS HTTPS round-trip is
   short-circuited. ~250 LOC of `signJwt` + `claimsWith`
   helper + `TestGoogleAuthenticationProvider`.

User chose **option 2**. The trade-off + mitigations:

- **Real cryptographic verification** — the
  `wrongKey` case (test 4) verifies that the framework's
  RSA check actually runs against the JWT's `RS256`
  segment. The `expiredToken` case (test 3) verifies that
  expiry is checked independently of signature. Bit-for-
  bit the same failure mode `GoogleAuthenticationProvider`
  raises in production when a token is mutated.
- **Zero new test deps** — Google auth library +
  `KeyPairGenerator` are already on the BFF's test
  classpath via `:authentication:google`'s `api` scope.
  Same pattern as the existing
  `AuthenticationFilterIntegrationTest` (which uses
  `FakeProvider` because that test exercises filter-level
  branch coverage, not crypto).
- **Maintenance cost** — the IT is ~300 LOC compared
  to ~30 LOC for option 1. Future Session G (seashell's
  near-clone pass) will want the same JWKS-style test;
  extracting a shared `JwtFixture` test class to
  `:core:spring:authentication:google`'s test scope is
  the natural follow-on.
- **`GoogleAuthenticationProvider` itself was NOT
  modified.** The 1.39.0 `TokenVerifier.Builder` already
  exposes `setPublicKey(PublicKey)` publicly; no framework
  seam is added. The test fixture lives entirely in the
  consumer's `PacificAtollSecurityIT.MockAuthorizationConfig`
  static inner `@TestConfiguration`.

The test provider's `verify()` mirrors the production
exception mapping: messages containing "expire" raise
`TokenExpiredException`, anything else
`InvalidTokenException`. Same typed exceptions, same
filter-chain response, same `reason` codes on the entry-
point envelope (`token_expired` / `token_invalid`).

### `anyRequest().authenticated()` vs `denyAll()` default

Seashell Session A's plan recommends `anyRequest().denyAll()`
as its narrower default-allow shape. Pac-atoll already
has live endpoints (Session 4's `/api/atoll/remotes`),
so this session deliberately uses
`anyRequest().authenticated()`. The divergence is
documented at the top of `PacificAtollSecurityConfig`'s
class-level Javadoc + in this dev-log entry so a future
maintainer can quickly see why the two BFFs differ.

If a future session wants to converge the two BFFs onto
a single shape, the lifting would be straightforward:
adopt `denyAll()` and add `requestMatchers("/api/atoll/remotes").authenticated()
+ .requestMatchers("/api/auth/**").authenticated()` to the
pac-atoll chain. The IT cases would still pass. The
deliberate choice today is `authenticated()` for forward-
compatibility with the atoll's existing endpoint surface.

### Cross-tier JSON contract preserved

The IT's `validBearerOnMeEndpointReturnsPrincipalWithReactContractFields`
asserts `MeResponse`'s response body keys (`id`,
`provider`, `email`, `emailVerified`, `displayName`)
match the React `AuthenticatedUser` interface in
[`core/react/authentication/src/types.ts`](../../core/react/authentication/src/types.ts).
Session C's
`fieldNamesMatchReactAuthInterfaceNoAuthzKeys` test pins
the same contract on the JVM side; this IT pins it on the
wire side. The SPA-side consumer reads those exact keys
from the same JSON object (or, alternatively, from a JWT
decoded client-side). No field renaming, no camelCase
conversion, no claim re-mapping.


## Risks addressed

- **RFC #4 (static OpenAPI emission)** — `controllerPackages`
  extended with `com.archipelago.core.authentication.security`;
  the IT exercises `/api/auth/me` end-to-end through the
  framework's `MeController`. Generated `openapi.yaml`
  now contains the path under the `auth` tag, with
  `MeResponse` as the schema reference. Confirmed by
  inspecting
  `examples/pacific-atoll/atoll-spring-service/build/openapi/openapi.yaml`.
- **Consumer-isolation principle** — the atoll's Java
  code imports only from `com.archipelago.core.authentication.security`
  (the aggregator's `security` package — `AuthenticationFilter`,
  `AuthenticationEntryPoint`). The `:google` dep is on
  the classpath only to activate the auto-configured
  `GoogleAuthenticationProvider`. `grep`-verification:
  no `import com.archipelago.core.authentication.google.*`
  in the example BFF source tree.
- **Stateless BFF contract** — `csrf().disable()` +
  `sessionCreationPolicy(STATELESS)` declared on the
  chain. The framework's `AuthenticationFilter` already
  clears the `SecurityContextHolder` on its way out, but
  the chain-level config means a future operator can
  rely on the absence of a session store rather than the
  absence of session-cookie reads here.

## Build verification

```bash
./gradlew :examples:pacific-atoll:atoll-spring-service:test \
          :core:spring:authentication:test \
          :core:spring:authentication:google:test \
          :examples:pacific-atoll:atoll-spring-service:generateOpenApi

# Wire tests:
curl -sS -o /dev/null -w 'GET /api/auth/me anon → HTTP %{http_code}\n' \
  http://localhost:8090/api/auth/me
# expected: HTTP 401
# response body: {"error":"unauthenticated","message":"Authentication is required","reason":"missing","timestamp":"..."}
```

Result:

- `tests=6 skipped=0 failures=0 errors=0` for
  `PacificAtollSecurityIT`. See
  `examples/pacific-atoll/atoll-spring-service/build/test-results/test/TEST-com.archipelago.pacific.atoll.example.security.PacificAtollSecurityIT.xml`.
  Test-method wall-time: the cryptographic cases (3, 4, 5)
  each take ~5-600 ms (real RSA signature check); the route
  cases (1, 2, 6) take a few ms.
- `:core:spring:authentication:test` and
  `:core:spring:authentication:google:test` remain UP-TO-
  DATE — no regression in the framework's existing 27
  tests (5 `MeResponseTest` + 4 `MeControllerTest` +
  18 `:google` tests).
- `generateOpenApi` emits
  `OpenAPIService.cachedOpenAPI.paths.size() == 2` with
  `/api/auth/me` and `/api/atoll/remotes`, under their
  respective tags (`auth`, `atoll-remotes-controller`).
- `bootRun` starts on port 8090; `GET /api/auth/me`
  without a Bearer returns the framework's 401 envelope
  (verified via `curl`).

## Recommended next steps

- **Session E** — Pac-atoll SPA consumes
  `:core:react:authentication:google` (link-dep +
  `package.json`); wraps the mount in
  `<AuthProvider provider={new GoogleAuthTokenProvider(clientId)}>`;
  `<AtollMenu>` consumes `<MePanel>`. New
  `shell/usePostMessageSender.ts` for the atoll-side half
  of the Bearer-across-iframe protocol (formalised in
  Session F, consumed in Session G).
- **Risk verification** —
  - RFC #4 closed (this session).
  - RFC #6 already closed (Session C).
  - RBAC remains out of scope (Risk #5) — verify the
    framework's `AuthenticationProvider` returns the
    same principal shape (no authority collection today).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-29 13:50 | Added `api project(":core:spring:authentication")` + `api project(":core:spring:authentication:google")`. Extended `staticOpenApi { controllerPackages }` to include `com.archipelago.core.authentication.security` (RFC #4 verification). |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-29 13:50 | New: `SecurityFilterChain` bean. Stateless; inserts framework's `AuthenticationFilter` before `UsernamePasswordAuthenticationFilter`; routes the entry point; default `anyRequest().authenticated()` (NOT `denyAll()` — pac-atoll has live endpoints). Whitelists `/actuator/health`, `/v3/api-docs/**`, swagger. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-29 13:50 | Appended `archipelago.security.google.*` block with documented defaults commented out (`client-id`, `allowed-issuers`). |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-10-29 13:50 | New: 6 IT cases. Real cryptographic path via `TokenVerifier.Builder#setPublicKey(PublicKey)` (1.39.0 public). Test RSA keypair generated on class init; test `AuthenticationProvider` registered `@Primary`. |
| `examples/pacific-atoll/README.md` | 2026-10-29 13:50 | Status block: Session D check-marked, dev-log entry cross-referenced; Subsequent-sessions checklist updated. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-29 13:50 | New "Auth wiring (Session D)" + "Auth setup for production" sections; "Build wiring" + "See also" extended with framework doc links + dev-log cross-references. |
| `dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md` | 2026-10-29 13:50 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 13:50 | Appended: 7 Session-D rows to the Change log (this session's files). |

