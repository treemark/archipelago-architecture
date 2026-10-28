// types.ts — the type-level contracts for the
// `core/react/routing` library.
//
// This lib is **types-only** by design (see the
// `dev-log/atoll/pacific-atoll-example.md` "Open questions"
// section, the "library vs implementation" bullet). The
// framework's strong-typing + decoupled-code values push
// the cross-cutting shape — the route table, the nav
// descriptor — into a library, while the per-consumer
// concretions (the concrete route entries, the
// `<BrowserRouter>` mount, the `<RoutingShell />` wrapper)
// stay in the consumer (pacific-atoll today) until a
// second atoll appears.
//
// Three exports:
//   * `RouteEntry`     — one row of the host's route
//                        table. Mirrors the `RouteEntry`
//                        shape from
//                        `dev-log/atoll/atoll-host-shell-mvp-plan.md`
//                        lines 210-218 verbatim (the
//                        Session A design, adopted by
//                        pacific-atoll's master plan).
//   * `RouteRegistry`  — the host's route table, an
//                        immutable array of `RouteEntry`.
//   * `NavItem`        — one entry in the top-bar nav
//                        (the `<NavLink>`-derived shape).
//   * `NavDescriptor`  — the host's nav table, an immutable
//                        array of `NavItem`.
//
// The library does NOT export a `<BrowserRouter>` mount,
// an `<Outlet />` wrapper, or a `<RoutingShell />`
// implementation. Those are pacific-atoll's concretions
// (pacific-atoll's `src/shell/ShellFrame.tsx`, the
// follow-up Session 3 work).
//
// The library is `react-router-dom`-aware only via the
// `ComponentType` type from `react` — no `react-router-dom`
// imports at the type level. The shape is router-library-
// agnostic on purpose: a consumer could swap
// `react-router-dom` for `@tanstack/react-router` and
// the `RouteEntry.element: ComponentType` contract would
// stay the same.

import type { ComponentType } from 'react';

/**
 * One row of the host's route table.
 *
 * - `path`    — the URL path the route matches. Use `'/'`
 *               for the landing route, `'/foo'` for a
 *               top-level route, `'/foo/*'` for a route
 *               that should mount a federated island
 *               underneath (the federation host owns the
 *               path segment, the island owns anything
 *               below it; see
 *               `atoll-fundamentals-revisited.md`
 *               §"The router contract").
 * - `element` — the React component to render when the
 *               route matches. For an atoll route, this
 *               is typically a `<RemoteMount>` shell
 *               concretion that lazily loads the
 *               federated island.
 * - `label`   — the human-readable label for the top-bar
 *               `<NavLink>`. Optional: routes without a
 *               label don't appear in the top-bar nav
 *               (they're still routable).
 */
export interface RouteEntry {
    path: string;
    element: ComponentType;
    label?: string;
}

/**
 * The host's route table — an immutable array of
 * `RouteEntry`. Consumers typically export a
 * `RouteRegistry` constant from a per-atoll `RouteRegistry.ts`
 * file (pacific-atoll's concretion lives at
 * `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.ts`,
 * follow-up Session 3).
 */
export type RouteRegistry = ReadonlyArray<RouteEntry>;

/**
 * One entry in the top-bar nav. The host's `<NavLink>`-
 * based nav walks the `NavDescriptor` and renders one
 * `NavItem` per entry.
 *
 * - `to`    — the URL the `<NavLink>` navigates to.
 * - `label` — the human-readable label rendered inside
 *             the `<NavLink>`.
 */
export interface NavItem {
    to: string;
    label: string;
}

/**
 * The host's nav table — an immutable array of `NavItem`.
 *
 * The library exposes this as a separate type from
 * `RouteRegistry` on purpose: a route may have a `label`
 * (and appear in the nav) without a `NavDescriptor` entry
 * (e.g. a 404 page), and a `NavItem` may point at a route
 * that doesn't appear in `RouteRegistry` (e.g. an external
 * link). The two are independent.
 */
export type NavDescriptor = ReadonlyArray<NavItem>;
