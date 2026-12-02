// ShellFrame.tsx — pacific-atoll's chrome layout. Renders
// a top-bar with the `<AtollMenu />` (which walks the BFF's
// hosted-islands manifest at runtime) + a `<Slot/>`-driven
// sign-in control from `:core:react:authentication` + a
// `<MePanel>` for the signed-in horizontal chrome, and a
// `<main>` with `<Outlet />` for the routed content.
//
// Per the master plan's "Slim-frontend rule", the chrome
// is presentational + state hand-off. The `<AtollMenu />` is
// the only interactive nav element that consumes runtime
// state (the BFF's manifest). The auth bits
// (`<GoogleSignInButton>`, `<MePanel>`) read from
// `useAuth()` / `useBearerToken()` which hook into the
// framework auth aggregator; the actual sign-in flow is
// owned by `:core:react:authentication:google`.
//
// Session E (2026-10-29): the placeholder `<span
// className="atoll-signin-slot">Sign in</span>` is replaced
// with a `<Slot>` driving `<GoogleSignInButton>` (signed-
// out branch) + a `<MePanel>` (signed-in branch). Both
// pieces come from the framework's auth libs — no
// provider-specific code lives here. Authentication
// configuration (googleClientId) is resolved at boot from
// `GET /api/auth/google/config` via the framework lib's
// `getGoogleAuthConfig()` typed wrapper (see `main.tsx`'s
// boot sequence), so this file has no `clientId` literal
// — keeping auth config out of TypeScript per the user-
// stated preference. Session I moved the endpoint from
// `/api/atoll/config` to `/api/auth/google/config` (and
// the controller from `:core:spring:atoll` to
// `:core:spring:authentication:google`).

import { Outlet } from 'react-router-dom';
import { MePanel, Slot } from 'archipelago-architecture-core-react-authentication';
import { GoogleSignInButton } from 'archipelago-architecture-core-react-authentication-google';
import { AtollMenu } from './AtollMenu';

export function ShellFrame() {
    return (
        <div className="atoll-app">
            <header className="atoll-header">
                <span className="atoll-brand">pacific-atoll</span>
                <AtollMenu />
                <Slot
                    authenticated={<MePanel className="atoll-me-panel" />}
                    unauthenticated={
                        <GoogleSignInButton
                            className="atoll-signin-slot"
                            label="Sign in with Google"
                        />
                    }
                />
            </header>
            <main className="atoll-content">
                <Outlet />
            </main>
        </div>
    );
}
