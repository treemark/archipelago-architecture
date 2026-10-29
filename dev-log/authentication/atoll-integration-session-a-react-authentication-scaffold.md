# Session A — `:core:react:authentication` scaffold

## Summary

Session A of
[`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
executes the framework-tier SPA auth lib that the plan
specifies. The library is **provider-agnostic** — no IdP
deps, no IdP choice. Concrete provider siblings
(`:google` first; future `:microsoft`, `:auth0`, etc.)
land in separate sibling modules in subsequent sessions.

Lib landed today:

- `core/react/authentication/` directory tree, including
  `package.json`, `tsconfig.json`, `tsconfig.build.json`,
  `vitest.config.ts`, `pnpm-workspace.yaml`, `.pnpmrc`,
  `.gitignore`, and `build.gradle` mirroring the
  `core/react/routing/` analog (the closest sibling shape:
  a separate pnpm lib with the same plugin conventions,
  but with a Vitest suite included since this lib has
  non-trivial runtime).
- `settings.gradle` `include 'core:react:authentication'`
  added after the existing `core:react:atoll` entry with a
  comment block cross-referencing Session B.
- Source files:
  - `src/types.ts` — `AuthenticatedUser` (JSON mirror of
    the JVM `AuthenticatedUser` record), `AuthTokenProvider`
    SPI, `AuthState` (the `useAuth()` return shape), and
    `SignedInState`.
  - `src/AuthContext.ts` — module-level Bearer cache +
    subscriber set. SDK-agnostic. Exports
    `getBearer` / `setBearer` / `subscribeBearer`.
  - `src/AuthProvider.tsx` — React Context
    (`AuthStateContext`) + the `<AuthProvider>` component
    that takes a `provider: AuthTokenProvider` and drives
    re-renders on identity and Bearer changes.
  - `src/useAuth.ts` — `useAuth()` hook, throws if called
    outside `<AuthProvider>`.
  - `src/useBearerToken.ts` — low-cost Bearer subscription
    for `api/client.ts`-style middleware.
  - `src/Slot.tsx` — children-prop authenticated /
    unauthenticated switch.
  - `src/MePanel.tsx` — horizontal chrome "Signed in as
    `<email>` — sign out".
  - `src/index.ts` — public surface re-exports.
- Tests (`src/test/`):
  - `setup.ts` — RTL matchers.
  - `AuthContext.test.ts` — 7 cases covering set/clear,
    subscribe/unsubscribe, immediate-fire, no-op on
    same-value, and subscriber-error isolation.
  - `Slot.test.tsx` — 3 cases: unauthenticated render,
    authenticated render, throw-outside-`<AuthProvider>`.
- `README.md` documenting the contract, the two-context
  pattern, dependency rules, and the public surface.

The **two-context pattern** explicitly distinguishes:

1. The SDK-agnostic module-level Bearer cache
   (`AuthContext.ts`) — usable from non-React code.
2. The React-side auth state Context
   (`AuthProvider.tsx` / `AuthStateContext`) — drives
   React re-renders on identity changes.

The `<AuthProvider>` mount effect links the two: it
subscribes to the provider's Bearer changes and writes
through to the module cache, so `getBearer()` outside
React always reflects the latest state.

### Subscribe semantics (Session-A fix)

`subscribeBearer(cb)` does **not** fire immediately with
the current value. It invokes `cb` on every subsequent
`setBearer` call until the returned unsubscribe is
called. Consumers wanting the initial snapshot call
`getBearer()` once (the `useState(() => getBearer())`
pattern; React's `useSyncExternalStore` is the
canonical reference). This matches React's
external-store contract and avoids double-notification
footguns.

The session-A draft initially used a "fire-on-subscribe"
UX crutch; the Vitest suite caught it (5 cache tests
expected an absent initial fire). The contract was
tightened to the React-idiomatic split before commit.
`useBearerToken` already followed the correct pattern, so
no hook-layer API change was needed.

### Session-B ripple (2026-10-29 15:00)

Session B's `<GoogleAuthProvider>` needed a way to
forward the post-sign-in user identity into the
parent's `<AuthProvider initialUser={...}>`. Session-A's
draft captured `initialUser` only at mount; two changes:

1. `<AuthProvider>` now re-syncs `user` state when the
   `initialUser` prop changes (4-line
   `useEffect(() => setUser(initialUser), [initialUser])`
   addition). Session A's tests still pass.
2. `__resetBearerCacheForTests` is now exported from
   `index.ts` with a `__`-prefixed naming convention
   signaling test-only use. Required by
   `:core:react:authentication:google`'s SPI-tests to
   reset the module-level cache between cases.

Together these changes let `<GoogleAuthProvider>` mount
without losing its identity, sign the user in/out
reactively, and isolate test state across cases. The
SPI itself is unchanged.

## Recommended next steps

- **Session B** — `:core:react:authentication:google`
  sibling. Implements the `AuthTokenProvider` SPI using
  `@react-oauth/google`. Single chokepoint for SDK
  version pinning (per the pagination lib's "version
  policy precedent"). The provider parses the JWT claims
  to derive the `AuthenticatedUser` and pushes both
  Bearer + user through `:core:react:authentication`'s
  cache + React context.
- **Session C** — `core:spring:authentication` learns
  `MeController` (`GET /api/auth/me`). The `MeResponse`
  DTO's JSON shape mirrors
  `core/react/authentication/src/types.ts`'s
  `AuthenticatedUser` verbatim.
- **Risk verification:** `grep -r 'examples/'
  core/react/authentication/` (filter to source files)
  returns zero — the `consumer-isolation principle`
  (`documentation/architecture/fundamentals.md` line
  91–122) holds for this lib.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/authentication/.gitignore` | 2026-10-29 14:30 | New. |
| `core/react/authentication/.pnpmrc` | 2026-10-29 14:30 | New. |
| `core/react/authentication/pnpm-workspace.yaml` | 2026-10-29 14:30 | New. |
| `core/react/authentication/tsconfig.json` | 2026-10-29 14:30 | New. |
| `core/react/authentication/tsconfig.build.json` | 2026-10-29 14:30 | New. |
| `core/react/authentication/vitest.config.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/package.json` | 2026-10-29 14:30 | New. |
| `core/react/authentication/build.gradle` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/types.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/AuthContext.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/AuthProvider.tsx` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/useAuth.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/useBearerToken.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/Slot.tsx` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/MePanel.tsx` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/index.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/test/setup.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/test/AuthContext.test.ts` | 2026-10-29 14:30 | New. |
| `core/react/authentication/src/test/Slot.test.tsx` | 2026-10-29 14:30 | New. |
| `core/react/authentication/README.md` | 2026-10-29 14:30 | New. |
| `settings.gradle` | 2026-10-29 14:30 | Appended: `include 'core:react:authentication'` after `:atoll`. |
| `dev-log/authentication/atoll-integration-session-a-react-authentication-scaffold.md` | 2026-10-29 14:30 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-29 14:30 | Appended: Session A completion row to the Change log. |
