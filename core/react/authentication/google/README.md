# core/react/authentication/google

Provider-specific Google Identity Services implementation
of the `:core:react:authentication` `AuthTokenProvider`
SPI. **Single chokepoint for the `@react-oauth/google`
SDK version pin.** Mirror of the JVM-tier
`:core:spring:authentication:google`.

## Purpose

This sibling layers on top of
`:core:react:authentication`'s provider-agnostic SPI. It
owns:

- the JWT decoder (`decodeGoogleIdToken`) for client-side
  ID-token claim extraction (UI-side only; the BFF does
  the cryptographic verification via
  `GoogleAuthenticationProvider`);
- the `AuthenticatedUser` claim-mapping function
  (`toAuthenticatedUser`); mirrors the JVM-side
  `GoogleAuthenticationProvider.toAuthenticatedUser`
  (`core/spring/authentication/google/.../GoogleAuthenticationProvider.java`);
- the `useGoogleAuthTokenProvider` hook that drives the
  GIS popup via `@react-oauth/google`'s `useGoogleLogin`
  and implements the parent lib's SPI;
- the `<GoogleAuthProvider>` React component that mounts
  `<GoogleOAuthProvider>` + `<AuthProvider>` and is the
  canonical consumer entry point;
- the `<GoogleSignInButton>` chrome.

```
SPA mount tree
  └─ <GoogleAuthProvider clientId="...">      ← THIS LIB
       ├─ <GoogleOAuthProvider> (from @react-oauth/google)
       │   └─ <AuthProvider> (from :core:react:authentication)
       │       └─ <BrowserRouter> (consumer-specific)
       │           └─ <ShellFrame>
       │               └─ <GoogleSignInButton /> ← THIS LIB
       │               └─ <Slot authenticated={…} unauthenticated={<GoogleSignInButton/>} />
       │               └─ <MePanel />
       └─ …
```

## What this module owns

