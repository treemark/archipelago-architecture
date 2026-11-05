// core/react/authentication/google — Google sign-in button.
// Renders the SDK's `<GoogleLogin>` component (GIS-styled
// "Sign in with Google" button) wired to the framework's
// success / error / signOut handlers, sourced from
// `GoogleAuthRenderContext`. Pure consumer API surface;
// the framework does the only `@react-oauth/google`
// import in this lib, so consumers continue honouring
// the single SDK chokepoint rule.

import * as React from 'react';
import { GoogleLogin } from '@react-oauth/google';
import {
    useGoogleAuthRenderContext,
} from './GoogleAuthTokenProvider';

export interface GoogleSignInButtonProps {
    /**
     * Optional GIS button configuration overrides. The
     * framework's defaults match GIS's recommended
     * chrome (theme `outline`, type `standard`, size
     * `large`, text `signin_with`); consumers override
     * on a per-instance basis.
     *
     * @deprecated as of Step 6 — the old `label` /
     *   `className` / `disabled` / `onClick` props were
     *   honored by the framework's bespoke `<button>`;
     *   under Path A the SDK's `<GoogleLogin>` controls
     *   the visible chrome (and handles its own click
     *   → GIS popup → `onSuccess` flow). Pin via the
     *   `googleLoginProps` prop instead. Keeping the
     *   legacy props as ignored for backward
     *   compatibility; remove in Step 7.
     */
    label?: string;
    /** @deprecated (see {@link GoogleSignInButtonProps.label}). */
    className?: string;
    /** @deprecated (see {@link GoogleSignInButtonProps.label}). */
    disabled?: boolean;
    /** @deprecated (see {@link GoogleSignInButtonProps.label}). */
    onClick?: () => void;
    /** GIS button configuration forwarded to `<GoogleLogin>`. */
    googleLoginProps?: Partial<React.ComponentProps<typeof GoogleLogin>>;
}

/**
 * Standard GIS-styled sign-in button.
 *
 * <p>Reads the success / error handlers from
 * `GoogleAuthRenderContext` (provided by
 * `<GoogleAuthProvider>`) and renders the SDK's
 * `<GoogleLogin>`. The SDK handles the click →
 * GIS popup → `onSuccess` flow internally;
 * `signIn()` from `useAuth()` is not needed (and
 * is a no-op under Path A).
 *
 * <p>Returns `null` (no-op) when called outside
 * `<AuthProvider>` — matches the consumer's
 * `useAuth` contract which throws there; the button
 * suppresses the throw and silently no-ops so a
 * stray button during development never blows up
 * the page.
 */
export function GoogleSignInButton({
    label: _label,
    className: _className,
    disabled: _disabled,
    onClick: _onClick,
    googleLoginProps,
}: GoogleSignInButtonProps): React.ReactElement | null {
    let renderContext: ReturnType<typeof useGoogleAuthRenderContext>;
    try {
        renderContext = useGoogleAuthRenderContext();
    } catch {
        // Outside <GoogleAuthProvider> mount boundary —
        // no-op per the documented fallback.
        void _label;
        void _className;
        void _disabled;
        void _onClick;
        return null;
    }
    return (
        <GoogleLogin
            onSuccess={renderContext.handleSuccess}
            onError={renderContext.handleError}
            {...googleLoginProps}
        />
    );
}
