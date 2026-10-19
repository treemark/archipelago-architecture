// AtollMenu.tsx — pacific-atoll's atoll-menu component.
//
// Session 4 of pacific-atoll-example.md lands this as the
// runtime-driven counterpart to the static `RouteRegistry`
// nav: the menu walks the BFF's `GET /api/atoll/remotes`
// manifest (per the `IslandDescriptor` POJO shipped from
// `core/spring/atoll`) and renders one `<NavLink>` per
// hosted island. The dev server's Vite config forwards
// `/api/**` to the running BFF (`:8090`), so the fetch
// is a same-origin call.
//
// Session C unifies the menu and the iframe-mount chrome
// onto a single BFF loader: the local fetch + module-scope
// cache + IslandDescriptor interface are dropped in favor
// of `loadIslands()` from `islands.ts`. Both consumers
// share one module-scope cache — cold-load / direct-
// navigation to `/seashell/*` works because
// `<IslandRegistryBoundary>` awaits the same cache before
// rendering `<IslandMount>`.
//
// Per the slim-frontend rule (master plan
// `pacific-atoll-example.md` §"Why pacific-atoll stays
// minimal"), the component is presentational + state
// hand-off: the fetch + `useEffect` + error handling all
// live here; data validation, persistence, and business
// rules live in the BFF.
//
// The component renders (1) a fallback "loading" while
// waiting, (2) an "atoll menu offline" surface on network
// error (so a missing BFF doesn't break the landing page).
// Future sessions can replace the simple `fetch` with a
// generated SDK call once `react-typescript-client` lands.

import { useEffect, useState } from 'react';
import { NavLink } from 'react-router-dom';
import { loadIslands, type IslandDescriptor } from './islands';

export function AtollMenu() {
    const [islands, setIslands] = useState<ReadonlyArray<IslandDescriptor>>(
        []
    );
    const [error, setError] = useState<string | null>(null);

    useEffect(() => {
        let cancelled = false;
        loadIslands()
            .then((data) => {
                if (cancelled) {
                    return;
                }
                setIslands(data);
            })
            .catch((e: unknown) => {
                if (cancelled) {
                    return;
                }
                setError(
                    e instanceof Error
                        ? e.message
                        : 'Atoll menu: failed to reach BFF'
                );
            });
        return () => {
            cancelled = true;
        };
    }, []);

    if (error !== null) {
        return (
            <span className="atoll-menu atoll-menu--error" role="status">
                {error}
            </span>
        );
    }

    if (islands.length === 0) {
        // Loading, or the atoll hosts no islands. Render
        // an invisible-but-present placeholder so the
        // chrome's flexbox layout doesn't shift on load.
        return <span className="atoll-menu" aria-hidden="true" />;
    }

    return (
        <nav className="atoll-menu" aria-label="Atoll menu">
            {islands.map((island) => (
                <NavLink
                    key={island.id}
                    to={island.pathPrefix}
                    className="atoll-menu__link"
                >
                    {island.label}
                </NavLink>
            ))}
        </nav>
    );
}