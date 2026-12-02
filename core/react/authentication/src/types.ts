// core/react/authentication — provider-agnostic SPA auth lib
// types. Mirrors the JVM-tier
// `com.archipelago.core.authentication.spi.AuthenticatedUser`
// (the JSON shape crossing the BFF wire at `GET /api/auth/me`,
// landed in Session C) and the React-tier `AuthTokenProvider`
// SPI implemented by concrete `:core:react:authentication:<idp>`
// siblings (`:google` first; future `:microsoft`, `:auth0`,
// etc.).
//
// Session A lands the SPI + the React-side carrier types;
// cache + provider live in `AuthContext.ts` and
// `AuthProvider.tsx`. Strict provider-agnosticism: no Google
// deps, no IdP choice made here (consumer-isolation
// principle, `documentation/architecture/fundamentals.md`).

/**
 * Principal identity. JSON-shape mirror of the JVM
 * `AuthenticatedUser` record (see
 * `core/spring/authentication/README.md`). All fields
 * beyond `id` + `provider` are optional — a JWT with
 * `email_verified: false` or absent `picture` still maps
 * to a valid `AuthenticatedUser`.
 */
export interface AuthenticatedUser {
    /** Stable subject identifier from the IdP (the JWT `sub`). */
    id: string;
    /** Provider id; matches `AuthenticationProvider.providerId()` on the JVM tier. */
    provider: string;
    email?: string;
    emailVerified?: boolean;
    displayName?: string;
    pictureUrl?: string;
    /** Raw IdP claims; treated as opaque. */
    attributes?: Record<string, unknown>;
}

/**
 * Sign-in result: the cached ID token + the principal.
 * `null` if not signed in. Exposed for OAuth-redirect / popup
 * consumer code that needs both in one call.
 */
export interface SignedInState {
    bearer: string;
    user: AuthenticatedUser;
}

/**
 * The provider SPI. Concrete implementations
 * (`:core:react:authentication:google` first; future
 * `:microsoft`, `:auth0`, etc. siblings) implement this
 * shape and are injected into `<AuthProvider>` as the
 * `provider` prop.
 *
 * Like the JVM `AuthenticationProvider`, this SPI is
 * **provider-agnostic at the framework level** — the
 * concrete IdP choice lives in the sibling lib, not here.
 *
 * The BFF's `GET /api/auth/me` validates the Bearer
 * independently; this provider only drives the SPA's
 * local Bearer cache and user-aware re-renders.
 */
export interface AuthTokenProvider {
    /** Begin the IdP flow. Resolves when the Bearer is cached. */
    signIn(): Promise<void>;
    /** Clear the local Bearer cache. Resolves when sign-out completes. */
    signOut(): Promise<void>;
    /** Current Bearer token, or `null` if signed out. */
    getBearer(): string | null;
    /**
     * Subscribe to Bearer changes. The callback is invoked
     * with `null` on sign-out and the new token on sign-in /
     * refresh. Returns an unsubscribe function.
     */
    subscribe(cb: (token: string | null) => void): () => void;
}

/**
 * The shape exposed via `useAuth()`. Aggregates the active
 * user (if any) with the provider's action surface.
 */
export interface AuthState {
    /** Currently signed-in user, or `null` if signed out. */
    user: AuthenticatedUser | null;
    /** Begin the IdP sign-in flow. */
    signIn(): Promise<void>;
    /** Sign out. Clears the local Bearer cache. */
    signOut(): Promise<void>;
    /**
     * Current Bearer token, or `null` if signed out.
     * Re-renders on change. Most consumers should prefer
     * `useBearerToken()` for low-cost raw-token reads.
     */
    getBearer(): string | null;
}
