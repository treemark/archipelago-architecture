// islands.ts — pacific-atoll's hosted-islands manifest
// loader. The single source of truth for the SPA's two
// manifest consumers (`<AtollMenu />` and the iframe-mount
// chrome's `findIsland(id)` in
// `pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx`'s
// caller-side lookup semantics).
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
// `id`, `baseUrl`, `label`, `pathPrefix`; MVP record
// per Session J lines 132-141 + 145). The iframe-mount
// chrome (`<IslandMount>`) takes `id` and `baseUrl` as
// props directly — the resolved URL comes from
// `<RouteRegistry>`'s caller-side lookup, not from an
// internal `find*` call inside `<IslandMount>` (Session
// K.1 Decision 2). The menu uses `id` for the React key
// and `label` + `pathPrefix` for the menu link. `baseUrl`
// is consumed by `<RouteRegistry>` when wrapping
// `<IslandMount>` in the iframe mount entry; encoded
// there rather than looked up from this cache at the
// `<RouteRegistry>` callsite because the atoll's
// lockfile-of-truth is the BFF, and `RouteRegistry.tsx`
// hardcodes `baseUrl` for K.1 per Locked Decision 4.
//
// The fetch is cached in module scope so the menu and
// the iframe-mount chrome share a single round-trip; per-
// call BFF load only happens once per page load. The
// in-flight promise dedupes parallel cold-loads (e.g.
// when the menu's `useEffect` and a cold-load
// `<IslandRegistryBoundary>`'s `useEffect` race on
// a direct navigation to `/seashell/*`).

export interface IslandDescriptor {
    id: string;
    baseUrl: string;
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
 *          wrap this in a `<IslandRegistryBoundary>` so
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
 * Find a single hosted island by its `id`. Used by
 * `<IslandMount>`'s caller-side lookup (the
 * `<RouteRegistry>` shell wraps the iframe mount in a
 * `findIsland(id)` check; the component itself does NOT
 * look islands up internally per Session K.1 Decision 2).
 *
 * Synchronous by contract — `<RouteRegistry>` is a
 * renderer that cannot `await`. Returns `undefined` if
 * the manifest has not yet loaded; the atoll's chrome
 * wraps iframe-mount call sites in
 * `<IslandRegistryBoundary>` so this `undefined` case
 * never reaches the user (the boundary awaits
 * `loadIslands()` before rendering the wrapped mount).
 *
 * @param id  the consumer-facing identifier (e.g.
 *            `'seashellIsland'`)
 * @returns   the matching `IslandDescriptor`, or
 *            `undefined` if no entry has that id OR if
 *            the manifest has not yet loaded.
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
 * Test-only escape hatch — clears the cached islands so
 * the next `loadIslands()` call hits the BFF again.
 * Production code never calls this; tests do.
 */
export function __resetIslandsCacheForTests(): void {
    cachedIslands = null;
    inFlight = null;
}