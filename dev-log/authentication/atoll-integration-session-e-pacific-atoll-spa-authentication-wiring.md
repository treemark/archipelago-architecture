# Session E — Pac-atoll SPA consumes `:core:react:authentication:google`

## Summary

Session E of
[`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
— the SPA-side half of the atoll's horizontal auth concern.
The atoll shell mounts `<GoogleAuthProvider>`, the chrome
replaces its placeholder sign-in `<span>` with a real
`<Slot>` driving `<GoogleSignInButton>` + `<MePanel>`, and a
new `shell/usePostMessageSender.ts` hook emits the Bearer
to hosted `<iframe>` island children on mount /
sign-in / sign-out. The BFF-side half is also wired through
this session so the SPA reads `client-id` from
`application.yml` (BFF configures the whole chrome — no
string-config reaches TypeScript per the user-stated
preference).

Work landed so far in this session is summarised below —
this file is appended progressively as the session unfolds.

### Phase 1 — BFF-side endpoint + consumer allow-list (this checkpoint)

Land the framework surface that lifts `client_id` from
`application.yml` to the SPA without touching TypeScript,
per the user-stated preference. Pacific-atoll SPA reads it
from `GET /api/atoll/config` at boot before mounting
`<GoogleAuthProvider>`.

- **NEW
  [`core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java`](../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java)** — record DTO carrying
  `googleClientId`. Compact constructor coerces the empty-string
  default (from the `@Value("${…:}")` resolution) to
  `null` in the JSON so SPA-side consumers see a clean
  "not configured" signal (per Jackson defaults; no
  `@JsonInclude` annotation needed).
- **NEW
  [`core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigController.java`](../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigController.java)** — `@RestController` at `/api/atoll`
  with `@GetMapping("/config")`. Injects the property
  through Spring's `@Value` (`archipelago.security.google.client-id`)
  with a `:""` default. Provider-agnostic on purpose:
  the property name reflects Google's namespace because
  the framework's first-provider sibling is Google; a
  future `:core:spring:authentication:<idp>` could
  generalise the response shape to a `List<ProviderConfig>`.
  No inter-sibling dependency on `:core:spring:authentication:google`
  is introduced — `core/spring/atoll` reads the property
  by name only, the auth lib binds it via
  `GoogleAuthenticationProperties.clientId` for its own
  `aud` enforcement.
- **NEW
  [`core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigAutoConfiguration.java`](../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigAutoConfiguration.java)** — `@AutoConfiguration`
  registering the controller under
  `@ConditionalOnMissingBean`. Single chokepoint so a
  consumer that wants a different URL surface (e.g.
  `/shell/config`) substitutes its own bean cleanly.
- [`core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`](../../core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) — appended
  `com.archipelago.core.atoll.config.AtollConfigAutoConfiguration`
  after the existing remotes entry.
- **NEW
  [`core/spring/atoll/src/test/java/com/archipelago/core/atoll/config/AtollConfigControllerTest.java`](../../core/spring/atoll/src/test/java/com/archipelago/core/atoll/config/AtollConfigControllerTest.java)** — 5 cases: unbound
  coerces to `null`; bound value passthrough; explicit
  null input coerces to `null`; JSON `null` rendering;
  JSON round-trip preserves literal. Plain JUnit 5 —
  no `@SpringBootTest` because the controller is a POJO
  with constructor injection.
- [`core/spring/atoll/README.md`](../../core/spring/atoll/README.md) — added 3 rows to the
  "What this module owns" table for the new
  `config.AtollConfigResponse` / `…Controller` /
  `…AutoConfiguration`.
- [`examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java`](../../examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java) — added `/api/atoll/config` to the
  `permitAll()` matcher list (alongside
  `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**`,
  `/swagger-ui.html`). Comment in the matcher list spells
  out the rationale ("SPA reads this before any auth
  state exists; OAuth client ids are public-by-design on
  the `flow: 'implicit'` path"). Javadoc gained a
  matching bullet.
- [`examples/pacific-atoll/atoll-spring-service/build.gradle`](../../examples/pacific-atoll/atoll-spring-service/build.gradle) — extended
  `staticOpenApi { controllerPackages = [...] }` with
  `com.archipelago.core.atoll.config` so the static
  OpenAPI spec emitted at the consumer's `generateOpenApi`
  task documents `/api/atoll/config` under the
  `atoll-config` tag (RFC #4 style). Without this entry
  the endpoint would work at runtime but the openapi
  spec would not mention it.

**Build verification**:
- `./gradlew :core:spring:atoll:test` → BUILD SUCCESSFUL.
  `AtollConfigControllerTest`: 5 tests pass, 0
  failures, 0 errors, 0.225 s wall time.
- `./gradlew :examples:pacific-atoll:atoll-spring-service:test`
  → BUILD SUCCESSFUL. `PacificAtollSecurityIT`: 6 IT
  cases still pass (no regression on Session D's filter
  chain coverage).
- Cross-tier consumer-isolation principle upheld:
  `grep -r 'examples/' core/spring/atoll/config/`
  returns zero (the new package imports nothing from
  `examples/`).

### Phase 2 — SPA wiring + Bearer-across-iframe sender (this checkpoint)

Wire the pac-atoll SPA side of the framework auth libs:
the master SPA now consumes `:core:react:authentication`
(parent aggregator: `<Slot>`, `<MePanel>`, `useBearerToken`)
+ `:core:react:authentication:google` (Google Identity
Services impl: `<GoogleAuthProvider>`,
`<GoogleSignInButton>`). The chrome positions
`<AtollMenu>` (manifest-driven), a `<Slot>` driving
`<GoogleSignInButton>` (signed-out) + `<MePanel>`
(signed-in), and a `<BearerForwarder>` that runs the
atoll-side half of the Bearer-across-iframe protocol.

Per the user-stated preference to keep auth config out of
TypeScript, `main.tsx` resolves `googleClientId` from the
BFF at boot time via `GET /api/atoll/config` (one round
trip inside `getAtollConfig`). No auth-config string is
compiled into the bundled JavaScript — only the BFF carries
the binding, in `application.yml`. The framework's auth
chokepoint rule (single `@react-oauth/google` import is in
`:google` only) is preserved: the SPA's `package.json` adds
`link:` deps on both `:google` and the parent, no direct
SDK dependency.

Files landed in this phase:

- [`examples/pacific-atoll/atoll-react-ui/build.gradle`](../../examples/pacific-atoll/atoll-react-ui/build.gradle) — registered
  `pnpmTest` + `test` alias tasks so
  `./gradlew …:atoll-react-ui:test` matches the auth libs'
  canonical Vitest-under-Gradle recipe.
- [`examples/pacific-atoll/atoll-react-ui/package.json`](../../examples/pacific-atoll/atoll-react-ui/package.json) — added
  `link:` deps on `:core:react:authentication` +
  `:core:react:authentication:google`; added `vitest` +
  `@testing-library/{react,jest-dom}` + `jsdom` to
  devDependencies; added `test` + `test:watch` scripts.
- **NEW [`examples/pacific-atoll/atoll-react-ui/vitest.config.ts`](../../examples/pacific-atoll/atoll-react-ui/vitest.config.ts)** — `root = configDir` pin
  (mirrors the auth lib's vitest.config); jsdom env;
  jest-dom matchers via `src/test/setup.ts`. The
  `resolve.dedupe: ['react', 'react-dom']` is the critical
  bit — without it, the linked framework libs each carry
  their own React copy in their `node_modules` trees and
  Vite/Vitest resolves to two different React instances,
  producing "Cannot read properties of null (reading
  'useState')" inside `useBearerToken`.
- **NEW [`examples/pacific-atoll/atoll-react-ui/src/test/setup.ts`](../../examples/pacific-atoll/atoll-react-ui/src/test/setup.ts)** —
  `@testing-library/jest-dom/vitest`.
- **NEW [`examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts`](../../examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts)** —
  async fetcher with injectable `fetchFn` (for tests) +
  path (default is `/api/atoll/config`).
- **NEW [`examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.test.ts`](../../examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.test.ts)** — 8 cases.
- **NEW [`examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx)** — atoll-side
  sender hook + `<BearerForwarder>` render-noop wrapper.
  Subscribes to Bearer via `useBearerToken()` (the
  canonical low-cost subscription hook from
  `:core:react:authentication`); postMessage's
  `{ type: 'archipelago:auth:bearer', token, issuedAt }`
  to every hosted `<iframe>` whose origin matches the
  explicit allow-list.
