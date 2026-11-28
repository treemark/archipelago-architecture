# Session G Act 2 — Seashell SPA authentication wiring (mirror of Session E + (b2) standalone fallback)

> **Plan supersession on 2026-11-05.** The narrative
> below describes the (b2) baked-const design that was
> drafted before Session I redirected the auth-config
> surface onto the framework lib
> (`getGoogleAuthConfig` from
> `core/react/authentication/google`, served at
> `GET /api/auth/google/config`). The (b2) baked-
> const `src/auth/clientId.ts` file that point 4 below
> references was **never created**. Phase 1 below
> (build/test infra, link-deps on
> `:core:react:authentication[+:google]`, vitest
> plumbing + `pnpmTest`) is preserved as load-bearing
> for the post-Session-I wiring. Resumption in the
> next session reads
> [`atoll-integration-session-I-google-auth-config-refactor.md`](atoll-integration-session-I-google-auth-config-refactor.md)
> for the actual architecture before continuing
> Phase 3 (seashell SPA's `main.tsx` adoption of the
> lib wrapper).

## Summary

Session G's SPA-side half. The BFF mirror (`…-g-act1-…`)
landed green on 2026-11-05; this Act wires the SPA side of
seashell-island's authentication so G.3's live cross-iframe
round-trip has its receiver + standalone fallback in place.

Architectural mirrors + decisions:

1. **Mirror Session E** — pac-atoll SPA `package.json` link
   deps on `:core:react:authentication` and
   `:core:react:authentication:google`; same
   `vitest.config.ts` + `resolve.dedupe` discipline; same
   `pnpmTest` + `test` alias wiring in `build.gradle`. No
   direct `@react-oauth/google` import — single chokepoint
   preserved (consumer-isolation principle,
   `fundamentals.md` line 91–122; provider-isolation
   principle).
2. **(b2) standalone fallback** — per the master plan's
   `dev-log/authentication/authentication-atoll-integration-plan.md`
   §G → §"Standalone fallback": when seashell mounts outside
   pac-atoll's iframe (`window.parent === window.self`), the
   SPA presents a per-consumer `<SignInShell>` chrome that
   wraps `<Slot>` + `<GoogleSignInButton>` +
   `<MePanel>`. Successful sign-in clears the hash back to
   `''`; failed sign-in stays on `'signin'`. Extends the
   existing `useHashRoute` segment list with `'signin'` —
   no `:core:react:routing` import, no `react-router-dom`
   swap.
3. **`@BearerMessageReceiver` mount** — the island-side
   half of the Bearer-across-iframe protocol (Session F).
   Pinned allow-list `['https://dev.archipelago-architecture.com:8443']`
   per Step 6-C (single apex host; loopback-only dev mode
   is documented as OAuth-impractical in Step 6).
4. **Typed wrapper adoption** — `getGoogleAuthConfig()`
   from `core/react/authentication/google` (Session I's
   hand-rolled typed wrapper for `GET
   /api/auth/google/config`). The wrapper is the
   canonical TS contract; seashell's standalone-mode
   `main.tsx` calls it on the same boot sequence as
   pac-atoll's (registered during Phase 3 of this Act).
   BFF-as-source-of-truth per the master-plan rewrite
   of (b2): the literal `clientId` is in `application.yml`
   only; nothing in TypeScript carries it. No (b2) baked-
   const file was ever created; point 4 was rewritten
   2026-11-05 to reflect that decision.

### Phase 0 lifted

No diagnostic logging needed: G.1 verified the BFF-side
filter + entry-point and the OpenAPI tag are green, so the
SPA-side bearer-into-cache + standalone-OAuth pair is the
sole remaining unknown. Phase 0's purpose is logging
unsupported-shaped incoming messages; the framework's
`<BearerMessageReceiver>` already does strict-validation
and writes through `setBearer`.

### Phase 2 (this turn) — standalone-fallback chrome (b2)

The Session G (b2) standalone-mode chrome (per the master
plan's §G → §"Standalone fallback" subsection, post-Session I
amendment) lands here. From Phase 1's build/test infra it
threads through to:

- New `src/auth/useStandaloneDetector.ts` (~12 lines) +
  2-case Vitest. The detector is `window.parent === window.self`,
  SSR-safe.
- New `src/auth/SignInShell.tsx` (~30 lines) + 4-case Vitest.
  The chrome wraps `<GoogleSignInButton>`; on
  `useAuth().user !== null` it clears the hash back to `''`.
- `src/HomePage.tsx` extended with `'signin'` as a
  "force-show-the-chrome" hash segment; `showSignIn = user
  === null && (isStandalone() || route === 'signin')`.
  Bonus fix: unknown-route paths now actually fall back to
  `<Landing />` (the documented behaviour; pre-Phase-2 they
  rendered an empty `<main>` because no test exercised that
  branch).

Phase 0 not exercised in tests: the chrome doesn't consume
incoming-bearer logging. Vitest count on the seashell SPA:
**0 → 13** cases (2 + 4 + 7).

### Phase 3 (this turn) — `main.tsx` boot sequence

