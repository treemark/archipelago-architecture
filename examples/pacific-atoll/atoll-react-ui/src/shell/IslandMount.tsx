// IslandMount.tsx — pacific-atoll's atoll-shape iframe
// mount. Renders the hosted island's page in an iframe
// inside the atoll's chrome. The host's coupling seam.
//
// Props (`IslandMountProps`) are imported from
// `archipelago-architecture-core-react-atoll`; the
// implementation lives here per Session K.1 Decision 1
// (locked 2026-10-19): matches the existing pattern
// where the per-atoll concretion (the federation runtime
// resolver in earlier sessions; the iframe mount in K.1)
// is a pacific-atoll file, while the lib exposes only the
// props shape.
//
// Per Decision 2 (locked): this component does no internal
// lookup. The caller (`<RouteRegistry>` in
// `RouteRegistry.tsx`) is responsible for resolving the
// `id` to a `baseUrl`. Pushing the lookup up to the caller
// keeps the component presentational — no module-scope
// state, no boundary dependency, easy to test.
//
// `routeKey` is bound to `<iframe key={routeKey ?? id}>` per
// Decision 3 — locks the React mount key when/if consumers
// pass a non-default value (no-op for K.1; K.2's
// cross-island nav plumbing will pass one).
//
// The default sandbox omits `allow-top-navigation`
// deliberately: the SPA boots an iframe that hosts the
// island's page; the island must NOT navigate the top
// frame out of the atoll. (Session J lines 121.)

import { Suspense, type ComponentType, type ReactElement } from 'react';
import type { IslandMountProps } from 'archipelago-architecture-core-react-atoll';
import { RemoteError } from './RemoteError';
import { ErrorBoundary } from './ErrorBoundary';
import { DEFAULT_SANDBOX, type IframeSandboxToken } from './IslandMountSandbox';

const DEFAULT_FALLBACK: ComponentType<{
    error: Error;
    retry: () => void;
}> = ({ error, retry }) => (
    <RemoteError message={error.message} onRetry={retry} />
);

export function IslandMount({
    id,
    baseUrl,
    sandbox,
    loading: Loading,
    fallback: Fallback,
    routeKey,
}: IslandMountProps): ReactElement {
    const resolvedSandbox: ReadonlyArray<IframeSandboxToken> =
        (sandbox ?? DEFAULT_SANDBOX) as ReadonlyArray<IframeSandboxToken>;
    const resolvedFallback: ComponentType<{
        error: Error;
        retry: () => void;
    }> = Fallback ?? DEFAULT_FALLBACK;

    const loadingNode: ReactElement =
        typeof Loading === 'function' ? (
            <Loading />
        ) : Loading ? (
            Loading
        ) : (
            <div className="atoll-island-skeleton">Loading…</div>
        );

    return (
        <ErrorBoundary fallback={resolvedFallback}>
            <Suspense fallback={loadingNode}>
                <iframe
                    key={routeKey ?? id}
                    src={baseUrl}
                    sandbox={resolvedSandbox.join(' ')}
                    className="atoll-island-frame"
                    title={`Island ${id}`}
                />
            </Suspense>
        </ErrorBoundary>
    );
}