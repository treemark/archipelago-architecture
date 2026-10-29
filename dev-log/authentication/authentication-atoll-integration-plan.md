# Authentication → Atoll integration — Session 3 (plan)

## Summary

Session 3 of the framework's authentication work. Sessions 
1 (foundation) and 2 (pagination-example integration, plan-only) 
are written; Session 1's libs `:core:spring:authentication` + 
`:core:spring:authentication:google` are built, test-green 
in isolation, and not yet wired into any consumer. Session 2's 
plan was authored before pacific-atoll was runnable, so it 
targeted `examples/seashell-island`. With pacific-atoll 
routing/shell now landed (Sessions I → O, culminating 
2026-10-19), this Session-3 plan re-scopes the integration 
under the framework's horizontal-vs-vertical rule (per 
`documentation/architecture/fundamentals.md` Glossary 
`Horizontal concern` and §`Consumer-isolation principle`).

Decisions:

- **Pacific-atoll first.** The Glossary names 
  `AuthProvider`-wraps-the-mount-boundary as an atoll-shape 
  horizontal concern; it is an atoll-side contract, not an 
  island-side one. Seashell passes second as a near-clone 
  (consumer config + `SecurityFilterChain` + a single React 
  mount-point wiring).
- **Two-tier React auth libs in `core/`.** New 
  `:core:react:authentication` (provider-agnostic: 
  `<AuthProvider>` + `<Slot/>` + `useAuth` + `useBearerToken`) 
  + `:core:react:authentication:google` (Google Identity 
  Services impl). Mirror of the JVM tier's `:authentication` 
  + `:google` split.
- **`MeController` lifted into `:core:spring:authentication`.** 
  Auto-configged `GET /api/auth/me` endpoint. Both pac-atoll 
  and seashell consume the same controller.
- **Bearer-across-iframe protocol.** Atoll SPA owns sign-in. 
  The ID token reaches framed islands via `window.postMessage` 
  with an origin allow-list. Each island BFF validates the 
  Bearer independently (no inter-island network hop, 
  operational independence preserved per §`Modularity over 
  monolithic`).
- **Constraint grounding.** `grep -r 'examples/' core/<auth>/` 
  returns zero (consumer-isolation principle, 
  `fundamentals.md` line 91–122).

## Why pacific-atoll first

Session 2's authoring rationale for picking seashell first 
was that pacific-atoll was commented out in `settings.gradle`. 
The 2026-10-19 pac-atoll restructure changes that:

1. **Pac-atoll is real, building, runnable.** The 
   `pacific-atoll-session-O-documentation-cleanup.md` sweep 
   was markdown-only; pac-atoll wiring landed in earlier 
   Sessions (I → N). `examples/pacific-atoll/atoll-spring-service/` 
   runs with `PacificAtollExampleApplication.java` and 
   consumes `:core:spring:atoll`. The SPA mounts chrome 
   (`BrowserRouter` + `ShellFrame` + `RouteRegistry` + 
   `<AtollIslandsRouter>`).
2. **Glossary alignment.** `fundamentals.md` line 771 names 
   `AuthProvider`-wraps-the-mount-boundary as a horizontal 
   concern — that contract belongs at the pac-atoll shell, 
   not in seashell.
3. **Seashell nested in pac-atoll.** Once pac-atoll is 
   auth'd, seashell (nested via `<iframe src={baseUrl}>`) 
   consumes the Bearer via the documented postMessage 
   protocol documented in `examples/seashell-island/README.md` 
   §"Hosted by pacific-atoll".
4. **Concrete duplication collapses.** After this session 
   lands, neither example carries a copy of `AuthProvider.tsx`, 
   `useBearerToken`, `MeController`, or the Bearer-across-iframe 
   protocol — only `SecurityFilterChain` (route shape), 
   `application.yml` (`archipelago.security.google.client-id`), 
   and example-specific chrome positioning of the horizontal 
   `<GoogleSignInButton>`.

## Module-shape decisions

### New: `core/react/authentication/` (provider-agnostic SPA auth lib)

Mirror of the JVM `:authentication` aggregator at the React tier.

- `settings.gradle`: add `include 'core:react:authentication'`.
- `build.gradle`: `id 'archipelago.react-lib'`. TypeScript.
- `package.json`: `archipelago-architecture-core-react-authentication`. 
  **No Google deps; no IdP choice** (consumer-isolation 
  principle).
