# examples/pacific-atoll/atoll-spring-service

The atoll host's BFF. Serves the master SPA's chrome
endpoints (current user via `GET /api/auth/me`, shell
alerts, the cross-island remote-discovery endpoint
`GET /api/atoll/remotes`) and proxies per-island APIs.

**Sessions 1, 2, 3, 6, D, E, and the step2-401 rebalance
status:** the BFF builds, packages, and `bootRun` starts the
embedded Tomcat on **:8090** (one off seashell-island's
8080, so the two can run side-by-side). Session 4 wired
`GET /api/atoll/remotes` from `:core:spring:atoll`. **Session D**
(see
[`dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md`](../../../../dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md))
wires the framework's `AuthenticationFilter` ahead of
Spring Security's default chain and exposes
`GET /api/auth/me` from `:core:spring:authentication`. Both
`GET /api/auth/google/config` (Session E's
`/api/atoll/config`, which Session I moved to its provider
home) and `/api/atoll/remotes`
(step2-401 rebalance; see
[`dev-log/authentication/atoll-integration-step2-401-fix.md`](../../../../dev-log/authentication/atoll-integration-step2-401-fix.md))
are `permitAll()` for the SPA's pre-auth cold-load;
everything else under `/api/**` is `authenticated()`. **Session
E** (see
[`dev-log/authentication/atoll-integration-session-e-pacific-atoll-spa-authentication-wiring.md`](../../../../dev-log/authentication/atoll-integration-session-e-pacific-atoll-spa-authentication-wiring.md))
adds `GET /api/auth/google/config` from
`:core:spring:authentication:google`'s `config`
package (Session I migrated the controller from
`:core:spring:atoll`'s former `config` package for
provider-isolation) so the SPA can resolve
`googleClientId` from this BFF (no auth-config reaches
TypeScript; the SPA's `<GoogleAuthProvider>` mounts with
the BFF-bound value).

## Application class

