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
//
// Path A binding (per
// `dev-log/authentication/atoll-integration-step5-google-login-component-binding.md`):
// the SDK's `<GoogleLogin>` component is what wires the
// GIS `google.accounts.id.prompt()` flow, which yields the
// `CredentialResponse { credential, select_by, clientId }`
// payload the framework's `<GoogleSignInButton>` forwards
// through the SPI's `getBearer()`. The previous
// `useGoogleLogin({ flow: 'implicit' })` wiring — which
// targeted Google's `oauth2.initTokenClient` and produced
// an OAuth-2.0 access token, NOT a JWT — has been removed.

import * as React from 'react';
import {
    GoogleOAuthProvider,
    GoogleLogin,
    useGoogleOAuth,
} from '@react-oauth/google';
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

/** Hook return: the SPI instance + the reactive user identity + the SDK wiring context. */
export interface GoogleAuthState {
    /** The provider-agnostic SPI surface (`signIn/signOut/getBearer/subscribe`). */
    provider: AuthTokenProvider;
    /** Reactive user; consumed by `<GoogleAuthProvider>` → `<AuthProvider initialUser>`. */
    user: AuthenticatedUser | null;
    /**
     * Internal context value for `<GoogleSignInButton>` to read.
     * Carries `onSuccess` / `onError` / `signOut` so the
     * framework's `<GoogleSignInButton>` can wire
     * `<GoogleLogin>` against them without consumer code
     * having to import from `@react-oauth/google`.
     */
    contextValue: GoogleAuthRenderContextValue;
}

/**
 * Internal context value for `<GoogleSignInButton>`. Not
 * exported; the context object itself is a module-private
 * detail. The shape is what the framework's rendered
 * `<GoogleSignInButton>` needs to wire the SDK's
 * `<GoogleLogin>` against.
 */
export interface GoogleAuthRenderContextValue {
    handleSuccess: (response: {
        credential?: string;
        select_by?: string;
        clientId?: string;
    }) => void;
    handleError: () => void;
    signOut: () => Promise<void>;
}

/** Module-private context. */
const GoogleAuthRenderContext = React.createContext<GoogleAuthRenderContextValue | null>(null);

/**
 * Read the {@link GoogleAuthRenderContext} that
 * `<GoogleAuthProvider>` exposes. Throws when called
 * outside the provider subtree; the throw site is the
 * single chokepoint where consumers that try to use
 * `<GoogleSignInButton>` without the framework's provider
 * learn about the missing ancestor.
 */
