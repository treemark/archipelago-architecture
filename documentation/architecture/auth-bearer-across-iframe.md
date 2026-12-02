# Auth Bearer-across-iframe protocol

## Purpose

When an atoll SPA hosts an island SPA inside an
`<iframe src={baseUrl}>`, the iframe is a cross-origin
document. Cookies and `localStorage` are partitioned; the
two SPAs cannot share tokens through browser storage.
The atoll owns the Google sign-in flow and forwards the
resulting ID-token Bearer to trusted island iframes via
`window.postMessage`. This document captures the
contract: roles, wire format, allow-list rules, validation
order, threat model.

The protocol is the framework's atoll-shape horizontal
concern that ties `:core:react:atoll` (iframe-mount) to
`:core:react:authentication` (Bearer cache). It exists
because OAuth SPA flows cannot share tokens across the
cross-origin partition.

## Terms

- **Atoll SPA (sender)** — the host SPA. Owns the
  Google sign-in flow (`<GoogleAuthProvider>`), mounts
  islands inside `<IslandMount>` iframes, and posts the
  Bearer to trusted iframe descendants.
- **Island SPA (receiver)** — a consumer SPA framed by
  the atoll. Receives the Bearer via the protocol; the
  island's BFF independently validates the Bearer on its
  own `/api/**` calls.
- **Wire format** — a JSON object sent through
  `window.postMessage`. Discriminator field `type` is
  `'archipelago:auth:bearer'`.
- **Origin allow-list** — explicit origins only; the
  literal `'*'` is not supported on either side.

## Wire format

```ts
interface AuthBearerMessage {
    type: 'archipelago:auth:bearer';
    token: string | null;     // Google ID-token JWT; null on sign-out
    issuedAt: number;         // Wall-clock ms timestamp; informational
}
```

