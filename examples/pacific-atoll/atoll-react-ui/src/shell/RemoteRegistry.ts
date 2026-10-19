// RemoteRegistry.ts — thin re-export of the federation
// chrome's `findRemote(...)` helper from `islands.ts`.
//
// Pacific-atoll's federation chrome (`<RemoteMount>`)
// calls `findRemote(name)` from this module. The actual
// data source is the BFF's `GET /api/atoll/remotes`
// endpoint (per the `IslandDescriptor` POJO shipped from
// `core/spring/atoll/`); see `islands.ts` for the
// loader + cache implementation.
//
// Session C unified what was previously a two-file split:
// the federation chrome used to read a checked-in
// `remotes.json` (dev; populating
// `ReadonlyArray<RemoteEntry>`) while the menu read the
// BFF. Both consumers now share the BFF loader; the
// `remotes.json` is deleted. The `findRemote(...)`
// signature changes from `RemoteEntry | undefined` to
// `IslandDescriptor | undefined` — the structural
// subset (name, scope, url) is unchanged for the
// federation chrome's reads.

export { findRemote } from './islands';