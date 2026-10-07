// RemoteMount.tsx — pacific-atoll's federation host's
// runtime resolver. Lazily loads the named remote's
// exposed module via `@module-federation/runtime`'s
// `init` + `loadRemote`. Wraps the resolved component in
// `<Suspense>` (for the lazy load) and an
// `<ErrorBoundary>` (for load failures and runtime
// errors). Renders a `<RemoteError>` surface in both
// the unknown-remote and load-failed cases.
//
// The `RemoteMountProps` shape (the only public surface
// of this component's input) is imported from
// `core/react/atoll/` — the atoll-shape horizontal
// concern. The `findRemote(name)` call goes through
// pacific-atoll's `RemoteRegistry.ts` (the per-atoll
// concretion populated from `remotes.json`).
//
// `init(...)` does not require a `shared` argument for
// the host runtime — Module Federation's runtime
// registers each island's singletons at load time, so
// the host doesn't need to pre-declare them. The
// canonical `federationShared` map (in
// `core/react/atoll/src/federation-shared.ts`) is
// consumed by islands' Vite-plugin
// `federation({ shared: federationShared })` calls —
// not by the host's `init`. This keeps the host's
// runtime simple and avoids a complex
// `ShareArgs | ShareArgs[]` shape (the runtime's
// `shared` type is intentionally richer than the
// island's Vite-plugin shape).
//
// The component is **unused in Session 3** — `RouteRegistry`
// is empty of federation mounts today. Session 4 adds
// the seashell-island route. The component is in the
// build to satisfy the master plan's Session 3 spec
// ("`{RemoteMount,RemoteError,Landing}.tsx`: the per-
// concretion components per the Session A design") and
// to let Session 4 plug in cleanly.

import { lazy, Suspense, type ComponentType } from 'react';
import { init, loadRemote } from '@module-federation/runtime';
import type { RemoteMountProps } from 'archipelago-architecture-core-react-atoll';
import { findRemote } from './RemoteRegistry';
import { RemoteError } from './RemoteError';
import { ErrorBoundary } from './ErrorBoundary';

// Track which federation scopes have been initialized.
// `@module-federation/runtime`'s `init(...)` is idempotent
// per scope, but tracking scopes locally keeps the
// `RemoteMount` calls cheap (no re-init on remount).
const initializedScopes = new Set<string>();

function ensureScopeInitialized(scope: string, url: string): void {
    if (initializedScopes.has(scope)) return;
    init({
        name: 'atoll',
        remotes: [{ name: scope, entry: url }],
    });
    initializedScopes.add(scope);
}

export function RemoteMount({
    remoteName,
    exposedModule,
}: RemoteMountProps) {
    const remote = findRemote(remoteName);
    if (!remote) {
        return (
            <RemoteError
                message={`Unknown remote "${remoteName}"`}
                onRetry={() => window.location.reload()}
            />
        );
    }

    const Component = lazy(async () => {
        ensureScopeInitialized(remote.scope, remote.url);
        const mod = (await loadRemote<{ default: ComponentType }>(
            `${remote.scope}/${exposedModule}`
        )) as { default: ComponentType } | undefined;
        if (!mod) {
            throw new Error(
                `loadRemote returned undefined for ${remote.scope}/${exposedModule}`
            );
        }
        return { default: mod.default };
    });

    return (
        <Suspense
            fallback={
                <div className="atoll-remote-skeleton">Loading…</div>
            }
        >
            <ErrorBoundary fallback={RemoteError}>
                <Component />
            </ErrorBoundary>
        </Suspense>
    );
}