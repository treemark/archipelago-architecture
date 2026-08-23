// HomePage — the pagination example UI's top-level dev shell.
//
// Pre-Session-3 plumbing (see
// dev-log/pre-session3-home-page.md): mounts <HelloPanel />
// and a placeholder <PaginationPanel /> behind a hand-rolled
// hash router. The shell is intentionally minimal: no
// react-router-dom, no global state, no provider tree beyond
// the QueryClientProvider that main.tsx mounts at the root.
// The eventual atoll-shell host will own those concerns and
// import each panel as a federated module (per
// `ScaffoldIslandPlugin`'s MF template); this dev shell is
// the "see it now" path while the framework is being built
// up from simple components down.
//
// Hash routing is sufficient for the dev shell because:
//   - Zero new dependencies.
//   - URL state survives reload (`/#/hello` and
//     `#/pagination` are both bookmarkable).
//   - The component is portable: when it becomes a federated
//     module island in the atoll host, the host owns routing
//     and this home page is replaced by per-route island
//     mounts.
//
// Valid routes:
//   - `''` or `'/'`     → landing view (the panel index).
//   - `'hello'`         → <HelloPanel />.
//   - `'pagination'`    → <PaginationPanel /> (placeholder).
// Any other segment falls back to the landing view. The hook
// is exported alongside the component for testability.

import { useEffect, useState } from 'react';
import { HelloPanel } from './HelloPanel';
import { PaginationPanel } from './PaginationPanel';

/**
 * Returns the current hash segment, stripped of its leading
 * `'/'`. Subscribes to `hashchange` so the component
 * re-renders on in-page navigation.
 *
 * Examples (assuming `window.location.hash`):
 *   - `''`             → `''`
 *   - `'#'`            → `''`
 *   - `'#/hello'`      → `'hello'`
 *   - `'#/pagination'` → `'pagination'`
 *   - `'#/foo/bar'`    → `'foo'` (only the first segment is
 *                        considered; this is a dev shell, not
 *                        a router).
 */
export function useHashRoute(): string {
    const [route, setRoute] = useState<string>(() => readHashRoute());

    useEffect(() => {
        const onHashChange = () => setRoute(readHashRoute());
        window.addEventListener('hashchange', onHashChange);
        return () => window.removeEventListener('hashchange', onHashChange);
    }, []);

    return route;
}

function readHashRoute(): string {
    const raw = window.location.hash.replace(/^#\/?/, '');
    // First segment only; treat nested paths as unknown.
    const segment = raw.split('/')[0] ?? '';
    return segment;
}

/**
 * A link that sets `window.location.hash` and lets the
 * `hashchange` listener in `useHashRoute` pick it up. Using
 * a real `<a href="#...">` (rather than a button) means the
 * URL is updated and middle-click / right-click → "open in
 * new tab" work the way the user expects.
 */
function NavLink({
    route,
    label,
    currentRoute,
}: {
    route: string;
    label: string;
    currentRoute: string;
}) {
    const isActive = route === currentRoute;
    const className = isActive
        ? 'home-page__link home-page__link--active'
        : 'home-page__link';
    return (
        <a className={className} href={`#/${route || ''}`}>
            {label}
        </a>
    );
}

export function HomePage() {
    const route = useHashRoute();

    return (
        <div className="home-page">
            <nav className="home-page__nav" aria-label="Example panels">
                <NavLink
                    route=""
                    label="Home"
                    currentRoute={route}
                />
                <NavLink
                    route="hello"
                    label="Hello panel"
                    currentRoute={route}
                />
                <NavLink
                    route="pagination"
                    label="Pagination panel"
                    currentRoute={route}
                />
            </nav>

            <main className="home-page__main">
                {route === 'hello' && <HelloPanel />}
                {route === 'pagination' && <PaginationPanel />}
                {route === '' && <Landing />}
            </main>
        </div>
    );
}

function Landing() {
    return (
        <section className="home-page__landing">
            <h1>archipelago — pagination example</h1>
            <p>
                Pick a panel above. The <strong>Hello panel</strong>{' '}
                exercises the existing <code>GET /api/hello</code>{' '}
                endpoint via the generated SDK. The{' '}
                <strong>Pagination panel</strong> is a placeholder
                for the upcoming <code>POST /api/seashell/page</code>{' '}
                consumer (Session 4 of{' '}
                <code>dev-log/pagination-end-to-end-plan.md</code>).
            </p>
        </section>
    );
}