| File | Role |
|------|------|
| `src/google-jwt.ts` | `decodeGoogleIdToken(jwt)` (pure base64url → JSON); `toAuthenticatedUser(claims, providerId?)` mapping (mirrors the JVM). |
| `src/GoogleAuthTokenProvider.tsx` | `useGoogleAuthTokenProvider` hook (implements the SPI) + `GoogleAuthProvider` outer component + private `GoogleAuthProviderInner` (runs inside `<GoogleOAuthProvider>` so `useGoogleOAuth()` sees a real context; structural-ordering fix per `atoll-integration-step3-googleoauth-context-order-fix.md`). Hook wires the SDK's `<GoogleLogin>` via a private `GoogleAuthRenderContext` (re-exported hook `useGoogleAuthRenderContext`) — Path A GSM bind per `atoll-integration-step5-google-login-component-binding.md`. |
| `src/GoogleSignInButton.tsx` | Standard GIS-styled sign-in chrome. Renders the SDK's `<GoogleLogin>` directly against `onSuccess` / `onError` from the framework's `GoogleAuthRenderContext`. The legacy `label` / `className` / `disabled` / `onClick` props are `@deprecated` under Path A; new consumers use `googleLoginProps` to forward GIS-button config. Reads `useGoogleAuthRenderContext()` rather than `useAuth().signIn()` (Path A contradicts the Session-B README but the SPI stays backwards-compatible via no-op `signIn`). Cross-ref [`dev-log/authentication/atoll-integration-step5-google-login-component-binding.md`](../../../../dev-log/authentication/atoll-integration-step5-google-login-component-binding.md). |
| `src/index.ts` | Public surface re-exports. Adds the `getGoogleAuthConfig()` typed wrapper + `GoogleAuthenticationConfiguration` interface (Session I ship; replaces per-example hand-rolled fetchers). |
| `src/auth/getGoogleAuthConfig.ts` | Typed wrapper for `GET /api/auth/google/config`. The lib is the canonical TS contract owner so per-consumer regeneration is unnecessary (one field, one endpoint, hand-rolled is materially simpler). Default path `/api/auth/google/config`; injectable `path` + `fetchFn` for tests. Cross-ref [`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../../../dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md) for the architecture decision. |
| `src/test/` | Vitest suite (8 pure-decoder cases + 10 SPI-compliance cases + 2 structural-mount cases on `<GoogleAuthProvider>` + 8 typed-wrapper cases for `getGoogleAuthConfig`). The 10 SPI-compliance cases (rewritten under Path A — Step 5) split as: 1 initial-state + 1 no-op-signIn + 4 `handleSuccess` shape tests (valid credential → state; missing credential → throw; malformed JWT → throw; `handleError` no-op) + 1 signOut + 1 subscribe + 1 second-signIn no-reject + 1 write-through. Cross-refs [`dev-log/authentication/atoll-integration-step5-google-login-component-binding.md`](../../../../dev-log/authentication/atoll-integration-step5-google-login-component-binding.md) (Path A) and [`dev-log/authentication/atoll-integration-step4-implicit-flow-idtoken-fix.md`](../../../../dev-log/authentication/atoll-integration-step4-implicit-flow-idtoken-fix.md) (the misdiagnosed intermediate state). |

## Two design decisions specific to this sibling

### Strict SPI

The `AuthTokenProvider` SPI stays as the Session-3 plan
specifies (four methods). User identity propagates
through the React layer — `<GoogleAuthProvider>` reads
the hook's reactive `user` and forwards it into the
parent lib's `<AuthProvider initialUser={...}>` prop.

This required a tiny Session-A ripple:
`<AuthProvider initialUser>` is now re-synced when the
prop changes (a 4-line `useEffect(() => setUser
(initialUser), [initialUser])` addition). Documented in
`core/react/authentication/src/AuthProvider.tsx` and the
`atoll-integration-session-b-react-authentication-google.md`
dev-log entry.

### `<GoogleLogin>` from `@react-oauth/google`

The framework binds the SDK's `<GoogleLogin>` component (a
React wrapper around Google's `google.accounts.id.prompt`
+ `renderButton`). The GIS `accounts.id` flow returns
`CredentialResponse { credential, select_by, clientId }`,
where `credential` IS the JWT ID token — directly
verifiable by the JVM-side Nimbus JOSE+JWT
`DefaultJWTProcessor` (Act H.2 swapped the prior
`com.google.auth.oauth2.TokenVerifier`). This is the path
the dev-log history had as design intent since Session B
(`dev-log/authentication/atoll-integration-session-b-react-authentication-google.md`)
but the original implementation mistakenly targeted the
SDK's `useGoogleLogin({ flow: 'implicit' })` (which uses
`google.accounts.oauth2.initTokenClient`, NOT
`google.accounts.id`). Tracing that confusion is in
[`dev-log/authentication/atoll-integration-step4-implicit-flow-idtoken-fix.md`](../../../../dev-log/authentication/atoll-integration-step4-implicit-flow-idtoken-fix.md)
("the SDK always prepends `openid…` so it must include
`id_token`" — false) and the corrective bind is in
[`dev-log/authentication/atoll-integration-step5-google-login-component-binding.md`](../../../../dev-log/authentication/atoll-integration-step5-google-login-component-binding.md)
(Path A).

### The framework's `signIn()` SPI is a no-op under Path A

Programmatic sign-in trigger was never the design intent;
the GIS button rendered by `<GoogleSignInButton>` (which
mounts the SDK's `<GoogleLogin>` against `onSuccess`)
is the canonical entry point. The SPI shape is preserved
(`signIn(): Promise<void>`) so existing consumer code
calling `useAuth().signIn()` does not break; the method's
body is `Promise.resolve()`.

A future session may evolve the SPI to drop `signIn()`
entirely (breaking change, requires parent-lib ripple);
see Step 5's "Recommended next steps" for the audit.

## Version pin

`@react-oauth/google@^0.12.0` is pinned at this single
chokepoint. Bumping it:

1. Edit `core/react/authentication/google/package.json`.
2. Re-run `pnpm install` (the
   `core/react/authentication/google` Gradle module's
   `pnpmInstall` task picks up the new version).
3. Run the Vitest suite (`./gradlew
   :core:react:authentication:google:test`).
4. Audit the SDK's `TokensResponse` shape against our
   `handleSuccess` mapping (the SDK occasionally renames
   fields across minor versions).

A future migration path to a different SDK (e.g.
`@google-cloud/local-auth`, `@react-oauth/google`'s
successor, or a hand-rolled `gsi/client` wrapper) is a
single-file change confined to this lib — no consumer
ever imports `@react-oauth/google` directly.

## Public surface (`src/index.ts`)

```ts
// Hook + entry-point components
export { useGoogleAuthTokenProvider, GoogleAuthProvider, GOOGLE_PROVIDER_ID };
// Sign-in chrome
export { GoogleSignInButton };
// Internal helpers (advanced; covered by tests)
export { decodeGoogleIdToken, toAuthenticatedUser };
```

## Dependency rules

- **Single SDK chokepoint.** Only this lib depends on
  `@react-oauth/google`. Consumers (atoll shells, island
  SPAs) import from
  `archipelago-architecture-core-react-authentication-google`
  but never from `@react-oauth/google` directly.
- **No `examples/` references.** Test the
  consumer-isolation principle (per
  [`fundamentals.md`](../../../../documentation/architecture/fundamentals.md)
  §"Consumer-isolation principle"):
  `grep -r 'examples/' core/react/authentication/google/`
  must return zero. Verified in Session B's acceptance
  step.
- **React peer dep.** `react@^18.2.0` /
  `react-dom@^18.2.0`. The parent lib's peer deps cover
  transitively via the `link:` dep in `package.json`.

## Build and test

```bash
# Vitest suite: 8 pure-decoder cases + 10 SPI-compliance cases + 2 structural-mount cases on `<GoogleAuthProvider>`. See the "What this module owns" table above for the case-shape breakdown.
./gradlew :core:react:authentication:google:test

# TypeScript build (emits dist/).
./gradlew :core:react:authentication:google:buildReactLib
./gradlew :core:react:authentication:google:assemble
```

## See also

- [`core/react/authentication/README.md`](../README.md) —
  the framework-tier aggregator. Owns the SPI, the
  Bearer cache, `<AuthProvider>`, hooks, `<Slot>`,
  `<MePanel>`. This sibling consumes all of those via
  the `link:` dep + type imports.
- [`core/spring/authentication/google/README.md`](../../../spring/authentication/google/README.md) —
  the JVM-tier mirror. The `AuthenticatedUser` JSON
  shape and the claim-mapping policy are the same
  across tiers; `clientId` is the canonical
  `archipelago.security.google.client-id` value used
  by the BFF to enforce `aud`.
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md)
  §"Glossary" — `AuthProvider`-wraps-the-mount-boundary
  is the canonical horizontal concern; this sibling is
  the Google-specific concretion.
- [`dev-log/authentication/authentication-atoll-integration-plan.md`](../../../../dev-log/authentication/authentication-atoll-integration-plan.md) —
  Session 3 plan.
- [`dev-log/authentication/atoll-integration-session-b-react-authentication-google.md`](../../../../dev-log/authentication/atoll-integration-session-b-react-authentication-google.md) —
  Session B's dev-log entry (this session).


