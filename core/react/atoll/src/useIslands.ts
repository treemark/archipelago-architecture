// useIslands.ts — the atoll-shape hook that subscribes
// to the BFF's `/api/atoll/remotes` manifest. Replaces
// the module-scope `loadIslands()` cache that previously
// lived at
// `examples/pacific-atoll/atoll-react-ui/src/shell/
//  islands.ts`. Lifted + rebased as a hook per the
// data-driven shell extraction plan (Pass B).
//
// The module-scope cache + listener-set pattern
// preserves single-round-trip semantics across multiple
// consumers (the existing `loadIslands()` invariant).
// `useIslands()` triggers the fetch lazily on first
// use; subsequent calls share the in-flight promise.
//
// `useIslands()` returns the populated array, or `null`
// while loading or after an error. The optional
// `useIslandsState()` exposes the full
// `{kind: 'loading'|'ready'|'error'}` union for
// components that need to render a skeleton-or-error
// surface (the `<IslandRegistryBoundary>`).
//
// `findIsland(id)` is the synchronous lookup helper
// preserved for callers that need to resolve by id
// without rendering. Returns `undefined` when the
// manifest has not yet loaded.
//
// `__resetIslandsCacheForTests()` clears the cache
// + the in-flight promise. Production code never
// calls it; vitest (deferred per plan resolutions)
// wires it into a test-reset hook.

import { useEffect, useState } from 'react';

/** The BFF's `/api/atoll/remotes` response shape. */
export interface IslandDescriptor {
    id: string;
    baseUrl: string;
    label: string;
    pathPrefix: string;
}

type LoadState =
    | { kind: 'loading' }
    | { kind: 'ready'; islands: ReadonlyArray<IslandDescriptor> }
    | { kind: 'error'; error: Error };

let cachedIslands: ReadonlyArray<IslandDescriptor> | null = null;
let inFlight: Promise<ReadonlyArray<IslandDescriptor>> | null = null;
let cachedError: Error | null = null;
const listeners = new Set<() => void>();

function notify(): void {
    for (const cb of listeners) {
        cb();
    }
}

function triggerLoad(): void {
    if (cachedIslands !== null || cachedError !== null) {
        return;
    }
    if (inFlight !== null) {
        return;
    }
    inFlight = fetch('/api/atoll/remotes')
        .then((res) => {
            if (!res.ok) {
                throw new Error(
                    `BFF returned HTTP ${res.status}`
                );
            }
            return res.json() as Promise<
                ReadonlyArray<IslandDescriptor>
            >;
        })
        .then((data) => {
            cachedIslands = data;
            notify();
            return data;
        })
        .catch((err: unknown) => {
            cachedError =
                err instanceof Error
                    ? err
                    : new Error(String(err));
            notify();
            // Re-throw so any direct .catch() in a
            // boundary or a Suspense fallback can see
            // it; the cache state is already updated.
            throw cachedError;
        })
        .finally(() => {
            inFlight = null;
        });
}

function getCurrentSnapshot(): LoadState {
    if (cachedError !== null) {
        return { kind: 'error', error: cachedError };
    }
    if (cachedIslands !== null) {
        return {
            kind: 'ready',
            islands: cachedIslands,
        };
    }
    return { kind: 'loading' };
}

/**
 * Subscribe to the BFF's hosted-islands manifest. The
 * fetch is triggered lazily on first use; multiple
 * callers share one network round-trip via the
 * module-scope cache.
 */
export function useIslandsState(): LoadState {
    triggerLoad();
    const [snapshot, setSnapshot] = useState<LoadState>(
        getCurrentSnapshot
    );
    useEffect(() => {
        const cb = (): void => setSnapshot(getCurrentSnapshot());
        listeners.add(cb);
        return () => {
            listeners.delete(cb);
        };
    }, []);
    return snapshot;
}

/**
 * Return the populated island (descriptor) array, or
 * `null` while loading or after an error. The caller
 * is responsible for showing the loading/error state
 * (typically via `<IslandRegistryBoundary>`).
 */
export function useIslands():
    | ReadonlyArray<IslandDescriptor>
    | null {
    const state = useIslandsState();
    return state.kind === 'ready' ? state.islands : null;
}

/**
 * Resolve an island by id synchronously. Returns
 * `undefined` when the manifest has not yet loaded.
 * The caller is responsible for wrapping in a boundary
 * that awaits the manifest before rendering.
 */
export function findIsland(
    id: string
): IslandDescriptor | undefined {
    if (cachedIslands === null) {
        return undefined;
    }
    return cachedIslands.find((i) => i.id === id);
}

/**
 * Test-only escape hatch. Clears the cached islands
 * + the in-flight promise.
 */
export function __resetIslandsCacheForTests(): void {
    cachedIslands = null;
    inFlight = null;
    cachedError = null;
    notify();
}