- `src/types.ts`: `AuthTokenProvider` SPI (concrete providers 
  implement `signIn()` / `signOut()` / `getBearer()` / 
  `subscribe(cb)`); `AuthenticatedUser` JSON mirror of the 
  JVM record; `BearerContext` typedef.
- `src/AuthContext.ts`: module-level Bearer cache + 
  subscriber set. SDK-agnostic. The Google sibling writes 
  through it; the island SPA's `api/client.ts` reads from 
  it for Bearer-injection middleware.
- `src/AuthProvider.tsx`: wraps `AuthContext.Provider` with 
  an injected `AuthTokenProvider` instance. The atoll SPA 
  instantiates the Google concrete and passes it down.
- `src/Slot.tsx`: render-prop / children wrapper exposing 
  authenticated / unauthenticated states.
- `src/useAuth.ts`, `src/useBearerToken.ts`: hooks.
- `src/MePanel.tsx`: optional horizontal chrome (`<div>Signed 
  in as xxx@example.com — sign out</div>`); consumer-stylable 
  via `className`.
- `test/`: Slot / AuthContext boundary tests, token-flow 
  tests, clear-on-signOut tests.
- `README.md`: documents the contract; cross-references the 
  JVM-tier lib and the Google sibling.

### New: `core/react/authentication/google/` (Google impl)

Mirror of the JVM `:authentication:google` at the React tier.

- `settings.gradle`: add `include 'core:react:authentication:google'`.
- `build.gradle`: `id 'archipelago.react-lib'`; depends on 
  `:core:react:authentication` via `link:` (mirrors 
  `examples/seashell-island/react-ui/package.json`'s 
  existing `link:` pattern).
- `package.json`: imports `@react-oauth/google@<version>` 
  pinned at this *single* site (single chokepoint for SDK 
  upgrades per `core/react/pagination/README.md`'s version 
  policy precedent).
- `src/GoogleAuthTokenProvider.tsx`: implements 
  `AuthTokenProvider` using `@react-oauth/google`'s 
  `GoogleOAuthProvider` + `useGoogleLogin`; stores the 
  cached ID token in `AuthContext`.
- `src/GoogleSignInButton.tsx`: `<button>` with the standard 
  GIS styling.
- `test/`: SPI compliance tests.

### Updated: `core:spring:authentication` learns MeController

