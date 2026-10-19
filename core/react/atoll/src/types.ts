// types.ts — the type-level contracts for the
// `core/react/atoll` library.
//
// This lib is **types + implementations** for the
// atoll-shape, post-Pass B (see
// `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`
// §D1). The framework's strong-typing + decoupled-code
// values push the atoll-shape horizontal concerns into a
// library, while the per-consumer concretions (the
// concrete atoll's `RouteRegistry`, the chrome's
// `<AlertsStrip />` / `<ProfileBadge />` / `<TopNav />`
// components) stay in the consumer (pacific-atoll today)
// until a second atoll appears.
//
// The previously-exported federation-era re-exports
// (`RemoteEntry`, `RemoteRegistry`, `RemoteMountProps`)
// were dropped in Pass C of
// `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`
// (2026-10-19). The atoll/island coupling is now iframe-
// mount + BFF-manifest-driven routing
// (`IslandMount` + `useIslands` + `<AtollIslandsRouter>`);
// no federation runtime is involved.

import type { ComponentType, ReactElement } from 'react';
//
// Exports (the atoll-shape public surface):
//   * `IslandMountProps` — the `<IslandMount>` iframe
//                          mount's props shape (additive
//                          in K.1 — see Session J lines 38-58).
//   * `AlertsStripProps` — slim-frontend prop type
//                          (placeholder; the data shape is
//                          a BFF endpoint contract that
//                          doesn't exist yet).
//   * `ProfileBadgeProps`— same as above.
//   * `TopNavProps`      — same as above.
//
// What is NOT in this public surface (and why):
//   * The `RouteRegistry` *interface*. That lives in
//     `core/react/routing` (routing is a framework-level
//     horizontal concern; atoll-shape coupling chrome
//     lives here). The two libs are siblings, not
//     parent/child.
//   * A concrete `IslandDescriptor` shape per atoll.
//     Pacific-atoll populates its boundary from the
//     BFF's `GET /api/atoll/remotes` endpoint (passed
//     through `useIslands()`'s cached manifest). The
//     future production SSM path replaces the BFF's
//     YAML binder without changing this contract.
//   * The `<AlertsStrip />` / `<ProfileBadge />` /
//     `<TopNav />` *implementations*. Per the slim-frontend
//     rule (master plan §"Why pacific-atoll stays minimal"),
//     the components are presentational + state hand-off
//     wrappers around BFF endpoints; their concrete
//     implementations land in pacific-atoll (or a future
//     atoll) once the BFF endpoints exist.

/**
 * The `<IslandMount>` iframe mount's props (additive per
 * Session K.1; see
 * `dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md`
 * Step 3). The full props shape is verbatim from Session J
 * lines 38-58.
 *
 * - `id`        — consumer-facing identifier; matches a row
 *                 in the host's `RouteRegistry` (e.g.
 *                 `'seashellIsland'`).
 * - `baseUrl`   — the island's page URL; `src` of the iframe.
 * - `sandbox`   — sandbox tokens override; defaults to
 *                 `['allow-scripts', 'allow-same-origin']`
 *                 (no top-navigation, no popups). Typed as a
 *                 `ReadonlyArray<IframeSandboxToken>` from
 *                 `IslandMountSandbox.ts` (the framework-
 *                 level literal-union type, lifted to the
 *                 lib in Pass B).
 * - `loading`   — loading placeholder; defaults to an
 *                 `atoll-island-skeleton` div with "Loading…".
 *                 Accepts a component type or a JSX element.
 * - `fallback`  — error fallback; defaults to `<ErrorSurface>`
 *                 with retry. The component takes an `Error`
 *                 and a `retry` callback.
 * - `routeKey`  — optional `routeKey` reserved for future
 *                 cross-island navigate plumbing; undefined
 *                 today (no postMessage nav in MVP). Reserved
 *                 on the prop surface so `<RouteRegistry>` can
 *                 pass one without a follow-on breaking change.
 *                 Bound to `<iframe key={routeKey ?? id}>`.
 */
export interface IslandMountProps {
    id: string;
    baseUrl: string;
    sandbox?: ReadonlyArray<string>;
    loading?: ComponentType | ReactElement;
    fallback?: ComponentType<{ error: Error; retry: () => void }>;
    routeKey?: string;
}

/**
 * The `<AlertsStrip />` slim-frontend component's props.
 *
 * Renders the alerts list from the
 * `/api/atoll/configuration/alerts` BFF endpoint (lands in
 * Session 7 once `core/spring/atoll/` ships the
 * configuration surface). The component is a thin
 * `useQuery(...)` wrapper that renders the alerts list;
 * the data shape is whatever the BFF returns, parsed by
 * the component into a presentational list.
 *
 * Per the slim-frontend rule (master plan §"Why pacific-
 * atoll stays minimal"), the component delegates to the
 * generated SDK; data, validation, persistence, and
 * business rules live in the BFF.
 */
export interface AlertsStripProps {
    /** When true, render a compact (icon-only) version. */
    compact?: boolean;
    /** Maximum number of alerts to show before "more" link. */
    maxVisible?: number;
}

/**
 * The `<ProfileBadge />` slim-frontend component's props.
 *
 * Renders the current user's display name and picture from
 * the `/api/atoll/me` BFF endpoint (lands in Session 7+).
 * The component is a thin `useQuery('/api/atoll/me')`
 * wrapper that renders an avatar + name.
 *
 * Per the slim-frontend rule, validation, sign-in flow, and
 * user-profile persistence live in the BFF; the component
 * is a presentational wrapper only.
 */
export interface ProfileBadgeProps {
    /** When true, render a compact (icon-only) version. */
    compact?: boolean;
}

/**
 * The `<TopNav />` slim-frontend component's props.
 *
 * Renders the top-bar nav that walks the host's
 * `NavDescriptor` (a `ReadonlyArray<NavItem>` from
 * `core/react/routing`). The nav is a presentational list
 * of `<NavLink>` items; route resolution lives in
 * `react-router-dom` and route *selection* lives in the
 * host's `RouteRegistry` (a pacific-atoll concretion).
 */
export interface TopNavProps {
    /**
     * Optional override for the "current route" highlight.
     * When unset, the component reads the current pathname
     * from the `react-router-dom` `useLocation` hook.
     */
    currentPath?: string;
}