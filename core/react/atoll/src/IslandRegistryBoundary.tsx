// IslandRegistryBoundary.tsx — the atoll-shape
// atoll-registry loading boundary. Wraps iframe-mount
// call sites so the iframe-mount chrome can rely on
// the manifest being populated by the time
// `<IslandMount>` renders.
//
// Lifted to `core/react/atoll/src/` from
// `examples/pacific-atoll/atoll-react-ui/src/shell/
//  IslandRegistryBoundary.tsx` per the data-driven
// shell extraction plan (Pass B). The local
// `loadIslands()` module-scope cache was replaced
// with the lib's `useIslandsState()` hook; the rest
// of the boundary is verbatim.
//
// Three render states:
//   1. `'loading'` — first paint on a cold-load direct
//      navigation to `/seashell/*` (the menu's
//      `useEffect` hasn't run yet). Renders a small
//      skeleton ("Loading islands…") using the
//      `.atoll-remote-skeleton` CSS class.
//   2. `'error'` — the BFF's `/api/atoll/remotes`
//      response was non-2xx, the JSON parse failed,
//      or `fetch` itself errored. Renders the
//      `<ErrorSurface>` so the user can retry
//      (window reload).
//   3. `'ready'` — cache populated, render `children`.

import { type ReactNode } from 'react';
import { useIslandsState } from './useIslands';
import { ErrorSurface } from './ErrorSurface';

export function IslandRegistryBoundary({
    children,
}: {
    children: ReactNode;
}) {
    const state = useIslandsState();
    if (state.kind === 'loading') {
        return (
            <div className="atoll-remote-skeleton">
                Loading islands…
            </div>
        );
    }
    if (state.kind === 'error') {
        return (
            <ErrorSurface
                message={state.error.message}
                onRetry={() => window.location.reload()}
            />
        );
    }
    return <>{children}</>;
}