- `security/MeController`: auto-configged `@RestController` 
  exposing `GET /api/auth/me`. Reads `Authentication
  .getPrincipal()` (the framework's `AuthenticatedUser`); 
  returns a typed DTO. Mirrors `core:spring:atoll`'s 
  `AtollRemotesController` precedent (see 
  `core/spring/atoll/README.md`).
- `security/MeResponse`: DTO whose JSON shape mirrors 
  `AuthenticatedUser` for cross-tier JSON consumption.
- `META-INF/spring/...AutoConfiguration.imports`: append 
  `…MeAutoConfiguration` so consumers get `/api/auth/me` 
  by adding `:core:spring:authentication`.
- `README.md`: documents `GET /api/auth/me`.

### No code change this session: `core:spring:atoll`

`/api/atoll/remotes` stays as-is but auth-gated by 
consumer-side `SecurityFilterChain`. The framework's 
`AuthenticationFilter` runs once per consumer.

## Fork decisions carried over

- **Fork 1 (order): (b) pacific-atoll first.**
- **Fork 2 (iframe Bearer): (i) atoll-signs-in-only.** Atoll 
  SPA owns the Google Identity Services flow; the ID token 
  reaches framed islands via `window.postMessage` with an 
  origin allow-list; each island BFF validates the Bearer 
  independently. Preserves operational independence (no 
  inter-island network call from atoll BFF to island BFF, 
  per §`Modularity over monolithic`).
- **Fork 3 (RBAC): out of scope.** Empty authority collection 
  today (Foundation Session 1 §"Recommended next steps"). 
  Future `:core:spring:authentication:rbac` module owns 
  roles / tenancy.
- **Fork 4 (provider at React tier): two-tier libs.** 
  `:core:react:authentication` (provider-agnostic) + 
  `:core:react:authentication:google` (Google impl). Mirror 
  of the existing JVM-tier `:authentication` + `:google` 
  split established in Session 1 (see 
  `core/spring/authentication/README.md` + 
  `core/spring/authentication/google/README.md`).

## Planned sub-sessions (act-mode breakouts)

Eight act-mode sub-sessions (A–H). Each produces its own 
dev-log entry under `dev-log/authentication/` cross-referenced 
from this plan's Change log on land.

### A — `:core:react:authentication` scaffold

Scope: `core/react/authentication/` (new directory). Module 
wiring (`settings.gradle`); `archipelago.react-lib` build 
gradle; package.json + tsconfig; AuthContext, AuthProvider, 
Slot, useAuth, useBearerToken, MePanel, types; tests + README. 
No provider deps. Acceptance: `grep -r 'examples/' 
core/react/authentication/` returns zero.

### B — `:core:react:authentication:google` sibling

Scope: `core/react/authentication/google/`. Module wiring; 
build dep on `:core:react:authentication`; 
`@react-oauth/google@<version>` pin at this single site; 
GoogleAuthTokenProvider, GoogleSignInButton; SPI tests.

### C — `:core:spring:authentication` learns MeController

Scope: `core:spring:authentication/`. New `security/MeController` 
exposing `GET /api/auth/me`; `MeResponse` DTO; register 
MeAutoConfiguration in `META-INF/spring/...imports`; 
unit-test the DTO mapping; update README to document 
`/api/auth/me`. This closes the placeholders that the 
(now-superseded) Session 2 plan implied for the example's 
`security/MeController`.

### D — Pac-atoll BFF: dep + SecurityFilterChain + IT

Scope: `examples/pacific-atoll/atoll-spring-service/`.
- `build.gradle`: add 
  `implementation project(':core:spring:authentication:google')`.
- New `security/PacificAtollSecurityConfig.java`: 
  `csrf().disable()`; `sessionManagement(STATELESS)`; 
  `addFilterBefore(authenticationFilter, 
  UsernamePasswordAuthenticationFilter.class)`; 
  `authorizeHttpRequests` whitelists `/actuator/health`, 
  `/v3/api-docs/**`, swagger; `/api/atoll/remotes` + 
  `/api/auth/**` + everything else authenticated.
- `application.yml`: 
  `archipelago.security.google.client-id` + `allowed-issuers` 
  (defaults).
- New `PacificAtollSecurityIT.java`: 200 on a self-signed 
  test ID token (with mock JWKS) end-to-end; 401 on 
  malformed-bearer; 401 on missing-bearer; 401 on 
  expired-token. Mirrors the existing Testcontainers IT 
  pattern in `examples/seashell-island/spring-service/`.

### E — Pac-atoll SPA consumes AuthProvider

Scope: `examples/pacific-atoll/atoll-react-ui/`.
- `package.json`: add `link:` dep on 
  `:core:react:authentication:google` (transitively pulls 
  `:core:react:authentication`). Pattern mirrors the 
  existing `archipelago-architecture-core-react-atoll` 
  dep in `examples/seashell-island/react-ui/package.json`.
- `src/main.tsx`: wrap mount in 
  `<AuthProvider provider={new GoogleAuthTokenProvider
  (clientId)}><ShellFrame /><RouteRegistry />…</AuthProvider>`. 
  `<AtollMenu />` consumes `MePanel` from 
  `:core:react:authentication`.
- New `shell/usePostMessageSender.ts`: atoll-side half of 
  the Bearer-across-iframe protocol; emits Bearer to 
  `<iframe name=…>` children on mount and on auth-state 
  changes.
- Manual verification: sign in with a real Google account 
  via `@react-oauth/google`; see the user's email in the 
  atoll menu chrome; refresh page; token cached; Bearer 
  retried on expiry.

### F — Bearer-across-iframe protocol

Scope: formalize the mount-boundary contract. New doc at 
`documentation/architecture/auth-bearer-across-iframe.md` 
documenting the protocol in tandem with a stub receiver 
implementation.

- Origin allow-list: atoll SPA emits Bearer only to origins 
  listed in `archipelago.security.atoll.bearer-allowed-
  origins` (config). Each island SPA's URL registered at 
  the pac-atoll application.yml level (mirrors the 
  `atoll.islands[*].base-url` mechanism).
- Message shape: 
  `{ type: 'archipelago:auth:bearer', token: '<jwt>', 
  issuedAt: <epoch> }`.
- Receiver contract: each island SPA reads the message 
  once at mount, stores in its `AuthContext`, refreshes 
  on subsequent messages, clears on signOut.

The session's act-mode work is to formalize the protocol 
in code with a stub receiver. Full integration is gated 
on Session G (the seashell near-clone pass that exercises 
it end-to-end).

### G — Seashell-island near-clone pass

Scope: `examples/seashell-island/spring-service/` + 
`examples/seashell-island/react-ui/`.
- BFF `build.gradle`: add 
  `implementation project(':core:spring:authentication:google')`.
- BFF `application.yml`: `archipelago.security.google
  .client-id`.
- BFF new `security/PaginationSecurityConfig.java`: same 
  shape as Session D's config; route-shape differs 
  (whitelists `/api/pagination/**`, `/api/form/**`, etc.).
- BFF new `SeashellSecurityIT.java`: same test catalogue 
  as Session D's IT.
- SPA `package.json`: add `link:` dep on 
  `:core:react:authentication:google`.
- SPA `src/main.tsx`: wrap mount in `AuthProvider`; when 
  running nested inside pac-atoll (the iframe-mount path 
  per `examples/seashell-island/README.md` §"Hosted by 
  pacific-atoll"), the AuthProvider reads the Bearer from 
  `window.postMessage`; when running standalone (dev), 
  the AuthProvider falls back to a direct Google OAuth 
  flow.
- Verification: stand-alone sign-in works; nested-in-pac-
  atoll sign-in is owned by the atoll shell and seashell 
  passively consumes the Bearer via the documented 
  protocol.

#### Standalone fallback (when not iframe-mounted in pac-atoll)

The Session G "direct Google OAuth flow" item is
intentionally vague as written. The design is **(b2)** —
keep seashell's hand-rolled `useHashRoute`-driven
`<HomePage>` concretion and add a single per-consumer
`<SignInShell>` chrome component, instead of adopting
`:core:react:routing` or rewriting the routing strategy:

- Add `examples/seashell-island/react-ui/src/auth/SignInShell.tsx`
  — a per-consumer chrome component (~30 lines) wrapping the
  `<GoogleSignInButton>` from
  `:core:react:authentication:google`. Per-consumer chrome
  is the framework's "library + concretion" pattern (per
  `dev-log/atoll/pacific-atoll-example.md`).
- Extend `HomePage.tsx`'s `useHashRoute` segment list with a
  `'signin'` value (`HomePage.tsx:96`). When the
  `AuthProvider`'s read of `AuthContext.getBearer()` returns
  `null` AND no `window.postMessage` Bearer is present (the
  standalone-mode detector in
  `examples/seashell-island/react-ui/src/main.tsx`), the
  `<HomePage>` route handler renders `<SignInShell>` instead
  of the panels.
- Successful sign-in clears the hash back to `''` (landing).
  Failed sign-in stays on `'signin'` with the error visible
  in `<SignInShell>`.
- No `:core:react:routing` import in seashell. No
  `react-router-dom` swap. No rewrite of the hash-routing
  concretion. Framework's types-only stance on routing (per
  `core/react/routing/README.md` line 5–9) means the hash
  hook is a valid per-consumer concretion; the
  consumer-isolation principle does not require replacing it.

