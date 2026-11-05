# Step 5 — `<GoogleLogin>`-based binding for the framework — replaces `useGoogleLogin({ flow: 'implicit' })`

## Summary

Step 4's `handleSuccess.id_token ?? credential` fix proved
broken in production signing: the runtime response from
`accounts.oauth2.initTokenClient` carries *only*
`{ access_token, expires_in, scope, token_type }` — no JWT
ID token at all. The "the SDK prepends `openid` so Google
includes `id_token`" assumption was a docs misread; Google's
official TokenResponse shape at
`https://developers.google.com/identity/oauth2/web/guides/use-token-model#response`
is OAuth-2.0-token only.

### Root cause (reread)

The Session-B design choice was
`useGoogleLogin({ flow: 'implicit' })` because the developer
believed (and Step-4's commit message re-asserted) that the
SDK call would elicit a JWT ID token. That belief persisted
across three sessions because every Vitest suite mock-passes
`{ credential: idToken }` and never exercised a real
`@react-oauth/google` mock module's `initTokenClient`
response shape; the production-only bug was invisible from
tests alone, just like Step-3's context-ancestor miss and
Step-4's `id_token`-field miss.

Google's actual two-surface layout:

| Surface | API | Response | JWT? |
|---------|-----|----------|------|
| `oauth2.initTokenClient` | `useGoogleLogin({ flow: 'implicit' })` (SDK) | `TokenResponse { access_token, expires_in, scope, token_type }` | **No** |
| `accounts.id.prompt / renderButton` | `<GoogleLogin>` (SDK) / `useGoogleOneTapLogin` | `CredentialResponse { credential, select_by, clientId }` | **Yes** |

Path A — bind the framework to `<GoogleLogin>` from
`@react-oauth/google` — wires into the second surface. The
JWT ID token (`credential`) flows through the existing
`getBearer()` → `BearerForwarder` → `usePostMessageReceiver`
pipeline unchanged; the JVM `GoogleAuthenticationProvider`'s
`TokenVerifier` already validates this token shape (Session
D); the BFF is untouched.

### Architectural changes

1. The framework's `useGoogleAuthTokenProvider` hook no
   longer calls `useGoogleLogin({ flow: 'implicit' })`. It
   exposes its success / error callbacks through a new
   internal context, `GoogleAuthRenderContext`.
2. The framework's `<GoogleSignInButton>` re-implements
   to render the SDK's `<GoogleLogin>` directly (in GIS
   default styling — option (a) per the user's plan-mode
   decision), pulling the success / error callbacks from
   the new context.
3. The framework's `signIn()` SPI method becomes a no-op
   resolved Promise. Programmatic sign-in trigger was
   never the design intent; the GIS button's own click
   handler is the canonical entry point.

### Constraints honored

- **Single SDK chokepoint** (`core/react/authentication/google/README.md`).
- **Strict SPI**: `AuthTokenProvider`'s method surface stays
  exactly four methods; `signIn()` keeps its slot but its
  body resolves rather than throws.
- **No `examples/` references** (Consumer-isolation
  principle): `grep -r examples/ core/react/authentication/google/src/`
  stays at zero.
- **AGENTS.md §3 plan format**: required `READMEs scanned`
  field; this file is the per-step plan.

### READMEs scanned

## Recommended next steps

- **Phase 0 lifted** (per plan-mode agreement): the
  diagnostic console.log on the `initTokenClient`
  response is no longer needed because Path A's
  `onSuccess` callback receives the GIS
  `CredentialResponse`, and a fresh round of
  `handleSuccess`-path console.log there would just
  re-confirm `credential` is the field name, which
  `@react-oauth/google`'s TypeScript declarations
  also document. Skipping the explicit Phase 0 dump
  saves a round-trip; reuse the user's screenshot if
  exact payload-bytes confirmation is wanted later.
- **Phases 2–4 of the original plan** (SPA chrome
  fixes: favicon, React Router future flags, MUI X
  `pageSizeOptions`, COOP header). Each lands with
  its own dev-log entry per AGENTS.md §5; this file
  is the Path-A record.
- **Audit the framework's `signIn()` SPI** as a
  follow-up: with Path A in place, `signIn()` is a
  no-op-resolved-Promise. The SPI may evolve to
  drop `signIn()` entirely in a future session
  (breaking change, requires parent lib ripple to
  remove the method from the SPI shape). For now
  it's retained for backwards compatibility with
  the existing consumer expectations.
