// core/react/authentication/google — public surface.
// The sibling layers on top of
// `:core:react:authentication`; consumers (atoll shells,
// island SPAs) import from this lib when they want the
// Google-specific bits. The provider-agnostic SPI types
// (`AuthTokenProvider`, `AuthenticatedUser`) continue to
// come from the parent aggregator — this lib does not
// re-export them; consumers that want both depend on both.

// Hook + entry-point components
export {
    useGoogleAuthTokenProvider,
    GoogleAuthProvider,
    GOOGLE_PROVIDER_ID,
} from './GoogleAuthTokenProvider';
export type {
    GoogleAuthTokenProviderOptions,
    GoogleAuthState,
    GoogleAuthProviderProps,
} from './GoogleAuthTokenProvider';

// Sign-in chrome
export { GoogleSignInButton } from './GoogleSignInButton';
export type { GoogleSignInButtonProps } from './GoogleSignInButton';

// BFF-sourced typed client surface for the
// `GET /api/auth/google/config` endpoint. Hand-rolled
// rather than generated because the openapi-static-gen
// tooling emits per-consumer; library-side generation is
// out of scope (see
// `dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`).
// Session I ship; replaces the example SPA's hand-rolled
// `getAtollConfig.ts` / `getSeashellConfig.ts` fetcher.
export { getGoogleAuthConfig } from './auth/getGoogleAuthConfig';
export type { GoogleAuthenticationConfiguration } from './auth/getGoogleAuthConfig';

// Internal helpers (exported for advanced consumers; tests
// cover these directly)
export { decodeGoogleIdToken, toAuthenticatedUser } from './google-jwt';
export type { GoogleIdTokenClaims } from './google-jwt';
