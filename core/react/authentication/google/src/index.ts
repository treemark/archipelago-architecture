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

// Internal helpers (exported for advanced consumers; tests
// cover these directly)
export { decodeGoogleIdToken, toAuthenticatedUser } from './google-jwt';
export type { GoogleIdTokenClaims } from './google-jwt';
