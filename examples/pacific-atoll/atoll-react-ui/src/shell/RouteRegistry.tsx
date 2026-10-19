// RouteRegistry.tsx — pacific-atoll's **concrete** route
// table. Imports the `RouteEntry` / `RouteRegistry` shape
// from `core/react/routing/` (the framework-level routing
// horizontal concern) and provides the atoll-specific
// routes.
//
// Today's table has one entry: the `Landing` component
// at `/`. Hosted-island routes are NOT listed here —
// Pass A of the data-driven shell extraction plan
// rewires `main.tsx` to render `<AtollIslandsRouter>`
// inside `<IslandRegistryBoundary>` as an unmatched
// catch-all child of the layout, fed by the BFF's
// `/api/atoll/remotes` manifest at runtime. The static
// table is now the atoll's only per-atoll route.

import type { RouteEntry } from 'archipelago-architecture-core-react-routing';
import { Landing } from './Landing';

export const RouteRegistry: ReadonlyArray<RouteEntry> = [
    {
        path: '/',
        element: Landing,
        label: 'Home',
    },
];