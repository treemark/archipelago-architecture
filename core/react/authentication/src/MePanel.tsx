import * as React from 'react';
import { useAuth } from './useAuth';

/**
 * Horizontal chrome: "Signed in as `<email>` — sign out".
 * Returns `null` when signed out so the consumer's mount
 * tree can choose where to place the component. Consumer
 * styling via `className`; per-consumer positioning is the
 * consumer's responsibility (atoll SPA's top-bar; island
 * SPA's standalone `<SignInShell>` per Session G).
 */
export interface MePanelProps {
    className?: string;
    signOutLabel?: string;
    fallbackEmailLabel?: string;
}

export function MePanel({
    className,
    signOutLabel = 'sign out',
    fallbackEmailLabel = 'signed-in user',
}: MePanelProps): React.ReactElement | null {
    const { user, signOut } = useAuth();
    const handleSignOut = React.useCallback(() => {
        // Fire-and-forget; provider implementations
        // surface their own error UX.
        void signOut();
    }, [signOut]);

    if (user === null) {
        return null;
    }

    const label = user.email ?? `${fallbackEmailLabel} (${user.id})`;
    return (
        <div className={className}>
            Signed in as {label} —{' '}
            <button type="button" onClick={handleSignOut}>
                {signOutLabel}
            </button>
        </div>
    );
}
