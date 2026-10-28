// module-entry.ts — federation entry point for seashell-island.
//
// Session B (dev-log/atoll/atoll-pagination-federation-plan.md):
// seashell-island becomes an MF remote. The host (pacific-atoll)
// consumes this example by `loadRemote('seashell/HomePage')`
// and mounts the resolved component inside its `<ShellFrame />`
// chrome. This file is the *single* surface the host can rely
// on — anything not re-exported here is internal to the
// example. The example's hash router, the panels, the
// generated SDK client, and the form/edit dialogs stay on
// this side of the federation boundary.
//
// Adding a new exposed module is a deliberate four-step change:
//   1. Add the module name to the `exposes` block in
//      vite.config.ts.
//   2. Add the re-export below.
//   3. Add the same re-export to src/index.ts's
//      `export * from './module-entry'` block (already done).
//   4. Add a route to the host's RouteRegistry
//      (Session 4 of pacific-atoll-example.md).
// All four are one logical change; do them together.

export { HomePage } from './HomePage';