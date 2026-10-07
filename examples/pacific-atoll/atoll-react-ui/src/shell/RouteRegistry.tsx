// RouteRegistry.tsx — pacific-atoll's **concrete** route
// table. Imports the `RouteEntry` / `RouteRegistry` shape
// from `core/react/routing/` (the framework-level routing
// horizontal concern) and provides the atoll-specific
// routes.
//
// Today's table has one entry: the `Landing` component
// mounted at `/` with a `Home` label. Session 4 adds the
// `/seashell/*` route (a `<RemoteMount>` shell concretion
// that lazily loads seashell-island's `<HomePage />`).
//
// Per the master plan
// (`dev-log/atoll/pacific-atoll-example.md`
// §"Follow-up session 3" lines 302-307), today's table is
// empty of federation mounts by design — the chrome ships
// without a mounted remote, the acceptance criterion is
// "an empty chrome with a top nav". Session 4 wires
// seashell-island.
//
// The `import` order is deliberate: `Landing` is
// referenced before its `import` statement (the
// `RouteRegistry` array literal uses `Landing` directly).
// The host-shell MVP pattern (`atoll-host-shell-mvp-plan.md`
// lines 234-239) uses the same bottom-import workaround
// to keep the route table near the top of the file. A
// future revision may move the `Landing` import to the
// top once more routes are added.

import type { RouteEntry } from 'archipelago-architecture-core-react-routing';
import { Landing } from './Landing';

export const RouteRegistry: ReadonlyArray<RouteEntry> = [
    {
        path: '/',
        element: Landing,
        label: 'Home',
    },
    // Session 4 adds:
    //   {
    //     path: '/seashell/*',
    //     element: () => (
    //         <RemoteMount
    //             remoteName="seashellIsland"
    //             exposedModule="./HomePage"
    //         />
    //     ),
    //     label: 'Seashell island',
    //   },
];