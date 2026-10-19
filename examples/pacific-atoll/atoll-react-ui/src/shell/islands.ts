// islands.ts — pacific-atoll's hosted-islands manifest
// loader. The single source of truth for the SPA's two
// manifest consumers (`<AtollMenu />` and the federation
// chrome's `findRemote(...)`).
//
// Session C unifies what was previously a dev/prod split
// (per Q2 in `dev-log/atoll/atoll-open-questions.md`
// §2): pacific-atoll no longer reads its hosted-island
// list from a checked-in `remotes.json` (dev path) AND
// no longer has a separate production BFF loader with
// env-switching. Both consumers read the BFF's
// `/api/atoll/remotes` endpoint at SPA boot via this
// module. The Vite dev server's `/api` proxy points at
// the atoll BFF (`vite.config.ts`), so dev and prod share
// the same loader with no env-switching.
//
// The BFF serves `IslandDescriptor`-shaped rows from
// `core/spring/atoll/` (Java record carrying
// `name`, `scope`, `url`, `exposedModule`, `label`,
// `pathPrefix`). The federation mount
// (`<RemoteMount>`) reads only the
// `name`/`scope`/`url` subset — the other fields are
// the menu's rendering surface (`label`, `pathPrefix`)
// and the route's exposed-module reference
// (`exposedModule`, hard-coded in `RouteRegistry.tsx`).
// The BFF record carries all six fields anyway because
// the menu is the same row count.
//
// The fetch is cached in module scope so the menu and
// the federation chrome share a single round-trip; per-
// call BFF load only happens once per page load. The
// in-flight promise dedupes parallel cold-loads (e.g.
// when the menu's `useEffect` and a cold-load
// `<RemoteRegistryBoundary>`'s `useEffect` race on
// a direct navigation to `/seashell/*`).

export interface IslandDescriptor {
    name: string;
    scope: string;
    url: string;
    exposedModule: string;
    label: string;
    pathPrefix: string;
}

let cachedIslands: ReadonlyArray<IslandDescriptor> | null = null;
let inFlight: Promise<ReadonlyArray<IslandDescriptor>> | null = null;

/**
 * Load (and cache) the atoll's hosted-islands manifest
 * from the BFF's `GET /api/atoll/remotes` endpoint.
 *
 * @returns The cached manifest on subsequent calls; the
 *          initial fetch's resolved value on the first
 *          call. The in-flight promise is deduped — two
 *          parallel callers share one network round-trip.
 * @throws  Whatever `fetch` throws (network error,
 *          non-2xx response, JSON parse error). Callers
 *          wrap this in a `<RemoteRegistryBoundary>` so
 *          the user sees a `<RemoteError>` surface on
 *          BFF-down rather than a blank screen.
 */
export function loadIslands(): Promise<ReadonlyArray<IslandDescriptor>> {
    if (cachedIslands !== null) {
        return Promise.resolve(cachedIslands);
    }
    if (inFlight !== null) {
        return inFlight;
    }
    inFlight = fetch('/api/atoll/remotes')
        .then((res) => {
            if (!res.ok) {
                throw new Error(`BFF returned HTTP ${res.status}`);
            }
            return res.json() as Promise<ReadonlyArray<IslandDescriptor>>;
        })
        .then((data) => {
            cachedIslands = data;
            return data;
        })
        .finally(() => {
            inFlight = null;
        });
    return inFlight;
}

/**
 * Find a single hosted island by its consumer-facing
 * `name`. Used by `<RemoteMount>`'s
 * `findRemote(remoteName)` call.
 *
 * Synchronous by contract — `<RemoteMount>` is a
 * renderer that cannot `await`. Returns `undefined` if
 * the manifest has not yet loaded; the federation chrome
 * wraps federation-mount call sites in
 * `<RemoteRegistryBoundary>` so this `undefined` case
 * never reaches the user (the boundary awaits
 * `loadIslands()` before rendering `<RemoteMount>`).
 *
 * @param name  the consumer-facing name (e.g.
 *              `'seashellIsland'`)
 * @returns     the matching `IslandDescriptor`, or
 *              `undefined` if no entry has that name OR
 *              if the manifest has not yet loaded.
 */
export function findRemote(
    name: string
): IslandDescriptor | undefined {
    if (cachedIslands === null) {
        return undefined;
    }
    return cachedIslands.find((i) => i.name === name);
}

/**
 * Test-only escape hatch — clears the cached islands so
 * the next `loadIslands()` call hits the BFF again.
 * Production code never calls this; tests do.
 */
export function __resetIslandsCacheForTests(): void {
    cachedIslands = null;
    inFlight = null;
}