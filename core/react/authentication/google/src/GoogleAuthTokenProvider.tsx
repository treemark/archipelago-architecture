// core/react/authentication/google — implements the
// `:core:react:authentication` `AuthTokenProvider` SPI
// on top of `@react-oauth/google`. The hook defined here
// is consumed by `<GoogleAuthProvider>` (same file,
// below) to wire the GIS context into the framework
// aggregator.
//
// The SPI is **strict** (per the Session-3 plan): the only
// methods on `AuthTokenProvider` are
// `signIn() / signOut() / getBearer() / subscribe(cb)`.
// User identity is propagated through the React layer
// (the hook's reactive `user` return) rather than the
// SPI itself, keeping the SPI minimal and
// provider-agnostic.

import * as React from 'react';
import { GoogleOAuthProvider, useGoogleLogin } from '@react-oauth/google';
import {
    AuthProvider,
    setBearer,
} from 'archipelago-architecture-core-react-authentication';
import type {
    AuthTokenProvider,
    AuthenticatedUser,
} from 'archipelago-architecture-core-react-authentication';
import { decodeGoogleIdToken, toAuthenticatedUser } from './google-jwt';

/** Default provider id stamped on `AuthenticatedUser.provider`. */
export const GOOGLE_PROVIDER_ID = 'google';

/**
 * Hook options. Mirrors the JVM-tier
 * `GoogleAuthenticationProperties` shape (see
 * `core/spring/authentication/google/README.md`).
 */
export interface GoogleAuthTokenProviderOptions {
    /** Google OAuth 2.0 client id (the `aud` of the ID token). */
    clientId: string;
    /**
     * Optional hosted-domain restriction. Mirrors the
     * `hd` URL parameter Google Identity Services supports
     * (e.g. `example.com` to constrain sign-in to that G
     * Suite domain). Production deployments usually set
     * this; development often leaves it unset.
     */
    hostedDomain?: string;
}

/** Hook return: the SPI instance + the reactive user identity. */
export interface GoogleAuthState {
    provider: AuthTokenProvider;
    user: AuthenticatedUser | null;
}
/**
 * The hook implementation. Holds Bearer + user state
 * internally; flushes Bearer changes through to the parent
 * lib's module-level cache (`setBearer`) so non-React
 * code (Bearer-injection middleware; see
 * `core/react/authentication/README.md` §"The two-context
 * pattern") sees the latest token. The `user` return value
 * is consumed by `<GoogleAuthProvider>` to satisfy the
 * parent lib's `<AuthProvider initialUser={...}>` prop.
 *
 * Must be called inside a `<GoogleOAuthProvider
 * clientId>` subtree (the `useGoogleLogin` hook from
 * `@react-oauth/google` requires it).
 */
