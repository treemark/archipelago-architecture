// RouteRegistry.tsx — pacific-atoll's **concrete** route
// table. Imports the `RouteEntry` / `RouteRegistry` shape
// from `core/react/routing/` (the framework-level routing
// horizontal concern) and provides the atoll-specific
// routes.
//
// Today's table has two entries: the `Landing` component
// at `/` and the `/seashell/*` iframe mount. Session K.1
// (2026-10-19) replaced the prior federation-runtime
// coupling with the iframe-mount chrome; the boundary
// is `<IslandRegistryBoundary>` and the loader is gone
// from `<RouteRegistry>` — the mount takes its `id` +
// `baseUrl` directly from this entry, and the lookup
// helper `findIsland(id)` lives in `islands.ts`.

// baseUrl hardcoded to http://localhost:5173/ for K.1
// (the seashell-island dev-server origin). Future-session
// follow-up: the atoll will only hardcode the BFF origin;
// islands' baseUrls come from
// GET ${bffOrigin}/api/atoll/remotes. Reconciliation
// point: the Vite proxy already hardcodes the BFF origin
// (`vite.config.ts` line ~50) — K.2 will move the
// islands' URLs onto the same lookup path.

import type { RouteEntry } from 'archipelago-architecture-core-react-routing';
import { Landing } from './Landing';
import { IslandMount } from './IslandMount';
import { IslandRegistryBoundary } from './IslandRegistryBoundary';

export const RouteRegistry: ReadonlyArray<RouteEntry> = [
    {
        path: '/',
        element: Landing,
        label: 'Home',
    },
    {
        path: '/seashell/*',
        element: () => (
            <IslandRegistryBoundary>
                <IslandMount
                    id="seashellIsland"
                    baseUrl="http://localhost:5173/"
                />
            </IslandRegistryBoundary>
        ),
        label: 'Seashell island',
    },
];