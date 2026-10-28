// index.ts — the public surface of the
// `archipelago-architecture-core-react-routing` library.
//
// Exposes the type-level router-integration contracts
// (the framework-level horizontal concern shared by every
// Module Federation host in the archipelago pattern).
//
// What is in this public surface (and why):
//   * `RouteEntry`     — one row of the host's route
//                        table; the federation host
//                        imports this from every concrete
//                        route file.
//   * `RouteRegistry`  — the host's route table type;
//                        pacific-atoll's concretion lives
//                        at
//                        `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.ts`
//                        (follow-up Session 3).
//   * `NavItem`        — one entry in the top-bar nav.
//   * `NavDescriptor`  — the host's nav table type.
//
// What is NOT in this public surface (and why):
//   * A `<BrowserRouter>` mount. Per-consumer concretion;
//     pacific-atoll's mount lives in
//     `examples/pacific-atoll/atoll-react-ui/src/main.tsx`
//     (follow-up Session 3). The library exposes the
//     shape; the consumer wires the actual `react-router-dom`
//     v6 components.
//   * A `<RoutingShell />` implementation. The plan's
//     "Open questions" section defers the implementation
//     move until a second atoll appears.
//   * A concrete route table. The host's route table is a
//     per-atoll concretion; the library ships the shape
//     of a route, not the routes themselves.
//   * The federation chrome (`RemoteMount`, `RemoteRegistry`,
//     `federationShared`). Those live in `core/react/atoll/`
//     (follow-up Session 6). Routing chrome is a
//     framework-level horizontal concern; federation chrome
//     is an atoll-shape horizontal concern. The two are
//     distinct per the master plan.

export type {
    RouteEntry,
    RouteRegistry,
    NavItem,
    NavDescriptor,
} from './types';
