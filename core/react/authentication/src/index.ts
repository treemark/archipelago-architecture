// core/react/authentication — public surface re-exports.
// Session A scope: AuthTokenProvider SPI, Bearer cache,
// <AuthProvider>, hooks (<Slot>, <MePanel>). Provider-agnostic:
// the concrete `:google` sibling (Session B) layers on top
// of these exports; consumers that want a higher-level
// Google-only API import the sibling instead.

// Types
export type {
    AuthenticatedUser,
    AuthTokenProvider,
    AuthState,
    SignedInState,
} from './types';

// Module-level Bearer cache (SDK-agnostic, non-React usable).
export { getBearer, setBearer, subscribeBearer } from './AuthContext';

// Public-but-test-only cache reset. The `__` prefix signals
// "only test code should call this"; downstream consumers
// (e.g. :core:react:authentication:google's SPI tests) need
// to reset the module-level cache between cases. Marked as
// test-only in the README's "Public surface" section.
export { __resetBearerCacheForTests } from './AuthContext';

// React-side
export { AuthProvider } from './AuthProvider';
export type { AuthProviderProps } from './AuthProvider';

export { useAuth } from './useAuth';
export { useBearerToken } from './useBearerToken';

export { Slot } from './Slot';
export type { SlotProps } from './Slot';

export { MePanel } from './MePanel';
export type { MePanelProps } from './MePanel';

// Bearer-across-iframe protocol (Session F). The receiver
// lives here (rather than in the atoll SPA) so the
// `BEARER_MESSAGE_TYPE` + `AuthBearerMessage` wire-format
// symbols have a single home that both the atoll-side
// sender (Phase 2 imports) and the island-side receiver
// (this lib) reference. See
// `documentation/architecture/auth-bearer-across-iframe.md`.
export {
    BEARER_MESSAGE_TYPE,
    BEARER_REQUEST_MESSAGE_TYPE,
    type AuthBearerMessage,
    type AuthBearerRequestMessage,
    type BearerReceiverProps,
    usePostMessageReceiver,
    BearerMessageReceiver,
} from './usePostMessageReceiver';
