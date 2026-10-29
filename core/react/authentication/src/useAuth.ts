import * as React from 'react';
import { AuthStateContext } from './AuthProvider';
import type { AuthState } from './types';

/**
 * Hook returning the full auth API: current user,
 * sign-in / sign-out actions, and Bearer getter.
 * Re-renders on user-identity changes.
 *
 * Must be called inside an `<AuthProvider>`. Throws with
 * a descriptive message otherwise — the standard React
 * "hooked out of context" diagnostic.
 */
export function useAuth(): AuthState {
    const ctx = React.useContext(AuthStateContext);
    if (ctx === null) {
        throw new Error(
            'useAuth() called outside <AuthProvider>. ' +
                'Wrap your mount tree in <AuthProvider provider={...}>.',
        );
    }
    return ctx;
}