Why not **(b1)** drop standalone: `examples/seashell-island/README.md`
line 314–316 documents the standalone dev-loop workflow
(`./gradlew :examples:seashell-island:react-ui:pnpmDev` →
`:5173`). Removing it would break an existing documented
top-of-README workflow.

Why not **(b3)** adopt `:core:react:routing`: routing is
per-consumer concretion; the framework does not require a
specific router engine choice. Adopting
`:core:react:routing` would be a routing-engine swap, not
horizontal-concern work, and is out of scope for the auth
session.
7. **Standalone-seashell `<SignInShell>` flows through the existing `useHashRoute`'s segment list, not a new routing lib.** Session G's (b2) design adds `'signin'` to the hash router's known-values list (`examples/seashell-island/react-ui/src/HomePage.tsx:96`). A future consumer-facing change that wants redirect-to-login on a non-`'signin'` segment (i.e. deep-link protection) would require `useHashRoute` to know about return-to URLs — that's a small change to the hook's contract, not a router-engine migration. Flagged for Session H's docs.




### H — Dev-experience docs + JWKS hardening

Scope: both examples' READMEs + a doc on prerequisites + 
JWKS reachability.
- `examples/pacific-atoll/README.md`: "Running with auth" 
  section — Google Cloud project, OAuth consent screen, 
  client-id setup checklist.
