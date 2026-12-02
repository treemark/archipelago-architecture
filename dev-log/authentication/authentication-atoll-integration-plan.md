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

> **Amended 2026-11-05.** The (b2) "baked `clientId` const"
> design in this subsection was **superseded** by
> [`Session I`](../../dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md)
> — the BFF-as-source-of-truth convention is now the
> authoritative approach. The OAuth `clientId` is
> consumed at SPA boot via the framework lib's typed
> wrapper `getGoogleAuthConfig` (exported from
> [`core/react/authentication/google`](../../core/react/authentication/google/src/auth/getGoogleAuthConfig.ts)),
> which calls `GET /api/auth/google/config` served by
> `GoogleAuthenticationConfigurationController` (in
> [`core/spring/authentication/google`](../../core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/config/GoogleAuthenticationConfigurationController.java))
> — both migrated from `:core:spring:atoll`'s former
> `config` package. Nothing in TypeScript carries the
> `clientId` literal; the `application.yml` is still
> the source of truth. Companion design record for the
> library-side generation gap that drove this design
> choice: [`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md).
> The (b1)/(b2)/(b3) analysis below is preserved
> verbatim for the historical decision record; the
> (b3) "router-engine swap" framing in particular is no
> longer the live design space.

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
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-29 13:50 | New (Session D): `api project(":core:spring:authentication")` + `api project(":core:spring:authentication:google")`. Extended `staticOpenApi { controllerPackages }` to include `com.archipelago.core.authentication.security` (RFC #4 verification). |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-29 13:50 | New (Session D): `SecurityFilterChain` bean. Stateless (`csrf().disable()` + `sessionCreationPolicy(STATELESS)`); inserts framework's `AuthenticationFilter` before `UsernamePasswordAuthenticationFilter`; routes the entry point; `anyRequest().authenticated()` (NOT `denyAll()` — pac-atoll has live endpoints). |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-29 13:50 | Appended (Session D): `archipelago.security.google.*` block with defaults commented out (`client-id` for production audience enforcement, `allowed-issuers` for `${iss}` validation). |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-10-29 13:50 | New (Session D): 6 IT cases. Real cryptographic path via `com.google.auth.oauth2.TokenVerifier.Builder#setPublicKey(PublicKey)` (1.39.0 public seam) — test RSA keypair pinned on the verifier to short-circuit JWKS HTTPS but run production RSA / issuer / expiry checks end-to-end. Test provider registered `@Primary`, yields to framework's `@ConditionalOnMissingBean(AuthenticationProvider.class)` guard. |
| `examples/pacific-atoll/README.md` | 2026-10-29 13:50 | Updated (Session D): Status block + Subsequent-sessions checklist. Session D check-marked + dev-log cross-reference. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-29 13:50 | New (Session D) sections: "Auth wiring (Session D)" enumerating the five file-level moves; "Auth setup for production" documenting the `client-id` requirement. "Build wiring" + "See also" extended with framework doc links. |
| `dev-log/authentication/atoll-integration-session-d-pacific-atoll-bff-authentication-wiring.md` | 2026-10-29 13:50 | New (Session D): the session dev-log entry. Documents real-JWKS test seam (option 2 the user picked), the `anyRequest().authenticated()` vs `denyAll()` divergence from seashell Session A, the cross-tier JSON contract pin through `/api/auth/me`. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 13:50 | Appended (this session): these 8 Session-D Change-log rows. |

| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java` | 2026-10-29 22:19 | New (Session E — Phase 1): record DTO carrying the atoll's public-by-design SPA chrome config (`googleClientId`). Compact constructor normalises empty string → null. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigController.java` | 2026-10-29 22:19 | New (Session E — Phase 1): `@RestController` exposing `GET /api/atoll/config`. Provider-agnostic; reads `archipelago.security.google.client-id` via `@Value` with `:""` default. No inter-sibling dependency on `:core:spring:authentication:google`. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigAutoConfiguration.java` | 2026-10-29 22:19 | New (Session E — Phase 1): `@AutoConfiguration` registering the controller under `@ConditionalOnMissingBean`. |
| `core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-29 22:19 | Appended (Session E — Phase 1): `com.archipelago.core.atoll.config.AtollConfigAutoConfiguration` after the existing `…remotes.` entry. |
| `core/spring/atoll/src/test/java/com/archipelago/core/atoll/config/AtollConfigControllerTest.java` | 2026-10-29 22:19 | New (Session E — Phase 1): 5 cases (unbound→null / bound passthrough / explicit-null→null / JSON `null` rendering / JSON round-trip). Plain JUnit 5. |
| `core/spring/atoll/README.md` | 2026-10-29 22:19 | Updated (Session E — Phase 1): 3 new rows in "What this module owns" table. |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-29 22:19 | Updated (Session E — Phase 1): `/api/atoll/config` added to `permitAll()` list with a 7-line comment justifying pre-auth readability. Javadoc gained a matching `<li>` bullet. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-29 22:19 | Updated (Session E — Phase 1): `controllerPackages` extended with `com.archipelago.core.atoll.config` for RFC #4 static OpenAPI emission. |

| `examples/pacific-atoll/atoll-react-ui/build.gradle` | 2026-10-29 23:00 | Updated (Session E — Phase 2): registered `pnpmTest` + `test` alias tasks so `./gradlew :examples:pacific-atoll:atoll-react-ui:test` runs the Vitest suite. Mirrors the auth libs' canonical pattern. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-10-29 23:00 | Updated (Session E — Phase 2): added `link:` deps on `:core:react:authentication` + `:core:react:authentication:google`; added `vitest` + `@testing-library/{react,jest-dom}` + `jsdom` to devDependencies; added `test` + `test:watch` scripts. No direct `@react-oauth/google` import (single chokepoint preserved). |
| `examples/pacific-atoll/atoll-react-ui/vitest.config.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): `root = configDir` pin (mirrors `:core:react:authentication/google/vitest.config.ts`) + `resolve.dedupe: ['react', 'react-dom']` to defeat the `link:`-isolation dual-React-copy issue. |
| `examples/pacific-atoll/atoll-react-ui/src/test/setup.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): imports `@testing-library/jest-dom/vitest` so RTL jest-dom matchers extend Vitest's `expect`. |

| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): async fetcher for `GET /api/atoll/config`. Normalises non-string/empty/missing `googleClientId` to `null`. Injectable `path` + `fetchFn` for tests. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.test.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): 8 cases (literal passthrough, null, missing field, non-string coercion, empty-string coercion, non-2xx, network failure, default path). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-10-29 23:00 | New (Session E — Phase 2): atoll-side sender hook + `<BearerForwarder>` render-noop wrapper. Subscribes to Bearer via `useBearerToken()`; postMessage's `{ type: 'archipelago:auth:bearer', token, issuedAt }` to allowed-origin iframes on token change. Idempotent on identical token. Empty allow-list is a safe no-op. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-10-29 23:00 | New (Session E — Phase 2): 6 cases (allowed iframe → emits; non-allowed → drops; empty allow-list → no DOM scan; sign-out re-emits null; non-parseable src skipped; `BEARER_MESSAGE_TYPE` export pinned to `'archipelago:auth:bearer'`). |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-29 23:00 | Updated (Session E — Phase 2): pre-mount `getAtollConfig()` resolves `googleClientId` from the BFF before mounting the tree inside `<GoogleAuthProvider>`; boot failure path renders an error `<pre>` into `#root`. The `<BearerForwarder>` and `<BrowserRouter>` are children of the provider. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-10-29 23:00 | Updated (Session E — Phase 2): placeholder `<span className="atoll-signin-slot">Sign in</span>` replaced with a real `<Slot authenticated={…} unauthenticated={…}>` driving `<GoogleSignInButton>` (signed-out) + `<MePanel>` (signed-in). |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-29 23:00 | Updated (Session E — Phase 2): `.atoll-me-panel` block (header chrome positioning); re-enabled pointer-cursor on `.atoll-signin-slot` (placeholder carried `cursor: not-allowed`). |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-29 23:00 | Updated (Session E — Phase 2): uncommented `archipelago.security.google.client-id` with the production value (SPA reads the same value via `GET /api/atoll/config`). Client ids are public-by-design on OAuth SPA flows — committing is safe per Google's published guidance. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): new `Auth setup for production (Session E)` row documents the `GET /api/atoll/config` Spotify path. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): new "Auth wiring (Session E)" section enumerating the package.json link-deps, `main.tsx` boot sequence, `ShellFrame` `<Slot>` + `<MePanel>` wiring, `usePostMessageSender` hook + `<BearerForwarder>`, `getAtollConfig` fetcher, and `vitest.config.ts` `resolve.dedupe` rationale. |
| `examples/pacific-atoll/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): Status block + Subsequent-sessions checklist Session E check-marked. Cross-references Session E dev-log entry. |
| `dev-log/authentication/atoll-integration-session-e-pacific-atoll-spa-authentication-wiring.md` | 2026-10-29 23:00 | New (Session E): this session's dev-log entry. Documents Phases 1 (BFF endpoint + allow-list) and 2 (SPA wiring + bearer-across-iframe sender), the `resolve.dedupe` fix, the cross-tier JSON contract pin. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 23:00 | Appended (this session): these 24 Session-E Change-log rows (8 Phase 1 + 4 build/test infra + 12 Phase 2). |

## Session F Change log (2026-10-30, this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/src/usePostMessageReceiver.tsx` | 2026-10-30 11:30 | New (Session F — Phase 1): island-side receiver hook (`usePostMessageReceiver`) + render-noop wrapper (`<BearerMessageReceiver>`). Validates `event.source === window.parent` + origin allow-list + `type` discriminator + token type before calling `setBearer`. Exports `BEARER_MESSAGE_TYPE` + `AuthBearerMessage` as the wire-format pin. |
| `core/react/authentication/src/test/usePostMessageReceiver.test.tsx` | 2026-10-30 11:30 | New (Session F — Phase 1): 11 Vitest cases covering the full decision tree (allow-listed origin, non-allow-listed origin, non-parent source, type mismatch, non-object data, null data, missing issuedAt, non-string-non-null token, sign-out null flip, listener unmount cleanup, empty allow-list no-op). |
| `core/react/authentication/src/index.ts` | 2026-10-30 11:30 | Updated (Session F — Phase 1): exports the receiver + wire-format surface (`BEARER_MESSAGE_TYPE`, `AuthBearerMessage`, `BearerReceiverProps`, `usePostMessageReceiver`, `BearerMessageReceiver`). |
| `core/react/authentication/README.md` | 2026-10-30 11:30 | Updated (Session F — Phase 1): new "Bearer-across-iframe protocol" subsection + new file-table row + new public-surface block. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-10-30 14:30 | Updated (Session F — Phase 2): imports `BEARER_MESSAGE_TYPE` / `AuthBearerMessage` from `:core:react:authentication` (single source of truth); auto-derives `allowedOrigins` from `useIslands()` (the BFF's `/api/atoll/remotes` manifest); explicit `allowedOrigins` prop continues to override. `allowedOrigins` is now optional. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-10-30 14:30 | Updated (Session F — Phase 2): hoisted-mocks `useIslands` from the atoll lib; 5 pre-existing explicit-override cases kept verbatim; 1 `allowedOrigins={[]}` override case renamed; 4 new cases (manifest-derived default; explicit override wins; useIslands null no-op; manifest resolves mid-flight re-emit). |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-30 14:30 | Updated (Session F — Phase 2): `<BearerForwarder allowedOrigins={[]} />` → `<BearerForwarder />`. Boot-sequence comment updated to reference Phase 2's auto-derivation. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-30 14:30 | Updated (Session F — Phase 2): "Auth wiring (Session E)" entry rewritten to reflect Phase 2 single-source import + manifest default; Vitest count 14 → 17. |
| `examples/pacific-atoll/README.md` | 2026-10-30 14:30 | Updated (Session F — Phase 2): Status block gains a Session F paragraph + the Subsequent-sessions checklist marks Session F landed. Sessions D and E entries gain `(landed)` markers for consistency. |
| `documentation/architecture/auth-bearer-across-iframe.md` | 2026-10-30 14:30 | New (Session F — Phase 3): the protocol doc. Sections: Purpose, Terms, Wire format, Sender (atoll side), Receiver (island side), Configuration source-of-truth, Threat model, Wire-format source-of-truth, Sandbox tokens, Cross-references. |
| `documentation/architecture/README.md` | 2026-10-30 14:30 | Updated (Session F — Phase 3): Contents table gains the `auth-bearer-across-iframe.md` row. |
| `dev-log/authentication/atoll-integration-session-f-bearer-across-iframe-protocol.md` | 2026-10-30 14:30 | New (Session F): this session's dev-log entry. Documents Phase 1 (receiver stub in `:core:react:authentication`), Phase 2 (sender imports + manifest-driven derivation), Phase 3 (this protocol doc + master-plan + subfolder README updates). |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 14:30 | Appended (this session): these 13 Session-F Change-log rows (5 Phase 1 + 5 Phase 2 + 3 Phase 3). |

## Step2-401 rebalance Change log (2026-10-30, post-Session-F unplanned correction)

Triggered by walking the test plan
[`dev-log/authentication/google-oauth-test-plan.md`](google-oauth-test-plan.md)
§Step 2 — `curl http://localhost:8090/api/atoll/remotes`
returned `401 unauthenticated` against an endpoint the
test plan expects to return `200` + the manifest
anonymously. Root cause: Session D's
`PacificAtollSecurityConfig.java` listed
`/api/atoll/remotes` under `.authenticated()`, which
contradicts the cold-load invariant that Session F Phase
2 introduced when `<BearerForwarder>` started deriving
`allowedOrigins` from the same manifest. The fix moves
the route to `permitAll()` (alongside `/api/atoll/config`,
whose posture in Session E was the precedent). Full
narrative in
[`dev-log/authentication/atoll-integration-step2-401-fix.md`](atoll-integration-step2-401-fix.md).

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-30 18:50 | Moved `/api/atoll/remotes` from the `.authenticated()` block to the `permitAll()` matcher list. Javadoc `<li>` rewritten + matching inline comment added to the chain config so the two stay aligned. |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-10-30 18:50 | (a) Repointed `missingAuthorizationHeaderOnProtectedRouteReturns401` at `/api/auth/me` (still default-deny). (b) Added `anonymousAtollRemotesReturnsManifest` (anonymous → 200 + single-row manifest, every field asserted) to lock the SPA cold-load contract. (c) Class-Javadoc catalog now lists 7 cases. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-30 18:50 | Top-of-file status block + §Auth wiring bullet updated. Stale "Every `/api/**` route is gated by `authenticated()`" sentence replaced with the precise split. |
| `dev-log/authentication/atoll-integration-step2-401-fix.md` | 2026-10-30 18:51 | New: unplanned corrective dev-log entry. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 18:51 | Appended: this section + 4 rows (this file). |

## Step3-context-order rebalance Change log (2026-10-30, post-Session-F unplanned correction)

Triggered by walking the test plan
[`dev-log/authentication/google-oauth-test-plan.md`](google-oauth-test-plan.md)
§Step 3 — the atoll SPA at `http://127.0.0.1:5174/` rendered
blank with a console exception
`Google OAuth components must be used within
GoogleOAuthProvider`. Root cause: in
[`core/react/authentication/google/src/GoogleAuthTokenProvider.tsx`](../../core/react/authentication/google/src/GoogleAuthTokenProvider.tsx)
the framework's `<GoogleAuthProvider>` ran
`useGoogleLogin()` at the outer scope while rendering
`<GoogleOAuthProvider>` only inside its JSX return —
React evaluates hooks before the JSX, so the SDK's
context-ancestor check failed. Fix: split
`<GoogleAuthProvider>` into outer (`<GoogleOAuthProvider>`)
+ private inner (`GoogleAuthProviderInner`, runs the
hook). Full narrative in
[`dev-log/authentication/atoll-integration-step3-googleoauth-context-order-fix.md`](atoll-integration-step3-googleoauth-context-order-fix.md).

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-10-30 18:55 | `<GoogleAuthProvider>` outer/inner split (see above). Hook call-site moves inside the `<GoogleOAuthProvider>` subtree. Public API unchanged. |
| `core/react/authentication/google/src/test/GoogleAuthProvider.test.tsx` | 2026-10-30 18:55 | New: 2 structural-mount Vitest cases (no SDK mock). (a) Smoke mount. (b) `clientId` forwarding via `useGoogleOAuth`. Lib's Vitest count 17 → 19. |
| `core/react/authentication/google/README.md` | 2026-10-30 18:55 | "What this module owns" table: row for `GoogleAuthTokenProvider.tsx` mentions the outer/inner pair; test-row count updated. |
| `dev-log/authentication/google-oauth-test-plan.md` | 2026-10-30 18:55 | New §B3.5 row in "Blank-page diagnostic tree" with one-line diagnosis + cross-reference. |
| `core/react/authentication/google/vitest.config.ts` | 2026-10-30 19:05 | Added `resolve.dedupe: ['react', 'react-dom']` (mirrors the consumer's `vitest.config.ts` pattern). Required for the 2 new structural-mount Vitest cases (which don't mock `@react-oauth/google`); 9 pre-existing SPI-compliance cases survive because they mock the SDK module entirely. |
| `dev-log/authentication/atoll-integration-step3-googleoauth-context-order-fix.md` | 2026-10-30 19:05 | Appended: vitest-config fix row. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 19:05 | This section. |

