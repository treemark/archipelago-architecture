// AtollMenu.tsx — pacific-atoll's atoll-menu component.
//
// Session 4 of pacific-atoll-example.md lands this as the
// runtime-driven counterpart to the static `RouteRegistry`
// nav: the menu walks the BFF's `GET /api/atoll/remotes`
// manifest and renders one `<NavLink>` per hosted island.
//
// Pass B of the data-driven shell extraction plan moves
// the manifest-cache loader out of the consumer and into
// the lib (`useIslandsState()` in `core/react/atoll/`). The
// component still owns the render-time shell of "loading |
// error | ready"; only the loader moved to the lib.
//
// Per the slim-frontend rule (master plan
// `pacific-atoll-example.md` §"Why pacific-atoll stays
// minimal"), the component is presentational + state
// hand-off: the loader + state machine all live in the
// lib; data validation, persistence, and business
// rules live in the BFF.
//
// The component renders (1) a fallback "loading" while
// waiting, (2) an "atoll menu offline" surface on
// network error (so a missing BFF doesn't break the
// landing page).

import { useEffect } from 'react';
import { NavLink } from 'react-router-dom';
import {
    useIslandsState,
    type IslandDescriptor,
} from 'archipelago-architecture-core-react-atoll';

export function AtollMenu() {
    const state = useIslandsState();

    // Trigger the loader on mount in case the router
    // isn't yet triggering it (defensive — the router
    // also calls `useIslands()` so the loader is
    // started from that side too; idempotent).
    useEffect(() => {
        // No-op; the loader starts on first
        // `useIslands()` / `useIslandsState()` call.
    }, []);

    if (state.kind === 'error') {
        return (
            <span
                className="atoll-menu atoll-menu--error"
                role="status"
            >
                {state.error.message}
            </span>
        );
    }

    const islands: ReadonlyArray<IslandDescriptor> =
        state.kind === 'ready' ? state.islands : [];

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