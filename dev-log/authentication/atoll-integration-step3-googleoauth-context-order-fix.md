# Step 3 (`http://127.0.0.1:5174/` blank page) → `GoogleAuthProvider` structural-ordering bug — root cause + fix

## Summary

Walking the test plan
[`dev-log/authentication/google-oauth-test-plan.md`](google-oauth-test-plan.md)
at §Step 3 yielded a blank page + an uncaught console
exception:

```
Uncaught Error: Google OAuth components must be used within GoogleOAuthProvider
    at useGoogleOAuth (index.esm.js:51:15)
    at useGoogleLogin (index.esm.js:134:52)
    at useGoogleAuthTokenProvider (GoogleAuthTokenProvider.tsx:177:26)
    at GoogleAuthProvider (GoogleAuthTokenProvider.tsx:253:32)
```

The wiring (entrypoint, chrome, `getAtollConfig`,
`useIslands`, `<BearerForwarder>`) was correct. The fault
was inside the framework's `<GoogleAuthProvider>` itself.

### Root cause

`GoogleAuthTokenProvider.tsx` ran
`useGoogleAuthTokenProvider({ clientId, hostedDomain })`
*outside* the `<GoogleOAuthProvider>` subtree — the
JSX-only parent was rendered *after* the hook call
returned. React evaluates a component's hooks before the
JSX it returns, so `useGoogleLogin` ran with no ancestor
context provider in place and the SDK's `useGoogleOAuth`
threw. The author's Javadoc stated the intent (the SDK's
`<GoogleOAuthProvider>` is the required parent context);
the implementation reversed that ordering.

Latent bug from Session E (2026-10-29 23:00); survived
because Session E's Vitest suite mocks the SDK module
(`useGoogleLogin = vi.fn()`) so neither the
context-ancestor check nor `useGoogleLogin`'s body fires.
Production-only failure.

### The fix

Split `<GoogleAuthProvider>` into two components: an outer
that renders `<GoogleOAuthProvider clientId>`; an inner
(non-exported `GoogleAuthProviderInner`) that runs the
hook. The hook now sees an ancestor context. Public API
(`<GoogleAuthProvider>`) unchanged — consumers
(`main.tsx`, `ShellFrame.tsx`, `AtollMenu.tsx`) need no
edits.

Net-zero behaviour:

- `<StrictMode>` double-invoke unchanged —
  `<GoogleOAuthProvider>` mounts once per render, the
  inner's second hook pass sees a stable ancestor.
- The Session-A `<AuthProvider initialUser>` re-sync
  (`useEffect(() => setUser(initialUser), [initialUser])`)
  still works; `<AuthProvider>` is the inner-most wrapper
  just like before.
- No new SDK imports; the "Single SDK chokepoint" rule
  (`core/react/authentication/google/README.md`) holds.

### Constraints honored

- "Single SDK chokepoint": no consumer touches
  `@react-oauth/google`; the new inner component is
  private.
- "Consumer-isolation principle": no `examples/` import
  added in the framework lib.
- "Strict SPI": four-method `AuthTokenProvider` shape
  unchanged.
- "Slim-frontend rule": no config literal lands in
  TypeScript.
- AGENTS.md §5: filename derived from the trigger (failing
  §Step 3 `<GoogleAuthProvider>` mount), sibling to
  `step2-401-fix.md`.

## Recommended next steps

- **Re-run §Step 3 verbatim.** Refresh
  `127.0.0.1:5174/`. Expect the atoll chrome to paint in
  <1s: `<AtollMenu>` row with `Seashell island`
  `<NavLink>`; `<GoogleSignInButton>` in the slot. **No
  `Google OAuth components must be used within
  GoogleOAuthProvider` console exception.**
- **Click "Sign in with Google"** (test plan §"Sign-in
  happy path"). GIS popup opens; pick a test account; on
  success the SPA decodes the JWT and swaps
  `<GoogleSignInButton>` → `<MePanel>` showing the
  email.
- **Re-run §Step 5** after sign-in succeeds
  (`curl /api/auth/me` positive test). IT `#5` covers
  the same shape.
- **Run `./gradlew :core:react:authentication:google:test`**
  to vet the new structural-mount Vitest cases (no SDK
  mock; one smoke + one `clientId`-forwarding assertion
  on `useGoogleOAuth`). Total case count for the lib is
  now `19` (was `17`); pac-atoll SPA count unchanged.
- **Audit Session E's earlier "verification" claims.**
  Session E's dev-log entry treats the SPA wiring as
  green but the SPA-side Vitest suite also mocks the SDK
  — the hidden bug here was invisible from tests alone.
  Bare-bones browser walkthrough is required to catch
  structural-mount regressions in this lib.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-10-30 18:55 | `<GoogleAuthProvider>` split into outer (renders `<GoogleOAuthProvider>`) + private inner (`GoogleAuthProviderInner`, runs the hook). Hook now sees a real `<GoogleOAuthProvider>` ancestor at hook-call time. Javadoc rewritten with structural-invariant rationale + ASCII layout diagram + cross-reference to this dev-log entry. Public API unchanged. |
| `core/react/authentication/google/src/test/GoogleAuthProvider.test.tsx` | 2026-10-30 18:55 | New: 2 structural-mount Vitest cases (no SDK mock). (a) Smoke mount — `<GoogleAuthProvider clientId="…">` does not throw. (b) `clientId` forwarding — a child of the provider reads the forwarded `clientId` back via the SDK's `useGoogleOAuth`. Locks the structural fix into CI. |
| `core/react/authentication/google/README.md` | 2026-10-30 18:55 | "What this module owns" table: row for `GoogleAuthTokenProvider.tsx` updated to mention the outer/inner pair + cross-reference; test-row count bumped (9 → 11 cases). |
| `dev-log/authentication/google-oauth-test-plan.md` | 2026-10-30 18:55 | New §B3.5 row in "Blank-page diagnostic tree" — one-line diagnosis pointing back to this dev-log entry + the Vitest lock-in. |
| `dev-log/authentication/atoll-integration-step3-googleoauth-context-order-fix.md` | 2026-10-30 18:55 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 18:55 | Appended: initial change-log rows for this rebalance. |
| `core/react/authentication/google/vitest.config.ts` | 2026-10-30 19:05 | Added `resolve.dedupe: ['react', 'react-dom']` (mirrors the consumer's vitest config). Required for the 2 new structural-mount cases (which don't mock `@react-oauth/google`); pre-existing 9 SPI-compliance cases survive without it because they mock the SDK module entirely. |
| `dev-log/authentication/atoll-integration-step3-googleoauth-context-order-fix.md` | 2026-10-30 19:05 | Appended: this vitest-config fix row. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 19:05 | Appended: matching vitest-config row. |

