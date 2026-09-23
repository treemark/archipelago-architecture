# Authentication → Pagination example integration — Session 2

## Summary

Session 2 of the authentication work. Picks up where Session 1
(`authentication-foundation-plan.md`) left off: the framework's
provider-agnostic auth lib (`:core:spring:authentication`) and the
first provider sibling (`:core:spring:authentication:google`) are
built, tested in isolation (18 unit tests pass, both modules
build clean), and **not yet wired into any example service**.
This session lays out how to wire them into the pagination
example BFF and React UI end-to-end.

The integration is split across five follow-up sessions (A–E)
so each one is a small, reviewable change rather than a single
big-bang edit. **This file is the plan; the act-mode sessions
that follow write the code.**

### Why the pagination example, not atoll

The foundation plan's "Future session C" recommended wiring the
atoll shell first (`atoll-spring-service`'s hard-coded
`CurrentUserController.me()` placeholder is the natural
integration target). That recommendation was sound for a
production-shaped integration, but atoll is **commented out in
`settings.gradle`** today — it's a future shell, not a running
service. The pagination example, by contrast, is a real,
running, end-to-end example with a Spring Boot BFF on `:8080`
and a Vite + React UI on `:5173`, plus a full Testcontainers
Postgres integration test path. Wiring the pagination example
first lets us prove the auth lib works end-to-end on
infrastructure we already have; atoll gets the same wiring
later in a one-line "pull in `:google`, add the SecurityFilterChain
bean" pass.

### Why option (a) — real Google OAuth — over the stub