`com.archipelago.pacific.atoll.example.PacificAtollExampleApplication`
under `atoll-spring-service/src/main/java/`. The package
naming (`com.archipelago.pacific.atoll.example`) signals
"atoll-level BFF, not island BFF" — parallel to the
island BFFs at `com.archipelago.<island>.example.*` (e.g.
## Auth wiring (Session D)

- **`build.gradle`** — adds
  `api project(":core:spring:authentication")` +
  `api project(":core:spring:authentication:google")`. The
  framework's auth aggregator auto-wires
  `AuthenticationFilter` + `AuthenticationEntryPoint`;
  `:google` is on the classpath only so
  `GoogleAuthenticationAutoConfiguration` activates and
  registers the lone `AuthenticationProvider` bean (via
  `@ConditionalOnMissingBean(AuthenticationProvider.class)`).
  The atoll's own Java code imports only from
  `com.archipelago.core.authentication.security` (the SPI);
  the consumer-isolation principle from
  `documentation/architecture/fundamentals.md` §"Glossary"
  is preserved.

- **`security/PacificAtollSecurityConfig.java`** — declares
  the atoll's `SecurityFilterChain` bean. Stateless
  (`csrf().disable()`, `sessionCreationPolicy(STATELESS)`);
  inserts `AuthenticationFilter` before
  `UsernamePasswordAuthenticationFilter` so Bearer
  validation runs before any basic-auth fallback; routes
  the entry point. Allowlist: `/actuator/health`, springdoc
  specs / swagger, `/api/auth/google/config` (moved
  from `/api/atoll/config` in Session I), and
  `/api/atoll/remotes` (the SPA cold-load manifest — see
  `authentication-atoll-integration-step2-401-fix.md` for
  why this is `permitAll()` rather than `authenticated()`);
  everything else (`/api/auth/**` + per-island proxies) is
  `authenticated()`, with `anyRequest().authenticated()` as
  the default (NOT `denyAll()` — pac-atoll has live
  endpoints).

- **`src/main/resources/application.yml`** — adds the
  optional `archipelago.security.google.client-id` /
  `allowed-issuers` properties, with defaults commented
  out. In dev the provider validates signature + issuer +
  expiry (against Google's published JWKS at
  `https://www.googleapis.com/oauth2/v3/certs`); the
  `aud` check only activates when `client-id` is set.
  Production MUST set `client-id`.

- **`staticOpenApi { controllerPackages = [...] }`** —
  `com.archipelago.core.authentication.security` appended
  to the atoll / `core.atoll.remotes` prefixes, so the
  static walker picks up the framework's `MeController`
  and emits `/api/auth/me` under the `auth` tag in
  `build/openapi/openapi.yaml` (RFC #4).

- **`security/PacificAtollSecurityIT.java`** — 6 cases,
  all passing: missing `Authorization` → 401 envelope;
  malformed bearer → reason=token_invalid; expired JWT
  → reason=token_expired; wrong-key signature →
  reason=token_invalid (real RSA verification); valid JWT
  on `/api/auth/me` → 200 + cross-tier JSON contract
  fields; valid JWT on `/api/atoll/remotes` → 200.
  Uses Google's
  `TokenVerifier.Builder#setPublicKey(PublicKey)` (1.39.0
  public seam) to pin a test RSA public key — short-
  circuits JWKS HTTPS but runs the production crypto path.

`com.archipelago.seashell.example.SeashellIslandExampleApplication`).

## Build wiring

- `archipelago.spring-service` — Java 21, Spring Boot 3.4,
  `bootJar` packaging. No JPA, no Flyway — pacific-atoll
  is non-data-owning.
- `archipelago.spring-service-openapi` — opt-in plugin;
  adds `spring-boot-starter-web` +
  `springdoc-openapi-starter-webmvc-ui` and registers a
  `generateOpenApi` task. Session D's spec generator emits
  `/api/auth/me` under the `auth` tag and
  `/api/atoll/remotes` under `atoll-remotes-controller`.
- `api project(":core:spring:web")` — the framework's
  web conventions (CORS helper + openapi bean-shape
  holders used by the spec generator).
## Auth wiring (Session E: SPA-side client-id bootstrap)

The SPA's `<GoogleAuthProvider>` needs the OAuth client id
as a mount-time prop, but the user-stated preference is
"keep configuration out of TypeScript as much as possible
— store it in YAML". Session E adds a single new BFF
endpoint that lifts the value from
`archipelago.security.google.client-id` in
`application.yml` to the SPA boot path:

- **NEW `GET /api/auth/google/config`** (Session I renamed
  from Session E's `/api/atoll/config`) — from
  `:core:spring:authentication:google`'s `config` package
  (3 classes: `GoogleAuthenticationConfigurationResponse`
  record, `GoogleAuthenticationConfigurationController`
  `@RestController`, `GoogleAuthenticationConfigurationAutoConfiguration`).
  Reads `archipelago.security.google.client-id` via
  `@Value` with `:`""` default; the record's compact
  constructor coerces empty → `null` so the JSON emits a
  clean "not configured" signal. The endpoint landed in
  `:core:spring:atoll` originally (Session E) and was
  migrated to the `:google` provider lib in Session I for
  provider-isolation (google-specific chrome config
  belongs with the provider, not with the atoll).
- **`security/PacificAtollSecurityConfig.java`** — added
  `/api/auth/google/config` (renamed from `/api/atoll/config`
  in Session I) to the `permitAll()` matcher list,
  alongside `/actuator/health` and the springdoc routes.
  Pre-auth readability is required because the SPA reads
  it BEFORE the `<GoogleAuthProvider>` mount completes
  (chicken-and-egg without this allow-list entry); OAuth
  client ids are public-by-design on the `flow: 'implicit'`
  SPA path (only `client_secret` would be sensitive, and
  the framework's `:google` provider does not bind a secret
  at all).

The BFF and the SPA both treat the client id as a public
value; only `client_secret` is sensitive. Committing an
`xx.apps.googleusercontent.com` literal to
`application.yml` is safe per Google's published guidance
(it's literally the value the SPA ships to
`https://accounts.google.com/gsi/client`).


- `api project(":core:spring:atoll")` — framework's atoll-
  shape lib; auto-configures `GET /api/atoll/remotes`.
- `api project(":core:spring:authentication")` +
  `:core:spring:authentication:google` (Session D) — see
  §"Auth wiring" above.

## Auth setup for production

To enforce audience (`aud`) on incoming Google ID tokens
in production, set in `application.yml`:

```yaml
archipelago:
  security:
    google:
      client-id: <your-google-oauth-client-id>.apps.googleusercontent.com
```

Without this, the framework validates signature + issuer +
expiry against Google's published JWKS (defensible for
development, NOT for production — see
[`core/spring/authentication/google/README.md`](../../../core/spring/authentication/google/README.md)
§"Why aud-enforcement is opt-in").

## Running

```bash
# BFF on :8090 (the static port for pacific-atoll —
# avoids 8080 collision with seashell-island's BFF)
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'

# Or use the IDEA run configuration
# (.run/PacificAtollAtollExampleApplication.run.xml) —
# the `--server.port=8090` PROGRAM_PARAMETERS is baked
# in, so click "Run" and the BFF starts on 8090
# without typing the override.

# Generate the OpenAPI spec without booting the app
./gradlew :examples:pacific-atoll:atoll-spring-service:generateOpenApi
```

## See also

- [`examples/pacific-atoll/README.md`](../README.md) — the atoll-level overview.
- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 1" — the master plan.
- [`dev-log/authentication/authentication-atoll-integration-plan.md`](../../../../dev-log/authentication/authentication-atoll-integration-plan.md) §"D" — the Session D spec landed here.
- [`dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md`](../../../../dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md) — this session's dev-log entry.
- [`core/spring/authentication/README.md`](../../../core/spring/authentication/README.md) — the framework's auth aggregator.
- [`core/spring/authentication/google/README.md`](../../../core/spring/authentication/google/README.md) — the first provider sibling.