- **Run the lib's Vitest suite.**
  `./gradlew :core:react:authentication:google:test`.
  Cases updated to mock the SDK's `<GoogleLogin>`
  component (the `useGoogleLogin` mock module is
  removed); payload shape `{ credential, select_by,
  clientId }` per the GIS `CredentialResponse` type.
  SPI-compliance case count target: 9 (matching the
  original Session-B count, now wired against the
  correct path). Total lib case count target: 19
  (8 decoder + 9 SPI + 2 structural).
- **Re-run §"Sign-in happy path"** verbatim. Refresh
  `127.0.0.1:5174/`. Sign in. The GIS button drives
  the popup; on success the framework's
  `<MePanel>` appears with the email; `getBearer()`
  returns the raw JWT (not an access token); the
  BFF's `GET /api/auth/me` returns 200.

- `/` — `AGENTS.md`, `README.md`
- `core/react/authentication/` — `README.md`
- `core/react/authentication/google/` — `README.md`
- `core/spring/authentication/google/` — `README.md`
- `examples/pacific-atoll/atoll-react-ui/` — `README.md`
- `documentation/architecture/` — `fundamentals.md`
  (§"Framework values"; §"Consumer-isolation principle")
- `dev-log/authentication/` — all session entries.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-step5-google-login-component-binding.md` | 2026-11-04 12:18 | New: this file. Per AGENTS.md §5, created before the first code change of Path A. |
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-11-04 12:24 | Path A bind. `useGoogleLogin({ flow: 'implicit' })` removed entirely; the hook now calls `useGoogleOAuth()` (matches Step 3's structural invariant) at the start of the body. A new module-private `GoogleAuthRenderContext` carries `handleSuccess` / `handleError` / `signOut` from the hook to `<GoogleSignInButton>`. `handleSuccess` reads `credentialResponse.credential` per Google's `CredentialResponse` shape; throws on missing/invalid JWT. `handleError` is the SDK's `() => void` signature. `signIn()` SPI is a no-op resolved Promise. Public API surface unchanged: `useGoogleAuthTokenProvider(...)`, `GoogleAuthProvider`, `GOOGLE_PROVIDER_ID`, plus a new exported `useGoogleAuthRenderContext()` hook. |
| `core/react/authentication/google/src/GoogleSignInButton.tsx` | 2026-11-04 12:24 | Path A chrome. The component now renders `@react-oauth/google`'s `<GoogleLogin>` directly against `onSuccess` / `onError` from `useGoogleAuthRenderContext()`. The framework remains the sole importer of `@react-oauth/google` — single SDK chokepoint preserved. Legacy `label` / `className` / `disabled` / `onClick` props are `@deprecated`; new `googleLoginProps` forwards GIS-button config. Inside-`<AuthProvider>` no-op fallback preserved. |
| `core/react/authentication/google/src/test/GoogleAuthTokenProvider.test.tsx` | 2026-11-04 12:24 | Tests rewritten for Path A. SDK mock now provides a stub `useGoogleOAuth()` (returns stable context) and a no-op `<GoogleLogin>` that captures `onSuccess` / `onError` props. 10 SPI-compliance cases, no net change in count: 1 initial-state + 1 no-op-signIn + 4 `handleSuccess` shape tests + 1 `handleError` no-op + 1 signOut + 1 subscribe + 1 second-signIn no-reject + 1 write-through. |
| `core/react/authentication/google/src/test/GoogleAuthProvider.test.tsx` | 2026-11-04 12:24 | Comment-only update. The header explanation's `useGoogleLogin` reference changed to `useGoogleOAuth()` (Step 5's hook entry-side read). No test-count or test-behavior change. |
| `core/react/authentication/google/README.md` | 2026-11-04 12:24 | Path A doc rewrite. §"`flow: 'implicit'` only" replaced wholesale with §"`<GoogleLogin>` from `@react-oauth/google`" + §"The framework's `signIn()` SPI is a no-op under Path A". The "What this module owns" table updated. Vitest count note updated to reflect the 10 SPI-compliance case breakdown. |
| `core/react/authentication/google/vitest.config.ts` | 2026-11-04 12:24 | Heading-only maintenance. "9 SPI-compliance cases" → "10 SPI-compliance cases". No behavior change. |
| `dev-log/authentication/atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md` | 2026-11-04 13:30 | Pointer only. Records the move from loopback-only to real-subdomain sign-in via the dev-proxy module (mkcert + nginx + `/etc/hosts`). No source change under this row; the structural change lives in the new dev-log entry. |
