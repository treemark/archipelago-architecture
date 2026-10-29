import * as React from 'react';
import { getBearer, subscribeBearer } from './AuthContext';

/**
 * Low-cost Bearer subscription. Re-renders when the cached
 * Bearer changes (sign-in, sign-out, refresh).
 *
 * Does NOT trigger re-renders on user-identity changes
 * unrelated to the token (e.g. a future RBAC profile
 * update that doesn't refresh the Bearer). Suitable for
 * module-scoped `api/client.ts` Bearer-injection middleware
 * that doesn't need the `useAuth()` action surface.
 *
 * The hook pairs React state with `subscribeBearer`'s
 * "fire-once-with-current-value" semantics so the initial
 * render reads the current token without a flash.
 */
export function useBearerToken(): string | null {
    const [token, setToken] = React.useState<string | null>(() => getBearer());
    React.useEffect(() => subscribeBearer(setToken), []);
    return token;
}
