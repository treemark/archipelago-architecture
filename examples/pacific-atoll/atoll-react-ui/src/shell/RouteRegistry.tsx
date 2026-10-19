// RouteRegistry.tsx — pacific-atoll's **concrete** route
// table. Imports the `RouteEntry` / `RouteRegistry` shape
// from `core/react/routing/` (the framework-level routing
// horizontal concern) and provides the atoll-specific
// routes.
//
// Today's table has two entries: the `Landing` component
// at `/` and the `/seashell/*` federation mount. Session 4
// landed the seashell-island entry; Session C unified the
// SPA's remote-discovery onto the BFF manifest (per Q2
// near-out in `dev-log/atoll/atoll-open-questions.md`)
// so the federation mount is wrapped in
// `<RemoteRegistryBoundary>` to gate render on
// manifest load.
//
// Per the master plan
// (`dev-log/atoll/pacific-atoll-example.md`
// §"Follow-up session 3" lines 302-307), the table is
// empty of federation mounts by design at the chrome-
// only stage — the chrome ships without a mounted
// remote. Session 4 wires seashell-island; Session C
// replaces the dev `remotes.json` source for that mount
// with the BFF manifest.
//
// The `import` order is deliberate: `Landing` is
// referenced before its `import` statement (the
// `RouteRegistry` array literal uses `Landing` directly).
// The host-shell MVP pattern (`atoll-host-shell-mvp-plan.md`
// lines 234-239) uses the same bottom-import workaround
// to keep the route table near the top of the file. A
// future revision may move the imports to the top once
// more routes are added.

import type { RouteEntry } from 'archipelago-architecture-core-react-routing';
import { Landing } from './Landing';
import { RemoteMount } from './RemoteMount';
import { RemoteRegistryBoundary } from './RemoteRegistryBoundary';

export const RouteRegistry: ReadonlyArray<RouteEntry> = [
    {
        path: '/',
        element: Landing,
        label: 'Home',
    },
    {
        path: '/seashell/*',
        element: () => (
            <RemoteRegistryBoundary>
                <RemoteMount
                    remoteName="seashellIsland"
                    exposedModule="./HomePage"
                />
            </RemoteRegistryBoundary>
        ),
        label: 'Seashell island',
    },
];