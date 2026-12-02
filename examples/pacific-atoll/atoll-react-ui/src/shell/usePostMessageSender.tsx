// shell/usePostMessageSender.tsx — atoll-side half of the
// Bearer-across-iframe protocol (formalised at
// `documentation/architecture/auth-bearer-across-iframe.md`).
//
// When a hosted island SPA mounts inside an `<iframe src={baseUrl}>`
// rendered by pacific-atoll's `<IslandMount>`, the iframe
// is a cross-origin document and cannot read cookies /
// localStorage from the parent. The atoll owns the Google
// sign-in flow and owns the resulting ID-token Bearer;
// islands must receive the Bearer via `window.postMessage`
// from the parent. This hook is the atoll-side sender.
//
// Session F Phase 2 lifts the wire-format types
// (`BEARER_MESSAGE_TYPE` + `AuthBearerMessage`) into
// `:core:react:authentication` so the sender and the
// island-side receiver reference one canonical home; this
// file imports them instead of redeclaring. Phase 2 also
// derives the default `allowedOrigins` from the BFF's
// `/api/atoll/remotes` manifest (via `useIslands()`), so
// `main.tsx` no longer passes the empty-array no-op prop.

import * as React from 'react';
import { useBearerToken } from 'archipelago-architecture-core-react-authentication';
import {
    BEARER_MESSAGE_TYPE,
    BEARER_REQUEST_MESSAGE_TYPE,
    type AuthBearerMessage,
} from 'archipelago-architecture-core-react-authentication';
import { useIslands } from 'archipelago-architecture-core-react-atoll';

export interface UsePostMessageSenderOptions {
    /**
     * Optional origin override. When supplied, takes
     * precedence over the manifest-derived default
     * (`useIslands()`-derived from
     * `atoll.islands[*].baseUrl`). Empty array = explicit
     * "send to nobody" override; pin explicit origins;
     * `'*'` is NOT supported (mirrors the receiver-side
     * rejection rationale).
     */
    allowedOrigins?: ReadonlyArray<string>;
}

/**
 * Converts the manifest rows into the origin strings
 * used by `postMessage`'s second arg + the receiver's
 * `event.origin` check. `new URL(baseUrl).origin` is
 * the exact value the receiver sees; pinning it
 * precisely means the source-side allow-list and
 * receiver-side allow-list round-trip verbatim.
 * Malformed `baseUrl` rows are skipped silently
 * (those rows won't render iframe-mounts anyway).
 */
function deriveOriginsFromManifest(
    islands: ReadonlyArray<{ baseUrl: string }> | null,
): ReadonlyArray<string> {
    if (!islands) {
        return [];
    }
    const out: string[] = [];
    for (const island of islands) {
        try {
            out.push(new URL(island.baseUrl).origin);
        } catch {
            // Malformed `baseUrl`. Skip silently.
        }
    }
    return out;
}

/**
 * Atoll-side sender hook. Subscribes to the framework's
 * Bearer cache via `useBearerToken()` and posts the
 * latest value to every hosted `<iframe>` whose origin
 * is in the effective allow-list.
 *
 * The effective allow-list is the explicit
 * `allowedOrigins` prop when supplied; otherwise it is
 * derived from the BFF's `/api/atoll/remotes` manifest
 * via `useIslands()`. An empty effective list is a safe
 * no-op (the effect short-circuits before the DOM scan).
 *
 * Must be called inside a render function that lives
 * under an `<AuthProvider>`. The framework's
 * `<GoogleAuthProvider>` is the canonical mount.
 *
 * Idempotent on identical token values: a `lastSentRef`
 * short-circuits the postMessage loop when the bearer
 * hasn't changed since the last emit. Sign-out still
 * re-emits with `token: null` because the value differs.
 */
