// main.tsx — pacific-atoll's Vite entry point.
//
// Session 3 (this session) wires the SPA concretion:
//   - wrap the mount in `<BrowserRouter>` from
//     `react-router-dom` v6.
//   - render `<Routes>` with a layout `<Route>` whose
//     `element` is `<ShellFrame />` (the chrome layout).
//   - iterate the host's `RouteRegistry` for the inner
//     routes. Today's `RouteRegistry` has one entry
//     (the `Landing` at `/`).
//
// Pass A of the data-driven shell extraction plan
// rewires this file: atoll-host routes are NOT listed
// in `RouteRegistry` hand-by-hand; instead, an
// unmatched catch-all child <Route path="/*"> wraps
// <IslandRegistryBoundary><AtollIslandsRouter /></
//  IslandRegistryBoundary> as the LAST child of the
// layout <Route>. The <AtollIslandsRouter> feeds the
// BFF's /api/atoll/remotes manifest into react-router-
// dom's useRoutes(...), so adding a new hosted island
// requires only an artifact rebuild — no SPA-side
// route-table edit.
//
// The `RouteEntry` shape (the per-row contract) is
// imported from `core/react/routing/` — the framework-
// level routing chrome. The atoll-shape iframe-mount
// chrome (<IslandMount>, <IslandRegistryBoundary>,
// <AtollIslandsRouter>) is in `core/react/atoll/`. The
// two libs are siblings; the concrete route table and
// the BFF-driven child catch-all live here in
// pacific-atoll.
//
// See `dev-log/atoll/pacific-atoll-example.md` §"What
// the act-mode work looks like" + `dev-log/authentication
// /authentication-atoll-integration-plan.md` §"E"
// (Session E, 2026-10-29: see
// `dev-log/authentication/atoll-integration-session-e-pacific-atoll-spa-authentication-wiring.md`).

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import {
    AtollIslandsRouter,
    IslandRegistryBoundary,
} from 'archipelago-architecture-core-react-atoll';
import {
    GoogleAuthProvider,
    getGoogleAuthConfig,
} from 'archipelago-architecture-core-react-authentication-google';
import { ShellFrame } from './shell/ShellFrame';
import { RouteRegistry } from './shell/RouteRegistry';
import { BearerForwarder } from './shell/usePostMessageSender';
import './styles.css';

const mountNode = document.getElementById('root');
if (!mountNode) {
    throw new Error(
        'Vite entry: #root mount node missing from index.html'
    );
}

/**
 * Boot sequence (Session E + Session F Phase 2 + Session I):
 *   1. Resolve the atoll's chrome config from the BFF
 *      (one round-trip to `GET /api/auth/google/config`
 *      via the framework's typed wrapper
 *      `getGoogleAuthConfig()` from
 *      `archipelago-architecture-core-react-authentication-google`).
 *      Session I replaced the previous hand-rolled
 *      `shell/getAtollConfig.ts` with this typed wrapper
 *      (the lib is the canonical TS contract owner so
 *      per-consumer regeneration is unnecessary — see
 *      `dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`).
 *   2. Mount the SPA under `<GoogleAuthProvider>`. The
 *      `clientId` prop is the resolved value (null when
 *      application.yml has not wired it; the chrome still
 *      renders — `<GoogleSignInButton>` clicks just won't
 *      reach a real ID-token round-trip).
 *   3. The `<BearerForwarder>` (Phase 2: no
 *      `allowedOrigins` prop) and `<BrowserRouter>` are
 *      children of the provider so they live inside the
 *      `AuthStateContext` and can call `useBearerToken` /
 *      `useAuth` respectively. The `<BearerForwarder>`
 *      auto-derives its allow-list from the BFF's
 *      `/api/atoll/remotes` manifest via `useIslands()`.
 *
 * Failure path: if `getGoogleAuthConfig` rejects, we
 * render a static error message into `#root` rather than
 * mounting a half-broken SPA. The error surfaces the
 * network or HTTP-status failure verbatim — debugging
 * this requires the exact `GET /api/auth/google/config`
 * response from the BFF.
 */
void getGoogleAuthConfig().then((config) => {
    if (!mountNode) {
        return;
    }
    createRoot(mountNode).render(
        <StrictMode>
            <GoogleAuthProvider clientId={config.googleClientId ?? ''}>
                <BearerForwarder />
                <BrowserRouter>
                    <Routes>
                        <Route element={<ShellFrame />}>
                            {RouteRegistry.map((r) => (
                                <Route
                                    key={r.path}
                                    path={r.path}
                                    element={<r.element />}
                                />
                            ))}
                            <Route
                                path="/*"
                                element={
                                    <IslandRegistryBoundary>
                                        <AtollIslandsRouter />
                                    </IslandRegistryBoundary>
                                }
                            />
                        </Route>
                    </Routes>
                </BrowserRouter>
            </GoogleAuthProvider>
        </StrictMode>,
    );
}).catch((err: unknown) => {
    const message = err instanceof Error ? err.message : String(err);
    if (mountNode) {
        mountNode.innerHTML =
            `<pre class="atoll-boot-error">Failed to load ` +
            `atoll chrome configuration: ${message}</pre>`;
    }
});