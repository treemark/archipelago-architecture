# Session B — `:core:react:authentication:google` sibling

## Summary

Session B of
[`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
lands `:core:react:authentication:google`, the
**provider-specific** Google Identity Services
implementation of the parent lib's `AuthTokenProvider`
SPI. The sibling layers on top of
`:core:react:authentication` (Session A) per the
consumer-isolation principle (no `examples/`
references; verified at session end).

Scaffold landed today:

- `core/react/authentication/google/` directory tree,
  including `package.json`, `tsconfig.json`,
  `tsconfig.build.json`, `vitest.config.ts`,
  `pnpm-workspace.yaml`, `.pnpmrc`, `.gitignore`, and
  `build.gradle` mirroring the parent library's
  conventions.
- `package.json` pins `@react-oauth/google@^0.12.0` at
  this single chokepoint and `link:`s to the parent
  library. Future `:core:react:authentication:microsoft`
  / `:auth0` / `:cognito` siblings will follow the
  same shape.
- `settings.gradle` `include 'core:react:authentication:google'`
  after the `:authentication` entry with a comment
  cross-referencing the JVM-tier mirror.
- Source files:
  - `src/google-jwt.ts` — `decodeGoogleIdToken` (pure
    base64url → JSON) + `toAuthenticatedUser` mapping.
    The mapping mirrors the JVM
    `GoogleAuthenticationProvider.toAuthenticatedUser`:
    well-known claims (`sub`, `email`, `email_verified`,
    `name`, `picture`, etc.) land in named fields, the
    rest goes into `attributes`.
  - `src/GoogleAuthTokenProvider.tsx` —
    `useGoogleAuthTokenProvider` hook (SPI impl +
    reactive `user` state) + `<GoogleAuthProvider>`
    component (the canonical consumer entry point
    combining `<GoogleOAuthProvider>` + `<AuthProvider>`).
  - `src/GoogleSignInButton.tsx` — standard GIS-styled
    button reading `useAuth().signIn`.
  - `src/index.ts` — public surface re-exports.
- Tests (`src/test/`):
  - `setup.ts` — RTL jest-dom matchers.
  - `google-jwt.test.ts` — 8 pure-decoder cases
    (parses, throws on malformed, claim-mapping
    policy, custom provider-id override, optional-
    field omission).
  - `GoogleAuthTokenProvider.test.tsx` — 9 SPI-
    compliance cases with `@react-oauth/google` mocked
    (`useGoogleLogin` callback capture;
    `GoogleOAuthProvider` is a passthrough). Covers:
    start state, signIn() resolves, signIn() rejects
    (no credential, GIS error, malformed JWT),
    signOut() clears, subscribe() fires on change and
    stops after unsubscribe, two concurrent signIn()
    rejected, write-through to parent lib's module-
    level Bearer cache.
- `README.md` documenting the strict-SPI strategy, the
  `flow: 'implicit'` design choice, the version-pin
  upgrade path, public surface, dependency rules,
  build/test commands, and see-also.

## The two design decisions specific to this sibling

### Strict SPI (no additions)

The `AuthTokenProvider` SPI stays exactly as the
Session-3 plan specifies (the four methods:
`signIn() / signOut() / getBearer() / subscribe(cb)`).
User identity propagates through the React layer:
`<GoogleAuthProvider>` reads the hook's reactive
`user` and forwards it into the parent lib's
`<AuthProvider initialUser={...}>` prop.

This required a **tiny Session-A ripple**:
`<AuthProvider initialUser>` is now re-synced when
the prop changes (a 4-line addition). Documented in
`core/react/authentication/src/AuthProvider.tsx` and
on the Session-3 plan's change log. The SPI itself
did not change.

### `flow: 'implicit'` only

`useGoogleLogin({ flow: 'implicit' })` returns the ID
token JWT directly (the `credential` field) which the
parent JVM `GoogleAuthenticationProvider` validates
via `com.google.auth.oauth2.TokenVerifier`. The
`flow: 'auth-code'` alternative requires a server-side
token exchange — out of scope for this session. A
future sibling could land a `flow: 'auth-code'`
provider if a consumer ever needs grant types beyond
`openid+email+profile`.

## Recommended next steps

- **Session C** — `:core:spring:authentication` learns
  `MeController` (`GET /api/auth/me`). The DTO's JSON
  shape will mirror this lib's `AuthenticatedUser`
  verbatim (cross-tier JSON contract preservation per
  the JVM-tier experience). RFC #4 in the Session-3
  plan's "Risks" — confirm `/api/auth/me` shows up in
  the static OpenAPI output on the `auth` tag.
- **Session D** — Pac-atoll BFF adds the
  `:core:spring:authentication:google` JVM sibling
  plus `SecurityFilterChain`. The BFF validates the
  Bearer the SPA forwards; the SPA's
  `<GoogleSignInButton>` already drives the OAuth
  flow end-to-end.
- **Risk verification:** `grep -r 'examples/'
  core/react/authentication/google/` (filter to source
  files) returns zero — the consumer-isolation
  principle (`documentation/architecture/fundamentals.md`)
  holds for this sibling.
## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/google/.gitignore` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/.pnpmrc` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/pnpm-workspace.yaml` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/tsconfig.json` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/tsconfig.build.json` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/vitest.config.ts` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/package.json` | 2026-10-29 15:00 | New. Pins `@react-oauth/google@^0.12.0` + `link:` to parent. |
| `core/react/authentication/google/build.gradle` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/src/google-jwt.ts` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/src/GoogleAuthTokenProvider.tsx` | 2026-10-29 15:00 | New. Hook + wrapper component. |
| `core/react/authentication/google/src/GoogleSignInButton.tsx` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/src/index.ts` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/src/test/setup.ts` | 2026-10-29 15:00 | New. |
| `core/react/authentication/google/src/test/google-jwt.test.ts` | 2026-10-29 15:00 | New. 8 cases. |
| `core/react/authentication/google/src/test/GoogleAuthTokenProvider.test.tsx` | 2026-10-29 15:00 | New. 9 cases. |
| `core/react/authentication/google/README.md` | 2026-10-29 15:00 | New. |
| `core/react/authentication/src/AuthProvider.tsx` | 2026-10-29 15:00 | Session-A ripple: 4-line `useEffect(() => setUser(initialUser), [initialUser])` addition. |
| `settings.gradle` | 2026-10-29 15:00 | Appended: `include 'core:react:authentication:google'` after `:authentication`. |
| `dev-log/authentication/atoll-integration-session-b-react-authentication-google.md` | 2026-10-29 15:00 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 15:00 | Appended: 19 Session-B rows + the Session-A ripple row to the Change log. |

