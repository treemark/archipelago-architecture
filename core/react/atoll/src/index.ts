// index.ts — the public surface of the
// `archipelago-architecture-core-react-atoll` library.
//
// Exposes the atoll-shape coupling-chrome type
// contracts AND its implementations: the data-driven
// island registry (hook + router), the iframe-mount
// chrome (component + boundary + sandbox tokens +
// error surface), and the slim-frontend prop types
// for the atoll-shape data-driven components.
//
// What is in this public surface (and why):
//   * `IslandMountProps` — the `<IslandMount>` iframe
//                          mount's props shape (added
//                          in Session K.1 Step 4).
//   * `IslandMount`      — the iframe-mount component's
//                          implementation. Lifted from
//                          pac-atoll's shell directory
//                          per the data-driven shell
//                          extraction plan (Pass B).
//   * `IslandMountSandbox` +
//     `IframeSandboxToken` +
//     `DEFAULT_SANDBOX`  — the iframe `sandbox` token
//                          literal union + the default
//                          `['allow-scripts',
//                          'allow-same-origin']` array
//                          (paired with `IslandMount`).
//   * `ErrorBoundary`    — React class error boundary.
//   * `ErrorSurface`     — atoll chrome error surface
//                          (formerly `RemoteError`,
//                          renamed in Pass B).
//   * `IslandRegistryBoundary` — loading | error | ready
//                          gate around
//                          `<AtollIslandsRouter>`.
//   * `AtollIslandsRouter` — data-driven wrapper that
//                          reads the cached manifest
//                          and feeds `useRoutes(...)`.
//   * `useIslands` /     — hooks consuming the
//     `useIslandsState`    module-scope cache.
//   * `findIsland`       — synchronous lookup helper.
//   * `__resetIslandsCacheForTests` — test escape hatch.
//   * `IslandDescriptor` — the BFF's
//                          `/api/atoll/remotes` row type.
//   * `AlertsStripProps` /
//     `ProfileBadgeProps` /
//     `TopNavProps`      — slim-frontend prop types for
//                          the shell chrome's
//                          data-driven components (per
//                          the slim-frontend rule; data
//                          shapes are `unknown` for now
//                          since the BFF endpoints don't
//                          exist yet).
//
// What is NOT in this public surface (and why):
//   * The `RouteRegistry` *interface*. That lives in
//     `core/react/routing` (a routing chrome is a
//     framework-level horizontal concern; atoll-shape
//     coupling chrome is atoll-shape. The two are
//     distinct per the master plan).
//   * A concrete `RouteRegistry`. The host's route
//     table is a per-atoll concretion; pac-atoll's
//     populates its `Landing` entry.
//   * `RemoteEntry` / `RemoteRegistry` /
//     `RemoteMountProps` / `federationShared` —
//     **deprecated 2026-10-19 by Session L**;
//     **slated for removal in Pass C** of the
//     data-driven shell extraction plan. Retained
//     here so any future accidental referent surfaces
//     as a `tsc` no-implementation error, not a
//     runtime crash.

export type {
    IslandMountProps,
    AlertsStripProps,
    ProfileBadgeProps,
    TopNavProps,
    // Deprecated; slated for removal in Pass C.
    RemoteMountProps,
    RemoteEntry,
    RemoteRegistry,
} from './types';

export { IslandMount } from './IslandMount';
export {
    DEFAULT_SANDBOX,
    type IframeSandboxToken,
} from './IslandMountSandbox';
export { ErrorBoundary } from './ErrorBoundary';
export { ErrorSurface } from './ErrorSurface';
export { IslandRegistryBoundary } from './IslandRegistryBoundary';
export { AtollIslandsRouter } from './AtollIslandsRouter';

export {
    useIslands,
    useIslandsState,
    findIsland,
    __resetIslandsCacheForTests,
    type IslandDescriptor,
} from './useIslands';