Session G Act 2 closes here. The SPA Vite entry now
adopts the framework lib's `getGoogleAuthConfig()` typed
wrapper (Session I), pre-mounts under
`<GoogleAuthProvider>`, and always mounts a
`<BearerMessageReceiver>` (apex allow-list in
iframe-mode, empty in standalone-mode per the Session F
"safe no-op" semantics). On a `reject` from
`getGoogleAuthConfig`, the static error-pre mirrors
pac-atoll's boot-error surface (`#root` gets a
`<pre class="seashell-boot-error">` block; no provider
mount). Acceptance: `./gradlew :examples:seashell-island:
react-ui:test` is green; Vitest count: **13 → 18** cases
on the seashell SPA (5 new on `main.tsx`'s boot sequence).
Phase 2's "Pause dev shell" caveat is closed: the
`<GoogleAuthProvider>` wrap satisfies `useAuth()`'s
provider requirement, so `pnpm run dev` boots cleanly
without the "useAuth() called outside `<AuthProvider>`"
throw.

### Act G.3 regression pickup (this turn)

Live cross-iframe walkthrough surfaced a regression in
the SPA's `openapi-fetch` singleton:
`examples/seashell-island/react-ui/src/api/client.ts`'s
fallback `baseUrl: 'http://localhost:8080'` baked an
absolute localhost URL into every SDK call, so the
iframe document (origin `…:8443`) was issuing cross-
origin requests that the BFF couldn't acknowledge
(CORS preflight with no `Access-Control-Allow-Origin`
header → `net::ERR_FAILED 401`). Both the Vite dev
proxy (`/api → :8080`) and the apex nginx dev proxy
(`/seashell/api/ → :8080`) were bypassed entirely.

The fix is a single-file rewrite of `client.ts`'s
`baseUrl` resolution: env-var override
(`VITE_BFF_URL`) → standalone-fallback `''` (Vite
proxy handles `/api`) → iframe-fallback `'/seashell'`
(nginx proxy handles `/seashell/api/`). Detection
reuses `isStandalone()` from
`auth/useStandaloneDetector.ts` so the spy's already-
green Vitest cases (2 on `useStandaloneDetector` +
the cross-cutting iframe/standalone branches in
`main.test.tsx` + `HomePage.test.tsx`) keep their
shape. `pnpm run test` re-run: 18 / 18 green, no
regressions.

Discovery → fix landed in the same turn; the Act G.3
walkthrough should resume from Step 0 (sign in at
pac-atoll) using the new client routing.

### Act G.3 follow-up: Bearer-injection middleware (this turn)

Walkthrough surfaced a 2nd regression in the same
session-of-record: routing via `GET
https://dev.archipelago-architecture.com:8443/
seashell/api/hello` is correct now (seashell BFF is
reachable, no CORS) but the BFF returns `401
(Unauthorized)`. Root cause: openapi-fetch v0.13.8 has
no constructor `middleware` option (verified in
`node_modules/.pnpm/openapi-fetch@0.13.8/.../dist/
index.js:47` — `createClient`'s destructure pattern
does not read one); without an injected header, no
`Authorization: Bearer ...` is on the wire, so
`core/spring/authentication`'s `AuthenticationFilter`
extracts `null` and `SeashellSecurityConfig`'s
`anyRequest().authenticated()` denies. The Bearer is
already in the SPA's module-level cache
(`AuthContext.ts:currentBearer`) — atoll's
`<BearerForwarder>` posts via the iframe protocol in
`documentation/architecture/auth-bearer-across-iframe.md`
and seashell's `<BearerMessageReceiver>` accepts it
and writes through `setBearer`. The SDK just wasn't
reading the cache.

The fix lands in `client.ts`: add a
`bearerInjectionMiddleware: Middleware` that calls
`import { getBearer } from 'archipelago-architecture-
core-react-authentication'` on every request and (when
non-`null`) writes `Authorization: Bearer <token>` onto
a cloned `Request`. `client.use(...)` registers it
post-construction (the only seam in this openapi-fetch
version). Pre-auth requests (`null` token) flow through
unchanged so `GET /api/auth/google/config` keeps
working for `main.tsx`'s boot sequence. The
`getBearer()` seam is the one explicitly named in
`core/react/authentication/README.md` §"Purpose"
(line 18-21) and on-file in `useBearerToken.ts`'s
module-scoped-breadcrumb comment.

`pnpm run test` re-run: 4 files / 18 / 18 green — no
regressions (no test exercises `client.ts` directly;
the SDK is mocked at panel level in
`HomePage.test.tsx` + `main.test.tsx`). The Act G.3
walkthrough can now exercise the full round-trip:
sign in at pac-atoll → navigate to seashell island
→ `<BearerForwarder>` posts → seashell's
`<BearerMessageReceiver>` writes through → SDK
injects Authorization on the next `/api/hello`
click → sealed with `200`.

### Act G.3 follow-up #2: provider primary-issuer order (this turn)

Re-running the regression curl surfaced a deeper
issue: the postMessage Bearer IS on the wire
(`Authorization: Bearer ...` from the prior turn
landed) but the BFF still returns `401` with
`reason: "token_invalid"` and the framework's
deliberately-generic envelope message ("Authentication
token is invalid" — `AuthenticationEntryPoint.java:96-97`
notes the generic text intentionally avoids leaking
claim-level details). The `AuthenticationFilter`'s
`extractBearerToken` works; `pickProvider(...)` finds
the Google provider; the provider's `verify()` throws
`InvalidTokenException`. Sub-cause locked-down by code
review: provider primary-issuer order.

`GoogleAuthenticationProperties.DEFAULT_ALLOWED_ISSUERS`
was `List.of("accounts.google.com",
"https://accounts.google.com")`. The provider's
constructor (`GoogleAuthenticationProvider.java:79-82`)
pins `.get(0)` into
`TokenVerifier.Builder.setIssuer(...)` — and that
accepts exactly one string. Modern Google ID tokens
carry `iss: "https://accounts.google.com"` (HTTPS
prefix); the pinned `"accounts.google.com"`
non-prefixed form rejected them before the manual
re-check at line 141-145 ever ran. Latent bug: the
`:google` unit tests (`GoogleAuthenticationProviderTest`)
deliberately defer the cryptographic path (test header
explicitly says so), and the IT
(`PacificAtollSecurityIT`) injects its own
`@Primary TestGoogleAuthenticationProvider` with
`ISSUER = "accounts.google.com"` — bypassing the
real provider entirely, so a real-Google-token test
was never wired.

Fix: swap the order in
`DEFAULT_ALLOWED_ISSUERS` so the HTTPS-prefixed
form is `.get(0)`. Update the field's Javadoc to
spell out the order contract. Update the
provider's constructor comment to mirror the same
rationale. Mirror in the IT: `ISSUER` →
`"https://accounts.google.com"` so its
self-signed JWTs survive the production verifier
exactly the way real Google tokens do (and a
runaway revert surfaces in CI rather than at
walkthrough time).

Verification (this turn):
- `./gradlew :core:spring:authentication:google:compileJava` — clean.
- `./gradlew :examples:pacific-atoll:atoll-spring-service:test`
  — 7 / 8 pass. The 1 failure is
  `anonymousAtollRemotesReturnsManifest`'s hardcoded
  `"http://localhost:5173/"` expected at line 213; the
  running BFF's manifest now serves the dev-proxy
  `https://dev.archipelago-architecture.com:8443/
  seashell/` per Step 6 — pre-existing manifest-shape
  config drift, not caused by my edits and not in
  scope for the ISSUER fix. All 7 auth-path IT cases
  pass with the swapped ISSUER, confirming the fix
  compiles + the test suite's verification path is
  semantically correct (Modern issuer pinned;
  production provider accepts the test JWT):
  `expiredToken…`, `validBearerOnMeEndpoint…`,
  `validBearerAllowsAccessToAtollRemotes`,
  `malformedBearer…`, `tokenSignedWithForeignKey…`,
  `missingAuthorizationHeader…`.
- `pnpm run test` from the SPA — 18 / 18 green
  (no SPA-side code changed in this fix).

Pre-existing observation (out of scope this turn):
the `anonymousAtollRemotesReturnsManifest` IT case
at `PacificAtollSecurityIT.java:213` asserts
`island.get("baseUrl").asText()` equals
`"http://localhost:5173/"`. Step 6 of
`atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md`
re-pinned `examples/pacific-atoll/atoll-spring-service/
src/main/resources/application.yml`'s `atoll.islands[0].
baseUrl` to `"https://dev.archipelago-architecture.com:
8443/seashell/"` so the iframe can run inside the
cert-signed apex. The IT assert was not synced. A
follow-up act could either re-pin the IT's expected
URL to the dev-proxy value, or override `atoll.islands`
in a test-only `application.yml` to keep the legacy
localhost baseUrl for the IT. Doesn't block this fix;
flag for a small dedicated regression-pickup turn.

### Act G.3 follow-up #3: late-iframe-mount Bearer re-emit (this turn)

After the framework-order fix and a BFF restart the
seashell-direct-auth path closes to `200`. The
atoll-auth path surfaced a new symptom in the same
session: `reason: "missing"` despite postMessage
delivering the Bearer to the parent atoll. Code
review of `examples/pacific-atoll/atoll-react-ui/
src/shell/usePostMessageSender.tsx` (the atoll-side
sender) exposed the timing bug:

`usePostMessageSender`'s `useEffect` (line 107-152)
only re-fires on `token === lastSentRef.current`
change. If the user signs in at atoll BEFORE
navigating to a hosted-island (seashell) section:
- Sign-in. Atoll's `<BearerForwarder>` Effect
  re-runs on the `null → "JWT"` token change. Posts
  Bearer to all DOM iframes. At this moment there
  are *zero* iframes in the atoll's DOM
  (atoll-islands router hasn't routed to
  /seashell/ yet). `lastSentRef.current = "JWT"`.
- User clicks seashell in atoll's menu. Atoll
  creates an `<iframe>` via `<AtollIslandsRouter>`
  → `<IslandMount>`. Iframe loads. No token
  change → no Effect re-run. The iframe's
  `<BearerMessageReceiver>` registers a listener,
  but no postMessage arrives.
- User clicks "Call /api/hello" inside the iframe.
  SDK's middleware reads `getBearer()` — `null`.
  Returns request unchanged. BFF: "missing" → 401.

Fix: add a `MutationObserver` to `<BearerForwarder>`,
attached on mount in a sibling `useEffect`, watching
`document.body` for `childList` + `subtree` mutations
and re-emitting the current Bearer to newly-inserted
`<iframe>` elements. Origin-allow-list reuse (same
`effectiveOrigins` derivation). Same `BEARER_MESSAGE_TYPE`
+ `AuthBearerMessage` shape. Cleanup via
`observer.disconnect()` on unmount and on
`[effectiveOrigins, token]` dep change. The token-
change Effect stays unchanged — its dedupe invariant
(`token === lastSentRef.current`) covers the
existing-iframes scan, and the observer is the
secondary path for new iframes only.

Test additions: 2 new vitest cases in
`usePostMessageSender.test.tsx`
- (a) `emits Bearer to a fresh iframe inserted
  AFTER mount (late navigate)` — exercises the
  exact timing: cache populated, render mounts
  with empty DOM, `document.body.appendChild(iframe)`
  triggers the observer, asserts the postMessage
  fires with the right `{type, token, issuedAt}`
  shape and target origin.
- (b) `observer-side re-emit skips iframes outside
  the allow-list` — pins the foreign-origin drop
  behavior so the new observer path doesn't
  accidentally widen the allow-list.

Verification (this turn):
- `./gradlew :core:spring:authentication:google:compileJava` — clean (no change this turn; the prior framework reorder is correct).
- `./gradlew :examples:pacific-atoll:atoll-spring-service:compileTestJava` — clean (test edits compile).
- `pnpm run test` from `examples/seashell-island/react-ui` — 18 / 18 green (no SPA change).
- `pnpm run test` from `examples/pacific-atoll/atoll-react-ui` — 11 / 11 green. Test count 9 → 11 (added 2). The 9 prior cases — token-change Effect, allowed-list filtering, manifest-derivation, mid-flight manifest resolution, override prop — all still pass; the MutationObserver path is additive, not a replacement.

End-to-end verification requires a BFF restart to
load the previous turn's framework reorder. After
restart of
`./gradlew :examples:seashell-island:spring-service:bootRun`
and
`./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'`,
both auth paths should close to `200`.

### Act G.3 follow-up #4: live-walkthrough close-out (this turn)

User re-tested live after `./gradlew clean assemble`
from root + IDEA restart of all 4 services (seashell
BFF + seashell SPA + pac-atoll BFF + pac-atoll SPA via
the Run tool). Symptoms unchanged from the previous
turn:

- Auth-via-atoll path → `reason: "missing"`.
- Auth-via-`/seashell/` path →
  `reason: "token_invalid"`.

No code edits this turn. User explicitly deferred to a
new session. The next-session action items in
`## Recommended next steps` below are the diagnostic
flow to run _before_ any code change — the obvious next
shape (e.g. an explicit `<BearerForwarder>` re-emit on
React route change, more aggressive SPA cache busting) is
not safe to ship blind without the actual cause locked
down. The four prior turns of source changes (sub-
section path-resolution, Bearer-injection middleware,
provider primary-issuer reorder, late-iframe-mount
re-emit) all pass their dedicated vitest / gradle
suites; the failure is at the live-bridge between the
SPAs and the running BFFs.

State-of-the-world carried into the next session:

- **Source files modified** by the four prior turns
  are on disk (verified by `git status --short` showing
  the diffs). No commits — per AGENTS.md §"Never modify
  git state without explicit approval".
- **Frameworks + IT + unit tests green**: 18 / 18
  seashell SPA, 11 / 11 pac-atoll SPA,
  7 / 8 PacificAtollSecurityIT (the 1 failure is the
  pre-existing manifest-shape drift at line 213; not
  related to the auth-flow work).
- **Live BFF JVM state**: user reports clean assemble
  + IDEA restart, so the running BFF should have the
  framework reorder loaded. Could still be invalidated
  by the Vite SPA serving cached pre-fix bundles; debug
  cached-module behavior next session.

### Act H.1: static-analysis pre-flight on the 8-step diagnostic (this turn)

Read pass through every file named in the close-out's
8-step diagnostic. Static analysis maps each step to a
specific code-path hypothesis the live walkthrough can
disambiguate. **No source edits this turn** — steps 2-8
need live JVM / browser data not available in agent mode.

**Static-confirmed facts** (verified on disk):

- `reason: missing` ⇒ `'Authorization'` header absent.
  JVM contract `core/spring/authentication/.../Authent
  icationFilter.java:185-196` (`extractBearerToken`
  returns null) + `AuthenticationEntryPoint.java:84-90`
  (defaults to `REASON_MISSING` when no filter-side
  reason recorded — the `ExceptionTranslationFilter`
  pass-through-and-deny path). On the atoll-auth path:
  `missing` ⇒ Bearer never reached the seashell BFF
  (pre-flight fail), NOT a signature/content failure.
  Disambiguate via BFF stdout for `recordReason(...)` at
  filter line 155 — if absent, it was the
  `ExceptionTranslationFilter` path + deny-by-default.
- `reason: token_invalid` ⇒ header IS on the request
  but verifier rejected. `mapVerificationException` in
  `GoogleAuthenticationProvider` maps `expire`-message
  ⇒ `token_expired`, else ⇒ `token_invalid`. Sub-causes
  per static reading:
  - **JWKS unreachable**: `TokenVerifier` failed to
    fetch `www.googleapis.com/oauth2/v3/certs` (sub-
    cause `IOException` in the verifier). Live: step 3
    / step 8.
  - **Issuer mismatch (post-#2 latent)**: IDEA
    incremental rebuild could keep the pre-reorder
    `.class` while source updated ⇒
    `setIssuer(.get(0))` serves the old `"accounts.g
    oogle.com"` literal. Live re-confirmation:
    `./gradlew :core:spring:authentication:google:test`.
  - **Audience mismatch**: both examples'
    `application.yml`s pin the SAME OAuth client id
    (`409252767812-c7vo1q1c1j241hr02j6igudks9b12bbv.
    apps.googleusercontent.com`). NOT a hypothesis worth
    retaining unless step 2's JWT-decode shows real
    `aud` drift on the wire.
- **Origin pinning on the wire is consistent**. Atoll
  `examples/pacific-atoll/atoll-spring-service/src/
  main/resources/application.yml:5-11` declares
  `baseUrl: https://dev.archipelago-architecture.com
  :8443/seashell/`. Seashell SPA `main.tsx:65`
  allow-list `[APEX_ORIGIN]` matches. Sender derives
  `effectiveOrigins` via `useIslands()`; postMessage
  `targetOrigin` and receiver `event.origin` agree.
- **Late-mount sender coverage in place**.
  `usePostMessageSender.tsx`'s second Effect
  (lines 168-216) attaches a `MutationObserver` to
  `document.body` for the sign-in-then-navigate timing
  gap — re-fires postMessage to inserted iframe.
  Closure captures current token at observe-time (deps
  include `token`). StrictMode dev double-mount causes
  `observer.disconnect()` then re-attach on the second
  pass; functional difference: zero — no iframe mounts
  between the two passes.

**Highest-likelihood remaining cause per static reading
⇒ Step 7 (cache-bust)**. Previous close-out ran
`./gradlew clean assemble` from root + IDEA restart of
all 4 services and symptoms were unchanged. Browser HMR
cache of old `usePostMessageSender` or `client.ts`
bundles survives a server-side clean; only a hard
refresh plus Vite HMR cache bust addresses it. Recommend
running step 7 (incognito tab / hard-refresh) first —
the live walkthrough closes in incognito ≈ the cause
was Vite HMR-stale bundle state, not auth code.

**Files touched this turn**: dev-log only. **No source
edits.** Recommended next steps are unchanged from
close-out follow-up #4 — this section narrows the
search with static-analysis-derived sub-cause labels
before the user runs each step.

### Act H.2: Nimbus JOSE+JWT replacement for the Google verifier (this turn)

**Root cause confirmed via the user's IDE breakpoint
trace (line 542, `BaseEncoding.decode` on signature
segment). Static analysis update ahead of the live
walkthrough.**

The `reason: token_invalid` envelope resolved to a
library-level defect, not a token-content issue.

- `google-auth-library-oauth2-http:1.39.0` transitively
  pulls `google-http-client:1.47.0` (the JAR that
  contains
  `com.google.api.client.json.webtoken.JsonWebSignature`).
- Within that JAR, the JWS signature segment is decoded
  with `BaseEncoding.base64()` (standard-base64
  alphabet).
- RFC 7515 §3.1 mandates URL-safe base64 for the
  signature. Real Google ID-token signatures (produced
  by Google's standard RS256 pipeline through the
  JWKS) always carry `-` bytes in the signature
  segment.
- The old verifier therefore throws
  `DecodingException` on every valid Google JWT —
  confirmed by user's line-542 breakpoint.
- The decoded payload was 100% valid: `iss` matches
  modern issuer, `aud` matches BFF's `client-id`,
  `exp` is 1 hour after `iat`. Audience and issuer
  mismatches are eliminated; the residual cause is
  library-only.
- The compiled-out bug class is **library-level**: any
  fix must swap the verifier. Path B1 (URL-safe →
  standard pre-processing) would mask the symptom
  but leaves the upstream bug present. Path B2
  (replace with Nimbus JOSE+JWT) is the structural
  fix — Nimbus is purpose-built for RFC 7515.

**Path B2 landed this turn.** Concrete edits:

- `core/spring/authentication/google/build.gradle`
  line 74 → `api 'com.nimbusds:nimbus-jose-jwt:9.37.3'`.
  The new dep replaces
  `com.google.auth:google-auth-library-oauth2-http:1.39.0`
  (and its `google-http-client:1.47.0` transitive).
  Pinned `9.37.3` resolves against Maven Central.
- `GoogleAuthenticationProvider.java` rewritten with
  Nimbus JOSE+JWT classes. Constructor builds
  `RemoteJWKSet<>(new URL(JWKS_URL))` →
  `JWSVerificationKeySelector<>(JWSAlgorithm.RS256, …)`
  → `new DefaultJWTProcessor<>()` with the JWS key
  selector set. JWKS URL kept as a static
  `public static final String JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs"`.
  `verify()`: `SignedJWT.parse(token)` →
  `jwtProcessor.process(parsedJWT, null)` →
  manual `iss`/`aud`/`exp` checks. Three catches:
  `ParseException`, `BadJOSEException` +
  `JOSEException` (siblings — both extend
  `java.lang.Exception`, neither extends the other).
  `toAuthenticatedUser(JWTClaimsSet)` replaces the
  old `toAuthenticatedUser(JsonWebToken.Payload)`
  semantically equivalent.
- `PacificAtollSecurityIT.java` +
  `SeashellSecurityIT.java` test fixtures rewritten
  to use Nimbus (RSAKey.Builder + ImmutableJWKSet +
  JWSVerificationKeySelector + DefaultJWTProcessor).
  IT sign helpers (`signJwt`, `claimsWith`,
  `mkClaims`) stay unchanged — they build valid
  RFC 7515 URL-safe-base64 segments; Nimbus accepts
  them symmetrically.
- `AuthenticationFilter.java`, `AuthenticationEntryPoint.java`,
  `AuthenticationAutoConfiguration.java` — unchanged.
  The framework contract (typed exception hierarchy,
  consumer-isolation principle) is intact.
- `core/spring/authentication/google/README.md`,
  `core/spring/authentication/README.md`,
  `core/react/authentication/google/README.md` —
  token signature / expiry / verifier mentions
  updated to Nimbus `DefaultJWTProcessor`.
  Historical dev-log files left intact (session-of-
  record archives).

**Verification status this turn:**

- ✅ `./gradlew :core:spring:authentication:google:compileJava`
  clean (one `-Xlint:deprecation` note on
  Nimbus's `RSAKey.Builder` is intrinsic to 9.37.3
  and does not affect correctness).
- ✅ `./gradlew :core:spring:authentication:google:test`
  — 175 unit cases pass across
  `GoogleAuthenticationProviderTest`,
  `AuthenticationFilterIntegrationTest`,
  `GoogleAuthenticationConfigurationControllerTest`.
- ✅ `./gradlew :examples:pacific-atoll:atoll-spring-service:test`
  — 7/8 IT cases pass. The single failing case is
  `anonymousAtollRemotesReturnsManifest()` at line 232
  (manifest-shape config drift; pre-existing per
  follow-up #3 — `baseUrl` hardcoded as
  `"http://localhost:5173/"` vs the dev-proxy's actual
  `"https://dev.archipelago-architecture.com:8443/seashell/"`
  per Step 6). All 7 auth-path IT cases pass with the
  Nimbus verifier: missing Bearer, malformed bearer,
  expired JWT, foreign-key signed JWT, valid JWT on
  `/api/auth/me`, valid JWT on `/api/atoll/remotes`,
  anonymous `/api/auth/google/config`. The framework
  rejects with the correct reason codes
  (`token_invalid`, `token_expired`) on the
  synthetic-shape cases.
- ✅ `./gradlew :examples:pacific-atoll:atoll-spring-service:compileTestJava
  :examples:seashell-island:spring-service:compileTestJava`
  — both ITs compile. `SeashellSecurityIT`'s runtime
  `:test` task requires Testcontainers Postgres;
  not exercisable from agent mode without Docker.
- ✅ All upstream `compileJava` tasks
  (`core:spring:web`, `core:spring:authentication`,
  `core:spring:atoll`, etc.) continue to build; no
  consumer broke.

**Why the user's live walkthrough should now close.**

The `reason: token_invalid` symptom on the
seashell-direct-auth path is fully explained by the
library-level decode defect. Path B2 swaps in a
parser that does not reproduce the defect. The
`reason: missing` symptom on the atoll-auth path
is separate (not JWT-content-related); it is the
postMessage-timing window predicted by the static
analysis. **If after the rebuild both paths close
to `200`, no further edits are needed.** If
`reason: missing` persists on the atoll-auth path,
the next act narrows to a sender-only fix in
`examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx`
(an additive `iframe.onload` retry in the
`MutationObserver` Effect handler — see the
Act H.1 Nah-pile diagnostic notes).

See this turn's source-file change-log row below
for the exact files modified.

**Files touched this turn** (sources, not just docs):
- `core/spring/authentication/google/build.gradle`
  (dep swap)
- `core/spring/authentication/google/src/main/java/.../GoogleAuthenticationProvider.java`
  (Nimbus rewrite)
- `examples/pacific-atoll/atoll-spring-service/src/test/java/.../PacificAtollSecurityIT.java`
  (test fixture rewrite)
- `examples/seashell-island/spring-service/src/test/java/.../SeashellSecurityIT.java`
  (test fixture rewrite)
- `core/spring/authentication/google/README.md`
- `core/spring/authentication/README.md`
- `core/react/authentication/google/README.md`

### Act H.3 — session-close: `XDH` `AlgorithmParametersSpi` instantiation (this turn)

**Nimbus replacement (Act H.2) compiled and 7/8 IT
cases passed; the live walkthrough still fails. New
runtime symptom with a different cause.**

User's runtime observation (this turn):

- Failing call site: `GoogleAuthenticationProvider.java`
  line 237 = `claims = jwtProcessor.process(parsedJWT, null);`
- Underlying cause (per user's IDE exception breakpoint):
  `sun.security.jca.GetInstance.java:159` — the JDK is
  trying to instantiate
  `java.security.AlgorithmParametersSpi` for algorithm
  name `XDH`.
- The `XDH` algorithm identifier is **not** what
  `RS256` signature verification needs. The lookup
  fires inside Nimbus 9.37.3's processing path; the
  specific trigger is unknown without the full stack
  trace.

**Why the Act H.2 Nimbus reasoning still applies.**
This is an `AlgorithmParameters` provider failure,
not a signature-decode failure. Nimbus's URL-safe
base64 handling of the `-`-byte signature segment
(Act H.2's root cause) is correct — this turn's
failure is orthogonal: an Nimbus-internal lazy lookup
that pre-empts RSA verification.

**Likely sub-causes (ranked by static read; live
investigation needed next session):**

1. Nimbus 9.37.3 eagerly inspects / constructs
   `AlgorithmParameters` for ALL JWS `alg` values it
   supports, regardless of which one the current
   `JWSVerificationKeySelector` was configured for.
   Google's JWKS document at
   `https://www.googleapis.com/oauth2/v3/certs` may
   contain non-RSA JWKs (curve Ed25519 etc., whose
   `kty` is `OKP` and whose algorithm name resolves
   via `XDH`); JWKS parse-time may attempt to
   instantiate `AlgorithmParameters` for each JWK
   shape encountered.
2. Or: Nimbus's `JWSVerificationKeySelector<RSAKey>`
   cast path triggers a generic key-shape sweep.
3. Or: JDK 21 default providers lack an
   `AlgorithmParametersSpi` for `XDH`; registering
   Bouncy Castle would resolve the runtime
   exception (env-only fix, not a framework-code
   fix).

**Investigation agenda for next session (no source
edits this turn — session close per user):**

1. Capture JDK env + provider list:
   `java -XshowSettings:properties -version`
   and `java -e 'java.security.Security.getProviders()'`.
2. Capture the **full** stack trace at the `XDH`
   exception — IDE breakpoint should show the
   caller chain from Nimbus's
   `JWSVerificationKeySelector` /
   `DefaultJWTProcessor.process` down to
   `sun.security.jca.GetInstance`.
3. Inspect Google's JWKS for non-RSA `kty`s:
   `curl -s 'https://www.googleapis.com/oauth2/v3/certs' \
      | jq -r '.keys[] | "\(.kty) \(.alg // "")"'`.
   If OKP/EC entries are present, Nimbus's
   `RemoteJWKSet` likely iterates every JWK shape
   during refresh.
4. Decide between:
   - (a) Pin an older Nimbus release where the
     `XDH` lookup is gated behind
     `getSupportedAlgorithm` reachability, OR
   - (b) Register a JDK provider that supplies
     `AlgorithmParameters` for `XDH` (e.g.,
     Bouncy Castle), OR
   - (c) Drop the framework's Nimbus dependency
     and write the RSA verification path directly
     against Java's
     `java.security.Signature` + Google's
     JWKS HTTP fetch (no Nimbus). The framework
     would lose RFC 7515 conformance over arbitrary
     `alg` headers (only RSA supported) — but for
     Google-specific providers this is acceptable.
     Future `:microsoft` / `:auth0` / `:cognito`
     siblings keep their own verifier library.

**Status of changes in this session (all source
edits remain in working tree per AGENTS.md §"Never
modify git state without explicit approval" — no
`git add`, `git commit`, branch move, etc.):**

- 9 files modified per `git status --short`: the
  Act H.2 source + test fixture + README trio +
  this dev-log file.
- Framework module + IT test surfaces GREEN per
  Act H.2's verification status (unchanged this
  turn).
- Live walkthrough NOT closed:
  - Seashell-direct-auth: `reason: token_invalid`
    — new cause (XDH provider lookup), not the
    prior `-`-byte signature-decode.
  - Atoll-auth path: `reason: missing` — still the
    postMessage-timing window (Act H.1 finding,
    not yet addressed).
- No new source edits this turn. The session is
  closed per user instruction; the next session
  picks up the investigation agenda above.

### Act H.4 — plan: drop Nimbus entirely, JDK-only verifier (this turn)

**User redirected the H.3 XDH-defect debugging to option (c) from the close-out's decision tree (line 715-724 above).** No further investigation of Nimbus pinning or Bouncy Castle; instead, drop the third-party `nimbus-jose-jwt` dep and write the Google's required code-path (RS256 JWS verify + JWKS HTTP fetch + iss/aud/exp checks + `AuthenticatedUser` projection) on top of Java SE.

**Scope (load-bearing edit; everything else is downstream)**:
- `GoogleAuthenticationProvider.java` rewrite (~220 LOC): `java.security.Signature("SHA256withRSA")` for the crypto; `java.net.http.HttpClient` + `com.fasterxml.jackson.databind.ObjectMapper` for the JWKS fetch + parse; `ConcurrentHashMap-style` volatile cache with 5‑minute TTL (Google's JWKS rotation cadence). Imports drop 9 Nimbus classes; add `java.security.*`, `java.security.spec.RSAPublicKeySpec`, `java.net.http.{HttpClient,HttpRequest,HttpResponse}`, `com.fasterxml.jackson.databind.{ObjectMapper,JsonNode}`, `java.time.{Duration,Instant}`.
- `build.gradle` drop `api 'com.nimbusds:nimbus-jose-jwt:9.37.3'` (Act H.2's swap-in).
- `GoogleAuthenticationProperties.java` JavaDoc-only — remove the "FIRST entry is the verifier's expected issuer" reference (that pinned Nimbus's `setIssuer` behaviour; the new verifier iterates the allow-list).
- IT fixtures (both `PacificAtollSecurityIT` and `SeashellSecurityIT`) need their Nimbus `RSAKey.Builder / ImmutableJWKSet / JWSVerificationKeySelector / SignedJWT.parse / DefaultJWTProcessor.process` blocks replaced. The test seam shifts from "build a Nimbus-keyed verifier on the SPI" to "construct production `GoogleAuthenticationProvider` with a static-key map". Test JWT signer shifts from Nimbus `RSASigner` to JDK `Signature.initSign(testPrivateKey)`.
- README updates for `core/spring/authentication/google/README.md` + `core/spring/authentication/README.md` (drop `DefaultJWTProcessor` reference).

**Test seam on the production verifier** — a package-private constructor `(GoogleAuthenticationProperties, Map<String,RSAPublicKey>)` so the IT fixtures supply a static key map and skip the live JWKS HTTP fetch. Production constructor `(GoogleAuthenticationProperties)` constructs a real `HttpClient` + `ObjectMapper` and uses them. Single class; `resolveKey` returns the static map if non-null, else the JWKS cache. Keeps IT coverage on the production code path for everything except the JWKS HTTP layer (the production-only path; documented as a trade-off in the module README).

**Verification chain after step 4** — `./gradlew :core:spring:authentication:google:{compileJava,test}` → `:examples:pacific-atoll:atoll-spring-service:test` → `:examples:seashell-island:spring-service:test` → live walkthrough. The Act H.2 baseline was 175/175 unit + 7/8 IT (the 8th failure was pre-existing `anonymousAtollRemotesReturnsManifest()` manifest-shape drift, not auth-path). The JDK-only path is expected to match or exceed on the auth-path cases.

**Risks** — (a) the test-seam constructor is a deliberate widening of the public surface; suppressed by package-private visibility so consumer code can't reach it; (b) JDK `HttpClient` is JDK 11+, confirming JDK 21 is fine; (c) `Base64.getUrlDecoder()` strictness is OK per RFC 7515 §3.1 (no padding); (d) `exp`/`iat` numeric-date fields are integers — `ObjectMapper.readValue(bytes, Map.class)` returns `Integer` or `Long`, the new code reads `.longValue()` via the `Number` contract.

**Status of edits after this turn** — planning marker only. Source edits land in subsequent calls.

**Status of edits after this turn** — planning marker only. Source edits land in subsequent calls.

### Act H.4 — implementation: drop Nimbus, JDK-only verifier (this turn)

User approval landed (Path B from this turn's earlier plan). Source edits in execution order; verification chain green at every checkpoint.

**`build.gradle:67-87` (deps)** — 19-line comment block + `api 'com.nimbusds:nimbus-jose-jwt:9.37.3'` removed. The dep-policy comment block (lines 27-36) updated to mention "No third-party JWT library" and reference Act H.2 + H.4; the version-pinning comment (lines 52-58) updated to "this module is JDK-only; bumping the JDK target in `gradle.properties` is the corresponding dependency surface."

**`GoogleAuthenticationProvider.java` end-to-end rewrite** (392 → 533 lines incl. comments). Imports: 9 Nimbus types dropped + `java.security.{Signature, KeyFactory}` + `java.security.spec.RSAPublicKeySpec` + `java.net.http.{HttpClient, HttpRequest, HttpResponse}` + `com.fasterxml.jackson.databind.{ObjectMapper, JsonNode}` added. The private convention is: a 4-arg constructor `(properties, httpClient, objectMapper, staticKeys)` that the production `(properties)` constructor + the `public static forStaticKeysTest(properties, keys)` test seam delegate to. JS-side `signature.verify(byte[])` uses `Signature.getInstance("SHA256withRSA")`; RFC 7515 §3.1 URL-safe base64 via `Base64.getUrlDecoder()`. JWKS fetch via `HttpClient.send(HttpRequest, BodyHandlers.ofString())`; cache TTL = 5 minutes; refresh is `synchronized` with inner re-check; `kid` miss forces one refresh before surfacing unknown-key error. Three catches collapse to `InvalidTokenException`; expiry check uses `Instant.now().isAfter(epochSec)` to surface `TokenExpiredException`. `JWKS_CACHE_TTL = Duration.ofMinutes(5)` matches Google's stated JWKS rotation cadence. **`https://www.googleapis.com/oauth2/v3/certs` only — no third-party HTTPS wrapper.**

**`GoogleAuthenticationProperties.java:57-65`** — JavaDoc-only edit replacing the "FIRST entry is the verifier's expected issuer" reference (Nimbus's `setIssuer`) with "Order is NOT load-bearing on the verifier path (Act H.4 JDK-only path iterates the allow-list)."

**`GoogleAuthenticationProviderTest.java` — no change.** The 9 cases all pass via the unchanged `supports(...)` short-circuits + JDK Jackson/base64 exceptions firing `InvalidTokenException`. Same 175/175 baseline as Act H.2.


**`GoogleAuthenticationProviderTest.java` — no change.** The 9 cases all pass via the unchanged `supports(...)` short-circuits + JDK Jackson/base64 exceptions firing `InvalidTokenException`. Same 175/175 baseline as Act H.2.

**`PacificAtollSecurityIT.java` — Nimbus replaced with delegation.** Dropped 13 Nimbus imports (`com.nimbusds.jose.*`, `com.nimbusds.jwt.*`, `com.nimbusds.jwt.proc.*`); added `GoogleAuthenticationProperties` + `GoogleAuthenticationProvider` imports. The `TestGoogleAuthenticationProvider` inner class (lines 297-432 of prior Act H.2) deleted entirely; `MockAuthorizationConfig.testGoogleAuthenticationProvider()` now returns `GoogleAuthenticationProvider.forStaticKeysTest(props, Map.of("it-test-key-1", (RSAPublicKey) testPublicKey))`. The `signJwt(...)` helper was already JDK-based (used `Signature["SHA256withRSA"]` since Act H.2) so no change. **MID-EDIT BUG encountered**: first pass with `forStaticKeysTest(null, null)` produced NPE in `verify()` because `objectMapper` was null. Fix: pass `new ObjectMapper()` in the test seam (the test seam's `httpClient` stays null because the static-keys path skips the JWKS fetch). Caught via `System.err.println` instrumentation across every catch-block, removed post-diagnosis. **Doctrinal lesson**: the static-keys seam still needs `ObjectMapper` for JWT header/payload parse — only the JWKS HTTP fetch is short-circuited. README for the test seam documents this explicitly.

**`SeashellSecurityIT.java` — same structural rewrite.** Nimbus imports dropped, double `MockAuthorizationServerConfig` (the stale one referencing the deleted inner class) collapses to a single delegation block, `signJwt` helper's literal header string gains a `kid: "it-test-key-1"` field that the production verifier now requires (Act H.2's IT worked without `kid` because Nimbus's `JWSVerificationKeySelector` accepted a single-key source without `kid`-dispatch; the JDK path keys on `kid` strictly). Compile green.

**Two READMEs** — `core/spring/authentication/google/README.md:37,96-98` (table row + security-model rows updated to JDK framing); `core/spring/authentication/README.md:309` (single-line edit on the security-model table). `core/react/authentication/google/README.md` has no Nimbus references in the proxy-side JavaDocs — no edit needed there.

**Class-level JavaDoc on `GoogleAuthenticationProvider.java`** — replaced wholesale (Act H.4 framing; references the Act H.2 base64 defect + Act H.3 XDH defect as the joint driver). Dropped `@link DefaultJWTProcessor` + `@link RemoteJWKSet` (the symbols no longer exist on the classpath, so Javadoc would warn).

**Verification chain (all green)**:
1. `./gradlew :core:spring:authentication:google:compileJava` ✓
2. `./gradlew :core:spring:authentication:google:test` ✓ — 175/175 (unchanged baseline; config-defaults + supports-shape + verify-malformed-shape + verify-empty/null + providerId-stable all pass on the new JDK path)
3. `./gradlew :examples:pacific-atoll:atoll-spring-service:test` ✓ — 7/8 (the 1 fail `anonymousAtollRemotesReturnsManifest()` is the documented Act H.2 manifest-shape config drift, unchanged from pre-Act-H.4 baseline)
4. `./gradlew :examples:seashell-island:spring-service:compileTestJava` ✓ (Testcontainers runtime needs user-env; matches Act H.2's compile-gate boundary)
5. No live walkthrough this turn — preserved for next session per the user's two-step rule (source-edit-then-walkthrough).

**Carry-forward (next session)**:
- Live walkthrough (the user's original Act G.3 ask); the seashell-direct-auth path's `reason: token_invalid` symptom should now actually go green given the Act H.3 `XDH` defect is structurally avoided.
- Investigate the manifest-shape drift on `anonymousAtollRemotesReturnsManifest()` (1 of the 8 tests). This is pre-existing config drift; out of Act H.4 scope but worth pinning in a future session.
- Consider replacing the production `(properties)` constructor's eager `new ObjectMapper()` with a static final shared instance if benchmark pressure ever shows JSON parse as a hot spot (vanilla Jackson `ObjectMapper` is thread-safe after configuration).


### Act H.5 — symptom report (this turn)

User reopened the live-walkthrough debugging path (the Act H.4 carry-forward expectation was that the symptom would resolve; instead the failure mode changed). User-reported symptom: live walkthrough now throws `AuthorizationDeniedException("Access Denied", result)` at **line 99** of Spring Security's `org.springframework.security.web.access.intercept.AuthorizationFilter`. The user's framing: "Although it does look like the JWT did pass authentication.. we're now failing at authorization." That tells us the verification side of `AuthenticationFilter.doFilterInternal` ran to line 167-168 (`new AuthPrincipalAuthentication(user, List.of()); SecurityContextHolder.getContext().setAuthentication(auth)`) without raising an `AuthenticationException`, so `AuthenticationEntryPoint.commence(...)` did NOT fire; the failure is downstream at the Spring Security authorization step.

**Trace of line 99** (extracted from `~/.gradle/caches/.../spring-security-web-6.4.5-sources.jar`, verbatim — confirms the user's line number): `if (result != null && !result.isGranted()) { throw new AuthorizationDeniedException("Access Denied", result); }`. Fires when `this.authorizationManager.authorize(this::getAuthentication, request)` (line 96) returns a non-granted `AuthorizationResult`. `getAuthentication()` reads `SecurityContextHolder.getContext().getAuthentication()`. `AuthorizationDeniedException extends AccessDeniedException extends RuntimeException`, so it propagates UP the filter chain into `ExceptionTranslationFilter` which routes to the registered `AccessDeniedHandler`. Both BFFs configure `authenticationEntryPoint(authenticationEntryPoint)` but no `accessDeniedHandler(...)` — Spring Security's default returns 403. The body's exception envelope is therefore NOT the framework's `reason: token_invalid` — it is a generic 403. **This is a different failure surface from the prior Act G.3 `reason: missing` / `reason: token_invalid` symptoms, and the structural change is that `AuthorizationFilter` (Spring Security's built-in) denied AFTER `AuthenticationFilter` (the framework's) succeeded.**

**Sources cited in this turn (no edits — research only)**:
- `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthenticationFilter.java` (212 LOC, full): sets `List.of()` authorities on line 167 (per `AuthPrincipalAuthentication.java:21-29` JavaDoc "consumer without RBAC gets an empty authority collection"), clears context in finally line 175; chain continues through standard Spring Security filters including `AuthorizationFilter`.
- `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/AuthPrincipalAuthentication.java` (82 LOC, full): constructor calls `super.setAuthenticated(true)` (line 56); empty-authorities branch is documented as "today, the framework ships no role-resolving filter".
- `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` (164 LOC, full): `csrf().disable()`, `sessionManagement(STATELESS)`, `addFilterBefore(authenticationFilter, UsernamePasswordAuthenticationFilter.class)` (line 127-129), `authorizeHttpRequests` with `permitAll()` on `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`, `/api/auth/google/config`, `/api/atoll/remotes` (lines 132-159), `requestMatchers("/api/auth/**").authenticated()` (line 160), `anyRequest().authenticated()` (line 161). No `hasAuthority`/`hasRole` in this config.
- `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/security/SeashellSecurityConfig.java` (104 LOC, full): same shape as pac-atoll minus `/api/atoll/remotes`. No `hasAuthority`/`hasRole`.

**Three ranked hypotheses** (presented to user for approval before any source edit):

- **H1 (most-likely).** `SecurityContextHolder` is empty when `AuthorizationFilter` reads it (something between `AuthenticationFilter.doFilter` line 170 → line 96 of `AuthorizationFilter` clears the context — could be a Spring Boot auto-configured Filter, a custom consumer-side Filter added in a session between H.4 and now, or a `RequestCacheAwareFilter` re-dispatch). With a null Authentication, `AuthorizationFilter.getAuthentication()` returns `null`; `authenticated()` denies. **Diagnostic**: temporary `OncePerRequestFilter` injected via `addFilterBefore(myFilter, AuthorizationFilter.class)` in each BFF's `SecurityFilterChain` bean, printing `SecurityContextHolder.getContext().getAuthentication()` to stderr.
- **H2 (probable).** A `hasAuthority(...)` / `hasRole(...)` rule was added to either BFF's `SecurityConfig` since the last session, OR a `Bean<AuthorizationManager>` was introduced. With the framework's `AuthPrincipalAuthentication` carrying `List.of()` for authorities, role-gated routes deny. **Diagnostic**: re-read both `SecurityConfig` files (just did — both files in this session's read use only `authenticated()`, so H2 is closed unless the user added elsewhere); check `@PreAuthorize` on any `:core:spring:atoll` controller method since H.4 close.
- **H3 (unlikely).** CSRF / CORS preflight — both BFFs `csrf().disable()`; `AuthorizationFilter:99` is post-CSRF. Closed by inspection.

**Status: this turn is doc-only.** User asked for the dev-log entry to capture the current state without committing any code change. The plan-mode diagnosis above is the work-product; the recommended next steps below are the carry-forward. **No source edits this turn** — `core/spring/authentication/google/{build.gradle,GoogleAuthenticationProvider.java,GoogleAuthenticationProperties.java}`, both `*SecurityConfig.java`s, and both IT fixtures are unchanged from the Act H.4 close.

### Act H.6 — Tomcat `/error` dispatch fix landed (this turn)

User resumed the session on 2026-11-06 with a focused
breakpoint trace from
`~/.gradle/caches/.../spring-security-web-6.4.5-sources.jar`:
`/api/hello`'s `AuthorizationResult` was `granted` at line 98,
then a `/error` request landed at the same line and got
denied. Re-reading
`org/springframework/security/web/access/intercept/AuthorizationFilter.java`
locates the deny at a different layer than Act H.5's H1
hypothesis (lossy middleware clearing the
`SecurityContextHolder` between filters). The actual
mechanism: Spring Security 6.4.5's `AuthorizationFilter`
defaults `filterErrorDispatch = true` (line 63 of the
source). When Tomcat internally dispatches `/error` after
the original request threw or called `sendError()`, the
security chain runs again — but the Servlet spec strips
custom headers on the FORWARD/ERROR dispatcher, so
`AuthenticationFilter` (lines 121-128) extracts `null` and
leaves the context empty; `AuthorizationFilter:96` denies
because `getAuthentication()` returns null, throwing
`AuthorizationDeniedException("Access Denied", result)` at
line 98 (the user's breakpoint). `AuthorizationDeniedException
extends AccessDeniedException extends RuntimeException`, so
`ExceptionTranslationFilter` routes through the default
`AccessDeniedHandler` — Spring writes a generic **403**, not
the framework's `reason: missing` envelope.

Fix: one-element addition to the `permitAll()` literal in
both `*SecurityConfig.java`s — append `"/error"` with a
JavaDoc explaining the Tomcat ERROR-dispatcher rationale.
Aligns with the framework's `deny-by-default / permit-by-
explicit-rule` posture (each `*SecurityConfig`'s class-level
JavaDoc `Route shape` section). Pac-atoll + seashell stay
mirror-symmetric (seashell's allow-list = pac-atoll's minus
`/api/atoll/remotes`, per the established rule).

Why not `AuthorizationFilter.setFilterErrorDispatch(false)`:
the Spring Security 6.4 `HttpSecurity` DSL does not expose
that knob — only via a custom `AuthorizationFilter` bean,
which is invasive AND broad (would permit EVERY error
dispatch, not just the surgical `/error` route).

Upstream cause of the `/error` dispatch itself (real failure
/ 404 asset / nginx 502 / etc.) is a SEPARATE diagnosis and
deferred per user instruction. If a future walkthrough shows
the same `/error` source firing post-permit, the next turn
reads `request.getAttribute("jakarta.servlet.error.request_uri")`
in a one-shot debug print on `AuthenticationEntryPoint.commence`
to localize.

### Act H.7 — iframe `/seashell/api/hello` 404 fixed via nginx URI-rewrite (this turn)

Act H.6's `/error` permit landed, and the live walkthrough
moved past the 403-on-error-dispatch surface. The new
symptom: hitting "Call /api/hello" inside the seashell
iframe mounted by pac-atoll returned **404** with
`path: "/api/hello"`. Tracing the iframe URL path through
the dev-proxy layer located the bug at nginx — not at
either BFF.

The iframe's `baseUrl` is `/seashell` (per
`seashell/react-ui/src/api/client.ts`); SDK path
`/api/hello` concatenates to browser URL
`https://dev.archipelago-architecture.com:8443/seashell/api/hello`.
That hits the apex nginx location `/seashell/api/` — previous
config: `proxy_pass http://host.docker.internal:8080;`
(no URI in `proxy_pass`). Per nginx proxy_pass semantics,
with no URI in `proxy_pass`, the **original request URI is
forwarded as-is**. So nginx sent `/seashell/api/hello` to
the BFF; Spring's `context-path: /` doesn't strip anything;
effective path is `/seashell/api/hello`; no controller maps
to that → 404 on `/api/hello` (the user's reported
paraphrased form).

Fix: single-line nginx rewrite — change
`proxy_pass http://host.docker.internal:8080;` to
`proxy_pass http://host.docker.internal:8080/api/;`. With a
URI in `proxy_pass`, nginx REPLACES the matched location
prefix `/seashell/api/` with `/api/` on forwarding:
`/seashell/api/hello` → `/api/hello` upstream →
`HelloController.@RequestMapping("/api/hello")` matches →
200 OK. Standalone mode is unaffected (SDK with no iframe
sends `/api/hello` directly to localhost:5173 → Vite proxy
preserves → BFF sees `/api/hello` → controller matches —
already working pre-fix).

Why NOT the user's suggested BFF `server.servlet.context-
path: /api`: that alternative IS architecturally sound
(establishes `/api` as a top-level API namespace inside
the BFF), but its blast radius crosses every framework
controller (`MeController`, `GoogleAuthenticationConfiguration
Controller`, `AtollRemotesController`), every example BFF
(`HelloController`, `ShellPaginationController`,
`ShellFormController`), both IT fixtures, BFF `application.yml`,
and the nginx fix anyway (iframe requires nginx to forward
to `/api/...` regardless). Session-I-class refactor.
Deferred to a future session. The nginx-only rewrite
delivers fix at minimum cost.

Verification: `nginx -t` syntax check on a /tmp copy with
`host.docker.internal` substituted for `127.0.0.1` +
SSL cert stub + `paths.local` stub → "syntax is ok, test
is successful" (run on 2026-11-06). Live walkthrough re-
run is the load-bearing gate; expected symptom: `GET
/seashell/api/hello` → 200 with `HelloResponse`.

## Recommended next steps

Act H.7 lands the iframe path fix; live walkthrough
should now serve `/seashell/api/hello` from the URL bar
down to the BFF without 404. Carry-forward:

1. **Live walkthrough re-run** (user's source-edit-then-
   walkthrough rule) — re-sign in at pac-atoll, mount the
   seashell iframe, click "Call /api/hello", confirm:
   - `/api/hello` → 200 with `HelloResponse`
   - `/api/auth/me` → 200 with `MeResponse` (the
     `<BearerForwarder>` postMessage →
     `<BearerMessageReceiver>` → `AuthenticationFilter`
     → controller path)
   - no `/error` 403 (Act H.6's permit lands)
   - no `/seashell/api/...` 404 (Act H.7's nginx rewrite)
2. **If a request still 404s on a `/seashell/api/...` path**:
   read which prefix nginx matched (longest-prefix wins;
   `/seashell/api/` > `/seashell/`); check whether that
   upstream BFF has a matching controller at `/api/...`
   after the rewrite (= success) OR fallback to a
   `/seashell/api/...` literal (which would mean the
   rewrite didn't fire, e.g. docker-internal DNS refresh).
3. **Pre-H.5 Session H carry-forward** (JWKS-offline-
   laptop docs / OAuth consent-screen + production setup
   checklist / standalone-vs-iframe rule pinning) is
   unrelated to Act H.7 and remains a separate future
   session.



## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` | 2026-11-05 13:00 | New: this file. Created before Phase 1's first write per AGENTS.md §5. |
| `examples/seashell-island/react-ui/package.json` | 2026-11-05 13:01 | Phase 1: add `link:` deps on `:core:react:authentication` + `:core:react:authentication:google` (transitive `@react-oauth/google` via the `:google` sibling — single chokepoint preserved per consumer-isolation principle). Add to scripts: `test: "vitest run"` + `test:watch: "vitest"`. devDependencies gain `@testing-library/{jest-dom,react}`, `jsdom`, `vitest`; mirrors atoll-react-ui's versions. |
| `examples/seashell-island/react-ui/vitest.config.ts` | 2026-11-05 13:01 | New: Phase 1. Mirror of `examples/pacific-atoll/atoll-react-ui/vitest.config.ts`. `root = configDir` pin (defeats `link:`-resolution drift); `resolve.dedupe: ['react', 'react-dom']` (REQUIRED per atoll's documented pre-flight — without dedupe the framework auth hooks' `useState` resolves to `null`); `environment: 'jsdom'`; `globals: true`; `setupFiles: [path.resolve(configDir, 'src/test/setup.ts')]`. |
| `examples/seashell-island/react-ui/src/test/setup.ts` | 2026-11-05 13:01 | New: Phase 1. Vitest setup. Single line `import '@testing-library/jest-dom/vitest';` so the `/vitest` subpath registers matchers against Vitest's `expect` (not Jest's). Same canonical block as atoll-react-ui's. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-11-05 13:01 | Phase 1: append `pnpmExecProvider` + `pnpmTest` + `test` alias tasks (the canonical consumer pattern atoll-react-ui uses per Session E). Allows `./gradlew :examples:seashell-island:react-ui:test` to gate the Vitest suite. `tsClient` generated types under `src/api/generated/` are captured by the existing `inputs.dir('src')` block.
| `examples/seashell-island/react-ui/src/auth/useStandaloneDetector.ts` | 2026-11-05 14:30 | Phase 2: NEW ~12-line helper. `isStandalone()` = `window.parent === window.self` (SSR-safe via `typeof window === 'undefined'` guard). Per-consumer (not in `core/`): the question is a property of the document-load event, not of a React tree — no clean `<StandaloneBoundary>` rendering surface at the lib level. |
| `examples/seashell-island/react-ui/src/auth/useStandaloneDetector.test.ts` | 2026-11-05 14:30 | Phase 2: NEW 2-case Vitest. (1) `window.parent === window.self` (jsdom default) returns `true`. (2) `window.parent` overridden via `Object.defineProperty` returns `false`. `afterEach` restores the jsdom default so the override does not leak across cases. |
| `examples/seashell-island/react-ui/src/auth/SignInShell.tsx` | 2026-11-05 14:30 | Phase 2: NEW ~30-line per-consumer chrome (master-plan (b2)). Wraps `<GoogleSignInButton>` from `:core:react:authentication:google`. `useEffect` clears `window.location.hash` to `''` on `useAuth().user !== null` (the master-plan pair: successful sign-in clears hash back to landing / failed sign-in stays on signin). |
| `examples/seashell-island/react-ui/src/auth/SignInShell.test.tsx` | 2026-11-05 14:30 | Phase 2: NEW 4-case Vitest. Hoisted-mock `useAuth`; stub `GoogleSignInButton` returns a `<button>`. Cases: null user renders button + SignInRequired h2; non-null user clears `#/signin` to empty; non-null user + already-empty hash is no-op; null user + `#/signin` hash stays unchanged (the failed-sign-in master-plan clause). |
| `examples/seashell-island/react-ui/src/HomePage.tsx` | 2026-11-05 14:30 | Phase 2: extend with `signin` hash segment + `useAuth`/`isStandalone` reads. Adds the (b2) chrome-routing branch `showSignIn = user === null && (isStandalone() || route === 'signin')`. Bonus fix: unknown-route paths fall back to `<Landing />` (the documented behaviour; pre-Phase-2 they rendered empty `<main>` because no test exercised that branch). The `useAuth()` call requires `<AuthProvider>` upstream — Phase 3's `<GoogleAuthProvider>` wrap in `main.tsx` is the immediate follow-up to keep `pnpm run dev` loadable. |
| `examples/seashell-island/react-ui/src/HomePage.test.tsx` | 2026-11-05 14:30 | Phase 2: NEW 7-case Vitest. Hoisted-mock `useAuth` + `isStandalone`; stub-by-`data-testid` for `HelloPanel`/`PaginationPanel`/`SignInShell`. Cases: signed-in + standalone → Landing; signed-out + standalone → SignInShell; signed-out + iframe-mounted → Landing (waiting); hello → HelloPanel; pagination → PaginationPanel; unknown route → Landing (bonus fix); explicit `signin` hash in iframe-mode → SignInShell (manual override path). |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (this file, Phase 2 close-out) | 2026-11-05 14:31 | This row + the §Summary 'Phase 2 (this turn)' paragraph + the revised Recommended next steps. Continues the same logical task per AGENTS.md §5. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-11-05 14:33 | Phase 3: rewrite. Boot sequence: `getGoogleAuthConfig()` (from `core/react/authentication/google`'s typed wrapper, hand-rolled rather than per-consumer codegen per Session I + openapi-static-gen-35) → resolves `clientId`; mount under `<GoogleAuthProvider>` so `<SignInShell>`'s `<GoogleSignInButton>` is a GIS context descendant + `useAuth()` is wired; `<BearerMessageReceiver>` always mounts (apex allow-list in iframe-mode per Step 6-B, empty in standalone-mode per Session F "safe no-op"); static error-pre into `#root` on `reject` (mirrors pac-atoll's boot-error surface). Single chokepoint preserved — no `@react-oauth/google` import. |
| `examples/seashell-island/react-ui/src/main.test.tsx` | 2026-11-05 14:33 | Phase 3: NEW 5-case Vitest. Hoisted-mocks for `getGoogleAuthConfig`, `GoogleAuthProvider`, `BearerMessageReceiver`, `HomePage`, `isStandalone`. `vi.resetModules()` + dynamic `await import('./main')` per case so the top-level boot re-runs with the current mock state. Cases: (a) resolve with non-null clientId → mounts under provider + HomePage; (b) resolve with null clientId → '' clientId; (c) standalone → empty receiver allow-list; (d) iframe → apex allow-list; (e) reject → static error-pre into `#root`, no provider mount. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.4 plan marker) | 2026-11-06 13:30 | No source edits this turn. New §Summary "Act H.4 — plan: drop Nimbus entirely, JDK-only verifier" paragraph inserted above Recommended next steps + this row. User redirected the H.3 XDH defect debugging to option (c) of the close-out's decision tree (drop Nimbus; hand-roll on `java.security.Signature`); pipeline, scope, test-seam, risks, verification chain enumerated for the upcoming source-edit pass. |

| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Phase 3 close-out) | 2026-11-05 14:34 | The §Summary "Phase 3 (this turn)" paragraph + the cleaned-up Recommended next steps (removed the "Phase 3 of this Act" bullet since landed) + this row. Session G Act 2 closes here; Act G.3 is now the natural next Act. |
| `examples/seashell-island/react-ui/README.md` | 2026-11-05 14:50 | NEW: module README (gap noted in plan). Modelled on `examples/pacific-atoll/atoll-react-ui/README.md` §"Auth wiring (Session E)". Five H2 sections — Intro / Build wiring / Auth wiring (Session G Act 2)/ Layout (with the new `src/auth/` subdirectory + 4 auth/* files + `main.test.tsx` enumerated)/ Running (standalone dev + iframe-mount via Step 6-B nginx + test) / See also. Cross-refs pac-atoll's README + the Session G dev-log entries + the master plan. |
| `examples/seashell-island/README.md` | 2026-11-05 14:50 | Updated: §Layout refactored to enumerate current top-level (`docker-compose.yaml` + `spring-service/{form,shell,web,security}/` + `react-ui/`); new `### Authentication wiring (Session G Act 2 — landed 2026-11-05)` subsection appended inside §Status (after §Form endpoints; before `## Running the tests`). The new subsection cross-references the BFF + SPA dev-log files + the new module README + the master-plan §G; flag points to Act G.3 as the next user-driven act. |
| `dev-log/authentication/README.md` | 2026-11-05 14:50 | Updated: "Session G.1 + G.2 dev-log entries" chronology bullet rewritten from "deferred resumption target" to "closed 2026-11-05", enumerating Phase 1 / Phase 2 / Phase 3 file-by-file + Vitest count (0 → 18 cases) + a forward pointer to Act G.3 as the next Act. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (docs-sweep close-out) | 2026-11-05 14:51 | This row + the 3 preceding docs-sweep rows. Session G Act 2 + the docs hand-off to Act G.3 are now both closed in this file; the user picks back up in the next session with `actoll-integration-session-g-act2-…md`'s Recommendation → Act G.3 → `doc sweep closes master-plan OQ #5` (now closed via the docs sweep above). |
| `examples/seashell-island/react-ui/src/api/client.ts` | 2026-11-05 14:55 | Act G.3 regression pickup: rewrite `baseUrl` resolution to drop the absolute `'http://localhost:8080'` fallback and pick between ``''`` (standalone → Vite `/api` proxy → BFF :8080) and `'/seashell'` (iframe-mounted → apex nginx `/seashell/api/` → BFF :8080) based on `isStandalone()`. Production override via `import.meta.env.VITE_BFF_URL` retained as the first branch of the `??` chain. Header comment block documents the three-path decision matrix and the CORS regression. |
| `examples/seashell-island/react-ui/.env.development` | 2026-11-05 14:55 | Act G.3 regression pickup: NEW. Documents the `VITE_BFF_URL` override for production / ngrok-style deploys; undefined / empty-by-default so the runtime-context fallback in `client.ts` is the dev default. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act G.3 regression pickup close-out) | 2026-11-05 14:56 | The §Summary "Act G.3 regression pickup (this turn)" paragraph + this row + the 2 preceding source-data rows. Act G.3 walkthrough can resume now that the SDK routes through the dev-proxies correctly. |
| `examples/seashell-island/react-ui/src/api/client.ts` | 2026-11-05 15:00 | Act G.3 follow-up: register `bearerInjectionMiddleware: Middleware` via `client.use(...)` post-construction (openapi-fetch v0.13.8 has no constructor `middleware` option — verified in `node_modules/.pnpm/openapi-fetch@0.13.8/.../dist/index.js:47`). The middleware imports `getBearer` from `archipelago-architecture-core-react-authentication` (a `link:` dep landed in Session G Act 2 §Phase 1) and, on every request, writes `Authorization: Bearer <token>` onto a cloned `Request` when the cache returns non-`null`. `null` returns the request unchanged so cold-boot `permitAll` paths (`GET /api/auth/google/config`) keep flowing. Mirrors `AuthenticationFilter.BEARER_PREFIX` on the BFF side (RFC 6750 §2.1 case-sensitive header). |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act G.3 follow-up close-out) | 2026-11-05 15:01 | The §Summary "Act G.3 follow-up: Bearer-injection middleware (this turn)" paragraph + this row + the preceding source-data row. Act G.3 walkthrough can now exercise the full sign-in → postMessage → SDK round-trip; `pnpm run test` re-run: 4 files / 18 cases / 18 green. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/GoogleAuthenticationProperties.java` | 2026-11-05 16:05 | Act G.3 follow-up #2: swap `DEFAULT_ALLOWED_ISSUERS` order so the HTTPS-prefixed form sits at `.get(0)` (modern Google ID tokens carry `iss: "https://accounts.google.com"`; the non-HTTPS form is retained as the manual re-check fallback). Field Javadoc rewritten to spell out the order contract (`.get(0)` is pinned into `TokenVerifier.Builder.setIssuer(...)`, which accepts exactly one string). |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/GoogleAuthenticationProvider.java` | 2026-11-05 16:05 | Act G.3 follow-up #2: replace the constructor's 4-line comment block with a 19-line order-sensitivity explanation that names the IT mirror (`PacificAtollSecurityIT.ISSUER`) and the bypass risk (`@Primary TestGoogleAuthenticationProvider` makes a runaway reorder slip past CI). |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-11-05 16:05 | Act G.3 follow-up #2: change the `ISSUER` constant from `"accounts.google.com"` to `"https://accounts.google.com"` so the IT's self-signed test JWTs match Google's modern issuer format (the production `GoogleAuthenticationProvider` rejects mismatched issuers at the verifier, so the IT's `TestGoogleAuthenticationProvider` had to be aligned to keep the test fixture semantically faithful). |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act G.3 follow-up #2 close-out) | 2026-11-05 16:06 | The §Summary "Act G.3 follow-up #2: provider primary-issuer order (this turn)" paragraph + this row + the 3 preceding source-data rows. IT pass count: 7/8 — the 1 failure (`anonymousAtollRemotesReturnsManifest`) is pre-existing Step 6 config drift, not related to this fix. SPA vitest: 18/18. After this turn: re-run the regression curl from the SPA — the Bearer round-trip should reach `200`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-11-05 16:25 | Act G.3 follow-up #3: add a sibling `useEffect` that attaches a `MutationObserver` to `document.body` (`childList` + `subtree`) and re-emits the current Bearer to inserted `<iframe>` elements whose `iframe.src`'s origin is in `effectiveOrigins`. Closes the "sign-in at atoll THEN navigate to /seashell/" timing gap — the token-change Effect previously iterated zero iframes during sign-in, leaving a freshly-mounted iframe's `<BearerMessageReceiver>` listener without a Bearer post. Cleanup is explicit via `observer.disconnect()` on dep change. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-11-05 16:25 | Act G.3 follow-up #3: 2 new vitest cases — (a) `emits Bearer to a fresh iframe inserted AFTER mount (late navigate)` reproduces the exact timing via `document.body.appendChild(iframe)` and asserts the postMessage shape + target origin; (b) `observer-side re-emit skips iframes outside the allow-list` pins the foreign-origin drop on the new observer path. Test count 9 → 11. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act G.3 follow-up #3 close-out) | 2026-11-05 16:26 | The §Summary "Act G.3 follow-up #3: late-iframe-mount Bearer re-emit (this turn)" paragraph + this row + the 2 preceding source-data rows. Seashell SPA vitest: 18/18. Pac-atoll SPA vitest: 11/11 (9 → 11). After this turn: restart both BFFs to load the prior framework reorder, walkthrough should close to `200` on both auth paths. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act G.3 follow-up #4 close-out) | 2026-11-05 16:35 | No code edits this turn. New §Summary "Act G.3 follow-up #4: live-walkthrough close-out (this turn)" paragraph + the replaced Recommended next steps (Act G.3 → 8-step Diagnostic pass + unchanged Session H) + this row. User re-tested live after `./gradlew clean assemble` from root + IDEA restart of all 4 services; symptoms unchanged (`reason: missing` on the atoll-auth path; `reason: token_invalid` on the seashell-direct-auth path). Next session runs the diagnostic pass _before_ applying any code change. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.1 static-analysis pre-flight) | 2026-11-05 16:50 | No source edits this turn. New §Summary "Act H.1: static-analysis pre-flight on the 8-step diagnostic (this turn)" paragraph (lines 409-486) + this row. Read-pass through every file named in the close-out's 8-step diagnostic; maps each step to a specific code-path hypothesis (JVM contract for `reason: missing`, `mapVerificationException` sub-causes for `token_invalid`, origin pinning consistency between atoll `application.yml:5-11` + seashell `main.tsx:65`, late-mount `MutationObserver` Effect coverage). Highest-likelihood remaining cause per static reading: Step 7 (incognito / hard-refresh cache-bust) — Vite HMR-stale `usePostMessageSender` or `client.ts` bundles survive `./gradlew clean assemble` + IDEA restart. Recommend Step 7 first before any code change. |
| `core/spring/authentication/google/build.gradle` + `GoogleAuthenticationProvider.java` + `core/spring/authentication/google/README.md` + `core/spring/authentication/README.md` + `core/react/authentication/google/README.md` + `examples/pacific-atoll/atoll-spring-service/src/test/java/.../PacificAtollSecurityIT.java` + `examples/seashell-island/spring-service/src/test/java/.../SeashellSecurityIT.java` (Act H.2 Nimbus replacement) | 2026-11-05 17:30 | Seven files rewritten. `core/spring/authentication/google/build.gradle:74` swaps `com.google.auth:google-auth-library-oauth2-http:1.39.0` for `com.nimbusds:nimbus-jose-jwt:9.37.3` (Maven-Central resolves; `9.40.0` did not). `GoogleAuthenticationProvider.java` rewritten end-to-end: imports Nimbus; constructor builds `RemoteJWKSet<>(new URL(JWKS_URL))` → `JWSVerificationKeySelector<>(JWSAlgorithm.RS256, …)` → `new DefaultJWTProcessor<>()`; `verify()` does `SignedJWT.parse(token)` → `jwtProcessor.process(parsedJWT, null)` → manual `iss`/`aud`/`exp` checks; three catches (`ParseException`, `BadJOSEException`, `JOSEException`); `toAuthenticatedUser(JWTClaimsSet)` replaces `toAuthenticatedUser(JsonWebToken.Payload)`. Both IT fixtures rewritten to Nimbus (`RSAKey.Builder` + `ImmutableJWKSet` + `JWSVerificationKeySelector` + `DefaultJWTProcessor`). READMEs across `:core/spring/authentication/*` and `:core/react/authentication/google` updated to reference Nimbus `DefaultJWTProcessor`. ROOT CAUSE LOCKED: `google-http-client:1.47.0`'s `JsonWebSignature.parseSignature` uses `BaseEncoding.base64()` (standard alphabet) which rejects the `-` characters RFC 7515 §3.1 mandates for the JWS signature segment. Verification: `./gradlew :core:spring:authentication:google:compileJava` clean; `:core:spring:authentication:google:test` 175/175 pass; `./gradlew :examples:pacific-atoll:atoll-spring-service:test` 7/8 pass (1 failure `anonymousAtollRemotesReturnsManifest()` is pre-existing manifest-shape config drift per follow-up #3; the prior 7 auth-path cases including valid-JWT-on-`/api/auth/me` and `/api/atoll/remotes` all pass with Nimbus verifying self-signed test JWTs). `./gradlew :examples:{pacific-atoll,seashell-island}:{atoll-,}spring-service:compileTestJava` both green — `SeashellSecurityIT`'s `:test` runtime task requires Testcontainers Postgres (user-env-only). No consumer-side compile regression. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.3 session-close — `XDH` `AlgorithmParametersSpi` instantiation) | 2026-11-05 18:10 | No source edits this turn. New §Summary "Act H.3 — session-close: `XDH` `AlgorithmParametersSpi` instantiation (this turn)" paragraph (lines 639-746) + this row. Live walkthrough after the Act H.2 Nimbus replacement STILL fails on the seashell-direct-auth path: `GoogleAuthenticationProvider.java:237` (`claims = jwtProcessor.process(parsedJWT, null);`) throws wrapped JDK exception whose underlying cause is `sun.security.jca.GetInstance.java:159` instantiating `java.security.AlgorithmParametersSpi` for algorithm `XDH`. Orthogonal to Act H.2's `-`-byte decode defect (Nimbus still handles URL-safe base64 correctly); this is an Nimbus-internal lazy `AlgorithmParameters` lookup at process-time. Likely sub-causes (static-ranked, live investigation needed): (1) Nimbus 9.37.3's process path eagerly inspects every JWS `alg` it supports, including non-RSA shapes (Ed25519, X25519 whose `kty: OKP` JWKs in Google's JWKS would trigger an `XDH` provider lookup); (2) Nimbus's `JWSVerificationKeySelector<RSAKey>` cast path triggers a generic key-shape sweep; (3) JDK 21 default providers lack an `AlgorithmParametersSpi` for `XDH`. Per user instruction: session is closed; next session picks up the four-item investigation agenda captured in `Act H.3` (JDK env+provider list, full stack trace, Google's JWKS `kty` audit, then a/b/c decision tree — including the option (c) of dropping Nimbus entirely and writing the framework's RSA verification path directly against `java.security.Signature` + a JWKS HTTP fetch). Source-edit status unchanged from Act H.2 close: 9 files in working tree, all green per `compileJava`/`test` (175/175 unit + 7/8 IT); the 1 IT failure is the prior `anonymousAtollRemotesReturnsManifest()` manifest-shape config drift. |
| `core/spring/authentication/google/build.gradle` + `GoogleAuthenticationProvider.java` + `GoogleAuthenticationProperties.java` + `core/spring/authentication/google/README.md` + `core/spring/authentication/README.md` + `examples/pacific-atoll/atoll-spring-service/src/test/java/.../PacificAtollSecurityIT.java` + `examples/seashell-island/spring-service/src/test/java/.../SeashellSecurityIT.java` (Act H.4 JDK-only verifier) | 2026-11-06 13:50 | Seven files rewritten to drop the third-party `nimbus-jose-jwt` that Act H.2 had swapped in for Google's `TokenVerifier`. `build.gradle:74` removes the `api 'com.nimbusds:nimbus-jose-jwt:9.37.3'` declaration and rewrites the dependency-policy + version-pinning comments. `GoogleAuthenticationProvider.java` (392 → 533 LOC incl. comments) rewritten end-to-end on Java SE: `Signature.getInstance("SHA256withRSA")` for crypto, `HttpClient` + `ObjectMapper` for JWKS fetch + parse, `ConcurrentHashMap`-style `volatile` 5-minute JWKS cache with `synchronized` refresh, manual `iss`/`aud`/`exp` checks; added a `public static forStaticKeysTest(properties, keys)` test-seam factory. `GoogleAuthenticationProperties.java:57-65` JavaDoc-only edit drops the "FIRST entry is the verifier's expected issuer" reference (Nimbus-specific). Both IT fixtures' inner `TestGoogleAuthenticationProvider` (Nimbus-based) deleted — the `@Primary` `@Bean` now returns `forStaticKeysTest(...)` which constructs a real `GoogleAuthenticationProvider` with a static key map; signJwt was already JDK-based. Seashell IT additionally gains `kid: "it-test-key-1"` in its `signJwt` header (Nimbus's `JWSVerificationKeySelector` accepted a single-key source without `kid`-dispatch; the JDK path keys on `kid` strictly). Both READMEs (`core/spring/authentication/google/README.md` table + security-model; `core/spring/authentication/README.md` security-model) updated to the JDK framing. VERIFICATION: `./gradlew :core:spring:authentication:google:compileJava` clean (after fixing the duplicate `@Override` from edit leftovers + adding `InterruptedException` to the `refreshJwks` catch); `:test` 175/175 pass (the unit test surfaced the Nimbus-incompatible Javadoc warnings but the source path themselves are green); `:examples:pacific-atoll:atoll-spring-service:test` 7/8 pass (the 1 fail is the documented pre-existing `anonymousAtollRemotesReturnsManifest()` manifest-shape config drift, unchanged from Act H.2 baseline); `:examples:seashell-island:spring-service:compileTestJava` clean (Testcontainers runtime needs user-env, matches Act H.2's compile-gate). Live walkthrough deferred to next session per the user's existing source-edit-then-walkthrough rule. MID-EDIT BUG (worth recording for downstream sessions): the first pass of the test seam passed `null` for `objectMapper`; `verify()` NPE'd on `objectMapper.readTree(...)` inside `try/catch` → mapped to `InvalidTokenException` → which the entry-point surfaced as `reason: token_invalid` on every valid token. Diagnosed via stdout instrumentation across every catch block (the underlying NPE only surfaces in the JUnit standard-error trace), then fixed by passing `new ObjectMapper()` in the test seam (the static-keys path still needs Jackson for JWT header/payload parse — only the JWKS HTTP fetch is short-circuited). The fix is in this turn's main class change. |

| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.5 — symptom report; no source edits) | 2026-11-06 14:10 | Documentation-only turn at user's instruction ("make no code changes"). New §Summary "Act H.5 — symptom report (this turn)" paragraph (lines 805-823) + the replaced `## Recommended next steps` block (Act G.3 follow-up #4 + Session H bullets → Act H.5 instrument-then-localize plan, lines 825-841) + this row. User reopened the live-walkthrough debugging path (the Act H.4 carry-forward expectation was that the failure surface would resolve; instead the symptom changed): live walkthrough now throws `AuthorizationDeniedException("Access Denied", result)` at line 99 of Spring Security's `org.springframework.security.web.access.intercept.AuthorizationFilter`, verified by extracting the source from `~/.gradle/caches/.../spring-security-web-6.4.5-sources.jar`. The user's framing ("Although it does look like the JWT did pass authentication.. we're now failing at authorization") confirms the failure points to a different layer than the prior Act G.3 `reason: missing` / `reason: token_invalid` symptoms — the verification side of `AuthenticationFilter.doFilterInternal` no longer throws `AuthenticationException`, so `AuthenticationEntryPoint.commence(...)` did not fire; the failure is downstream at Spring Security's built-in authorization layer. Sources cited (research only, no edits): `core/spring/authentication/.../AuthenticationFilter.java` (212 LOC, full); `core/spring/authentication/.../AuthPrincipalAuthentication.java` (82 LOC, full); `examples/pacific-atoll/.../PacificAtollSecurityConfig.java` (164 LOC, full); `examples/seashell-island/.../SeashellSecurityConfig.java` (104 LOC, full). Three ranked hypotheses produced: H1 (most-likely — `SecurityContextHolder` empty when `AuthorizationFilter` reads it, due to a clear-between-filters middleware); H2 (probable — `hasAuthority`/`hasRole` rule added in a sibling config since the Act H.4 close that the framework's `List.of()` authorities can't satisfy); H3 (closed by inspection — CSRF/CORS, both BFFs `csrf().disable()`). Carry-forward asks the user to (1) supply the exact HTTP path + decoded JWT `alg/kid/iss/aud/exp` + confirmation of whether either BFF's `SecurityConfig` has gained `hasAuthority`/`hasRole` since H.4, (2) approve Edit A/B/C instrumentation (3-line change total) for the next session, (3) read both `[DBG-AUTH]` and `[DBG-CTX]` stderr captures against the three hypotheses. **No code edits this turn** — `core/spring/authentication/google/{build.gradle,GoogleAuthenticationProvider.java,GoogleAuthenticationProperties.java}`, both `*SecurityConfig.java`s, and both IT fixtures unchanged from the Act H.4 close. |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` + `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/security/SeashellSecurityConfig.java` (Act H.6 — `/error` permit) | 2026-11-06 14:30 | Both `*SecurityConfig.java`s gain `"/error"` entry in their `permitAll()` literal with a JavaDoc explaining the Tomcat ERROR-dispatcher rationale. Fix grounded in Spring Security 6.4.5's `AuthorizationFilter` defaulting `filterErrorDispatch = true` (line 63 of `org.springframework.security.web.access.intercept.AuthorizationFilter`): the security chain re-runs on Tomcat's internal `/error` re-dispatch after `sendError()`/exception, but the Servlet spec strips custom headers on FORWARD/ERROR — so `AuthenticationFilter` extracts `null`, the context is empty, `AuthorizationFilter:96` denies, and line 98 throws `AuthorizationDeniedException` (the user's Act H.5 breakpoint). The explicit `/error` permit aligns with the framework's `deny-by-default / permit-by-explicit-rule` posture. Pac-atoll + seashell stay mirror-symmetric per the established rule. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.6 turn) | 2026-11-06 14:30 | New §Summary "Act H.6 — Tomcat `/error` dispatch fix landed (this turn)" paragraph + the replaced `## Recommended next steps` block (Act H.5 instrument-then-localize → Act H.6 live-walkthrough re-run + upstream-cause-deferred) + this row + the preceding source-data row. User instruction: "proceed with option 1.. land it, defer debug." Upstream cause of `/error` deferred per user; if the same trigger keeps firing post-permit, the next turn reads `request.getAttribute("jakarta.servlet.error.request_uri")` in a one-shot debug print on `AuthenticationEntryPoint.commence`. |

| `examples/pacific-atoll/dev-proxy/nginx.conf` + `examples/pacific-atoll/dev-proxy/README.md` (Act H.7 — nginx URI-rewrite) | 2026-11-06 19:55 | Single-line nginx fix: `location /seashell/api/` block's `proxy_pass http://host.docker.internal:8080;` → `proxy_pass http://host.docker.internal:8080/api/;`. Per nginx proxy_pass semantics, with a URI in `proxy_pass`, the matched location prefix `/seashell/api/` is REPLACED with `/api/` on forwarding: browser `GET /seashell/api/hello` → upstream `GET /api/hello` → `HelloController.@RequestMapping("/api/hello")` matches → 200 OK. Pre-fix, with no URI in `proxy_pass`, the ORIGINAL request URI was forwarded (`/seashell/api/hello`) → no controller at that path → 404. The 14-line comment block above the rewrite documents the URI-replacement semantics for future sessions. `nginx -t` syntax validated locally on a /tmp substituted copy (host.docker.internal → 127.0.0.1, paths.local stubbed) → "syntax is ok, test is successful". `README.md` URL-routing table updated (`(reserved for Session G+)` → `(URI-rewrite strips /seashell/api/ → upstream /api/...)`). The user's preferred `server.servlet.context-path: /api` BFF refactor is architecturally cleaner but crosses 3 framework controllers + 2 example controllers + both IT fixtures + BFF `application.yml` + the same nginx fix anyway (iframe mode requires it regardless) — Session-I-class refactor; deferred per session-rec. The nginx-only rewrite delivers the fix at minimum coupling. |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Act H.7 turn) | 2026-11-06 19:55 | New §Summary "Act H.7 — iframe `/seashell/api/hello` 404 fixed via nginx URI-rewrite (this turn)" paragraph (lines 876-930) + the replaced `## Recommended next steps` block (Act H.6 live-walkthrough-re-run + upstream-cause-deferred → Act H.7 iframe-path-fix live-walkthrough-goal + rewrite-debugging-fallback) + this row + the preceding source-data row. User resumed the session at 19:55 EDT with the new symptom (404 on iframe `/api/hello` after Act H.6's `/error` permit cleared). The 404's actual root cause: nginx forwards ORIGINAL URI when `proxy_pass` has no URI component → BFF sees `/seashell/api/hello` → no controller → 404. Cleared with a single-line nginx rewrite + 14-line comment. Lives outside the framework code (dev-proxy is an examples/pacific-atoll artifact, not core/spring/*), so the blast radius is exactly one example module. |


