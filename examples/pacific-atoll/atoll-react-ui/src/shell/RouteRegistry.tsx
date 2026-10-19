// RouteRegistry.tsx — pacific-atoll's **concrete** route
// table. Imports the `RouteEntry` / `RouteRegistry` shape
// from `core/react/routing/` (the framework-level routing
// horizontal concern) and provides the atoll-specific
// routes.
//
// Today's table has two entries: the `Landing` component
// at `/` and the `/seashell/*` iframe mount. Pass B of
// the data-driven shell extraction plan imports
// `<IslandMount>` and `<IslandRegistryBoundary>` from
// `core/react/atoll/` instead of `./`. The hand-coded
// `/seashell/*` entry remains; Pass A drops it and
// rewires `main.tsx` to use `<AtollIslandsRouter>` as
// the layout child-route catch-all.

import type { RouteEntry } from 'archipelago-architecture-core-react-routing';
import {
    IslandMount,
    IslandRegistryBoundary,
} from 'archipelago-architecture-core-react-atoll';
import { Landing } from './Landing';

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