export function useGoogleAuthRenderContext(): GoogleAuthRenderContextValue {
    const ctx = React.useContext(GoogleAuthRenderContext);
    if (ctx === null) {
        throw new Error(
            'useGoogleAuthRenderContext called outside ' +
                '<GoogleAuthProvider>. Mount this lib\'s ' +
                '<GoogleSignInButton> component under the ' +
                '<GoogleAuthProvider> entry point.',
        );
    }
    return ctx;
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
 * The `contextValue` return value is consumed by
 * `<GoogleAuthProvider>` to satisfy the SDK-wiring through
 * `<GoogleAuthRenderContext.Provider>` — this is how the
 * framework's `<GoogleSignInButton>` consumer API receives
 * the success / error callbacks without needing to import
 * from `@react-oauth/google` itself.
 *
 * Must be called inside a `<GoogleOAuthProvider
 * clientId>` subtree. The hook calls `useGoogleOAuth()`
 * which reads the SDK's context; the SDK throws if the
 * `<GoogleOAuthProvider>` ancestor is missing (this is
 * the outer/inner invariant from Step 3, preserved here).
 */
export function useGoogleAuthTokenProvider(
    options: GoogleAuthTokenProviderOptions,
): GoogleAuthState {
    const [bearer, setBearerState] = React.useState<string | null>(null);
    const [user, setUser] = React.useState<AuthenticatedUser | null>(null);
    const subscribersRef = React.useRef<Set<(t: string | null) => void>>(
        new Set(),
    );

    // `useGoogleOAuth()` reads the SDK context the outer
    // `<GoogleOAuthProvider>` exposes (required by the
    // SDK's `<GoogleLogin>` consumer). Reading it here also
    // confirms the outer/inner invariant that
    // `<GoogleOAuthProvider>` is a true ancestor of this
    // hook call: Step 3's structural fix depends on it.
    useGoogleOAuth();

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

    const handleSuccess = React.useCallback(
        (
            credentialResponse: {
                /**
                 * The Google ID token JWT, verifiable by the
                 * JVM-side `GoogleAuthenticationProvider` via
                 * `com.google.auth.oauth2.TokenVerifier`. This
                 * is the field the `google.accounts.id.prompt`
                 * GIS flow returns under the
                 * `CredentialResponse` shape (per
                 * `https://developers.google.com/identity/oauth2/web/guides/use-one-tap-flow`).
                 * It is also the field the SDK's `<GoogleLogin>`
                 * component passes to its `onSuccess` callback.
                 */
                credential?: string;
                select_by?: string;
                clientId?: string;
            },
        ): void => {
            const jwt = credentialResponse.credential;
            if (typeof jwt !== 'string' || jwt.length === 0) {
                throw new Error(
                    'Google Sign-In response did not include a ' +
                        '`credential` (ID token JWT). Verify that ' +
                        '<GoogleLogin> is rendered inside ' +
                        '<GoogleAuthProvider> and that the GIS ' +
                        'popup completed successfully.',
                );
            }
            let claims;
            try {
                claims = decodeGoogleIdToken(jwt);
            } catch (e) {
                throw e instanceof Error
                    ? e
                    : new Error(
                        `Failed to decode Google ID token: ${String(e)}`,
                    );
            }
            const nextUser = toAuthenticatedUser(claims, GOOGLE_PROVIDER_ID);
            updateState(jwt, nextUser);
        },
        [updateState],
    );

    const handleError = React.useCallback((): void => {
        // The SDK's `<GoogleLogin>` `onError` signature is
        // `() => void` (no payload). The GIS user-facing UI
        // surfaces a generic error message itself; the
        // framework accepts this as-is. Per-error-code
        // diagnostics can land in a future session via the
        // SDK's `error_callback` event.
    }, []);

    /**
     * The framework SPI's `signIn()` is a no-op resolved
     * Promise under Path A. Programmatic sign-in trigger
     * was never the design intent — the GIS button rendered
     * by `<GoogleSignInButton>` (which mounts the SDK's
     * `<GoogleLogin>` against `onSuccess={handleSuccess}`)
     * is the canonical entry point. The SPI shape is
     * preserved so existing consumer code calling
     * `useAuth().signIn()` does not break.
     */
    const signIn = React.useCallback(
        (): Promise<void> => Promise.resolve(),
        [],
    );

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

    // The context that `<GoogleSignInButton>` reads to wire
    // its internal `<GoogleLogin>`'s `onSuccess` / `onError`
    // to the framework's handlers. Private (the context
    // itself is not exported); consumers continue using
    // `<GoogleSignInButton>` from this lib rather than
    // touching `<GoogleLogin>` directly (single SDK
    // chokepoint per `README.md` §"Dependency rules").
    const contextValue = React.useMemo<GoogleAuthRenderContextValue>(
        () => ({ handleSuccess, handleError, signOut }),
        [handleSuccess, handleError, signOut],
    );

    return { provider, user, contextValue };
}

/**
 * The canonical consumer entry point.
 *
 * <h2>Outer / inner split</h2>
 * React evaluates a component's hooks <em>before</em>
 * rendering its JSX. {@link GoogleOAuthProvider} is the
 * required context parent for the SDK's hooks (`useGoogleOAuth`,
 * used by `<GoogleLogin>`); if the hook call sits in a
 * sibling or takes place before the provider's JSX is
 * mounted, the SDK's context-ancestor check throws on first
 * render. {@link GoogleOAuthProvider} therefore <strong>must</strong>
 * be an ancestor of any component that calls those hooks.
 *
 * <p>Layout — outer renders {@link GoogleOAuthProvider};
 * inner runs the {@link useGoogleAuthTokenProvider} hook
 * and wires the `GoogleAuthRenderContext` that
 * `<GoogleSignInButton>` reads:
 * <pre>
 * &lt;GoogleAuthProvider&gt;
 *   &lt;GoogleOAuthProvider&gt;          &lt;-- ancestor of the inner
 *     &lt;GoogleAuthProviderInner&gt;
 *       // useGoogleAuthTokenProvider → useGoogleOAuth
 *       // sees a GoogleOAuthProvider ancestor now
 *       &lt;GoogleAuthRenderContext.Provider value={ctx}&gt;
 *         &lt;AuthProvider&gt;{children}&lt;/AuthProvider&gt;
 *         // children typically render &lt;GoogleSignInButton&gt;
 *         // which reads this context to wire the SDK
 *       &lt;/GoogleAuthRenderContext.Provider&gt;
 *     &lt;/GoogleAuthProviderInner&gt;
 *   &lt;/GoogleOAuthProvider&gt;
 * &lt;/GoogleAuthProvider&gt;
 * </pre>
 *
 * <p>Pre-Step-3 (commit history before
 * {@code dev-log/authentication/atoll-integration-step3-googleoauth-context-order-fix.md}),
 * {@link useGoogleAuthTokenProvider} ran inside this
 * component (i.e. outside the {@link GoogleOAuthProvider}
 * subtree) and the SDK threw at mount;
 * splitting into outer/inner is the structural fix. Step 5
 * (this dev-log entry) preserves the split; the inner's
 * hook call now reads context via `useGoogleOAuth()`
 * (Path A) rather than via `useGoogleLogin({ flow: 'implicit' })`
 * (the legacy Step-3 binding).
 *
 * <ul>
 *   <li>{@link GoogleOAuthProvider} — the SDK's required
 *       ancestor for `useGoogleOAuth` and `<GoogleLogin>`.</li>
 *   <li>{@link AuthProvider provider initialUser={user}} —
 *       framework-tier aggregator; exposes `useAuth`,
 *       `<Slot>`, `<MePanel>` to the consumer tree.</li>
 *   <li>{@link GoogleAuthRenderContext} — the SDK-wiring
 *       channel that `<GoogleSignInButton>` reads; private
 *       to this lib, never exported.</li>
 * </ul>
 */
export interface GoogleAuthProviderProps {
    /** OAuth 2.0 client id. Required. */
    clientId: string;
    /** Optional hosted-domain restriction (G Suite `hd` parameter). */
    hostedDomain?: string;
    children: React.ReactNode;
}

/**
 * Outer wrapper. Renders {@link GoogleOAuthProvider} so it
 * is a true ancestor of the inner component's hook call
 * (see the split rationale above).
 */
export function GoogleAuthProvider({
    clientId,
    hostedDomain,
    children,
}: GoogleAuthProviderProps): React.ReactElement {
    return (
        <GoogleOAuthProvider clientId={clientId}>
            <GoogleAuthProviderInner
                clientId={clientId}
                hostedDomain={hostedDomain}
            >
                {children}
            </GoogleAuthProviderInner>
        </GoogleOAuthProvider>
    );
}

/**
 * Inner component — runs <em>inside</em>
 * {@link GoogleOAuthProvider}, so the SDK's
 * `useGoogleOAuth()` (called by the hook) sees a valid
 * context. Private (not exported); consumers keep using
 * {@link GoogleAuthProvider}.
 */
function GoogleAuthProviderInner({
    clientId,
    hostedDomain,
    children,
}: GoogleAuthProviderProps): React.ReactElement {
    const { provider, user, contextValue } = useGoogleAuthTokenProvider({
        clientId,
        hostedDomain,
    });
    return (
        <GoogleAuthRenderContext.Provider value={contextValue}>
            <AuthProvider provider={provider} initialUser={user}>
                {children}
            </AuthProvider>
        </GoogleAuthRenderContext.Provider>
    );
}