Three options were on the table for local-dev authentication
(see "Open question for you" in this plan's planning pass):

- **(a) Real Google OAuth.** The SPA does the Google Identity
  Services sign-in flow; the resulting ID token is sent as
  `Authorization: Bearer <token>` to the BFF; the framework's
  `GoogleAuthenticationProvider` validates the signature,
  `iss`, `exp`, and (when `client-id` is set) `aud` against
  Google's published JWKS at
  `https://www.googleapis.com/oauth2/v3/certs`.
- **(b) Stub `AuthenticationProvider`.** A fake provider
  registered as the only `AuthenticationProvider` bean via
  `@Primary` / `@ConditionalOnMissingBean`. Works fully offline.
- **(c) Both.** Stub on `dev` profile, real on `prod` profile.

You picked **(a)**: real Google OAuth. The example becomes a
realistic end-to-end demonstration of the auth lib — a real
SPA signs in with a real Google account, a real ID token
crosses the wire, a real cryptographic verification happens
on the BFF. The trade-off is setup: a developer who wants to
run the example needs a Google Cloud project with OAuth
consent screen configured + a client ID. This is documented
in the example README and a setup checklist is added at the
end of Session E.

The `AuthenticationProvider` SPI seam is what makes (a)
tractable. The example's Java code will only import from
`:core:spring:authentication` (the SPI module) — never from
`:google` directly. The `:google` dependency is in
`build.gradle` and the auto-config activates; nothing in the
example's own code references a `Google*` class.

### Module boundary after this session

```
core:spring:authentication          ← framework's auth SPI
   spi/  AuthenticatedUser, AuthenticationProvider
   security/ AuthPrincipalAuthentication, AuthenticationFilter,
             AuthenticationEntryPoint, AuthenticationAutoConfiguration
   exception/ AuthenticationException + 3 subtypes

core:spring:authentication:google    ← provider-specific (first sibling)
   google/  GoogleAuthenticationProvider, GoogleAuthenticationProperties
   GoogleAuthenticationAutoConfiguration

examples:seashell-island:spring-service   ← consumer (this session)
   security/  PaginationSecurityConfig  (new, Session A)
              MeController, MeResponse  (new, Session B)
   build.gradle  ← adds :core:spring:authentication:google dep (Session A)
   application.yml  ← adds archipelago.security.google block (Session A)

examples:seashell-island:react-ui         ← consumer (this session)
   auth/  AuthProvider.tsx, useBearerToken.ts,
          GoogleSignInButton.tsx  (new, Session D)
   api/  client.ts  ← Bearer-injection middleware (new, Session D)
   MePanel.tsx  ← new panel (new, Session D)
   main.tsx  ← mounts <AuthProvider> (new, Session D)
   HomePage.tsx  ← adds "Me" tab (new, Session D)
```

The dependency direction stays one-way: `:google` depends on
`:authentication`; the example depends on `:google` (transitively
pulls `:authentication`). The example's own code never imports
from `:google` — only from `:authentication`'s SPI types. A
future `:microsoft` / `:auth0` / `:cognito` sibling replaces
`:google` in `build.gradle` and the example's code is unchanged.


## Recommended next steps

This session writes a plan. Five follow-up act-mode sessions
implement the plan. Each one produces its own dev-log entry
under `dev-log/authentication/` (cross-referenced from this
file's Change log once they land).

### Session A — BFF dep + SecurityConfig + first run (≥1 act-mode session)

**Scope:** `examples/seashell-island/spring-service/`.

- `build.gradle` — add
  `implementation project(':core:spring:authentication:google')`.
  This transitively pulls in `:core:spring:authentication` and
  (via `:authentication`'s `api` scope on
  `spring-boot-starter-security`) activates Spring Security's
  default chain. **Without a `SecurityFilterChain` bean, that
  chain locks down every endpoint behind a generated basic-auth
  page** — the whole point of this session is to install our
  own chain before any endpoint request runs.
- New `security/PaginationSecurityConfig.java` — declares a
  `SecurityFilterChain` bean that:
  - Calls `csrf().disable()` (stateless Bearer auth — no
    session, no cookies, no CSRF surface).
  - Calls `sessionManagement(s -> s.sessionCreationPolicy(STATELESS))`.
  - Calls `addFilterBefore(authenticationFilter,
    UsernamePasswordAuthenticationFilter.class)` so the
    framework's filter runs before Spring Security's
    basic-auth chain.
  - Calls `authorizeHttpRequests(a -> a
       .requestMatchers("/actuator/health",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html").permitAll()
       .requestMatchers("/api/**").authenticated()
       .anyRequest().denyAll())`.
  - Returns `http.build()`. The framework's
    `AuthenticationFilter` is autowired from the
    `AuthenticationAutoConfiguration` bean (which is already
    `@ConditionalOnMissingBean`-gated, so the framework's
    default entry point is used unless the example overrides).
- `application.yml` — add (commented out, with documentation):

  ```yaml
  archipelago:
    security:
      google:
        # Set to your Google OAuth client ID to enforce
        # audience (aud) on incoming ID tokens. Required
        # for production; optional in development (the
        # provider still validates signature + iss + exp).
        # See examples/seashell-island/README.md "Authentication"
        # for setup steps.
        # client-id: your-google-oauth-client-id.apps.googleusercontent.com
  ```

- New test `PaginationSecurityConfigIT.java` — a
  `@SpringBootTest` + Testcontainers that wires the framework
  in. Three cases:
  - `GET /api/hello` with no `Authorization` header → 401
    (Spring Security's `ExceptionTranslationFilter` routes
    the missing-principal case to the framework's entry
    point, which writes the uniform envelope).
  - `GET /api/hello` with `Authorization: Bearer bad-token` →
    401 with body matching the entry point's envelope
    (`{error: "unauthenticated", reason: "token_invalid", ...}`).
  - `GET /api/hello` with a stub provider's valid token → 200.
    A `@TestConfiguration` registers a `FakeProvider`
    (`@ConditionalOnMissingBean(AuthenticationProvider.class)`)
    that returns a hard-coded `AuthenticatedUser` so this case
    works without a real Google network call.

**Verify:** `./gradlew :examples:seashell-island:spring-service:test`.
The existing `ExampleApplicationIT` and
`ShellPaginationControllerIT` must still pass — they currently
make unprotected requests; with auth now active they'll all
need a valid token. **The ITs are expected to fail** until
Session B/C land the fake-provider test fixture in shared test
config. Either:

  - **(preferred)** Update the existing ITs to use the fake
    provider in their `@SpringBootTest` setup. They live in the
    same module as Session A's fake provider, so this is a
    small, contained edit.
  - **(fallback)** Mark the existing ITs with a new
    `@ActiveProfiles("auth-disabled")` and have the
    `SecurityConfig` permit-all in that profile. **Reject this
    fallback** — it adds a profile-driven security hole that
    the example will inherit forever, and the framework's
    strong-typing value says a security boundary should be
    exercised in tests, not bypassed.

**Reconciliation rule:** the existing `ShellPaginationControllerIT`
already uses `MockMvc` against the full BFF; the fake provider
plugs in via `@TestConfiguration` and the IT's requests pick
up the `Authorization: Bearer valid.*` token. This keeps the
existing pagination assertions intact and adds the auth wire
shape to the same IT in one pass.

**Output:** A green
`./gradlew :examples:seashell-island:spring-service:test` run with
the framework's filter chain protecting every `/api/**`
endpoint, an IT that pins the 401 envelope, and an IT that
pins the 200 success path with a stubbed provider. The existing
pagination assertions still pass.

### Session B — `me` controller + DTO (provider-agnostic)

**Scope:** `examples/seashell-island/spring-service/`.

- New `security/MeController.java`:

  ```java
  @RestController
  @RequestMapping("/api/me")
  @Tag(name = "me", description = "Current authenticated user")
  public class MeController {
      @GetMapping
      public MeResponse me(Authentication authentication) {
          AuthenticatedUser user = (AuthenticatedUser)
              ((AuthPrincipalAuthentication) authentication)
                  .getPrincipal();
          return new MeResponse(
              user.id(),
              user.provider(),
              user.email(),
              user.emailVerified(),
              user.displayName(),
              user.pictureUrl());
      }
  }
  ```

- New `security/MeResponse.java` — a `record` with the six
  typed accessors (`id`, `provider`, `email`, `emailVerified`,
  `displayName`, `pictureUrl`). Deliberately omits
  `attributes()` — that's an escape hatch for provider-specific
  extensions, not part of the wire contract for the example.

- **No provider-specific imports.** Only
  `com.archipelago.core.authentication.spi.AuthenticatedUser`
  and
  `com.archipelago.core.authentication.security.AuthPrincipalAuthentication`.
  This is the integration test for "the SPI is genuinely
  provider-agnostic" — if Session A's stub provider (which sets
  `providerId() == "google"`) makes `MeController` happy, the
  SPI is correctly decoupled.

- Add a `MeControllerTest` (a `@WebMvcTest` slice or extend
  the Session A IT — preference for extending Session A's
  `@SpringBootTest`) that asserts `GET /api/me` with a valid
  token returns the stub's `AuthenticatedUser` claims.

**Verify:** the BFF's static OpenAPI spec regenerates with
`/api/me` on the `me` tag (the existing
`staticOpenApi.controllerPackages = ['com.archipelago.seashell.example']`
already scans the example's package — no DSL change needed).

### Session C — Real Google OAuth in the SPA (no UI redesign)

**Scope:** `examples/seashell-island/react-ui/`.

- `package.json` — add a React wrapper around Google
  Identity Services (GIS). GIS itself ships as a
  client-side script at
  `https://accounts.google.com/gsi/client`, not as an
  npm package; the React-side binding comes from one of:

  - **`@react-oauth/google`** (recommended) — provides
    `GoogleOAuthProvider` at the root,
    `<GoogleLogin />` for the sign-in button, and a
    `useGoogleLogin` hook for custom buttons. Cleanest
    fit; smallest surface; smallest dep tree.

  - `react-google-one-tap-login` — alternative wrapper,
    focused on the One Tap UX. Drop if the design calls
    for One Tap specifically; otherwise stick with
    `@react-oauth/google`.

  Pick `@react-oauth/google` (latest stable at the time
  of this session). Pin the version in `package.json`; the
  lockfile refreshes on the next `pnpm install`.

- New `src/auth/GoogleSignInButton.tsx` — wraps
  `@react-oauth/google`'s `<GoogleLogin />` and on success
  calls `signIn(credentialResponse.credential)` from the
  `AuthProvider` context (Session D). This is the **one**
  Google-specific file on the React side; everything else
  (the context, the Bearer injection, the `MePanel`) is
  provider-agnostic.

- `src/main.tsx` — wraps the existing `<QueryClientProvider>`
  in `<GoogleOAuthProvider clientId={VITE_GOOGLE_CLIENT_ID}>`
  so any component in the tree can use `useGoogleLogin` /
  `GoogleLogin`. The client ID is read from
  `import.meta.env.VITE_GOOGLE_CLIENT_ID`; `.env.local` and
  `vite.config.ts` get a corresponding entry (`.env` files
  are gitignored by the existing `.gitignore`).

- Update `examples/seashell-island/README.md` §"Authentication"
  with the local-dev setup checklist: create a Google Cloud
  project, configure OAuth consent screen, create a Web
  application client ID, copy it to `react-ui/.env.local`
  as `VITE_GOOGLE_CLIENT_ID=...`, copy the **same** client ID
  to `spring-service/application.yml` (or as an env var) as
  `archipelago.security.google.client-id`.

**Verify:** `pnpm run dev` (or
`./gradlew :examples:seashell-island:react-ui:dev`) → the SPA
renders the Google sign-in button → clicking it pops the
Google account chooser → after picking an account, the
SPA has an ID token in `AuthProvider` context → `MePanel`
renders the user's email.


### Session D — React-side `AuthProvider` + Bearer injection + `MePanel`

**Scope:** `examples/seashell-island/react-ui/`.

- New `src/auth/AuthProvider.tsx` — a React context that
  exposes `{ user: AuthenticatedUser | null, signIn(token),
  signOut() }`. The context value is derived state
  (`useState` + `useEffect`); `signIn` decodes the JWT payload
  (base64url-decode the middle segment, JSON.parse — **no
  cryptographic verification**, that's the BFF's job) to populate
  a display-only `user` shape so the UI can render
  "signed in as foo@example.com" without a round-trip. The raw
  token is the source of truth for the Bearer header; `user`
  is for display only.

- New `src/auth/useBearerToken.ts` — returns the raw token
  from `AuthProvider` context. Used by `api/client.ts`.

- `src/api/client.ts` — wraps the existing `createClient`
  call with a middleware that injects
  `Authorization: Bearer <token>` on every request when
  `useBearerToken()` returns a non-null value. This is the
  analogue of the BFF's `AuthenticationFilter` on the SPA side:
  a single source of truth for "what does an authenticated
  request look like on the wire". **No per-call site
  changes** — every existing `*Service` call goes through the
  same middleware automatically.

- New `src/MePanel.tsx` — calls `GET /api/me` via the
  regenerated SDK's `MeService.me()` and renders the six
  typed fields. **Provider-agnostic**: no `google` import, no
  `accounts.google.com` reference. If Session C's
  `@react-oauth/google` package is swapped for `@react-oauth/microsoft`
  in a future session, `MePanel.tsx` doesn't change.

- `src/main.tsx` — wraps `<GoogleOAuthProvider>` (Session C)
  around `<AuthProvider>` (this session) around
  `<QueryClientProvider>` around `<HomePage>`. The provider
  order matters: `GoogleOAuthProvider` must be the outermost
  because `GoogleSignInButton` is the lowest-level consumer
  of `useGoogleLogin`; `AuthProvider` must wrap everything
  that uses `useBearerToken`; `QueryClientProvider` already
  wraps everything per the foundation plan.

- `src/HomePage.tsx` — adds a "Me" tab alongside "Home",
  "Hello panel", "Pagination panel".

**Verify:** the full SPA flow works end-to-end against the
real Google OAuth in Session C:
1. Open `http://localhost:5173/` → see the home page with
   the Google sign-in button in the nav bar.
2. Click sign-in → Google account chooser → pick an account.
3. The nav bar now shows "Signed in as <email>"; the "Me"
   tab is enabled; clicking it shows the `AuthenticatedUser`
   claims from `GET /api/me`.
4. The "Hello panel" button → click → the BFF returns the
   `HelloResponse` (the existing endpoint, now reached via a
   Bearer-authenticated request).
5. The "Pagination panel" → existing `<PaginatedTable />`
   consumer → rows load with Bearer auth attached
   automatically.

### Session E — Dev experience, docs, and the production hardening checklist

**Scope:** `examples/seashell-island/`.

- `README.md` §"Authentication" — new section documenting:

  - **Local-dev setup**: Google Cloud project + OAuth consent
    screen + Web application client ID + `.env.local` +
    `application.yml` config. Step-by-step.
  - **What runs where**: SPA at `:5173` does Google sign-in →
    ID token → Bearer header → BFF at `:8080` → framework's
    `AuthenticationFilter` → `GoogleAuthenticationProvider` →
    `SecurityContextHolder` → controller.
  - **Why the default config works without a client ID**:
    `archipelago.security.google.client-id` unset means
    signature + issuer + expiry are verified but audience
    isn't (per the `:google` README "Why aud-enforcement is
    opt-in"). Production deployments MUST set it.
  - **Security model**: what's validated (signature, `iss`,
    `exp`, optional `aud`), what's not (authorization,
    revocation — those are future `:rbac` / out-of-scope).
  - **Troubleshooting**: corporate-proxy JWKS fetch failures,
    `aud` mismatch errors, expired-token recovery (the SPA
    should call `signOut()` and re-prompt).