- `examples/seashell-island/README.md`: same; updates 
  the existing §"Hosted by pacific-atoll" to document 
  the Bearer-via-postMessage consumer side.
- New `dev-log/authentication/jwks-and-offline-laptops.md`: 
  documents the JWKS fetch over the network and the 
  offline-laptop failure mode; no fix implemented this 
  session (JWKS-cache-at-build-time complexity deferred 
  per Foundation Session 1 §"Future session E").

## Risks and open questions

1. **`window.postMessage` origin allow-list correctness.** 
   Receiver side: any island SPA could postMessage into 
   the atoll SPA if the allow-list is wrong. Session F's 
   protocol doc must land and be reviewed before Session 
   G consumes it.
2. **Same `client-id` for pac-atoll and seashell?** 
   Probably yes in dev (single Google Cloud project per 
   concrete example); production may want per-island 
   OAuth clients — but `GoogleAuthenticationProperties
   .clientId` is single-tenant today. Multi-aud deferred 
   (Foundation Session 1 §"Future session E").
3. **`@react-oauth/google` version churn.** Pin at the 
   single chokepoint (`:core:react:authentication:google
   /package.json`); Session H documents the upgrade path.
4. **Static OpenAPI generation with auth on.** Session 
   D's `archipelago.spring-service-openapi`-emitted task 
   forks a JVM. The auth filter is on the classpath; 
   Springdoc reads `@RestController` signatures and the 
   security chain is invisible to it — needs verification 
   on D's first run. Confirm `/api/auth/me` appears in 
   `build/openapi/openapi.json` on the `auth` tag.
5. **RBAC remains out of scope.** Confirmed.
6. **`core/spring/README.md` bookkeeping.** Write-up 
   already covers `core:spring:jpa`, `core:spring:web`, 
   `core:spring:form`. Add a `core:spring:authentication` 
   + sibling `core:spring:authentication:google` line.

## READMEs scanned

For this plan write (read-only inspection pass before 
the act-mode work):

- `/` (root) — `README.md` (full) + `AGENTS.md` (full, 
  in system context)
