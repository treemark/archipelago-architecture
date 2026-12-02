# Session G Act 1 — Seashell BFF authentication wiring (mirror of Session D)

## Summary

This Act is the BFF half of Session G — the seashell-island near-clone
pass of `dev-log/authentication/authentication-atoll-integration-plan.md`
§G. It is the smallest end-to-end vertical that gates Act G.2's SPA
work: a green IT and a green OpenAPI tag check on the BFF tell us the
Java filter wiring is correct before any SPA dependency is added.

### Architectural changes

1. `examples/seashell-island/spring-service/build.gradle` — new Maven
   coords: `api project(":core:spring:authentication")` +
   `api project(":core:spring:authentication:google")`. Mirrors the
   pac-atoll Session D wiring exactly.
2. `build.gradle` — extend `staticOpenApi.controllerPackages` to
   include `'com.archipelago.core.authentication.security'` so the
   auto-configured `MeController` from `:core:spring:authentication`
   appears in the emitted spec. Closes master-plan OQ #4 explicitly.
3. NEW `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/security/SeashellSecurityConfig.java`
   — the seashell `SecurityFilterChain` bean. Route-shape differs from
   pac-atoll: permitAll stays at health + springdoc only (no
   `/api/atoll/config` / `/api/atoll/remotes` entries — seashell has
   no SPA cold-load manifest; the standalone SPA reads `clientId`
   from a baked const, mirroring the per-example convention agreed in
   the plan). Everything else under `/api/**` is `authenticated()`.
4. NEW `examples/seashell-island/spring-service/src/test/java/com/archipelago/seashell/example/security/SeashellSecurityIT.java`
   — mirrors `PacificAtollSecurityIT`'s 7-case catalogue on the
   seashell BFF. Substitutes the `/api/atoll/remotes` (cold-load
   manifest) case with `/api/hello` (representative authenticated
   route); substitutes the `/actuator/health` anonymous pair with the
   permitAll sanity check still.
5. `examples/seashell-island/spring-service/src/main/resources/application.yml`
   — adds the `archipelago.security.google.client-id` block. Same
   loopback-only id pac-atoll uses (test plan §Pre-flight: GCP OAuth
   client); same-origin dev-proxy seashell inherits per Step 6 +
   dev-proxy design.

### Constraints honored

- **Consumer-isolation principle** (fundamentals.md line 91–122):
  seashell Java imports only `AuthenticationFilter` /
  `AuthenticationEntryPoint` from the SPI module's security package.
  No `:google` types leak into consumer Java. Verified by
  `grep -r 'authentication.google' examples/seashell-island/` returning
  zero after the edits.
- **Strong typing**: explicit `HttpSecurity` chain; permitAll allow-list
  spelled out; `.anyRequest().authenticated()` (not `.denyAll()`) so
  extra endpoints inherit a deny-by-default-explicit posture rather
  than the denyAll-default.
- **OpenAPI tag verification (OQ #4)**: the verification step now
  explicitly runs `:generateOpenApi` and greps for `/api/auth/me` on
  the `auth` tag in `build/openapi/openapi.yaml`.
- **Stateless + CSRF disabled**: same mirror rationale as pac-atoll
  (no session store on either example).

### Phase 0 lifted

No diagnostic logging needed for this Act — the BFF mirror is a tested
pattern (pac-atoll IT is green; the only unknown is the OpenAPI tag
behaviour, which `:generateOpenApi` + `grep` validates).

## Recommended next steps

- **Act G.2** — Seashell SPA wiring: `package.json` link dep on
  `:core:react:authentication:google`; two-mode
  `main.tsx` mount (frame-mounted `<BearerMessageReceiver>` with a
  pinned `https://dev.archipelago-architecture.com:8443` allow-list vs
  standalone `<GoogleAuthProvider>` with baked `clientId`); extend
  `HomePage.tsx`'s `useHashRoute` segment list with `'signin'`; NEW
  `SignInShell.tsx` per master plan (b2). Pre-condition: G.1 green.
- **Act G.3** — Live cross-iframe round-trip + doc sweep: run the
  pac-atoll host + seashell iframe through the dev-proxy; verify
### Verification result (2026-11-05 ~12:07 EDT)

`./gradlew :examples:seashell-island:spring-service:test --tests 'com.archipelago.seashell.example.security.SeashellSecurityIT'`
> BUILD SUCCESSFUL; 7/7 cases pass.

`./gradlew :examples:seashell-island:spring-service:generateOpenApi`
> BUILD SUCCESSFUL; `/api/auth/me` appears under the `auth` tag in
> `build/openapi/openapi.yaml`. OQ #4 closed.

### Deviations from the original plan

- **Testcontainers Postgres is required** (not property-exclusion as
  initially drafted). The framework's `:core:spring:jpa` autoconfigure
  brings its own `DataSourceTransactionManagerAutoConfiguration` match
  independent of spring-boot's bootstrap; excluding
  `DataSourceAutoConfiguration` + `HibernateJpaAutoConfiguration` +
  `FlywayAutoConfiguration` left the JPA-side bean post-processor
  wanting a DataSource at runtime. Switching to Testcontainers matches
  the example's established pattern (`ExampleApplicationIT`,
  `ShellPaginationControllerIT` both use `postgres:16-alpine` +
  `@DynamicPropertySource`). Trade-off: each IT run spins up a
  container; net cost ~22s start; auth tests still run fast once
  cached.
