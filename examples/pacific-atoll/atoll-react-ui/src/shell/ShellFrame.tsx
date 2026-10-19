// ShellFrame.tsx — pacific-atoll's chrome layout. Renders
// a top-bar with the `<AtollMenu />` (which walks the BFF's
// hosted-islands manifest at runtime), a placeholder
// `<span>` for the future sign-in control, and a `<main>`
// with `<Outlet />` for the routed content.
//
// Per the master plan's "Slim-frontend rule", the chrome
// is presentational + state hand-off. The `<AtollMenu />`
// is the only interactive nav element today; the
// `<span className="atoll-signin-slot">` is a placeholder
// (no click handler) that the auth-on-the-shell session
// (a follow-up) replaces with a real sign-in control
// bound to the BFF's `/api/auth/**` surface (Session 8 of
// the master plan).

import { Outlet } from 'react-router-dom';
import { AtollMenu } from './AtollMenu';

export function ShellFrame() {
    return (
        <div className="atoll-app">
            <header className="atoll-header">
                <span className="atoll-brand">pacific-atoll</span>
                <AtollMenu />
                <span className="atoll-signin-slot">Sign in</span>
            </header>
            <main className="atoll-content">
                <Outlet />
            </main>
        </div>
    );
}