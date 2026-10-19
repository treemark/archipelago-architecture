// IslandRegistry.ts — thin re-export of the iframe-mount
// chrome's `findIsland(...)` helper from `islands.ts`.
//
// Pacific-atoll's iframe-mount chrome (`<IslandMount>`)
// takes `id` + `baseUrl` as props from its callsite (the
// `<RouteRegistry>` shell); the callsite does the lookup
// against the `islands.ts` cache (Session K.1 Decision 2:
// `<IslandMount>` does no internal lookup). Future
// per-atoll concretions that need the `findIsland` helper
// directly import from this module.
//
// The BFF serves the four-key shape per Session J lines
// 132-141 + K.1 Step 1.

export { findIsland } from './islands';