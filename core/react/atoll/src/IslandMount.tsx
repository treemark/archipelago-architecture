// IslandMount.tsx — the atoll-shape iframe mount.
// Renders the hosted island's page in an iframe
// inside the atoll's chrome. The host's coupling
// seam.
//
// Props (`IslandMountProps`) are exported from
// `core/react/atoll/src/types.ts`. The implementation
// lives in this file per the data-driven shell
// extraction plan's D1 decision (rolling back the
// atoll-shape "types-only until second consumer"
// deferral): this component is pure-presentational
// with no per-atoll state, so it earns its
// lib-implementation status with a single consumer.
//
// Per Session K.1 Decision 2 (locked 2026-10-19):
// this component does no internal lookup. The
// caller (`<RouteRegistry>` or
// `<AtollIslandsRouter>`) resolves the `id` to a
// `baseUrl` and passes it as a prop. Pushing the
// lookup up keeps the component presentational —
// no module-scope state, no boundary dependency,
// easy to test in vitest when the suite lands.
//
// `routeKey` is bound to `<iframe key={routeKey ?? id}>`
// per Session K.1 Decision 3 — locks the React mount
// key when/if consumers pass a non-default value
// (no-op for K.1; K.2's cross-island nav plumbing
// passes one).
//
// The default sandbox omits `allow-top-navigation`
// deliberately: the SPA boots an iframe that hosts
// the island's page; the island must NOT navigate
// the top frame out of the atoll. (Session J
// line 121.)

import { Suspense, type ComponentType, type ReactElement } from 'react';
import type { IslandMountProps } from './types';
import { ErrorSurface } from './ErrorSurface';
import { ErrorBoundary } from './ErrorBoundary';
import {
    DEFAULT_SANDBOX,
    type IframeSandboxToken,
} from './IslandMountSandbox';

const DEFAULT_FALLBACK: ComponentType<{
    error: Error;
    retry: () => void;
}> = ({ error, retry }) => (
    <ErrorSurface message={error.message} onRetry={retry} />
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
            <div className="atoll-island-skeleton">
                Loading…
            </div>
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