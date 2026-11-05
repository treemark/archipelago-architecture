# authentication

Framework's authentication island: provider-agnostic SPI, Spring
Security filter chain integration, and the first provider
sibling (`google`). Authentication-only — role-based access
control, multi-tenancy, and other authorization concerns are
explicitly **not** part of this work; they live in a separate
future module (likely `:core:spring:authentication:rbac`).

## Chronology (abbreviated)

- `authentication-foundation-plan.md` — session 1. Created
  `:core:spring:authentication` (the framework's auth aggregator:
  `AuthenticationProvider` SPI, `AuthenticatedUser` record,
  `AuthenticationFilter`, `AuthenticationEntryPoint`, typed
  exceptions) and `:core:spring:authentication:google` (the
  first provider sibling: `GoogleAuthenticationProvider`,
  `GoogleAuthenticationProperties`,
  `GoogleAuthenticationAutoConfiguration`). The session
  explicitly draws the boundary between authentication (who is
  the caller) and authorization (what they can do); the early
  draft of this session shipped `RoleResolver` / `RequiresRole`
  plumbing from `:google` and was rewritten to delete those
  classes entirely when the user flagged the conflation.
- `authentication-pagination-integration-plan.md` —
  session 2 (plan-only). Wires the foundation-session modules
  into the `examples:seashell-island` BFF + SPA across five
  follow-up act-mode sessions (A–E): (A) BFF dep +
  `SecurityFilterChain` + first IT, (B) `MeController` +
  `MeResponse` DTO, (C) Google Identity Services in the SPA
  via `@react-oauth/google`, (D) React `AuthProvider` +
  Bearer-injection middleware + `MePanel`, (E) dev-experience
  docs + production hardening checklist. The example's
  Java/TypeScript imports only from `:core:spring:authentication`
  (the SPI module); `:google` is on the classpath but never
  imported directly — a future `:microsoft` / `:auth0`
  sibling replaces `:google` in `build.gradle` + `package.json`
  with no consumer-code change.
- `authentication-atoll-integration-plan.md` — session 3 (plan). Re-scopes integration under the post-atoll/complete state. Lifts `:core:react:authentication[+:google]` and `MeController` (`GET /api/auth/me`) into `core/` per §"Glossary" "Horizontal concern" + §"Consumer-isolation principle"; pacific-atoll first (atoll-shape mount-boundary auth is the natural first wiring per the Glossary); seashell near-clone second. Bearer-across-iframe via `window.postMessage` with origin allow-listing. Acts A–H.
- Sessions A–F dev-log entries: `atoll-integration-session-a-react-authentication-scaffold.md`, `…-b-react-authentication-google.md`, `…-c-spring-authentication-me-controller.md`, `…-d-pacific-atoll-bff-authentication-wiring.md`, `…-e-pacific-atoll-spa-authentication-wiring.md`, `…-f-bearer-across-iframe-protocol.md`. A + B land the framework auth libs (provider-agnostic SPI + `:google` sibling); C lifts `MeController` + `MeResponse` into `:core:spring:authentication`; D wires pac-atoll's BFF `:google` dep + `PacificAtollSecurityConfig` + IT; E wires pac-atoll's SPA `<GoogleAuthProvider>` / `<Slot>` / `<MePanel>` + the BFF's `GET /api/auth/google/config` (was `/api/atoll/config` before Session I); **F formalises the Bearer-across-iframe protocol (receiver stub in `:core:react:authentication`; `BEARER_MESSAGE_TYPE` + `AuthBearerMessage` as single source of truth; sender auto-derives `allowedOrigins` from the BFF's `/api/atoll/remotes` manifest via `useIslands()`; protocol doc at `documentation/architecture/auth-bearer-across-iframe.md`)**.
- **Session G.1 + G.2 dev-log entries** (closed 2026-11-05):
  `atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md`
  (BFF mirror; the (b2) baked-const claim in its final row
  was **superseded by Session I** — see the inline
  amendment note dated 2026-11-05);
  `atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md`
  (SPA side; narrative describes the (b2) design that was
  **drafted before Session I redirected** to the typed
  wrapper — see the top-of-file "Plan supersession
  2026-11-05" blockquote). Act 2 landed in three phases:
  **Phase 1 (build/test infra: `pnpmTest` + `test` alias
  Gradle tasks, `vitest.config.ts` `root=pin` + `dedupe`,
  `setup.ts`'s jest-dom registration, `package.json`'s
  `link:` deps on `…-core-react-authentication` +
  `-google`)**; **Phase 2 ((b2) standalone-fallback
  chrome: NEW `src/auth/useStandaloneDetector.ts` (2
  cases), NEW `src/auth/SignInShell.tsx` (4 cases),
  `HomePage.tsx` extended with the `'signin'` route +
  `showSignIn` branch + bonus Landing-default fallback
  fix, NEW `HomePage.test.tsx` (7 cases))**; **Phase 3
  (`main.tsx` rewrite: `getGoogleAuthConfig()` →
  `<GoogleAuthProvider>` + `<BearerMessageReceiver>` +
  `<QueryClientProvider>` + `<HomePage>`; receiver's
  apex allow-list in iframe-mode per Step 6-B, empty in
  standalone-mode per the Session F "safe no-op"
  semantics; static error-pre on `reject`; NEW
  `main.test.tsx` (5 cases, `vi.resetModules()` +
  dynamic import per case))**. Vitest count: 0 → 18
  cases on the seashell SPA. **Act G.3** (live cross-iframe
  round-trip via the dev-proxy) was attempted 2026-11-05
  (post-`./gradlew clean assemble` + IDEA restart of all
  4 services); the walkthrough remained broken with two
  401 reasons — `missing` on the atoll-auth path,
  `token_invalid` on the seashell-direct-auth path. The
  prior turns' source-only fixes (follow-up #1: sub-
  section path-routing; follow-up #2: provider primary-
  issuer `DEFAULT_ALLOWED_ISSUERS` reorder + IT ISSUER
  mirror; follow-up #3: late-iframe-mount
  `<BearerForwarder>` re-emit via MutationObserver + 2 new
  vitest cases 9 → 11) all pass their dedicated suites, but
  did not close the live walkthrough. **Follow-up #4
  documentation-only close-out**: no code edits; replaced 
  the Recommended next steps block of the Session G.2
  file with an 8-step diagnostic pass for the next session
  (capture envelopes, decode JWT, read BFF stdout for
  `TokenVerifier$VerificationException` / JWKS IOException,
  confirm JVM classpath against `…:google:test`, browser
  postMessage console, hard-refresh / incognito cache-
  bust test, JWKS network probe).