- **NEW [`examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx)** — 6 cases
  incl. `BEARER_MESSAGE_TYPE` export pin
  (`'archipelago:auth:bearer'`).


- Consumer SPA files: [`examples/pacific-atoll/atoll-react-ui/src/main.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/main.tsx) wrapped in
  `<GoogleAuthProvider clientId={resolved}>` (resolved
  asynchronously via `getAtollConfig()`); `<BearerForwarder>`
  + `<BrowserRouter>` are children of the provider. Failure
  path renders an error `<pre>` into `#root` rather than
  mounting a half-broken SPA.
- [`examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx) — placeholder
  `<span className="atoll-signin-slot">Sign in</span>`
  replaced with a real `<Slot authenticated={…}
  unauthenticated={…}>` driving `<GoogleSignInButton>` +
  `<MePanel>`.
- [`examples/pacific-atoll/atoll-react-ui/src/styles.css`](../../examples/pacific-atoll/atoll-react-ui/src/styles.css) —
  `.atoll-me-panel` positioning; `.atoll-signin-slot`
  re-enabled pointer-cursor (the placeholder carried
  `cursor: not-allowed`).
- [`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`](../../examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml) —
  uncommented `archipelago.security.google.client-id` and
  bound the literal OAuth client id the user created via
  Google Cloud Console. Client ids are public-by-design on
  the SPA `flow: 'implicit'` path; committing the literal
  is safe per Google's published guidance (only
  `client_secret` is sensitive, and the framework does not
  bind a secret anywhere).
- [`examples/pacific-atoll/atoll-spring-service/README.md`](../../examples/pacific-atoll/atoll-spring-service/README.md) — status
  block updated to include Session E; new
  "Auth wiring (Session E: SPA-side client-id bootstrap)"
  section documenting `/api/atoll/config` as the Yaml→SPA
  lift surface.
- [`examples/pacific-atoll/atoll-react-ui/README.md`](../../examples/pacific-atoll/atoll-react-ui/README.md) — new
  "Auth wiring (Session E)" section.
- [`examples/pacific-atoll/README.md`](../../examples/pacific-atoll/README.md) — Status block +
  Subsequent-sessions checklist Session E check-marked.

**Build verification**:
- `./gradlew :examples:pacific-atoll:atoll-react-ui:test`
  → BUILD SUCCESSFUL. 14 Vitest cases pass (8
  `getAtollConfig` + 6 `usePostMessageSender`), 0 failures.
- `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
  → BUILD SUCCESSFUL. `tsc` + Vite build clean.
- `./gradlew
  :examples:pacific-atoll:atoll-spring-service:test`
  → BUILD SUCCESSFUL. `PacificAtollSecurityIT`: 6 IT
  cases still pass (Session D's regression suite intact
  after the `permitAll()` list gained
  `/api/atoll/config`).
- `./gradlew :core:spring:atoll:test` → BUILD SUCCESSFUL.
- Cross-tier consumer-isolation principle upheld:
  `grep -r 'examples/' core/spring/atoll/config/
  core/react/authentication/ core/react/authentication
  /google/` returns zero.
- SPA-side chokepoint rule upheld:
  `grep '@react-oauth/google' examples/pacific-atoll/atoll-react-ui/package.json`
  returns zero (only `:google` carries the SDK pin).


## Recommended next steps

- **Session F** — formalises the Bearer-across-iframe
  protocol at
  `documentation/architecture/auth-bearer-across-iframe.md`
  (the message shape, origin allow-list config source, and a
  stub receiver). `usePostMessageSender.ts` (this session)
  is the **atoll-side sender** — Session F formalises the
  contract shape and prose-documents the receiver-side
  contract that Session G's seashell near-clone consumes.
- **Session G** — seashell-island near-clone pass. SPA wires
  its `<AuthProvider>` against `AuthContext.getBearer()` so
  the Bearer arrives via `window.postMessage` when
  iframe-mounted inside pac-atoll; standalone dev-loop falls
  back to direct GIS flow via a per-consumer
  `<SignInShell>` chrome component (per master plan fork
  (b2)).
- **Session H** — dev-experience docs + production
  hardening checklist. Documents the `@react-oauth/google`
  upgrade path through `:core:react:authentication:google/package.json`
  (the single chokepoint), and the production `client-id`
  review checklist for the two environments where the
  framework's `<MePanel>` cross-tier JSON contract is
  exercised (SPA → BFF `aud` enforcement path).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-e-pacific-atoll-spa-authentication-wiring.md` | 2026-10-29 22:19 | New scaffold: this file. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java` | 2026-10-29 22:19 | New (Session E — Phase 1): record DTO carrying the atoll's public-by-design SPA chrome config (`googleClientId`). Compact constructor normalises empty string → null. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigController.java` | 2026-10-29 22:19 | New (Session E — Phase 1): `@RestController` exposing `GET /api/atoll/config`. Provider-agnostic; reads `archipelago.security.google.client-id` via `@Value` with `:""` default. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigAutoConfiguration.java` | 2026-10-29 22:19 | New (Session E — Phase 1): `@AutoConfiguration` registering the controller under `@ConditionalOnMissingBean`. |
| `core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-10-29 22:19 | Appended (Session E — Phase 1): `com.archipelago.core.atoll.config.AtollConfigAutoConfiguration` after the existing `…remotes.` entry. |
| `core/spring/atoll/src/test/java/com/archipelago/core/atoll/config/AtollConfigControllerTest.java` | 2026-10-29 22:19 | New (Session E — Phase 1): 5 cases (unbound→null / bound passthrough / explicit-null→null / JSON `null` rendering / JSON round-trip). Plain JUnit 5. |
| `core/spring/atoll/README.md` | 2026-10-29 22:19 | Updated (Session E — Phase 1): 3 new rows in "What this module owns" table. |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-29 22:19 | Updated (Session E — Phase 1): `/api/atoll/config` added to `permitAll()` list with a 7-line comment justifying pre-auth readability. Javadoc gained a matching `<li>` bullet. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-10-29 22:19 | Updated (Session E — Phase 1): `controllerPackages` extended with `com.archipelago.core.atoll.config` for RFC #4 static OpenAPI emission. |

| `examples/pacific-atoll/atoll-react-ui/build.gradle` | 2026-10-29 23:00 | Updated (Session E — Phase 2): registered `pnpmTest` + `test` alias tasks so `./gradlew …:atoll-react-ui:test` runs the Vitest suite. Mirrors the auth libs' canonical pattern. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-10-29 23:00 | Updated (Session E — Phase 2): added `link:` deps on `:core:react:authentication` + `:core:react:authentication:google`; added `vitest` + `@testing-library/{react,jest-dom}` + `jsdom` to devDependencies; added `test` + `test:watch` scripts. No direct `@react-oauth/google` import. |
| `examples/pacific-atoll/atoll-react-ui/vitest.config.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): `root = configDir` pin + `resolve.dedupe: ['react', 'react-dom']` to defeat the `link:`-isolation dual-React-copy issue. |
| `examples/pacific-atoll/atoll-react-ui/src/test/setup.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): imports `@testing-library/jest-dom/vitest`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): async fetcher for `GET /api/atoll/config`. Normalises non-string/empty/missing `googleClientId` to `null`. Injectable `path` + `fetchFn` for tests. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.test.ts` | 2026-10-29 23:00 | New (Session E — Phase 2): 8 cases. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-10-29 23:00 | New (Session E — Phase 2): atoll-side sender hook + `<BearerForwarder>` render-noop wrapper. Subscribes to Bearer via `useBearerToken()`; postMessage's `{ type: 'archipelago:auth:bearer', token, issuedAt }` to allowed iframes on token change. Idempotent on identical token. Empty allow-list is safe no-op. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-10-29 23:00 | New (Session E — Phase 2): 6 cases. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-29 23:00 | Updated (Session E — Phase 2): pre-mount `getAtollConfig()` resolves `googleClientId` from the BFF; tree mounted inside `<GoogleAuthProvider>`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-10-29 23:00 | Updated (Session E — Phase 2): placeholder `<span>` replaced with `<Slot>` driving `<GoogleSignInButton>` + `<MePanel>`. |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-29 23:00 | Updated (Session E — Phase 2): `.atoll-me-panel` block; pointer-cursor on `.atoll-signin-slot`. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-29 23:00 | Updated (Session E — Phase 2): uncommented `client-id` with the literal OAuth client id the user created. Client ids are public-by-design on SPA flows. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): status block + new "Auth wiring (Session E)" section. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): new "Auth wiring (Session E)" section. |
| `examples/pacific-atoll/README.md` | 2026-10-29 23:00 | Updated (Session E — Phase 2): Session E check-marked in Status block + Subsequent-sessions checklist. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 23:00 | Appended (this session): 24 Session-E Change-log rows (8 Phase 1 + 4 build/test infra + 12 Phase 2). |

