// IslandRegistryBoundary.tsx — pacific-atoll's
// atoll-registry loading boundary. Wraps iframe-mount
// call sites in `RouteRegistry.tsx` so the iframe-mount
// chrome can rely on `islands.ts`'s cache being
// populated by the time `<IslandMount>` renders.
//
// Per the slim-frontend rule (master plan
// `dev-log/atoll/pacific-atoll-example.md` §"Why
// pacific-atoll stays minimal"), the boundary is
// presentational + state hand-off: data fetch + state
// ownership live here; persistence and business rules
// live in the BFF. The boundary is the atoll's
// concretion, not a generic React library component —
// see `core/react/routing/` for the routing chrome
// rules this component honors.
//
// Two render states:
//   1. `'loading'` — first paint on a cold-load direct
//      navigation to `/seashell/*` (the menu's
//      `useEffect` hasn't run yet). Renders a small
//      skeleton ("Loading islands…") using the existing
//      `.atoll-remote-skeleton` CSS class.
//   2. `'error'` — the BFF's `/api/atoll/remotes`
//      response was non-2xx, the JSON parse failed, or
//      `fetch` itself errored. Renders the existing
//      `<RemoteError>` surface so the user can retry
//      (window reload).
//   3. `'ready'` — cache populated, render `children`.
//
// Once the cache is populated, the boundary never
// re-fetches (the `islands.ts` module-scope cache
// outlives the boundary across navigations).
//
// Session K.1 (2026-10-19) renamed the file and the
// export from the prior federation-chrome surface to
// the iframe-mount surface (iframe path rename via
// `git mv` preserves history).

import { useEffect, useState, type ReactNode } from 'react';
import { loadIslands } from './islands';
import { RemoteError } from './RemoteError';

type LoadState =
    | { kind: 'loading' }
    | { kind: 'ready' }
    | { kind: 'error'; message: string };

export function IslandRegistryBoundary({
    children,
}: {
    children: ReactNode;
}) {
    const [state, setState] = useState<LoadState>({ kind: 'loading' });

    useEffect(() => {
        let cancelled = false;
        loadIslands()
            .then(() => {
                if (!cancelled) {
                    setState({ kind: 'ready' });
                }
            })
            .catch((e: unknown) => {
                if (cancelled) {
                    return;
                }
                setState({
                    kind: 'error',
                    message:
                        e instanceof Error
                            ? e.message
                            : 'Failed to load island manifest',
                });
            });
        return () => {
            cancelled = true;
        };
    }, []);

    if (state.kind === 'loading') {
        return (
            <div className="atoll-remote-skeleton">Loading islands…</div>
        );
    }
    if (state.kind === 'error') {
        return (
            <RemoteError
                message={state.message}
                onRetry={() => window.location.reload()}
            />
        );
    }
    return <>{children}</>;
}