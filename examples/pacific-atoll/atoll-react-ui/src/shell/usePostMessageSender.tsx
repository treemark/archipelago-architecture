// shell/usePostMessageSender.tsx — atoll-side half of the
// Bearer-across-iframe protocol (formalised at Session F of
// `dev-log/authentication/authentication-atoll-integration-plan.md`).
//
// When a hosted island SPA mounts inside an `<iframe src={baseUrl}>`
// rendered by pacific-atoll's `<IslandMount>`, the iframe is a
// cross-origin document and cannot read cookies / localStorage
// from the parent. The atoll owns the Google sign-in flow and
// owns the resulting ID-token Bearer; islands must receive the
// Bearer via `window.postMessage` from the parent. This hook is
// the atoll-side sender.
//
// The receiver-side contract is documented in Session F; Session G's
// seashell near-clone consumes this single shape. Until Session F
// lands, this module hardcodes the message type — the formal
// protocol doc will move it to a `core/react/atoll/` framework lib.
//
// The hook is also exported via a `<BearerForwarder>` render-noop
// component so `main.tsx` can declare it once at mount time without
// having to thread React refs around the mount tree.

import * as React from 'react';
import { useBearerToken } from 'archipelago-architecture-core-react-authentication';

/** Wire-format message type tag. Session F formalises this string. */
export const BEARER_MESSAGE_TYPE = 'archipelago:auth:bearer' as const;

/** The wire-format shape sent via `postMessage`. Session F's protocol doc. */
export interface AuthBearerMessage {
    type: typeof BEARER_MESSAGE_TYPE;
    /** The current Bearer (Google ID-token JWT), or `null` after sign-out. */
    token: string | null;
    /** Wall-clock millisecond timestamp at send time (informational; receivers use Bearer expiry validation). */
    issuedAt: number;
}

export interface UsePostMessageSenderOptions {
    /**
     * Origin allow-list. The hook only sends to `<iframe>` elements
     * whose `src` URL origin matches an entry exactly. The literal
     * `'*'` is rejected — explicit origins are required so a future
     * accidental iframe to a third-party domain cannot receive an
     * ID-token. Empty array = safe no-op default before Session F
     * wires the BFF-driven config source.
     */
    allowedOrigins: ReadonlyArray<string>;
}

/**
 * Atoll-side sender hook. Subscribes to the framework's Bearer
 * cache via `useBearerToken()` and posts the latest value to every
 * hosted `<iframe>` whose origin is in the allow-list.
 *
 * Must be called inside a render function that lives under an
 * `<AuthProvider>`. The framework's `<GoogleAuthProvider>` is the
 * canonical mount.
 *
 * Idempotent on identical token values: a `lastSentRef` short-circuits
 * the postMessage loop when the bearer hasn't changed since the last
 * emit. Sign-out still re-emits with `token: null` because the value
 * differs.
 */
export function usePostMessageSender(
    options: UsePostMessageSenderOptions,
): void {
    const token = useBearerToken();
    const lastSentRef = React.useRef<string | null | undefined>(undefined);

    React.useEffect(() => {
        if (typeof document === 'undefined') {
            // SSR / no-DOM defensive.
            return;
        }
        if (options.allowedOrigins.length === 0) {
            // Safe no-op default until Session F wires the
            // BFF-driven allow-list config.
            return;
        }
        if (token === lastSentRef.current) {
            // Idempotent: identical token means the iframe's
            // listener already received this value (or the first
            // mount succeeded). Skip the redundant postMessage.
            return;
        }
        lastSentRef.current = token;

        const iframes = document.querySelectorAll('iframe');
        const message: AuthBearerMessage = {
            type: BEARER_MESSAGE_TYPE,
            token,
            issuedAt: Date.now(),
        };
        iframes.forEach((iframe) => {
            const rawSrc = iframe.src;
            if (!rawSrc) return;
            let origin: string;
            try {
                origin = new URL(rawSrc).origin;
            } catch {
                // iframe src isn't a parseable URL — skip.
                return;
            }
            if (!options.allowedOrigins.includes(origin)) return;
            const targetWindow = iframe.contentWindow;
            if (!targetWindow || targetWindow === window.self) return;
            // `origin` is the second arg of postMessage — restricts
            // delivery to the target origin only. Using `'*'`
            // here would defeat the allow-list; the explicit
            // origin mirrors the source-side check.
            targetWindow.postMessage(message, origin);
        });
    }, [token, options.allowedOrigins]);
}
/**
 * Render-noop wrapper component. Calls `usePostMessageSender`
 * inside a React-component render function (where hooks must be
 * called) and returns `null`. Lets `main.tsx` declare the hook
 * once at mount time:
 *
 *     <GoogleAuthProvider clientId={...}>
 *       <BearerForwarder allowedOrigins={[]} />
 *       <BrowserRouter>...</BrowserRouter>
 *     </GoogleAuthProvider>
 *
 * with no extra prop-drilling.
 */
export interface BearerForwarderProps extends UsePostMessageSenderOptions {}

export function BearerForwarder(props: BearerForwarderProps): null {
    usePostMessageSender(props);
    return null;
}

