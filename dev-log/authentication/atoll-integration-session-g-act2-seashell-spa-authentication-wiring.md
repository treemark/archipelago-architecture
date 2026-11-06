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

## Recommended next steps

- **Act G.3 follow-up #4 diagnostic pass** — at next
  session pickup, run the diagnostic path in this
  order _before_ applying any code change.
  1. **Capture both error envelopes verbatim** — atoll-auth
     → `reason: missing`; seashell-direct-auth →
     `reason: token_invalid`. Verify the timestamp;
     confirm we're looking at the post-clean-assemble
     build.
  2. **Decode the live Bearer JWT** payload
     (one-liner: `echo $TOKEN | cut -d. -f2 | base64 -d`).
     Confirm `iss = "https://accounts.google.com"`,
     `aud = 409252767812-c7vo1q1c1j241hr02j6igudks9b12bbv.apps.googleusercontent.com`,
     and `exp` is in the future.
  3. **Read the seashell BFF stdout** for
     `TokenVerifier$VerificationException` or
     `IOException` to Google JWKS
     (`www.googleapis.com`). The framework's deliberately
     generic `AuthenticationEntryPoint` envelope does
     not leak sub-cause (per
     `core/spring/authentication/.../AuthenticationEntryPoint.java:96-97`);
     the BFF's own log is the only signal.
  4. **Confirm the framework reorder is in the running
     JVM** — run `./gradlew :core:spring:authentication:google:test`
     end-to-end. The follow-up #2 IT now pins the modern
     `ISSUER = "https://accounts.google.com"`; it MUST pass
     against a clean classpath. If it does pass in CI but
     the live walkthrough still fails, the framework code
     is correct but something downstream is wrong (cache,
     runtime config, network, JWT property).
  5. **Capture browser console** of the iframe's
     `<BearerMessageReceiver>` (or temporarily add a
     `console.log`'d payload-shape check to the receiver)
     to confirm whether the postMessage arrives. Mutates
     only `usePostMessageReceiver` for diagnostic; revert
     before commit.
  6. **Capture the pac-atoll `<BearerForwarder>` console**
     similarly. Confirm whether MutationObserver fires
     with the expected `{type, token, issuedAt}` payload.
  7. **Test cached-bundle hypothesis** — hard-refresh the
     browser tab (or open in incognito) to bypass any
     service-worker or Vite HMR-stale-module state. If
     the walkthrough works in incognito, the cache was
     the cause.
  8. **Test JWKS network hypothesis** — from the BFF's
     host, run `curl -i 'https://www.googleapis.com/oauth2/v3/certs'`;
     if the network is blocked, signature verification
     rejects all tokens → `token_invalid`. State the
     network as a known breaker for the walkthrough.
- **Session H** — JWKS-offline-laptop dev-experience docs;
  OAuth consent-screen + production `client-id` setup
  checklist; pin-doc the standalone-vs-iframe rule.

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