export function usePostMessageSender(
    options: UsePostMessageSenderOptions = {},
): void {
    const token = useBearerToken();
    const islands = useIslands();
    const lastSentRef = React.useRef<string | null | undefined>(undefined);

    // Memoized derivation: re-derives only when the
    // manifest rows change.
    const derivedOrigins = React.useMemo(
        () => deriveOriginsFromManifest(islands),
        [islands],
    );
    const effectiveOrigins: ReadonlyArray<string> =
        options.allowedOrigins ?? derivedOrigins;

    React.useEffect(() => {
        if (typeof document === 'undefined') {
            // SSR / no-DOM defensive.
            return;
        }
        if (effectiveOrigins.length === 0) {
            // Safe no-op: manifest not yet loaded (or no
            // islands configured), or no iframe match.
            // Re-runs when `useIslands()` resolves.
            return;
        }
        if (token === lastSentRef.current) {
            // Idempotent: identical token means the
            // iframe's listener already received this
            // value. Skip the redundant postMessage.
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
            if (!effectiveOrigins.includes(origin)) return;
            const targetWindow = iframe.contentWindow;
            if (!targetWindow || targetWindow === window.self) return;
            // `origin` is the second arg of postMessage —
            // restricts delivery to the target origin only.
            // Using `'*'` here would defeat the allow-list;
            // the explicit origin mirrors the source-side
            // check.
            targetWindow.postMessage(message, origin);
        });
    }, [token, effectiveOrigins]);

    // Late-iframe-mount re-emit: if the user signs in at the
    // atoll BEFORE navigating to a hosted-island section of
    // the SPA, the iframe-bearing route is mounted AFTER the
    // token-change Effect above has already fired. That Effect
    // finds no iframes in the DOM at that moment; the new
    // iframe is born without a prior Bearer post. Re-fire on
    // DOM-insert events so a fresh iframe receives the current
    // Bearer immediately — closes the gap that previously made
    // a sign-in-then-navigate flow end up with a 401 "missing"
    // on the island BFF because `getBearer()` was null at the
    // iframe's first SDK call. See Act G.3 follow-up #3 in
    // `dev-log/authentication/atoll-integration-session-g-act2-
    // seashell-spa-authentication-wiring.md` for the timing
    // analysis and the architectural decision.
    // Pull handshake: an island that booted after our push
    // asks for the current Bearer. Reply only to an iframe
    // whose contentWindow is the event source and whose
    // origin is allow-listed. The ref keeps the reply fresh.
    const tokenRef = React.useRef<string | null>(token);
    tokenRef.current = token;
    React.useEffect(() => {
        if (typeof window === 'undefined') {
            return;
        }
        if (effectiveOrigins.length === 0) {
            return;
        }
        const handler = (event: MessageEvent): void => {
            const data = event.data as { type?: unknown } | null;
            if (
                typeof data !== 'object' ||
                data === null ||
                data.type !== BEARER_REQUEST_MESSAGE_TYPE
            ) {
                return;
            }
            if (!effectiveOrigins.includes(event.origin)) {
                return;
            }
            const frames = document.querySelectorAll('iframe');
            const known = Array.from(frames).some(
                (f) => f.contentWindow === event.source,
            );
            if (!known || !event.source) {
                return;
            }
            const reply: AuthBearerMessage = {
                type: BEARER_MESSAGE_TYPE,
                token: tokenRef.current,
                issuedAt: Date.now(),
            };
            (event.source as Window).postMessage(reply, event.origin);
        };
        window.addEventListener('message', handler);
        return () => window.removeEventListener('message', handler);
    }, [effectiveOrigins]);

    React.useEffect(() => {
        if (typeof document === 'undefined') {
            return;
        }
        if (effectiveOrigins.length === 0) {
            // Safe no-op: mirror of the token-change Effect's
            // early-out so we don't leak a MutationObserver
            // for an empty allow-list.
            return;
        }
        const sendToIframe = (iframe: HTMLIFrameElement): void => {
            const targetWindow = iframe.contentWindow;
            if (!targetWindow || targetWindow === window.self) {
                return;
            }
            try {
                const origin = new URL(iframe.src).origin;
                if (!effectiveOrigins.includes(origin)) {
                    return;
                }
                targetWindow.postMessage(
                    {
                        type: BEARER_MESSAGE_TYPE,
                        token,
                        issuedAt: Date.now(),
                    },
                    origin,
                );
            } catch {
                // iframe.src isn't a parseable URL — skip
                // without surfacing; mirrors the token-change
                // Effect's allow-list iteration semantics.
            }
        };
        const observer = new MutationObserver((records) => {
            for (const record of records) {
                for (const node of record.addedNodes) {
                    if (node instanceof HTMLIFrameElement) {
                        sendToIframe(node);
                    }
                }
            }
        });
        observer.observe(document.body, {
            childList: true,
            subtree: true,
        });
        return () => observer.disconnect();
    }, [effectiveOrigins, token]);
}

/**
 * Render-noop wrapper component. Calls
 * `usePostMessageSender` inside a React-component render
 * function (where hooks must be called) and returns
 * `null`. Lets `main.tsx` declare the hook once at mount
 * time with no extra prop-drilling:
 *
 *     <GoogleAuthProvider clientId={…}>
 *       <BearerForwarder />
 *       <BrowserRouter>...</BrowserRouter>
 *     </GoogleAuthProvider>
 *
 * Session F Phase 2: pass `allowedOrigins` only when
 * overriding the manifest-derived default. Omit the
 * prop in normal use — `useIslands()` becomes the source
 * of truth.
 */
export interface BearerForwarderProps extends UsePostMessageSenderOptions {}

export function BearerForwarder(props: BearerForwarderProps): null {
    usePostMessageSender(props);
    return null;
}

