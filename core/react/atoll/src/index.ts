// index.ts — the public surface of the
// `archipelago-architecture-core-react-atoll` library.
//
// Exposes the atoll-shape federation-chrome type contracts
// (the atoll-shape horizontal concern shared by every
// concrete atoll in the archipelago pattern).
//
// What is in this public surface (and why):
//   * `RemoteMountProps` — the `<RemoteMount>` runtime
//                          resolver's props shape; the
//                          federation host's chrome
//                          concretion imports this from
//                          every remote-mount call site.
//   * `RemoteEntry`      — one row of the host's
//                          `RemoteRegistry`.
//   * `RemoteRegistry`   — the host's `RemoteRegistry` type.
//   * `AlertsStripProps` / `ProfileBadgeProps` /
//     `TopNavProps`      — slim-frontend prop types for the
//                          shell chrome's data-driven
//                          components (per the slim-frontend
//                          rule; data shapes are `unknown`
//                          for now since the BFF endpoints
//                          don't exist yet).
//
// What is NOT in this public surface (and why):
//   * The `RouteRegistry` *interface*. That lives in
//     `core/react/routing` (a routing chrome is a
//     framework-level horizontal concern; federation chrome
//     is an atoll-shape horizontal concern. The two are
//     distinct per the master plan).
//   * A `<RemoteMount>` *implementation*. Per-consumer
//     concretion; pacific-atoll's lives at
//     `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`
//     (Session 3).
//   * A concrete `RemoteRegistry`. The host's
//     `RemoteRegistry` is a per-atoll concretion. Pacific-
//     atoll populates it from the BFF's
//     `GET /api/atoll/remotes` endpoint (Session C,
//     2026-10-07) — see
//     `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`.
//     The pre-Session-C dev/prod split is collapsed; the
//     previously-separate dev `remotes.json` is removed.
//   * The `federationShared` runtime object. It is exported
//     as a named module export from `./federation-shared`,
//     not re-exported from this index. Pacific-atoll's
//     `vite.config.ts` imports it directly:
//     `import { federationShared } from
//     'archipelago-architecture-core-react-atoll/federation-shared'`.

export type {
    RemoteMountProps,
    RemoteEntry,
    RemoteRegistry,
    AlertsStripProps,
    ProfileBadgeProps,
    TopNavProps,
} from './types';