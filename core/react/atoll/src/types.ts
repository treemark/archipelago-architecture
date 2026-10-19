// types.ts — the type-level contracts for the
// `core/react/atoll` library.
//
// This lib is **types-only** by design (see
// `dev-log/atoll/pacific-atoll-example.md` "Open questions"
// §"library vs implementation"). The framework's
// strong-typing + decoupled-code values push the
// atoll-shape horizontal concerns into a library, while
// the per-consumer concretions (the concrete atoll-shape
// iframe-mount implementation, the chrome's
// `<AlertsStrip />` / `<ProfileBadge />` / `<TopNav />`
// components) stay in the consumer (pacific-atoll today)
// until a second atoll appears.

import type { ComponentType, ReactElement } from 'react';
//
// Exports (the atoll-shape public surface):
//   * `RemoteMountProps` — the `<RemoteMount>` runtime
//                          resolver's props shape.
//   * `IslandMountProps` — the `<IslandMount>` iframe
//                          mount's props shape (additive
//                          in K.1 — see Session J lines 38-58).
//   * `RemoteEntry`      — one row of the host's
//                          `RemoteRegistry`.
//   * `RemoteRegistry`   — the host's `RemoteRegistry` type
//                          alias.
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
//     horizontal concern; federation chrome is atoll-shape).
//     The two libs are siblings, not parent/child.
//   * The `<RemoteMount>` *implementation*. Per-consumer
//     concretion; pacific-atoll's lives at
//     `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`
//     (Session 3). The library exposes the shape; the
//     consumer wires the actual `@module-federation/runtime`
//     `loadRemote(...)`.
//   * A concrete `RemoteRegistry`. The host's
//     `RemoteRegistry` is a per-atoll concretion. Pacific-
//     atoll populates it from the BFF's
//     `GET /api/atoll/remotes` endpoint — see
//     `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`
//     (Session C, 2026-10-07). The two-path split (Q2)
//     collapsed onto a single BFF source; the previously-
//     separate dev `remotes.json` is removed. The future
//     production SSM path replaces the BFF's YAML binder
//     without changing this contract.
//   * The `<AlertsStrip />` / `<ProfileBadge />` /
//     `<TopNav />` *implementations*. Per the slim-frontend
//     rule (master plan §"Why pacific-atoll stays minimal"),

/**
 * The `<RemoteMount>` runtime resolver's props.
 *
 * - `remoteName`    — the consumer-facing name in the host's
 *                     `RemoteRegistry` (e.g.
 *                     `'seashellIsland'`).
 * - `exposedModule` — the federation scope's exposed-module
 *                     name **as the host passes it to**
 *                     `loadRemote('${scope}/${exposedModule}')`
 *                     (e.g. `'HomePage'`) — the bare module
 *                     name, **NOT** the federation manifest
 *                     key (the form the island side declares
 *                     in `vite.config.ts`'s `exposes:` map —
 *                     `'./HomePage'`). The MF 2.9.2 runtime's
 *                     `matchRemoteWithNameAndExpose`
 *                     (`runtime-core/dist/utils/manifest.js:6-23`)
 *                     prepends one `'.'` to the post-`/`
 *                     segment when computing the container's
 *                     `get()` lookup key; the host MUST pass
 *                     the bare name so the runtime's
 *                     prepend produces the actual exposes-key.
 *                     See `RemoteMount.tsx:140` for the
 *                     compose site (Session F, 2026-10-19).
 *
 * Used by pacific-atoll's
 * `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`
 * (Session 3). The implementation is the consumer's
 * concern; the lib exposes the props shape.
 */
export interface RemoteMountProps {
    remoteName: string;
    exposedModule: string;
}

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
 *                 (no top-navigation, no popups). The
 *                 consumer-side `<IslandMount>` reads these
 *                 with its own narrower
 *                 `ReadonlyArray<IframeSandboxToken>` type
 *                 (K.1 ships the sandbox-token type
 *                 alongside the consumer-side component;
 *                 future-session direction is to land it
 *                 in the lib).
 * - `loading`   — loading placeholder; defaults to an
 *                 `atoll-island-skeleton` div with "Loading…".
 *                 Accepts a component type or a JSX element.
 * - `fallback`  — error fallback; defaults to `<RemoteError>`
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
 * One row of the host's `RemoteRegistry`.
 *
 * - `name`  — the consumer-facing name the host's
 *             `RouteRegistry` references
 *             (e.g. `'seashellIsland'`).
 * - `scope` — the federation scope declared by the
 *             island's `vite.config.ts`
 *             (`federation({ name: 'seashell', ... })`).
 *             The host's `loadRemote` call is
 *             `${scope}/${exposedModule}`.
 * - `url`   — the URL of the island's `remoteEntry.js`
 *             (e.g. `http://localhost:5173/remoteEntry.js`
 *             in dev).
 *
 * Matches the `RemoteEntry` shape the host-shell MVP plan
 * defines in `dev-log/atoll/atoll-host-shell-mvp-plan.md`
 * lines 188-192.
 */
export interface RemoteEntry {
    name: string;
    scope: string;
    url: string;
}

/**
 * The host's `RemoteRegistry` — `ReadonlyArray<RemoteEntry>`.
 *
 * Pacific-atoll's concretion is populated by the BFF's
 * `GET /api/atoll/remotes` endpoint via
 * `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`
 * (Session C, 2026-10-07). The previously-separate dev
 * `remotes.json` source is removed — both the menu
 * (`<AtollMenu />`) and the federation chrome
 * (`<RemoteMount>`'s `findRemote(name)`) share one module-
 * scope cache in `islands.ts`. The pre-Q2 dev/prod
 * split (the source of this morning's
 * "Unknown remote `seashellIsland`" bug) is closed.
 * Future production SSM work replaces the BFF's YAML
 * binder behind the same `GET /api/atoll/remotes` URL,
 * with no change to this contract.
 */
export type RemoteRegistry = ReadonlyArray<RemoteEntry>;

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
//     the components are presentational + state hand-off
//     wrappers around BFF endpoints; their concrete
//     implementations land in pacific-atoll (or a future
//     atoll) once the BFF endpoints exist.