- **Session I dev-log entry**: `atoll-integration-session-I-google-auth-config-refactor.md` — Refactor that supersedes the (b2) baked-const design. Three classes moved from `:core:spring:atoll.config` (originally placed in Session E) to `:core:spring:authentication:google.config` (the provider-isolation home that the endpoint belongs at), renamed `GoogleAuthenticationConfiguration{Response,Controller,AutoConfiguration}`, served at `GET /api/auth/google/config`. Both BFF consumers' `permitAll(...)` and `staticOpenApi.controllerPackages` updated; BFF ITs grow 7 → 8 cases each. SPA-side adopts a hand-rolled typed wrapper (`getGoogleAuthConfig` + `GoogleAuthenticationConfiguration` interface exported from `:core:react:authentication:google`) — see the openapi-static-gen session-35 design record for the library-side generation gap that drove this workaround.
- Steps 1–6 dev-log entries (`atoll-integration-step1…`-`…-step6-…`): post-Sessions microsurgery on the atoll sign-in round-trip. Step 2 a Spring Security 401 regression fix; Step 3 the `<GoogleOAuthProvider>`-ancestor-mount-order structural fix to `GoogleAuthProvider` (split into outer/inner); Step 4 the `handleSuccess.id_token ?? credential` shape fix; **Step 5 the Path-A binding that swaps `useGoogleLogin({ flow: 'implicit' })` for `<GoogleLogin>` so the framework wires the GIS `CredentialResponse` (JWT ID token) end-to-end**; **Step 6 the move from loopback-only OAuth origins to a real loopback-resolving subdomain (`dev.archipelago-architecture.com`) via mkcert + nginx + `/etc/hosts` (single SAN, single OAS, single `/etc/hosts` line; + sibling module `examples/pacific-atoll/dev-proxy/`). After Step 6 was first implemented as two virtual servers the user redirected to single-apex + `/seashell/...` path-based dispatch (Step 6-B): one `server {}` + four `location {}`s (`/`, `/api/`, `/seashell/`, `/seashell/api/`); iframe is same-origin with the parent; the only consumer-library change is seashell's `vite.config.ts` `base: '/seashell/'`. Google's modern Auth Platform `/auth/branding` consent-screen domains can't represent IP+port, so the real-domain HTTPS path is the standard dev escape.**; **Step 6-C a follow-up microsurgery: both `examples/pacific-atoll/atoll-react-ui/vite.config.ts` and `examples/seashell-island/react-ui/vite.config.ts` gain `server.allowedHosts: ['dev.archipelago-architecture.com']` — Vite's host-allow-list (engaged once `server.host: '127.0.0.1'` is set explicitly) rejected the nginx-forwarded real-subdomain `Host` header with a "Blocked request" page. Loopback-only access (`http://127.0.0.1:<port>/`) still works because loopback names are always allowed.**

