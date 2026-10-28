# core/react/routing

Shared React library that exposes the **framework-level
router-integration type contracts** — the shape of a route
table entry, the shape of a nav descriptor, the type alias
for a host's route registry. The library is **types-only**:
it does not ship a `<BrowserRouter>` mount, a
`<RoutingShell />` implementation, or a concrete route
table. Those are per-consumer concretions (pacific-atoll's
today; any future atoll's tomorrow).

## Why this library exists

Routing is a **horizontal concern at the framework level**,
not an atoll-specific concern. Per the Glossary in
[`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md),
horizontal concerns live under `core/<tier>/<pattern>/`
where `<pattern>` is the *pattern* (routing, form,
pagination, atoll-shape iframe-mount chrome), not the
*deployment unit* (atoll). The `core/react/routing/`
library is the framework-level home for the
router-integration shape; the `core/react/atoll/`
library (follow-up Session 6, refined through Pass A /
B / C of the data-driven shell extraction plan)
ships atoll-shape iframe-mount contracts AND
implementations (`<IslandMount>`, `useIslands()`,
`<AtollIslandsRouter>`, the slim-frontend prop types).

The library is **types-only** by design. The plan
([`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md)
§"Open questions", the "library vs implementation" bullet)
defers the implementation move — the default
`<RoutingShell />`, the `<BrowserRouter>` mount, the
`<Outlet />` wrapper — until a second atoll appears.
Pacific-atoll is the only consumer today; one consumer
doesn't justify an implementation in `core/`. The
shape-level types, by contrast, are useful from the first
consumer: they let pacific-atoll's `RouteRegistry` be
typed against the framework's `RouteEntry` shape instead
of inventing a local one.

## Public surface

| Export | Kind | Notes |
|--------|------|-------|
| `RouteEntry` | Type | One row of the host's route table. `{ path, element, label? }`. `element: ComponentType` is router-library-agnostic. |
| `RouteRegistry` | Type | The host's route table — `ReadonlyArray<RouteEntry>`. |
| `NavItem` | Type | One entry in the top-bar nav. `{ to, label }`. |
| `NavDescriptor` | Type | The host's nav table — `ReadonlyArray<NavItem>`. |

```ts
import type { RouteEntry, RouteRegistry } from 'archipelago-architecture-core-react-routing';

// pacific-atoll's per-atoll concretion (follow-up Session 3)
// The host's BFF serves `GET /api/atoll/remotes`; the SPA's
// `<AtollIslandsRouter>` reads the manifest and feeds it
// into `react-router-dom`'s `useRoutes(...)`. The
// hand-coded `RouteRegistry` lists only the atoll-host
// concretions (e.g. `Landing`); hosted islands are NOT
// in this table — the routing chrome drives them via the
// BFF manifest.
export const RouteRegistry: RouteRegistry = [
  { path: '/', element: Landing, label: 'Home' },
];
```

`label` is optional: routes without a `label` are still
routable but don't appear in the top-bar `<NavLink>` nav.
The `NavDescriptor` type is exposed separately from
`RouteRegistry` because the two are independent (a route
may have a `label` without a `NavDescriptor` entry, and
vice versa).

## Why types-only

The plan's "Open questions" section enumerates the
deferral:

> **Should `core/react/routing` ship a default
> `<RoutingShell />` implementation, or only the
> type-level contracts?** Today's plan (round-4) keeps
> the implementation in pacific-atoll until a second
> atoll appears. The user's library + concretion
> framing implies type-level by default; a future
> revision may move the implementation up once a
> second atoll consumes the lib.

This session lands the types. The implementation move is
a future revision, tracked in
[`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md)
§"Open questions".

## Why no tests yet

A types-only library has no runtime behavior to test. The
`archipelago.react-lib` plugin wires a `pnpmTest` task
(`./gradlew :core:react:routing:test`) so a future
revision that adds an implementation can drop a Vitest
suite in without re-architecting the Gradle wiring. The
task is a placeholder; the suite is empty.

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide pin;
  same as `core/react/form` / `core/react/pagination`).
- **react-router-dom:** `^6.26.0` (matches the
  `atoll-host-shell-mvp-plan.md` line-138 dep pin; the
  `atoll-fundamentals-revisited.md` "router contract"
  specifies v6 with `BrowserRouter` + `Routes` + `Route`
  + `Outlet` + `NavLink` — no data-router yet).

The library is **router-library-agnostic at the type
level** — the `element: ComponentType` contract is
sourced from `react`, not from `react-router-dom`. A
consumer could swap `react-router-dom` for
`@tanstack/react-router` and the `RouteEntry` shape
would stay the same. The `react-router-dom` dep is
required for the consumer's `package.json` (the host
mounts a `<BrowserRouter>` at runtime) but the type
contracts do not depend on it.

## Build

```bash
# `archipelago.react-lib` registers `buildReactLib` (not the
# `java`-world `build`); `assemble` chains `buildReactLib`.
# `pnpmBuild` runs `pnpm run build` (= `tsc --noEmit`).
./gradlew :core:react:routing:buildReactLib
./gradlew :core:react:routing:assemble

# Type-checking alias.
./gradlew :core:react:routing:build
```

The first run provisions Node 22.13.0 + pnpm via the
`com.github.node-gradle.node` plugin (already wired by
`archipelago.react-lib`). Subsequent runs are incremental.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](../../../../dev-log/atoll/pacific-atoll-example.md) §"Follow-up session 2" — the master plan this lib implements.
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](../../../../dev-log/atoll/atoll-fundamentals-revisited.md) §"The router contract" — the canonical router contract.
- [`dev-log/atoll/atoll-host-shell-mvp-plan.md`](../../../../dev-log/atoll/atoll-host-shell-mvp-plan.md) — Session A's `RouteEntry` design, adopted by the master plan; this lib's `RouteEntry` mirrors it verbatim.
- [`core/react/form/README.md`](../form/README.md) — the sibling library. The `createDefaultRegistry` builder pattern + the `types.ts` + `index.ts` shape mirror this lib's types-only structure.
- [`core/react/pagination/README.md`](../pagination/README.md) — the other sibling. The `fetchPage` prop contract is the pattern this lib's `RouteEntry.element: ComponentType` follows.
- [`documentation/architecture/fundamentals.md`](../../../../documentation/architecture/fundamentals.md) §"Glossary" — the horizontal-concern definition; routing is the framework-level pattern, atoll-shape concerns (iframe-mount chrome + BFF-manifest registry) live in `core/react/atoll/`.