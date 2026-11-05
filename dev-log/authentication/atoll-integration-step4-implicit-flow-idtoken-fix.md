# Step 4 — `useGoogleLogin({ flow: 'implicit' })` returns `id_token`, not `credential` — root cause + fix

## Summary

Walking the test plan
[`dev-log/authentication/google-oauth-test-plan.md`](google-oauth-test-plan.md)
at §"Sign-in happy path" surfaced a production-only console
error:

```
GoogleAuthTokenProvider.tsx:133 Uncaught (in promise) Error:
  Google sign-in response did not include `credential` (ID token
  JWT). Ensure the SPA mounted a
  `useGoogleLogin({ flow: "implicit" })` flow, not
  `flow: "auth-code"`.
```

The popup opens, the user signs in with Google, the popup
closes successfully — but the framework's `handleSuccess`
rejects the response because the gesture's `tokenResponse`
does NOT contain a `credential` field. The auth flow has
been broken since Session B (2026-10-29 15:00) for this
exact reason, surviving because Session B's Vitest suite
mocks `@react-oauth/google` entirely; the production
response shape never exercised through the test path.

### Root cause

`@react-oauth/google@0.12.2` `dist/index.esm.js` line 146:

```js
const clientMethod = flow === 'implicit' ? 'initTokenClient' : 'initCodeClient';
const client = window.google.accounts.oauth2[clientMethod]({
  client_id: clientId,
  scope: overrideScope ? scope : `openid profile email ${scope}`,
  ...
});
```

- `flow: 'implicit'` → `initTokenClient` (OAuth 2.0 token
  endpoint). Returns a `TokenResponse` with
  `{ access_token, expires_in, scope, token_type, id_token? }`.
  The `id_token` field is present when the scope includes
  `openid`, which the SDK always prepends.
- `flow: 'auth-code'` → `initCodeClient` (OAuth 2.0 code
  endpoint). Returns a `CodeResponse` with
  `{ code, scope }`.
- The `credential` field is **only** set by `GoogleLogin`
  / `useGoogleOneTapLogin` (the `google.accounts.id` flow).

The framework's `handleSuccess` reads
`tokenResponse.credential`. The actual library returns
`tokenResponse.id_token` for the `flow: 'implicit'`
decision. Same conceptual JWT, different field name. The
dev-log Session-B entry and the lib's `README.md` both
state that flow-implicit returns `credential` — that claim
was wrong from the start; nobody exercised the response
shape because the Vitest mock returned whatever object the
test passed in.

### The fix

`handleSuccess` reads `id_token` first (the production
field), falls back to `credential` (defensive — preserves
the documented design intent consumer-side; never observed
in production but harmless). Error message rewritten to
match. Type narrowed accordingly. **One** new Vitest case
locks the SDK-shape contract in for the defensive-fallback
path (`{ credential: idToken }` resolves via the
preserved-fallback branch — exercises the `google.accounts.id`
shape robustness for a future sibling); the existing
SDK-shape-rejection case (`{ access_token: 'no-jwt' }`) was
already present but its error-message regex was tightened
to `/ID token JWT/` (was `/credential/`, which would have
matched the now-defunct message). Six pre-existing tests
that previously asserted the credential-only path were
updated to assert the `id_token` production path instead.
Total SPI-compliance case count goes from 9 to 10; total
lib case count goes from 19 to 20 (was 8 decoder + 9 SPI +
2 structural; now 8 + 10 + 2).

### Constraints honored

- **Single SDK chokepoint** (`core/react/authentication/google/README.md`):
  No consumer touches `@react-oauth/google`. The fix is
  confined to the same single file.
- **Strict SPI** (parent lib): `AuthTokenProvider` keeps
  its four methods. Hook return shape unchanged.
- **No `examples/` references** (Consumer-isolation
  principle): `grep -r examples/ core/react/authentication/`
  must still return zero.
- **AGENTS.md §3 plan format**: required `READMEs scanned`
  field; this dev-log entry is the per-step plan.
- **AGENTS.md §5 dev-log**: this file is the per-step
  progress record; the Change log below lists every edit.

### READMEs scanned

