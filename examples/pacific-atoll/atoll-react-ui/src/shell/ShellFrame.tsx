// ShellFrame.tsx — pacific-atoll's chrome layout. Renders
// a top-bar nav that walks `RouteRegistry` for entries
// with a `label`, a placeholder `<span>` for the future
// sign-in control, and a `<main>` with `<Outlet />` for
// the routed content.
//
// Per the master plan's "Slim-frontend rule", the chrome
// is presentational + state hand-off. The
// `<NavLink>`-based nav is the only interactive element
// today; the `<span className="atoll-signin-slot">` is a
// placeholder (no click handler) that the auth-on-the-
// shell session (a follow-up) replaces with a real
// sign-in control bound to the BFF's `/api/auth/**`
// surface (Session 8 of the master plan).

import { NavLink, Outlet } from 'react-router-dom';
import { RouteRegistry } from './RouteRegistry';

export function ShellFrame() {
    return (
        <div className="atoll-app">
            <header className="atoll-header">
                <span className="atoll-brand">pacific-atoll</span>
                <nav className="atoll-topnav" aria-label="Atoll routes">
                    {RouteRegistry.filter((r) => r.label).map((r) => (
                        <NavLink
                            key={r.path}
                            to={r.path}
                            className={({ isActive }) =>
                                isActive
                                    ? 'atoll-topnav__link atoll-topnav__link--active'
                                    : 'atoll-topnav__link'
                            }
                            end={r.path === '/'}
                        >
                            {r.label}
                        </NavLink>
                    ))}
                </nav>
                <span className="atoll-signin-slot">Sign in</span>
            </header>
            <main className="atoll-content">
                <Outlet />
            </main>
        </div>
    );
}