// main.tsx — seashell-island SPA's Vite entry point.
//
// Session G Act 2 Phase 3 (2026-11-05): the SPA half of
// the seashell-island authentication wiring. Mirrors
// pac-atoll's main.tsx (Session E + Session I revision) so:
//   - `clientId` is resolved from the BFF via the framework
//     lib's `getGoogleAuthConfig()` typed wrapper (hand-
//     rolled rather than per-consumer codegen; library-
//     side generation is out of scope — see
//     `dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`).
//   - The tree mounts under `<GoogleAuthProvider>` so
//     `<SignInShell>`'s `<GoogleSignInButton>` (Step 5
//     Path A binding) is a GIS context descendant and
//     `useAuth()` is wired.
//   - A `<BearerMessageReceiver>` always mounts to capture
//     the parent pac-atoll's `window.postMessage` Bearer
//     when seashell is loaded as an iframe. The receiver's
//     allow-list defaults to the apex origin per Step 6-B
//     (single host, single nginx `server {}`); in
//     standalone dev mode it's empty per the Session F
//     "safe no-op" semantics.
//   - On a `reject` from `getGoogleAuthConfig`, a static
//     error-pre is rendered into `#root` instead of a half-
//     broken SPA — mirrors pac-atoll's existing
//     `shell/usePostMessageSender`-sibling boot-error
//     surface.
//
// The BFF is reached via the Vite dev server's `/api`
// proxy (see `vite.config.ts`), so the typed wrapper's
// relative `/api/auth/google/config` fetch resolves to
// the BFF without any cross-origin CORS dance from the
// browser. The BFF has a defensive CORS config
// (`WebConfig.addCorsMappings`) for the case where the
// proxy is disabled.
//
// No new dependencies; no direct `@react-oauth/google`
// import — single chokepoint preserved.

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import {
    GoogleAuthProvider,
    getGoogleAuthConfig,
} from 'archipelago-architecture-core-react-authentication-google';
import {
    BearerMessageReceiver,
} from 'archipelago-architecture-core-react-authentication';
import { HomePage } from './HomePage';
import { isStandalone } from './auth/useStandaloneDetector';
import { apiPath } from './api/apiBase';
import './styles.css';

const queryClient = new QueryClient();

/**
 * Single apex origin per Step 6-B. The seashell iframe
 * is at the path-prefix `/seashell/` but the origin is
 * the apex, so the parent atlantic-atoll's
 * `<BearerForwarder>` — auto-deriving its allow-list from
 * the BFF's `/api/atoll/remotes` manifest via `useIslands()`
 * (per Sessions E+F Phase 2) — posts to this same apex
 * and the receiver's `event.source === window.parent` +
 * allow-list checks accept it.
 */
const APEX_ORIGIN = 'https://dev.archipelago-architecture.com:8443';
const CONFIG_PATH = apiPath('/api/auth/google/config');

const mountNode = document.getElementById('root');
if (!mountNode) {
    throw new Error(
        'Vite entry: #root mount node missing from index.html',
    );
}

/**
 * Boot sequence (Session G Act 2 Phase 3 + Session I):
 *
 *   1. Resolve the seashell-island's auth chrome config
 *      from the BFF (one round-trip to `GET
 *      /api/auth/google/config` via the framework's
 *      typed wrapper `getGoogleAuthConfig()`).
 *
 *   2. Mount the SPA under `<GoogleAuthProvider
 *      clientId={resolved_or_empty}>`. The `clientId`
 *      prop is the resolved value (empty when
 *      `application.yml` has not wired it; the chrome
 *      still renders — `<GoogleSignInButton>` /
 *      `<GoogleAuthProvider>` show "auth not configured"
 *      state per the documented contract).
 *
 *   3. Mount `<BearerMessageReceiver>` inside the auth
 *      provider so its `useEffect` registers a
 *      `window.message` listener immediately; the auth-
 *      cache write-throughs flow into `<AuthProvider>`
 *      via the receiver's `setBearer()`. Standalone-mode
 *      (no parent atoll) → empty allow-list is the
 *      documented safe no-op; iframe-mounted → apex
 *      allow-list.
 *
 *   4. Wrap the existing tree in `<QueryClientProvider>`
 *      (already required for `<HelloPanel>`'s TanStack
 *      Query dependency) inside the auth provider so any
 *      future consumer can read `useAuth()`.
 *
 * Failure path: a `reject` from `getGoogleAuthConfig`
 * renders a static error-pre into `#root` rather than
 * mounting a half-broken SPA. The error surfaces the
 * network or HTTP-status failure verbatim — debugging
 * this requires the exact `GET /api/auth/google/config`
 * response from the BFF.
 */
void getGoogleAuthConfig(CONFIG_PATH).then((config) => {
    if (!mountNode) {
        return;
    }
    const receiverOrigins: ReadonlyArray<string> = isStandalone()
        ? []
        : [APEX_ORIGIN];
    const clientId = config.googleClientId ?? '';
    createRoot(mountNode).render(
        <StrictMode>
            <GoogleAuthProvider clientId={clientId}>
                <BearerMessageReceiver allowedOrigins={receiverOrigins} />
                <QueryClientProvider client={queryClient}>
                    <HomePage />
                </QueryClientProvider>
            </GoogleAuthProvider>
        </StrictMode>,
    );
}).catch((err: unknown) => {
    const message = err instanceof Error ? err.message : String(err);
    if (mountNode) {
        mountNode.innerHTML =
            `<pre class="seashell-boot-error">Failed to load ` +
            `seashell chrome configuration: ${message}</pre>`;
    }
});

