// core/react/authentication — island-side half of the
// Bearer-across-iframe protocol. Sits opposite the atoll-
// side sender (`usePostMessageSender.tsx` in the atoll
// SPA; Session F's Phase 2 imports these wire-format
// symbols from this lib as the single source of truth).
//
// The receiver runs in an island SPA mounted inside an
// <iframe src={baseUrl}> hosted by an atoll SPA. The
// atoll owns the Google sign-in flow and posts the
// resulting ID-token Bearer to each trusted iframe via
// `window.postMessage`. Because the iframe is a cross-
// origin document, the island cannot read cookies /
// localStorage from the parent and relies on this hook
// to receive the Bearer.
//
// Operational independence per
// `documentation/architecture/fundamentals.md` §"Modularity
// over monolithic": the atoll never makes a network call
// to the island BFF for the Bearer; the island BFF
// independently verifies the Bearer when its own APIs
// are hit. The receiver therefore only fills the SPA-side
// cache — the BFF-side validation (`AuthenticationFilter`
// in `:core:spring:authentication`) is the security
// boundary, not anything the receiver does.
//
// Wire-format + message-type pin live here so the
// atoll-side sender can round-trip literal-for-literal.
// The discriminator `type` field is required so a stray
// event of the wrong shape does not trigger a Bearer
// write.

import { useEffect } from 'react';
import { setBearer } from './AuthContext';

/**
 * Wire-format message type tag. Single source of truth;
 * the atoll-side sender (in
 * `examples/pacific-atoll/atoll-react-ui/src/shell/
 *  usePostMessageSender.tsx`) imports this same constant
 * in Session F's Phase 2. Renaming either side without
 * updating the other would silently break the protocol
 * at runtime — the integration tests on each side pin
 * the literal to `'archipelago:auth:bearer'` so a rename
 * fires before the receiver breaks.
 */
export const BEARER_MESSAGE_TYPE = 'archipelago:auth:bearer' as const;

/**
 * The wire-format shape sent via `postMessage`. Round-
 * trips identical to the atoll-side definition; only the
 * `type` discriminator differs (the atoll writes, the
 * island reads). `issuedAt` is informational — receivers
 * do NOT trust it for validity; the BFF's `/api/auth/me`
 * validates Bearer expiry independently.
 */
export interface AuthBearerMessage {
    type: typeof BEARER_MESSAGE_TYPE;
    /** Current Bearer (Google ID-token JWT), or `null` after sign-out. */
    token: string | null;
    /** Wall-clock millisecond timestamp at send time (informational). */
    issuedAt: number;
}

/** Island → atoll request: "send me the current Bearer". */
export const BEARER_REQUEST_MESSAGE_TYPE =
    'archipelago:auth:bearer-request' as const;

export interface AuthBearerRequestMessage {
    type: typeof BEARER_REQUEST_MESSAGE_TYPE;
}

export interface BearerReceiverProps {
    /**
     * Origin allow-list. Messages whose `event.origin`
     * is not in this list are silently dropped. Explicit
     * origins are required: an attacker who has
     * compromised the island SPA could postMessage a
     * fake Bearer to itself via
     * `window.parent.postMessage(…)`; pinning `window.
     * parent`'s origin (combined with the `event.source
     * === window.parent` check below) rejects that
     * vector. Empty array = safe no-op default until
     * Session G wires the per-island trusted-origin
     * list (likely a single trusted-origin constant
     * read from the island SPA's env at mount time).
     */
    allowedOrigins: ReadonlyArray<string>;
}

/**
 * Island-side receiver hook. Registers a
 * `window.message` listener on mount; dispatches well-
 * formed messages from a parent frame whose origin is
 * allow-listed into the framework's module-level Bearer
 * cache (`AuthContext.setBearer`).
 *
 * Must be called inside a render function that lives
 * under an `<AuthProvider>`. The `<BearerMessageReceiver>`
 * render-noop wrapper component is the canonical mount:
 * `main.tsx` of the island SPA wires
 * `<BearerMessageReceiver allowedOrigins={[…]}/>` next
 * to its `<AuthProvider>`.
 */
export function usePostMessageReceiver(
    options: BearerReceiverProps,
): void {
    useEffect(() => {
        if (typeof window === 'undefined') {
            // SSR / no-DOM defensive guard.
            return;
        }
        const handler = (event: MessageEvent): void => {
            // Reject anywhere other than the direct
            // parent frame. Also a hostile-surface
            // inversion: a compromised island SPA could
            // `window.parent.postMessage(…)` to inject a
            // fake Bearer if the source check were
            // absent.
            if (event.source !== window.parent) {
                return;
            }
            // Allow-list (empty = safe no-op). Arch doc
            // forbids `'*'` for the same reason the
            // sender forbids it.
            if (options.allowedOrigins.length === 0) {
                return;
            }
            if (!options.allowedOrigins.includes(event.origin)) {
                return;
            }
            // Strict payload validation. Anything that is
            // not an object with `type === BEARER_MESSAGE_TYPE`
            // is dropped silently.
            const data = event.data;
            if (typeof data !== 'object' || data === null) {
                return;
            }
            if (
                (data as { type?: unknown }).type !==
                BEARER_MESSAGE_TYPE
            ) {
                return;
            }
            const candidate = data as Partial<AuthBearerMessage>;
            if (typeof candidate.issuedAt !== 'number') {
                return;
            }
            // Token must be either a non-null string or
            // explicitly `null` (sign-out). Any other
            // type — number, boolean, undefined, object —
            // drops the message.
            if (
                candidate.token !== null &&
                typeof candidate.token !== 'string'
            ) {
                return;
            }
            // `setBearer` is itself idempotent on equal
            // values (no subscriber notification), so a
            // duplicate postMessage is a benign no-op.
            setBearer(candidate.token);
        };
        window.addEventListener('message', handler);
        // Pull handshake: the atoll's push can land before this
        // listener exists (iframe loads before the SPA boots),
        // so ask the parent to re-send. Framed + explicit
        // origins only; never '*'.
        if (
            window.parent !== window.self &&
            options.allowedOrigins.length > 0
        ) {
            const request: AuthBearerRequestMessage = {
                type: BEARER_REQUEST_MESSAGE_TYPE,
            };
            for (const origin of options.allowedOrigins) {
                window.parent.postMessage(request, origin);
            }
        }
        return () => {
            window.removeEventListener('message', handler);
        };
    }, [options.allowedOrigins]);
}

/**
 * Render-noop wrapper component. Calls
 * `usePostMessageReceiver` inside a React-component
 * render function (where hooks must be called) and
 * returns `null`. Lets `main.tsx` declare the hook once
 * at mount time:
 *
 *     <AuthProvider provider={…}>
 *       <BearerMessageReceiver allowedOrigins={[…]}/>
 *       <HomePage/>
 *     </AuthProvider>
 */
export function BearerMessageReceiver(
    props: BearerReceiverProps,
): null {
    usePostMessageReceiver(props);
    return null;
}