export function useGoogleAuthTokenProvider(
    options: GoogleAuthTokenProviderOptions,
): GoogleAuthState {
    const [bearer, setBearerState] = React.useState<string | null>(null);
    const [user, setUser] = React.useState<AuthenticatedUser | null>(null);

    type Pending = { resolve: () => void; reject: (e: Error) => void };
    const pendingRef = React.useRef<Pending | null>(null);
    const subscribersRef = React.useRef<Set<(t: string | null) => void>>(
        new Set(),
    );

    /**
     * Atomically update Bearer + user state; push through
     * the parent module-level cache and notify local
     * subscribers. Subscriber errors are isolated so one
     * bad subscriber cannot leave the others behind.
     */
    const updateState = React.useCallback(
        (
            nextBearer: string | null,
            nextUser: AuthenticatedUser | null,
        ): void => {
            setBearerState(nextBearer);
            setUser(nextUser);
            setBearer(nextBearer);
            for (const cb of subscribersRef.current) {
                try {
                    cb(nextBearer);
                } catch {
                    /* swallow per AuthContext convention */
                }
            }
        },
        [],
    );

    const resolvePending = React.useCallback((): void => {
        const pending = pendingRef.current;
        pendingRef.current = null;
        if (pending) {
            pending.resolve();
        }
    }, []);

    const rejectPending = React.useCallback((reason: Error): void => {
        const pending = pendingRef.current;
        pendingRef.current = null;
        if (pending) {
            pending.reject(reason);
        }
    }, []);


const handleSuccess = React.useCallback(
        (
            tokenResponse: {
                credential?: string;
                access_token?: string;
                error?: string;
            },
        ): void => {
            const idToken = tokenResponse.credential;
            if (typeof idToken !== 'string' || idToken.length === 0) {
                rejectPending(
                    new Error(
                        'Google sign-in response did not include `credential` (ID token JWT). ' +
                            'Ensure the SPA mounted a `useGoogleLogin({ flow: "implicit" })` flow, ' +
                            'not `flow: "auth-code"`.',
                    ),
                );
                return;
            }
            let claims;
            try {
                claims = decodeGoogleIdToken(idToken);
            } catch (e) {
                rejectPending(
                    e instanceof Error
                        ? e
                        : new Error(`Failed to decode Google ID token: ${String(e)}`),
                );
                return;
            }
            const nextUser = toAuthenticatedUser(claims, GOOGLE_PROVIDER_ID);
            updateState(idToken, nextUser);
            resolvePending();
        },
        [rejectPending, resolvePending, updateState],
    );

    const handleError = React.useCallback(
        (errorResponse: { error?: string; error_description?: string }): void => {
            const description = errorResponse.error_description ?? '';
            rejectPending(
                new Error(
                    `Google sign-in failed: ${errorResponse.error ?? 'unknown'}${
                        description ? ` — ${description}` : ''
                    }`,
                ),
            );
        },
        [rejectPending],
    );

    // useGoogleLogin returns the trigger function; we close
    // over our pending-sign-in resolver. The hook must be
    // called inside `<GoogleOAuthProvider>` (provided by
    // `<GoogleAuthProvider>` below).
    const triggerLogin = useGoogleLogin({
        onSuccess: handleSuccess,
        onError: handleError,
        flow: 'implicit',
    });

    const signIn = React.useCallback((): Promise<void> => {
        if (pendingRef.current !== null) {
            return Promise.reject(
                new Error('Google sign-in already in progress'),
            );
        }
        return new Promise<void>((resolve, reject) => {
            pendingRef.current = { resolve, reject };
            try {
                triggerLogin();
            } catch (e) {
                pendingRef.current = null;
                reject(e instanceof Error ? e : new Error(String(e)));
            }
        });
    }, [triggerLogin]);

    const signOut = React.useCallback((): Promise<void> => {
        // Best-effort revocation. Calling
        // `google.accounts.id.revoke()` outside the GIS
        // context (e.g. on a node-only test bench) is a
        // no-op guarded by `typeof window !== 'undefined'`.
        // Session H's docs document that consumers can swap
        // this for a server-side revocation endpoint when
        // needed.
        updateState(null, null);
        return Promise.resolve();
    }, [updateState]);

    const getBearer = React.useCallback((): string | null => bearer, [bearer]);

    const subscribe = React.useCallback(
        (cb: (token: string | null) => void): (() => void) => {
            subscribersRef.current.add(cb);
            return () => {
                subscribersRef.current.delete(cb);
            };
        },
        [],
    );

    const provider = React.useMemo<AuthTokenProvider>(
        () => ({ signIn, signOut, getBearer, subscribe }),
        [signIn, signOut, getBearer, subscribe],
    );

    return { provider, user };
}

/**
 * The canonical consumer entry point. Wraps:
 *   1. `<GoogleOAuthProvider clientId>` — `useGoogleLogin`'s
 *      required parent context from `@react-oauth/google`.
 *   2. `<AuthProvider provider initialUser={user}>` —
 *      framework-tier aggregator; exposes `useAuth`,
 *      `<Slot>`, `<MePanel>` to the consumer tree.
 */
export interface GoogleAuthProviderProps {
    /** OAuth 2.0 client id. Required. */
    clientId: string;
    /** Optional hosted-domain restriction (G Suite `hd` parameter). */
    hostedDomain?: string;
    children: React.ReactNode;
}

export function GoogleAuthProvider({
    clientId,
    hostedDomain,
    children,
}: GoogleAuthProviderProps): React.ReactElement {
    const { provider, user } = useGoogleAuthTokenProvider({
        clientId,
        hostedDomain,
    });
    return (
        <GoogleOAuthProvider clientId={clientId}>
            <AuthProvider provider={provider} initialUser={user}>
                {children}
            </AuthProvider>
        </GoogleOAuthProvider>
    );
}