- `documentation/architecture/` — `fundamentals.md` 
  (full: §"Framework values", §"Glossary", 
  §"Functional Organization", §"Consumer-isolation 
  principle", §"Vertical features and horizontal 
  features"); `patterns.md` (partial via search hits)
- `dev-log/` — `README.md` (full)
- `dev-log/atoll/` — `README.md` (full)
- `dev-log/authentication/` — `README.md` (full), 
  `authentication-foundation-plan.md` (full), 
  `authentication-pagination-integration-plan.md` (full)
- `core/spring/` — `README.md` (full)
- `core/spring/authentication/` — `README.md` (full)
- `core/spring/authentication/google/` — `README.md` 
  (full)
- `core/spring/atoll/` — `README.md` (full; cross-
  referenced for the auto-config + controller pattern)
- `core/react/atoll/` — `README.md` (full; cross-
  referenced for the atoll-shape horizontal precedent)
- `core/react/routing/` — `README.md` (full; cross-
  referenced for the types-in-core / implementation-
  in-concrete precedent + horizontal-vs-vertical framing)
- `examples/pacific-atoll/` — `README.md` (full)
- `examples/seashell-island/` — `README.md` (full; 
  §"Hosted by pacific-atoll" + §"Hash router stays 
  scoped inside the iframe" confirm the iframe-mount 
  topology)
- `examples/seashell-island/spring-service/` — 
  `build.gradle` (full; no separate README at this 
  module level)

Pre-Session-A reads required: each Session A–H act-mode 
session must re-walk the README hard gate for its touched 
directories (AGENTS.md §1). The `authentication-
pagination-integration-plan.md` Session-2 plan is 
SUPERSEDED by this Session-3 plan but stays in the dev-log 
as historical record; the dev-log chronology entry for 
Session 3 cross-references it.

## Constraints extracted

From `documentation/architecture/fundamentals.md`:

- Horizontal concerns live under `core/<tier>/<pattern>/` 
  (§"Glossary"). New React auth libs land under 
  `core/react/authentication/` and `core/react
  /authentication/google/`, **not** under any `examples/` 
  directory.
- Consumer-isolation principle (line 91–122): `core/` 
  libraries must not reference concrete consumers in 
  `examples/`. The horizontal-vs-vertical rule means 
  `grep -r 'examples/' core/<auth>/` returns zero.
- `Authentication` is the canonical horizontal 
  (§"Vertical features and horizontal features").
- Functional organization: tier at the top (`react-lib`, 
  `spring-lib`), feature at the bottom (`<auth/>`).

From existing auth lib:

- `:core:spring:authentication` is provider-agnostic; 
  `:core:spring:authentication:google` is the first 
  provider sibling. React tier mirrors.
- The `AuthenticationProvider` SPI's `supports(token)` / 
  `verify(token)` shape is the provider seam at the JVM 
  tier. The React tier is `signIn()` / `signOut()` / 
  `getBearer()` / `subscribe()`.

From atoll/island coupling (post atoll Session O):

- `<IslandMount>` (in `:core:react:atoll`, line 215 of 
  `core/react/atoll/README.md`) wraps the iframe. 
  `AuthProvider`-wraps-the-mount is the outer ring 
  (atoll SPA's job); `<IslandMount>` is the inner ring. 
  Both are framework-tier horizontal concerns.

## Recommended next steps

Once this plan lands (after user review), execute 
Sessions A → H sequentially. Each act-mode session 
produces its own dev-log entry under `dev-log/
authentication/`, cross-referenced from this plan's 
Change log on land. Session 1's "Future session 
recommendations" and Session 2's A–E plan are 
superseded by this Session-3 A–H plan (Sessions 1 and 
2 dev-logs stay on disk as historical record).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 13:30 | New: Session 3 plan. Lifts `:core:react:authentication[+:google]` + `MeController` (`GET /api/auth/me`) into `core/` under the horizontal-vs-vertical rule; pacific-atoll first (atoll-shape mount-boundary per Glossary); seashell near-clone second. Bearer-across-iframe via `window.postMessage` with origin allow-listing. Eight act-mode sub-sessions (A–H) carry the plan out. |
| `dev-log/authentication/README.md` | 2026-10-29 13:30 | Appended: chronology entry for this session. |
| `dev-log/README.md` | 2026-10-29 13:30 | Appended: `authentication/` to the subfolder list (pre-existing inconsistency caught up). |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 13:50 | Amended: Session G standalone fallback pinned to (b2) — extends seashell's existing `useHashRoute` with a `'signin'` segment + a per-consumer `<SignInShell>`. New risk #7 added (redirect-to-login for non-`'signin'` segments is a small `useHashRoute` contract change, not a router-engine migration). No new routing lib; seashell's hash-routing concretion untouched. |
| `dev-log/authentication/atoll-integration-session-a-react-authentication-scaffold.md` | 2026-10-29 14:30 | New: Session A scaffold. `:core:react:authentication` (provider-agnostic SPA auth lib) landed under `core/` per the horizontal-vs-vertical rule. Files: `src/{types,AuthContext,AuthProvider,useAuth,useBearerToken,Slot,MePanel,index}.ts(x)`, `src/test/{setup,AuthContext.test,Slot.test}.ts(x)`, `build.gradle`, `package.json`, `tsconfig{,build}.json`, `vitest.config.ts`, `pnpm-workspace.yaml`, `.pnpmrc`, `.gitignore`, `README.md`. `settings.gradle` includes the lib. **Final test count: 10 cases (7 cache + 3 Slot); BUILD SUCCESSFUL.** Consumer-isolation verified: `grep -r 'examples/' core/react/authentication/` returns zero. |
| `src/AuthContext.ts` (in `core/react/authentication/`) | 2026-10-29 14:35 | Tightened: `subscribeBearer(cb)` does NOT fire immediately with the current value (was: a UX-crutched "fire on subscribe" that contradicted most tests). The contract now matches React's `useSyncExternalStore` split: `getBearer()` for the initial snapshot plus `subscribeBearer(cb)` for changes. `useBearerToken` already followed the correct pattern. |
| `README.md` (in `core/react/authentication/`) | 2026-10-29 14:30 | New. Documents the contract, two-context pattern, subscribe semantics, dependency rules, public surface, build/test commands, and see-also. |
| `settings.gradle` | 2026-10-29 14:30 | Appended: `include 'core:react:authentication'` after `:atoll`. |
| `core/react/authentication/google/.gitignore` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/.pnpmrc` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/pnpm-workspace.yaml` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/tsconfig.json` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/tsconfig.build.json` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/vitest.config.ts` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/package.json` | 2026-10-29 15:00 | New (Session B). Pins `@react-oauth/google@^0.12.0` (single chokepoint) + `link:` to parent. |
| `core/react/authentication/google/build.gradle` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/src/google-jwt.ts` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-10-29 15:00 | New (Session B). Hook + `<GoogleAuthProvider>` component. |
| `core/react/authentication/google/src/GoogleSignInButton.tsx` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/src/index.ts` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/src/test/setup.ts` | 2026-10-29 15:00 | New (Session B). |
| `core/react/authentication/google/src/test/google-jwt.test.ts` | 2026-10-29 15:00 | New (Session B). 8 cases. |
| `core/react/authentication/google/src/test/GoogleAuthTokenProvider.test.tsx` | 2026-10-29 15:00 | New (Session B). 9 cases. |
| `core/react/authentication/google/README.md` | 2026-10-29 15:00 | New (Session B). Documents strict-SPI strategy, `flow: 'implicit'` choice, version-pin policy, public surface. |
| `core/react/authentication/src/AuthProvider.tsx` | 2026-10-29 15:00 | **Session-A ripple:** added 4-line `useEffect(() => setUser(initialUser), [initialUser])` so `<GoogleAuthProvider>` can forward the post-sign-in user into `<AuthProvider initialUser>`. SPI unchanged. |
| `settings.gradle` | 2026-10-29 15:00 | Appended: `include 'core:react:authentication:google'` after `:authentication`. |
| `dev-log/authentication/atoll-integration-session-b-react-authentication-google.md` | 2026-10-29 15:00 | New (Session B): this lib's dev-log entry. |
| `core/spring/authentication/build.gradle` | 2026-10-29 13:00 | New (Session C): `api project(":core:spring:web")` brings `spring-boot-starter-web` + springdoc transitively (MeController + RFC #4 static OpenAPI emission). Added `testImplementation` for spring-boot-test / spring-test / servlet-api. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeResponse.java` | 2026-10-29 13:00 | New (Session C): record DTO. `@JsonInclude(NON_NULL)`, static `from(AuthenticatedUser)` factory. JSON shape mirrors the React `AuthenticatedUser` interface verbatim (cross-tier JSON contract). |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeController.java` | 2026-10-29 13:00 | New (Session C): `@RestController` at `@RequestMapping("/api/auth")` + `@GetMapping("/me")`. Reads `SecurityContextHolder` populated by `AuthenticationFilter`. Springdoc `@Tag("auth")` for RFC #4 grouping. Defensive 401 branch. |
| `core/spring/authentication/src/main/java/com/archipelago/core/authentication/security/MeAutoConfiguration.java` | 2026-10-29 13:00 | New (Session C): `@AutoConfiguration` registering `@Bean @ConditionalOnMissingBean MeController`. |
| `core/spring/authentication/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-29 13:00 | Appended (Session C): `com.archipelago.core.authentication.security.MeAutoConfiguration` line. |
| `core/spring/authentication/src/test/java/com/archipelago/core/authentication/security/MeResponseTest.java` | 2026-10-29 13:00 | New (Session C): 5 cases (minimal JSON, full fields, empty-attrs coercion, emailVerified tri-state, cross-tier field-name contract). Final test pass: 9 (5 MeResponseTest + 4 MeControllerTest). |
| `core/spring/authentication/src/test/java/com/archipelago/core/authentication/security/MeControllerTest.java` | 2026-10-29 13:00 | New (Session C): 4 cases (populated context → 200 + JSON round-trip; empty / anonymous / non-`AuthenticatedUser` principals → 401). |
| `core/spring/authentication/README.md` | 2026-10-29 13:00 | Updated (Session C): 3 new rows in "What this module owns" (MeResponse / MeController / MeAutoConfiguration); new "HTTP surface" section documenting `/api/auth/me` JSON shape, consumer-side `controllerPackages` DSL for RFC #4 (pac-atoll snippet included), override points. |
| `core/spring/README.md` | 2026-10-29 13:00 | Updated (Session C): intro names `core:spring:authentication` + `:google` alongside jpa/form/web; new See-also entry — closes Risk #6. |
| `dev-log/authentication/atoll-integration-session-c-spring-authentication-me-controller.md` | 2026-10-29 13:00 | New (Session C): this session's dev-log entry. |