- `vite.config.ts` — already proxies `/api` to
  `http://localhost:8080`. No change needed, but document
  that the proxy passes `Authorization` headers through
  transparently (Vite's default behavior; verify in Session A).

- `application.yml` — verify the final
  `archipelago.security.google:` block is correct. No
  runtime change.

- `WebConfig.addCorsMappings` — add `.exposedHeaders(...)`
  if the SPA needs to read a future refresh-token header
  (deferred; not in this session).

**Verify:** a fresh-clone developer can follow the README
and get a working sign-in flow in under 10 minutes. The
"what runs where" diagram above is the README's intro.


## Key design decisions

- **Provider-agnostic on both sides.** The example's Java
  code imports only from `:core:spring:authentication`. The
  example's React code imports from `:core:spring:authentication`
  would be the future "Session D" lib; today the example's
  React code uses a local `AuthProvider.tsx` that has the
  same shape as the future lib. A future `:microsoft` /
  `:auth0` sibling replaces `:google` in `build.gradle` and
  `package.json`'s `@react-oauth/google` becomes
  `@react-oauth/microsoft` (or similar). The example's own
  code is unchanged. **This is the integration test for the
  foundation plan's "Decoupled code over coupled code"
  value.**

- **`SecurityFilterChain` lives in the example, not the
  framework.** The auth lib doesn't own the
  `SecurityFilterChain` bean — that would couple the lib to
  Spring Security's filter-chain DSL, which would make
  swapping Spring Security (or supporting a non-Servlet
  transport like WebFlux) harder. The example wires the
  framework's `AuthenticationFilter` into its own chain,
  with its own `permitAll` / `authenticated` rules. This is
  the same pattern the framework's `core/spring/jpa` uses:
  the lib provides the pieces, the consumer assembles them.

- **No `permitAll` on `/api/**`.** The foundation plan
  deliberately exposes no public-API escape hatch. The
  example follows that: every `/api/**` endpoint is
  `authenticated()`. Public endpoints (`/actuator/health`,
  OpenAPI / Swagger UI for developer convenience) get
  explicit `permitAll` allow-lists. Everything else is
  `denyAll()`. If a future example endpoint needs to be
  public, that's a deliberate addition with a documented
  reason — not a default.

- **Testcontainers stays.** The existing ITs need Postgres;
  the auth IT needs the same. The IT reuses the
  `ExampleApplicationIT` container pattern. The auth wire
  shape is asserted via `MockMvc` status codes + body
  shape, so the DB is incidental — but skipping it would
  mean a second test profile, more wiring, and a divergent
  `@SpringBootTest` setup. Consistency wins.

- **Static OpenAPI regenerates cleanly.** Session A's
  `PaginationSecurityConfig` and Session B's `MeController`
  are picked up by the existing
  `archipelago.spring-service-openapi` task's
  `controllerPackages` scan. Session C/D's SPA changes
  trigger `archipelago.react-typescript-client` on the next
  BFF build — the regenerated `MeService` class is what
  `MePanel.tsx` consumes. No hand-rolled fetch.

## Key risks and open questions

1. **Spring Security filter order.** The foundation plan's
   `AuthenticationFilter` is a `OncePerRequestFilter`; the
   example's `SecurityFilterChain` must insert it
   `before(UsernamePasswordAuthenticationFilter.class)` so it
   runs before Spring Security's basic-auth chain.
   Verification is the Session A IT's "200 with valid token"
   case — if the filter order is wrong, the request hits
   basic-auth first and the test fails.

2. **Corporate-proxy / offline laptop.** Google's JWKS is at
   `https://www.googleapis.com/oauth2/v3/certs`. A developer
   on a corporate proxy or an offline laptop can't reach
   it; every protected request fails with
   `InvalidTokenException`. The Session E README documents
   this. **No mitigation is built into the example** — the
   alternative is a JWKS cache pre-populated at build time,
   which adds complexity that the foundation plan
   deliberately deferred.


3. **`@react-oauth/google` version churn.** The package is
   under active development; the version pinned in
   `package.json` may break with a major bump. Pin
   conservatively (`^0.12.x` or whichever is current stable
   as of this session) and document the upgrade path in
   the example README. The Session D `AuthProvider` is
   the stable surface; the `@react-oauth/google` wrapper
   is replaceable.

4. **The eventual `:core:react:authentication` lib.** The
   foundation plan's "Future session D" calls for a shared
   `:core:react:authentication` lib that owns the React-side
   auth contract — sign-in button, context, Bearer
   injection, refresh. Session D of this plan deliberately
   puts that surface in the example (local
   `AuthProvider.tsx`) instead of inventing a new lib. When
   the shared lib lands, the example migrates in a single
   follow-up session — same shape, same API, just imported
   from `:core:react:authentication`. **The example is the
   forcing function for the shared lib's API.**

5. **Static OpenAPI generation with the security chain
   installed.** The `archipelago.spring-service-openapi`
   task runs the BFF in a forked child JVM. The
   `SecurityFilterChain` is on the classpath; the child JVM
   will boot Spring Security and the auth lib's filter. The
   Springdoc scan only reads `@RestController` signatures,
   so the security chain should be invisible to it — but
   this is **unverified** until Session A's first run.
   Verify `build/openapi/openapi.json` includes `/api/me`
   on the `me` tag and no spurious auth paths.

6. **The atoll shell's eventual wiring is a near-clone.**
   When atoll becomes a running service (a future session
   that uncomments it from `settings.gradle`), its
   `atoll-spring-service` module's auth wiring is the same
   pattern: dep on `:core:spring:authentication:google` +
   a `SecurityFilterChain` bean + a `MeController` +
   `application.yml` config. The atoll `CurrentUserController`
   is replaced with the framework's `MeController` (or a
   atoll-scoped version with atoll-specific claims). This
   session's example work is the reference implementation
   for that future atoll session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/authentication-pagination-integration-plan.md` | 2026-09-22 17:15 | New: Session 2 plan. Maps the foundation-session work onto the pagination example BFF + SPA, scoped across five follow-up act-mode sessions (A–E). User picked option (a) — real Google OAuth over a stub provider. |
| `dev-log/authentication/README.md` | 2026-09-22 17:15 | Appended: chronology entry for this session. |

