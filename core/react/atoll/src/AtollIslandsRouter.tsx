// AtollIslandsRouter.tsx — the atoll-shape data-driven
// router. Walks `useIslands()` (the cached
// `/api/atoll/remotes` manifest) and feeds each row
// into react-router-dom's `useRoutes(...)`. Each
// `IslandDescriptor` becomes
// `<Route path="${pathPrefix}/*" element={<IslandMount
//   id={id} baseUrl={baseUrl} />}/>`.
//
// The parent `<IslandRegistryBoundary>` ensures
// islands is populated before this component
// renders, so `useIslands()` returns the populated
// array. Without the boundary, the first render
// returns `null` (useRoutes([]) → no match); the
// boundary shows the loading skeleton until ready.
//
// New in the data-driven shell extraction plan
// (Pass B). Replaces pac-atoll's hand-coded
// `/seashell/*` RouteEntry in Pass A — that's when
// `main.tsx` rewires to use this router as the
// layout child-route catch-all.

import { type ReactElement } from 'react';
import { useRoutes } from 'react-router-dom';
import { IslandMount } from './IslandMount';
import { useIslands } from './useIslands';

export function AtollIslandsRouter(): ReactElement | null {
    const islands = useIslands();
    return useRoutes(
        (islands ?? []).map((island) => ({
            path: `${island.pathPrefix}/*`,
            element: (
                <IslandMount
                    id={island.id}
                    baseUrl={island.baseUrl}
                />
            ),
        }))
    );
}