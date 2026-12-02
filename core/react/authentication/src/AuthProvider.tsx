import * as React from 'react';
import type { AuthTokenProvider, AuthenticatedUser, AuthState } from './types';
import { getBearer, setBearer } from './AuthContext';

// The React-side auth state Context. Distinct from
// `AuthContext.ts` (the module-level Bearer cache,
// SDK-agnostic): the cache works outside React's renderer;
// this Context drives React re-renders on user-identity
// and Bearer changes. The naming follows the Session-3 plan:
// `AuthContext.Provider` in the plan refers to React's
// `.Provider` slot on this Context object (the plan
// acknowledges the dual usage in "Linked by
// `<AuthProvider>`'s mount effect" below).
const AuthStateContext = React.createContext<AuthState | null>(null);

/**
 * Provider component. Wraps the atoll or island mount
 * tree; instantiates the concrete `AuthTokenProvider`
 * (e.g. the `GoogleAuthTokenProvider` from
 * `:core:react:authentication:google` — Session B).
 *
 * On mount, reads the current Bearer from the module cache
 * (the SDK may have cached a token before `<AuthProvider>`
 * mounted; e.g. an island SPA receiving a Bearer via
 * `window.postMessage` from the atoll SPA before its own
 * mount completes) and rehydrates the cache if needed.
 *
 * After mount, the subscribe-on-provider effect drives
 * both:
 *   * the module-level Bearer cache (kept in sync);
 *   * this Context's `value` (triggers `<Slot>` and
 *     `<MePanel>` re-renders).
 */
export interface AuthProviderProps {
    /** The concrete `AuthTokenProvider` (e.g. the Google sibling). */
    provider: AuthTokenProvider;
    /**
     * Optional initial user identity. If omitted, the
     * provider is expected to emit one through its
     * `subscribe` flow (the Google sibling parses JWT
     * claims to derive a user and pushes both Bearer and
     * user — this lib's `setBearer` is called from the
     * sibling; the user comes through `initialUser` or a
     * future sibling-level signal).
     */
    initialUser?: AuthenticatedUser | null;
    children: React.ReactNode;
}

export function AuthProvider({
    provider,
    initialUser = null,
    children,
}: AuthProviderProps): React.ReactElement {
    const [user, setUser] = React.useState<AuthenticatedUser | null>(initialUser);

    React.useEffect(() => {
        // Reconcile the module cache with the concrete
        // provider on mount. Covers the iframe-mount case
        // where the atoll SPA's `postMessage` Bearer arrived
        // before React mounted; without this, the consumer's
        // fetch middleware would see `null` until the next
        // sign-in cycle.
        const current = provider.getBearer();
        if (current !== null && current !== getBearer()) {
            setBearer(current);
        }
        // Subscribe to provider Bearer changes; the Google
        // sibling (Session B) is the canonical caller.
        // `unsubscribeProvider` is dropped by the mount
        // effect's cleanup, not stored in module scope.
        const unsubscribeProvider = provider.subscribe(setBearer);
        return () => {
            unsubscribeProvider();
        };
        // Provider identity is the dependency: a new
        // provider instance (post-Session-B with router
        // changes) would re-subscribe.
    }, [provider]);

    // Re-sync `user` state when the optional `initialUser`
    // prop changes. Session A's draft captured `initialUser`
    // only at mount; Session B's `<GoogleAuthProvider>`
    // forwards its hook's reactive `user` here so sign-in
    // / sign-out prop changes propagate without forcing a
    // provider re-mount. The provider-side Bearer / user
    // signal is the canonical source of truth; this is a
    // re-pass through the same React state.
    React.useEffect(() => {
        setUser(initialUser);
    }, [initialUser]);

    // Memoize the `AuthState` value so consumers using
    // `useAuth()` and depending on action identity don't
    // trigger spurious re-renders.
    const authState = React.useMemo<AuthState>(
        () => ({
            user,
            signIn: () => provider.signIn(),
            signOut: () => provider.signOut(),
            getBearer: () => provider.getBearer(),
        }),
        [user, provider],
    );

    return (
        <AuthStateContext.Provider value={authState}>
            {children}
        </AuthStateContext.Provider>
    );
}

/**
 * Re-export of the internal Context for advanced cases
 * (rare; consumers should prefer `useAuth()`). Not part of
 * the plan's documented public surface; export
 * intentionally kept narrow via the `index.ts` barrel.
 */
export { AuthStateContext };
