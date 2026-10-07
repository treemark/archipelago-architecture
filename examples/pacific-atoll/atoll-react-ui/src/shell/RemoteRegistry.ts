// RemoteRegistry.ts — the host's `RemoteRegistry`
// concretion for pacific-atoll. Reads the dev `remotes.json`
// at module load (Vite inlines the JSON import at build
// time) and exposes a typed `RemoteRegistry` from
// `core/react/atoll/`.
//
// Today's registry is **empty**: Session 3 ships the
// chrome with no federation mounts yet. Session 4 adds
// the seashell-island entry to `remotes.json` (the URL
// Session B picks) and a corresponding `RouteRegistry`
// entry. The Session 4 work is gated on Session B
// (seashell-island as MF remote) landing.
//
// In production (Session C of the prior chain), this
// module's body is replaced with a `fetch('/api/shell/
// remotes')` loader; the consumer API (`findRemote`)
// stays the same. Pacific-atoll's `RemoteMount.tsx` (and
// any future federation host chrome) imports `findRemote`
// from here without caring which source populates the
// registry.

import type { RemoteEntry } from 'archipelago-architecture-core-react-atoll';
import remotesManifest from '../../remotes.json';

// The dev `RemoteRegistry` — the `remotes.json` array,
// typed as a `ReadonlyArray<RemoteEntry>` (the same
// shape the lib's `RemoteRegistry` type alias resolves
// to). The local constant name `RemoteRegistry` collides
// with the lib's `RemoteRegistry` type alias; we import
// the type only and re-use the local name for the value
// (the import-as-type-only is the `import type` form
// above). The cast below is safe because the dev
// `remotes.json` is the canonical input to this module.
export const RemoteRegistry: ReadonlyArray<RemoteEntry> =
    remotesManifest.remotes as ReadonlyArray<RemoteEntry>;

/**
 * Find a `RemoteEntry` by its consumer-facing `name`.
 * Used by `RemoteMount.tsx`'s `findRemote(remoteName)`
 * call.
 *
 * @param name  the consumer-facing name (e.g.
 *              `'seashellIsland'`)
 * @returns     the matching `RemoteEntry`, or `undefined`
 *              if no entry has that name. Callers
 *              typically render a `RemoteError` surface
 *              in the `undefined` case.
 */
export function findRemote(name: string): RemoteEntry | undefined {
    return RemoteRegistry.find((r) => r.name === name);
}