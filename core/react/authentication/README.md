# core/react/authentication

Provider-agnostic SPA authentication library. Owns the
`AuthTokenProvider` SPI, the module-level Bearer cache, the
React-side `<AuthProvider>` mount, and the `<Slot>` /
`<MePanel>` chrome. Knows about identity, **not**
authorization.

## Purpose

React-tier mirror of
[`core/spring/authentication`](../spring/authentication/README.md).
Owns:

- the `AuthTokenProvider` SPI that concrete IdP siblings
  (`:core:react:authentication:google` first; future
  `:microsoft`, `:auth0`, etc.) implement;
- the SDK-agnostic module-level Bearer cache so non-React
  code (the consumer's `api/client.ts` Bearer-injection
  middleware) reads the current token without coupling to
  React's renderer;
- the `<AuthProvider>` React component that mounts the
  concrete provider and drives re-renders on user-identity
  and Bearer changes;
- the `useAuth` / `useBearerToken` / `<Slot>` / `<MePanel>`
  consumer-facing surface.

```
SPA mount tree
  └─ <AuthProvider provider={GoogleAuthTokenProvider}>    ← this lib
       ├─ <BrowserRouter> (consumer-specific)
       │   └─ <ShellFrame> (atoll- or island-specific)
       │       └─ <MePanel />                            ← this lib
       │       └─ <Slot authenticated={…} unauthenticated={…} /> ← this lib
       │            └─ consumer content
       └─ api/client.ts (consumes getBearer() from this lib)
```

## What this module owns

| File | Role |
|------|------|
| `src/types.ts` | `AuthenticatedUser` (JVM-mirror JSON shape), `AuthTokenProvider` SPI, `AuthState` (`useAuth()` return shape), `SignedInState`. |
| `src/AuthContext.ts` | Module-level Bearer cache + subscriber set. SDK-agnostic; works outside React. Exports `getBearer` / `setBearer` / `subscribeBearer`. |
| `src/AuthProvider.tsx` | React Context (`AuthStateContext`) and the `<AuthProvider>`; reconciles the module cache on mount and subscribes to the concrete provider. |
| `src/useAuth.ts` | `useAuth()` hook — returns `{ user, signIn, signOut, getBearer }`. Throws if outside `<AuthProvider>`. |
| `src/useBearerToken.ts` | `useBearerToken()` hook — low-cost Bearer subscription for raw-token reads. |
| `src/Slot.tsx` | Children-prop authenticated / unauthenticated switch. |
| `src/MePanel.tsx` | Horizontal chrome — "Signed in as `<email>` — sign out". `null` when signed out. |
| `src/usePostMessageReceiver.tsx` | Island-side half of the Bearer-across-iframe protocol. Listener over `window.message`, validates `event.source === window.parent` + origin allow-list + `type` discriminator, calls `setBearer`. Also exports the wire-format pin (`BEARER_MESSAGE_TYPE` + `AuthBearerMessage`). |
| `src/index.ts` | Public surface re-exports. |
| `src/test/` | Vitest suite: 7 cache cases + 3 `<Slot>` cases + 12 receiver cases. |

## What this module is NOT

### Not a concrete IdP

Provider-agnostic. No Google deps, no Auth0 deps, no
Microsoft deps. The Google implementation lands in Session
B at `:core:react:authentication:google`. To swap
providers, depend on a different sibling — never edit this
module.

### Not authorization

Authentication proves **who** the caller is. Authorization
decides **what** they can do. This lib owns the former; the
latter (RBAC, tenancy) belongs to a separate concern. No
role / permission / tenancy plumbing; the
`AuthenticatedUser.attributes` map is opaque and reserved
for forward-compatibility.

### Not atoll-specific

The framework's Glossary names `AuthProvider`-wraps-the-mount
as an **atoll-shape** horizontal concern. The implementation
lives here in `core/` precisely because it's horizontal.
Pacific-atoll consumes this lib; any future atoll does the
same. The same `AuthProvider` mounts the seashell-island
SPA when framed in pac-atoll — the SPA falls back to a
direct IdP flow when run standalone (Session G's
`<SignInShell>` concretion).

## The two-context pattern

Two distinct "contexts" coexist intentionally:

1. **Module-level Bearer cache** (`src/AuthContext.ts`) —
   holds the `string | null` Bearer. Exposed via
   `getBearer()` / `setBearer(token | null)` /
   `subscribeBearer(cb)`. SDK-agnostic; usable from any
   non-React code.
2. **React-side auth state** (`src/AuthProvider.tsx`) —
   holds `AuthState` (`{ user, signIn, signOut, getBearer }`).
   Drives React re-renders via `useContext`.

`<AuthProvider>`'s mount effect reconciles the cache with
the concrete provider and subscribes to Bearer changes.
After mount:

- A `<Slot>` re-renders when user identity changes
  (`AuthStateContext.value.user` flips).
- A Bearer-injection middleware reading `getBearer()`
  outside React also sees the latest value
  (`subscribeBearer` works without a render context).

The split exists because the Bearer is needed in two
places with different update props — React components want
re-renders on user state; the middleware wants the token
without React state churn.

### Subscribe semantics

