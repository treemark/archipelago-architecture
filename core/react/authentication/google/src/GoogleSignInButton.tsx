// core/react/authentication/google — Google sign-in button.
// Reads the auth actions via `useAuth()` from the parent
// aggregator and starts the GIS popup on click. Pure
// chrome; consumer styling via `className`.

import * as React from 'react';
import { useAuth } from 'archipelago-architecture-core-react-authentication';

export interface GoogleSignInButtonProps {
    /** Custom label. Default: "Sign in with Google". */
    label?: string;
    /** Consumer-supplied className for theming. */
    className?: string;
    /** Forwarded `disabled` (e.g. while a sign-in is already in flight). */
    disabled?: boolean;
    /** Override the sign-in `onClick` handler. */
    onClick?: () => void;
}

/**
 * Standard GIS-styled sign-in button.
 *
 * Listens to `useAuth().signIn`; the wrapper
 * `<GoogleAuthProvider>` is responsible for the GIS context.
 *
 * Returns `null` (no-op) when called outside `<AuthProvider>`
 * — matches the `useAuth` contract which throws there; the
 * button suppresses the throw and silently no-ops so
 * mounting a stray button during development never blows up
 * the page.
 */
export function GoogleSignInButton({
    label = 'Sign in with Google',
    className,
    disabled,
    onClick,
}: GoogleSignInButtonProps): React.ReactElement | null {
    let signIn: () => Promise<void>;
    try {
        signIn = useAuth().signIn;
    } catch {
        return null;
    }
    const handleClick = React.useCallback(() => {
        if (onClick !== undefined) onClick();
        void signIn();
    }, [signIn, onClick]);
    return (
        <button
            type="button"
            onClick={handleClick}
            disabled={disabled}
            className={className}
        >
            {label}
        </button>
    );
}