- `/` — `AGENTS.md`, `README.md`
- `core/react/authentication/` — `README.md`
- `core/react/authentication/google/` — `README.md`
- `core/react/pagination/` — `README.md`
- `core/spring/authentication/google/` — `README.md`
- `core/spring/atoll/` — `README.md`
- `examples/pacific-atoll/atoll-react-ui/` — `README.md`
- `examples/pacific-atoll/atoll-spring-service/` — `README.md`
- `documentation/architecture/` — `fundamentals.md` (§"Framework values"; §"Consumer-isolation principle"), `auth-bearer-across-iframe.md`
- `dev-log/authentication/` — all session entries (A–F, step2-401-fix, step3-googleoauth-context-order-fix)

## Recommended next steps

- **Phases 2–5 of the original plan**: SPA chrome fixes
  (favicon, React Router future flags, MUI X
  `pageSizeOptions`, `Cross-Origin-Opener-Policy` header
  on `/api/atoll/index`). Each phase lands with its own
  dev-log entry per AGENTS.md §5; this file is the
  Phase-1 record.
- **Audit the Session-B claims.** Session B's dev-log
  entry and the lib's `README.md` both repeat the
  "credential" misconception. README rewritten in this
  step; Session-B entry stays in history (it's a faithful
  record of what was believed at the time) but the future
  siblings should reference this file when wiring flow
  analysis. Session-E and Session-F entries already
  describe the consumer's behavior accurately.
- **Re-run §"Sign-in happy path"** verbatim. Refresh
  `127.0.0.1:5174/`. Sign in. The
  `GoogleAuthTokenProvider.tsx:133` uncaught error no
  longer fires. The chrome swaps to `<MePanel>` showing
  the signed-in email. (Per
  `dev-log/authentication/google-oauth-test-plan.md`).
- **Run the lib's Vitest suite.** `./gradlew
  :core:react:authentication:google:test`. New
  `signIn() resolves from credential fallback (defensive)`
  case + the renamed/updated existing `id_token` cases —
  total lib case count goes from 19 to 20 (8 decoder + 10
  SPI-compliance + 2 structural-mount, was 8 + 9 + 2).
  Verified: `vitest run` reports `Test Files  3 passed (3)`
  with `Tests  20 passed (20)`.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-step4-implicit-flow-idtoken-fix.md` | 2026-11-04 12:13 | New: this file. Per AGENTS.md §5, created before the first code change of Phase 1. |
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-11-04 12:14 | Phase 1 fix. `handleSuccess` reads `tokenResponse.id_token` (production field set by Google's `oauth2.initTokenClient` when scope includes `openid`) first, falling back to `tokenResponse.credential` (defensive; preserved for hypothetically-wired `<GoogleLogin>` / `useGoogleOneTapLogin` paths). Error message rewritten to match. `tokenResponse` parameter type explicit now includes both `id_token?: string` and `credential?: string`; per-field TSDoc explains the SDK-shape contract. |
| `core/react/authentication/google/src/test/GoogleAuthTokenProvider.test.tsx` | 2026-11-04 12:14 | Phase 1 test updates. Six pre-existing cases that previously asserted the credential-only path now assert the `id_token` production path. One new defensive-fallback case added: `signIn() resolves via the credential fallback (defensive)`. The SDK-shape-rejection case (`{ access_token: 'no-jwt' }`) error regex tightened from `/credential/` to `/ID token JWT/`. SPI-compliance case count: 9 → 10; total lib case count: 19 → 20. |
| `core/react/authentication/google/README.md` | 2026-11-04 12:14 | Phase 1 doc update. §"`flow: 'implicit'` only" rewritten: the SDK calls `oauth2.initTokenClient`, returns a `TokenResponse` whose `id_token` field carries the JWT ID token (the SDK always prepends `openid profile email` to scope → `id_token` is present). The doc's "the `credential` field" claim was a misread of `<GoogleLogin>`'s shape and is replaced with the truthful `id_token` description plus a historical note cross-referencing this dev-log entry. Test-row count updated: `9 SPI-compliance cases` → `10 SPI-compliance cases` in two places. |
| `core/react/authentication/google/vitest.config.ts` | 2026-11-04 12:14 | Phase 1 doc-count sync. The `// The 9 SPI-compliance cases` comment is now `// The 10 SPI-compliance cases`. Heading-only; no behavior change. |