`subscribeBearer(cb)` does **not** fire immediately with
the current value. It invokes `cb` on every subsequent
`setBearer` call until the returned unsubscribe
function is called. Consumers wanting the initial snapshot
call `getBearer()` once (the
`useState(() => getBearer())` pattern; React's
`useSyncExternalStore` follows the same split). This
matches React's external-store contract and avoids
double-notification footguns in tight subscription loops.

The session-A draft initially used a "fire-on-subscribe"
UX crutch; the Vitest suite caught it (5 cache tests
expected an absent initial fire), so the contract was
tightened to the React-idiomatic split before commit. The
`useBearerToken` hook already followed the correct
pattern (`useState(() => getBearer())` + nullary
`subscribeBearer(setToken)`), so no API change was
needed at the hook layer.

## Public surface (`src/index.ts`)

```ts
// Types
export type { AuthenticatedUser, AuthTokenProvider,
              AuthState, SignedInState };
// Module-level Bearer cache
export { getBearer, setBearer, subscribeBearer };
// Test-only cache reset (the `__` prefix signals test
// use; downstream consumers like
// :core:react:authentication:google's SPI tests need it
// to clear the module-level state between cases)
export { __resetBearerCacheForTests };
// React-side
export { AuthProvider };
export { useAuth };
export { useBearerToken };
export { Slot };
export { MePanel };
// Bearer-across-iframe protocol (Session F).
export { BEARER_MESSAGE_TYPE };
export type { AuthBearerMessage, BearerReceiverProps };
export { usePostMessageReceiver, BearerMessageReceiver };
```

## Bearer-across-iframe protocol (Session F)

When an atoll SPA hosts an island SPA inside an
`<iframe src={baseUrl}>`, the iframe is a cross-origin
document and cannot share cookies / localStorage with
the parent. The atoll owns the Google sign-in flow and
posts the resulting ID-token Bearer to each trusted
iframe via `window.postMessage`. This lib owns the
protocol's receiver half + the wire-format pin so both
sides of the protocol reference a single canonical
home:

- **`BEARER_MESSAGE_TYPE: 'archipelago:auth:bearer'`** —
  the discriminator tag the atoll SPA writes and the
  island SPA reads. Exported as a `const` (not a
  string literal at the call site) so a rename fires
  both ends at compile time.
- **`AuthBearerMessage`** — the wire-format shape
  (`{ type, token, issuedAt }`). Strictly typed; the
  receiver rejects payloads whose `type` does not
  match.
- **`usePostMessageReceiver({ allowedOrigins })`** —
  the island-side receiver hook. Registers a
  `window.message` listener; drops messages whose
  `event.source` is not `window.parent`, whose
  `event.origin` is not in the allow-list, or whose
  `data` shape is malformed; routes the parsed token
  through `setBearer` so `<AuthProvider>` /
  `useBearerToken()` see it.
- **`<BearerMessageReceiver>`** — the render-noop
  component wrapping the hook for one-line `main.tsx`
  mount points.

The matching atoll-side sender today inlines a copy of
the wire-format shapes; Session F's Phase 2 replaces
that copy with imports from this lib. Full protocol
spec (allow-list rationale, sender algorithm, threat
model) lives at
[`documentation/architecture/auth-bearer-across-iframe.md`](../../../../documentation/architecture/auth-bearer-across-iframe.md).

## Dependency rules

- **Provider-agnostic.** No third-party IdP deps. Concrete
  providers live in `:core:react:authentication:<idp>`
  siblings.
- **No `examples/` references.** Test the
  consumer-isolation principle (per
  [`fundamentals.md`](../../../../documentation/architecture/fundamentals.md)
  §"Consumer-isolation principle"):
  `grep -r 'examples/' core/react/authentication/` must
  return zero. Verified in Session A's acceptance step.
- **React peer dep.** `react@^18.2.0` /
  `react-dom@^18.2.0` to match `core/react/*`.

## Build and test

```bash
# Vitest suite (cache + Slot tests).
./gradlew :core:react:authentication:test
# TypeScript build (emits dist/).
./gradlew :core:react:authentication:buildReactLib
./gradlew :core:react:authentication:assemble
```

## See also

- [`core/spring/authentication/README.md`](../spring/authentication/README.md) —
  JVM-tier mirror. The `AuthenticatedUser` JSON shape and
  provider SPI's `signIn` / `signOut` / `getBearer`
  semantics mirror each other across tiers.
- [`core/react/routing/README.md`](../routing/README.md) —
  sibling horizontal-concern lib at the React tier; closely
  mirrors this lib's gradle and pnpm wiring without the
  Vitest suite.
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md)
  §"Glossary" — `AuthProvider`-wraps-the-mount-boundary is
  the canonical horizontal concern; this lib is its
  framework-tier home.
- [`dev-log/authentication/authentication-atoll-integration-plan.md`](../../../../dev-log/authentication/authentication-atoll-integration-plan.md) —
  Session 3 plan.
- [`dev-log/authentication/atoll-integration-session-a-react-authentication-scaffold.md`](../../../../dev-log/authentication/atoll-integration-session-a-react-authentication-scaffold.md) —
  Session A's dev-log entry (this session).

