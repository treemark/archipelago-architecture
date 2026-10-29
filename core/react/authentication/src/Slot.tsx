import * as React from 'react';
import { useAuth } from './useAuth';

/**
 * Children-prop authenticated / unauthenticated slot.
 * Renders `authenticated` when a user is signed in,
 * `unauthenticated` otherwise. The two ReactNode props
 * mean no render-prop callback boilerplate for the
 * common case; an `unauthenticated` default fallback
 * could land in a future revision if a third state
 * (e.g. "checking") emerges.
 *
 * Usage:
 *   <Slot
 *     authenticated={<AuthedPanel />}
 *     unauthenticated={<SignInPrompt />}
 *   />
 */
export interface SlotProps {
    authenticated: React.ReactNode;
    unauthenticated: React.ReactNode;
}

export function Slot({ authenticated, unauthenticated }: SlotProps): React.ReactElement {
    const { user } = useAuth();
    return <>{user !== null ? authenticated : unauthenticated}</>;
}