`postMessage`'s second argument is the explicit target
origin (matching the receiver's `event.origin`). Using
`'*'` would defeat the allow-list; the explicit form
mirrors the receiver-side pin.

## Sender (atoll side)

The atoll-side half lives in
`examples/pacific-atoll/atoll-react-ui/src/shell/
usePostMessageSender.tsx` (Session E introduced it; Session
F Phase 2 rewrote the allow-list derivation). Surface:

- `usePostMessageSender(options?)` — hook.
- `<BearerForwarder>` — render-noop wrapper for `main.tsx`.

Allowed-origins derivation (first match wins):

1. Explicit `allowedOrigins` prop (override path).
2. `useIslands()`-derived from
   `atoll.islands[*].baseUrl` (default — `new URL(baseUrl).origin` per row).
3. Empty list (safe no-op while manifest is loading).

Algorithm on each Bearer change:

1. Iterate `document.querySelectorAll('iframe')`.
2. For each iframe whose `src` parses as a URL, derive
   the origin.
3. If origin is in the allow-list,
   `iframe.contentWindow.postMessage(message, origin)`.
4. Skip self-targeting
   (`iframe.contentWindow === window.self`).

Idempotent on identical token values: a `lastSentRef`
short-circuits the loop when the bearer is unchanged
since the last emit. Sign-out still re-emits with
`token: null` because the value differs.

## Pull handshake (race fix)

The push can arrive before the island SPA registers its
listener (the iframe loads before the SPA boots), and the
sender's idempotency guard never re-sends. So after
registering its listener, a framed receiver posts
`{ type: 'archipelago:auth:bearer-request' }`
(`BEARER_REQUEST_MESSAGE_TYPE`) to `window.parent`, once per
allow-listed origin. The sender replies with the current
Bearer only if `event.origin` is allow-listed and
`event.source` is the `contentWindow` of a descendant
iframe.

## Receiver (island side)

The island-side half lives in
`core/react/authentication/src/usePostMessageReceiver.tsx`
(Session F Phase 1). Surface:

- `usePostMessageReceiver(options)` — hook.
- `<BearerMessageReceiver>` — render-noop wrapper for
  island `main.tsx`.

Validation order on each `window.message` event
(messages that fail any step are silently dropped):

1. `event.source === window.parent` — drops sibling /
   self-spoofed messages. The `window.parent` pin is
   the hostile-surface-inversion guard: a compromised
   island SPA could `window.parent.postMessage(…)` to
   inject a fake Bearer otherwise.
2. Origin in the receiver's allow-list pin.
3. `data` is an object with
   `type === 'archipelago:auth:bearer'`.
4. `issuedAt` is a number.
5. `token` is a non-null string OR `null` (sign-out).

The accepted token writes through `setBearer` — the
framework's module-level Bearer cache. `setBearer` is
idempotent on equal values (no subscriber notification),
so duplicate-dispatch is a benign no-op.

Listener cleanup runs in `useEffect`'s return so the
island SPA's runtime doesn't accumulate listeners on
re-render.

## Configuration source-of-truth

Both sides resolve their allow-list from the BFF's atoll
manifest at `/api/atoll/remotes` (`IslandDescriptor[]` with
`baseUrl` per row). The sender reads `useIslands()` from
`:core:react:atoll`; the receiver reads a per-island
trusted-origin pin (environment value or hardcoded
constant — Session G wires seashell's pin). No new BFF
endpoint is added; the existing manifest is sufficient.

## Threat model

| Threat | Mitigation |
|--------|-----------|
| Sibling frame injects fake Bearer | Sender iterates descendant iframes only; receiver drops messages where `event.source !== window.parent`. |
| Compromised island SPA sends fake Bearer to itself via `window.parent.postMessage(…)` | Receiver's `event.source === window.parent` check rejects sender-side forgery (the parent would have to be the attacker, which is the same-origin attacker below). |
| Same-origin attacker | Both sides pin explicit origins (no `'*'`). The sender's `postMessage(message, origin)` and the receiver's `event.origin` allow-list must agree. |
| Stolen Bearer replay (long-term) | Each island BFF independently verifies the Bearer (`AuthenticationFilter` in `:core:spring:authentication`). The postMessage path is not the security boundary. |
| Accidental iframe to third-party | `'*'` is not accepted; explicit origins prevent an unintended mount from receiving an ID-token. |
| Origin-spoofed iframe `src` | `new URL(rawSrc).origin` extracts the precise origin; pinning rather than substring match. |
| Sandbox token stripping | `<IslandMount>`'s default sandbox (`['allow-scripts', 'allow-same-origin']`) is the precondition for `postMessage` to function between parent and iframe; tokens cannot be stripped without breaking the protocol. |

## Wire-format source-of-truth

`BEARER_MESSAGE_TYPE: 'archipelago:auth:bearer'` and the
`AuthBearerMessage` interface are exported from
`archipelago-architecture-core-react-authentication`
(Session F Phase 1 + Phase 2). Both sides import these
symbols; one rename fires both ends at compile time.

## Sandbox tokens

The protocol relies on `<IslandMount>`'s default sandbox
tokens (`['allow-scripts', 'allow-same-origin']`). The
sender iterates descendant iframes only; sandbox
modifications that prohibit `allow-same-origin` would
break the receiver's access to its own `window.parent`
event source. Consumers that override the sandbox must
preserve these two tokens for the protocol to function.

## Cross-references

- [`dev-log/authentication/authentication-atoll-integration-plan.md` §F](../../dev-log/authentication/authentication-atoll-integration-plan.md) — the
  plan that defined this protocol's scope (sender /
  receiver / stub contract).
- [`dev-log/authentication/atoll-integration-session-f-bearer-across-iframe-protocol.md`](../../dev-log/authentication/atoll-integration-session-f-bearer-across-iframe-protocol.md) — the
  session of record (Phases 1, 2, 3).
- [`fundamentals.md` Glossary](fundamentals.md#glossary) —
  "Horizontal concern" definition; this protocol is an
  atoll-shape horizontal concern.