- **JWT `exp` claim is emitted as a JSON number (Long)**, not a quoted
  string. Google `TokenVerifier`'s `JsonWebToken$Payload
  .expirationTimeSeconds` field is typed `Long` and rejects string-
  formatted numbers without `@JsonString` annotation. Helper methods
  changed from `Map<String, String>` to `Map<String, Object>`; test
  methods now build claims via `LinkedHashMap.put(...)`.
- **PermitAll sanity test (7) hits `/v3/api-docs`**, not
  `/actuator/health`. Actuator isn't on seashell's BFF classpath; the
  route 404s. Springdoc IS on the classpath and is a more faithful
  "framework infra endpoint" anyway.


  `BearerForwarder` posts → `BearerMessageReceiver` accepts →
  seashell `GET /api/auth/me` returns 200 with seashell's Bearer
  independently validated against seashell's BFF. README sweep to
  follow.
- **Background, deferred**: Phase 2–4 SPA chrome polish (favicon /
  Router future flags / MUI X `pageSizeOptions` / COOP header — out
  of scope here); Session H JWKS-offline-laptop doc; Session 7
  Bearer-injection middleware on the SPA's generated client.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md` | 2026-11-05 11:45 | New: this file. Created before any write of the Act's logical task per AGENTS.md §5. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-11-05 11:46 | Two adds: (1) extend `staticOpenApi.controllerPackages` to include `'com.archipelago.core.authentication.security'` so the auto-configured `MeController` appears in the emitted spec (closes master-plan OQ #4); (2) add `api project(":core:spring:authentication")` + `api project(":core:spring:authentication:google")` mirror of pac-atoll's Session D wiring — `:authentication` is the SPI + filter + entry point + typed exceptions + auto-configured `GET /api/auth/me`; `:google` activates `GoogleAuthenticationProvider` via `@ConditionalOnMissingBean` on the SPI's `AuthenticationProvider` bean. Java code in this BFF imports only from the SPI module per the consumer-isolation principle. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/security/SeashellSecurityConfig.java` | 2026-11-05 11:51 | New: near-clone of `PacificAtollSecurityConfig.java`. Stateless (`csrf().disable()` + `sessionManagement(STATELESS)`); injects `AuthenticationFilter` before `UsernamePasswordAuthenticationFilter`; routes via the framework's `AuthenticationEntryPoint`. Permit-all allow-list: `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`. Authenticated: `/api/auth/**` and `.anyRequest().authenticated()` (no `/api/atoll/config` / `/api/atoll/remotes` entries — seashell has no cold-load manifest; the standalone SPA reads `clientId` from a baked const per the master plan's (b2) standalone-fallback design). |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/seashell/example/security/SeashellSecurityIT.java` | 2026-11-05 11:51 | New: 7-case IT mirroring `PacificAtollSecurityIT`. (1) missing Bearer → 401 envelope on `/api/auth/me`; (2) malformed Bearer → `token_invalid`; (3) expired JWT → `token_expired`; (4) wrong-key signed JWT → `token_invalid`; (5) valid JWT on `/api/auth/me` → 200 + cross-tier JSON contract fields; (6) valid JWT on `/api/hello` (representative seashell-authenticated route) → 200; (7) anonymous `/v3/api-docs` (PermitAll sanity, substituted from `/actuator/health` because actuator isn't on the BFF classpath). Real-JWKS seam via `@Primary` test provider pinning a test RSA public key through `TokenVerifier.Builder#setPublicKey(PublicKey)` (1.39.0). Testcontainers Postgres via the example's established `@DynamicPropertySource` pattern. |
| `examples/seashell-island/spring-service/src/main/resources/application.yml` | 2026-11-05 11:54 | New: `archipelago.security.google.client-id` block binds the framework's Google client-id property; literal matches pac-atoll's value so same-origin dev-proxy seashell inherits the OAuth origin per Step 6 + dev-proxy design. OAuth client ids are public-by-design on the `flow: 'implicit'` SPA path; the framework does not bind a secret here. |
| `dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md` | 2026-11-05 12:08 | Append: verification result (`BUILD SUCCESSFUL`; 7/7 IT pass; `generateOpenApi` confirms `/api/auth/me` on `auth` tag — OQ #4 closed) + the three deviations (Testcontainers not property-exclusion; `exp` as JSON Long not string; permitAll sanity hits `/v3/api-docs` not `/actuator/health`). Continues the same logical task per AGENTS.md §5. |
| **Amendment on 2026-11-05 — supersession note** (this paragraph, not a file edit) | 2026-11-05 15:30 | The build.gradle description (row `11:46`) and SecurityConfig description (row `11:51`) above remain factually accurate at their written timestamp but **were superseded by Phase I of [`atoll-integration-session-I-google-auth-config-refactor.md`](atoll-integration-session-I-google-auth-config-refactor.md)** (`2026-11-05 14:50`): seashell's `permitAll` allow-list now ALSO includes `/api/auth/google/config` (the framework-lib-sourced chrome-config endpoint; same allow-list entry as pac-atoll's); the master-plan (b2) baked-const claim that the BFF-side description above cites **was reversed** in Session I. The static-OpenAPI spec emitter was also updated to include `com.archipelago.core.authentication.google` (so `/api/auth/google/config` on the `google-auth-config` tag is present in `build/openapi/openapi.yaml`); the seashell IT grew 7 → 8 cases (Session I added an anonymous-returns-200 case for the new endpoint). This supersession note is a *documentation*-level correction; no source files in this archived Act's scope were touched retroactively. |

