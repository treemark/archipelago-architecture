// core/react/authentication — module-level Bearer cache.
// SDK-agnostic: the concrete `AuthTokenProvider` writes
// through this cache; the consumer's `api/client.ts` reads
// from it for Bearer-injection middleware; `useBearerToken`
// subscribes for low-cost React re-render hooks.
//
// Distinct from a React Context object — `AuthProvider.tsx`
// owns the React layer where `<AuthProvider>` and `useAuth`
// trigger re-renders on user-identity changes. The module
// cache exists so non-React code (the API client) can
// access the Bearer without coupling to React's renderer.

type Subscriber = (token: string | null) => void;

let currentBearer: string | null = null;
const subscribers = new Set<Subscriber>();

/**
 * Returns the current Bearer token, or `null` if signed out.
 * Read-only; for writing use `setBearer()` or have a
 * concrete `AuthTokenProvider` call it via its
 * `subscribe(cb)` wiring.
 */
export function getBearer(): string | null {
    return currentBearer;
}

/**
 * Set the cached Bearer token. Notifies all subscribers.
 * Pass `null` to clear (sign-out). Equal-value writes
 * are a no-op (no notification).
 */
export function setBearer(token: string | null): void {
    if (currentBearer === token) {
        return;
    }
    currentBearer = token;
    for (const cb of subscribers) {
        try {
            cb(token);
        } catch {
            // Subscriber errors are swallowed so one bad
            // subscriber cannot leave the cache inconsistent
            // for the others. Errors should be surfaced via
            // the subscriber's own error-handling contract.
        }
    }
}

/**
 * Subscribe to Bearer changes. The callback is invoked on
 * every subsequent `setBearer` call until the returned
 * unsubscribe function is called. Matches React's
 * `useSyncExternalStore`'s "subscribe" half; consumers
 * wanting the current value call `getBearer()` directly
 * (typically inside `useState(() => getBearer())`).
 *
 * Subscriber errors are isolated: a thrown error from one
 * subscriber does not prevent the cache from continuing or
 * other subscribers from receiving the notification.
 *
 * Returns the unsubscribe function.
 */
export function subscribeBearer(cb: Subscriber): () => void {
    subscribers.add(cb);
    return () => {
        subscribers.delete(cb);
    };
}

/**
 * For tests only: clear the cache, drop all subscribers,
 * and emit a `null` to any remaining subscribers. The
 * leading `@vitest-environment` happy-dom-style export
 * name (`__reset...`) marks the API as test-only.
 */
export function __resetBearerCacheForTests(): void {
    const prev = currentBearer;
    currentBearer = null;
    subscribers.clear();
    if (prev !== null) {
        // Round-tripping through setBearer would notify
        // subscribers, but we just cleared the set; emit a
        // synthetic notification only if a value existed.
        for (const cb of subscribers) {
            try {
                cb(null);
            } catch {
                /* see `setBearer` rationale */
            }
        }
    }
}
