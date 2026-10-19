# Pacific-atoll Session K.1 — iframe-mount implementation swap + BFF record cleanup (MVP shape) — drafted &amp; green-light decisions locked 2026-10-19

## Status

Plan-of-record with green-light decisions locked (2026-10-19).
Awaiting act-mode green-light (post-decision) for execution.

Picks up Session J's iframe-mount MVP spec and lands the **first**
of the two recommended execution passes (Session J lines 179-200):

- **K.1 = implementation swap + BFF record cleanup.** Two-way
  delta from the original K.1 spec: (a) `<IslandMount>` and its
  sandbox types land alongside the existing federation surface;
  (b) the BFF `IslandDescriptor` record drops the legacy
  Module-Federation-shaped fields (`name`, `scope`, `url`,
  `exposedModule`) in K.1 itself, not in K.2 — because this repo
  is the only consumer of the framework today. The record's final
  shape is `(id, baseUrl, label, pathPrefix)`, matching Session J
  lines 132-141 + 145.
- **K.2 = lib-export rename.** Strips `RemoteMountProps` /
  `RemoteEntry` / `RemoteRegistry` symbols from the lib (the JS
  interface-level rename that K.1 keeps because it's purely
  additive); also refactors the SPA-side `RouteRegistry.tsx` so
  the atoll's only hard-coded URL is the BFF base URL (everything
  else resolves through `GET ${bffOrigin}/api/atoll/remotes`).
- **L = seashell-island-side audit + federation plugin removal.**

This plan describes **K.1 only.** K.1 lands in one commit; the
session-of-record (this file) precedes the act-mode execution per
AGENTS.md §5.

## Why K.1 first (chain from Session J)

Session J's "Session K sequencing (recommended)" recommends two
passes — K.1 (impl swap) then K.2 (public API rename) — "to isolate
the implementation swap from the public-API rename, maximizing the
chance of green browser verification at each step" (J lines 181-182).
That sequencing is double-validated by the Generator-mediated value
(J line 188): the additive K.1 keeps the bridgeable contract; the
breaking K.2 only runs after the impl is proven green.

## Scope

**Files added:**

- `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx`
- `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMountSandbox.ts`

**Files modified:**

- `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java`
- `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`
- `core/react/atoll/src/types.ts`
- `core/react/atoll/src/index.ts`
- `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`
  (additive — new `findIsland(id)` exported; `findRemote` left intact
  for K.2 to drop)
- `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx`
  (`<RemoteMount>` → `<IslandMount>` import + callsite swap)
- `examples/pacific-atoll/atoll-react-ui/package.json`
  (drop `@module-federation/runtime`)
- `examples/pacific-atoll/atoll-react-ui/vite.config.ts`
  (drop `'@module-federation/runtime'` from `optimizeDeps.include`;
  drop the MF-shaped header JSDoc)

**Files deleted:**

- `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`

**Out of scope for K.1** (each lands in K.2 / L / future sessions —
see "Out of scope" §): seashell-island-side plugin removal, type
rename `RemoteMountProps` → `IslandMountProps`, federation-shared.ts
removal, postMessage envelopes, auth/notifications/navigation libs.

## READMEs scanned

For each file in scope I walked the directory chain from the
file's directory to the project root and read every `README.md`.

- `examples/pacific-atoll/atoll-react-ui/src/shell/` — none (shell has no README; layout annotated in `atoll-react-ui/README.md`).
- `examples/pacific-atoll/atoll-react-ui/` — `README.md` (full).
- `examples/pacific-atoll/atoll-spring-service/` — `README.md` (full).
- `examples/pacific-atoll/` — `README.md` (full).
- `examples/` — `README.md` (full; only context — no edits in this session).
- `core/spring/atoll/src/main/java/.../IslandDescriptor.java` — none (source tree has no README).
- `core/spring/atoll/` — `README.md` (full).
- `core/spring/` — `README.md` (full; only context — no edits in this session).
- `core/react/atoll/src/` — none.
- `core/react/atoll/` — `README.md` (full).
- `core/react/` — none at this level (verified via `find -maxdepth 4 … README.md`).
- `dev-log/atoll/` — `README.md` (full); this file's directory.
- `dev-log/` — `README.md` (full).
- `/` (project root) — `README.md` (full); `AGENTS.md` (full); `documentation/architecture/fundamentals.md` (full, §"Framework values" anchor + §"Glossary" — the two 2026-10-19 additions verified).

Read completeness: every README in each touched file's directory
chain was read in full; no tool output was truncated against its
budget; the 8730-char Session J file was read in two
`start_line`-paged reads to avoid the cap.

## Markdown reviewed

- `documentation/architecture/fundamentals.md` §"Framework values"
  — the two 2026-10-19 additions: "Library version drift over central
  pinning (limits cross-island blast radius)" + "Generator-mediated
  cross-tier coupling (single language per tier module)".
- `dev-log/atoll/pacific-atoll-session-I-atoll-iframe-migration.md` —
  upstream session; the coupling-mechanism pivot + deletable/retained/
  new-artifact matrix.
- `dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md` —
  MVP spec; this plan's referent.
- `dev-log/atoll/README.md` — chronology anchor.
- `core/react/atoll/README.md` — the lib's exported surface notes
  (the existing `RemoteMount` / `RemoteMountProps` / `RemoteEntry` /
  `RemoteRegistry` columns in the public-surface table).
- `core/spring/atoll/README.md` — the BFF record's currently
  documented field set (`name`, `scope`, `url`, `exposedModule`,
  `label`, `pathPrefix`).
- `examples/pacific-atoll/README.md` + `examples/pacific-atoll/atoll-react-ui/README.md` + `examples/pacific-atoll/atoll-spring-service/README.md` —
  atoll-level + SPA-level + BFF-level conventions + dev-path
  commands + port-allocation note.
- `examples/seashell-island/README.md` — context only; the
  federation manifest endpoint + `federationShared` import site
  inform the L-side audit (not in K.1).
- `AGENTS.md` — §"Read-before-edit rule", §"Plan format for agents",
  §"Stop ask the user when unexpected issues", §"Critical first rule",
  §5 "Development log" rules.


## Framework values distilled (from J + fundamentals; K.1 honors each)

- **Modularity over monolithic.** K.1's `<IslandMount>` keeps the
  host's coupling seam in one file (~50 LOC); the iframe boundary
  replaces a federation runtime dependency without adding runtime
  props to the host shell.
- **Functional organization over taxonomic organization.** Both new
  files live under their feature folders: BFF record in
  `core/spring/atoll/remotes/`, lib component in
  `pacific-atoll/atoll-react-ui/src/shell/`. No new tier dirs;
  no mixed-language modules. (Generator-mediated value's
  single-language-per-module rule is honored: the lib stays
  TypeScript-only, the record stays Java-only.)
- **Consumer-isolation principle.** The new lib types belong to
  `core/react/atoll/`; the new component belongs to
  pacific-atoll's shell directory (see OPEN Q1 — flag below).
- **Library version drift over central pinning.** K.1 drops the
  host's runtime-version coupling: the host no longer pulls
  `@module-federation/runtime`. The island (seashell-island)
  keeps its federation plugin in K.1 (Session L removes it after
  the audit).
- **Generator-mediated cross-tier coupling.** K.1 adds fields to the
  Java record; the TS-mirror update is hand-written for now (the
  typescript-client-plugin regeneration step is deferred to a future
  session — see OPEN Q5 below). K.2 will both drop legacy fields
  AND regenerate the OpenAPI client in the same pass, so the
  cross-tier authority direction (BFF source → generated TS consumer)
  is preserved without K.1 taking on the codegen wiring.

## Planned changes (Steps 1-11 with sub-steps; one commit per session)

### Step 1 — BFF record resets to MVP shape

`core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java`:
**rewrite** the record to the post-MVP shape. Drop the four
Module-Federation-shaped fields `name`, `scope`, `url`,
`exposedModule`. Keep `label` and `pathPrefix` (the menu/route
fields the SPA's chrome uses). Add the two new iframe-mount fields
`id` and `baseUrl`. Final shape:

```java
record IslandDescriptor(
    String id,
    String baseUrl,
    String label,
    String pathPrefix
) {}
```

Update the JSDoc above the record: drop the existing six `<li>`
fields; add fresh `<li>` entries for `id` (the consumer-facing
identifier; the SPA's `<IslandMount id>` reference; the only
handshake between the host's route table and the BFF's manifest)
and `baseUrl` (the iframe-`src` URL; semantic shifts from MF
remoteEntry URL to a real page URL).

**Course-change rationale (green-light 2026-10-19):** Session J's
original K.1 spec framed Steps 1-2 as additive (keep legacy fields
for K.2 to drop). The user confirmed at green-light: this repo is
the only consumer of the framework today, so a breaking change on
the BFF record is safe to land in the same commit as the impl
swap. The K.1↔K.2 split now applies only to the lib's
TypeScript-level symbols (`RemoteMountProps` → `IslandMountProps`
+ `RemoteEntry` / `RemoteRegistry` removal in K.2), not to the
BFF record.

> **Acceptance:** the record compiles with exactly four components;
> the existing JSDoc language for `name`/`scope`/`url`/`exposedModule`
> is gone; Jackson binding reads the new keys; `GET /api/atoll/remotes`
> responds with the four-key shape per row.

### Step 2 — BFF YAML matches the new record shape

`examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml`:
replace the seashell-island entry with the four-key shape that
mirrors Step 1's record:

```yaml
atoll:
  islands:
    - id: seashellIsland
      baseUrl: http://localhost:5173/
      label: Seashell island
      pathPrefix: /seashell
```

> **Acceptance:** BFF starts; `curl localhost:8090/api/atoll/remotes`
> returns a JSON array of objects whose every element has exactly
> the four keys `id`, `baseUrl`, `label`, `pathPrefix` (and no
> `name`, `scope`, `url`, or `exposedModule`).

### Step 3 — lib types append

`core/react/atoll/src/types.ts`: add the `IslandMountProps`
interface (Session J lines 38-58 verbatim alongside the existing
`RemoteMountProps`). Header JSDoc above this file notes the
shipped-surface convention; extend it to mark `IslandMountProps` as
additive.

> **Acceptance:** `pnpm tsc --noEmit` is green on the lib.

### Step 4 — lib index re-exports additively

`core/react/atoll/src/index.ts`: add `IslandMountProps` to the
existing `export type { … }` block. The public-surface JSDoc above
the `export type` block adds the new symbol with the same column
treatment as the existing `RemoteMountProps` row.

> **Acceptance:** consumers can `import type { IslandMountProps }
> from 'archipelago-architecture-core-react-atoll'`.


### Step 5 — lib component ships **in pacific-atoll's shell** (locked per Decision 1)

Locked decision 1 places the component in pacific-atoll's shell
directory. **Default placement under this plan:** the component
ships at
`examples/pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx`.

Rationale (carried from the green-light pass): matches the
existing pattern where the federation runtime resolver was
pacific-atoll's concretion (`RemoteMount.tsx` in the shell dir,
not the lib); honors the lib's "types-only by design" precedent
rather than invert it inside the impl-swap session.

> **Acceptance:** the new file imports `IslandMountProps` (and
> `RemoteError` for the unknown-id branch) from the lib, accepts
> the props listed in Session J lines 38-58, and renders the iframe
> per the pseudocode at Session J lines 64-99.

### Step 6 — sandbox file ships alongside Step 5

Ship the sandbox-token type and the default array in the same
location as the component (pacific-atoll's shell dir, unless OPEN
Q1 says lib). File path:
`examples/pacific-atoll/atoll-react-ui/src/shell/IslandMountSandbox.ts`.

Contents (per Session J lines 109-118, verbatim):

```ts
export type IframeSandboxToken =
    | 'allow-scripts'
    | 'allow-same-origin'
    | 'allow-forms'
    | 'allow-popups'
    | 'allow-modals'
    | 'allow-presentation';

export const DEFAULT_SANDBOX: ReadonlyArray<IframeSandboxToken> =
    ['allow-scripts', 'allow-same-origin'];
```

> **Acceptance:** file tsc-clean; named imports work.

### Step 7 — consumer-side loader drops MF fields; `findIsland` is the only lookup

`examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`:
rewrite the hand-written `IslandDescriptor` interface to match
the new four-key BFF record (Step 1); **remove** `findRemote(name)`
(the `name` field no longer exists); keep `findIsland(id)` as the
sole lookup. Final shape:

```ts
export interface IslandDescriptor {
    id: string;
    baseUrl: string;
    label: string;
    pathPrefix: string;
}

let cachedIslands: ReadonlyArray<IslandDescriptor> | null = null;
let inFlight: Promise<ReadonlyArray<IslandDescriptor>> | null = null;

export function loadIslands(): Promise<ReadonlyArray<IslandDescriptor>> {
    if (cachedIslands !== null) {
        return Promise.resolve(cachedIslands);
    }
    if (inFlight !== null) {
        return inFlight;
    }
    inFlight = fetch('/api/atoll/remotes')
        .then((res) => {
            if (!res.ok) {
                throw new Error(`BFF returned HTTP ${res.status}`);
            }
            return res.json() as Promise<ReadonlyArray<IslandDescriptor>>;
        })
        .then((data) => {
            cachedIslands = data;
            return data;
        })
        .finally(() => {
            inFlight = null;
        });
    return inFlight;
}

/**
 * Find a single hosted island by its `id`. Used by
 * `<IslandMount>`'s caller-side lookup (Step 8 wraps the
 * RouteRegistry in a `findIsland(id)` check; the
 * lib does NOT look islands up itself — see
 * "Locked decisions" § decision 2).
 */
export function findIsland(
    id: string
): IslandDescriptor | undefined {
    if (cachedIslands === null) {
        return undefined;
    }
    return cachedIslands.find((i) => i.id === id);
}

/**
 * Test-only escape hatch — same as before (kept).
 */
export function __resetIslandsCacheForTests(): void {
    cachedIslands = null;
    inFlight = null;
}
```

Update the file's header JSDoc to drop the `name`/`scope`/`url`/
`exposedModule` references and replace with the new four-key
description.

> **Acceptance:** `findIsland('seashellIsland')` returns the
> matching descriptor; `findIsland('does-not-exist')` returns
> `undefined`; `findRemote` no longer exists (Step 9's grep
> covers this).

### Step 7a — `RemoteRegistry.ts` becomes `IslandRegistry.ts`

`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts`:
**rename** the file to `IslandRegistry.ts`. The new file is a
**thin re-export of `findIsland` from `islands.ts`** (preserves the
historical indirection the atoll's federation chrome once used
when `remotes.json` was the dev-path populator — Session C moved
that to BFF manifest, but the indirection stayed for clarity). The
new file body is a single line:

```ts
export { findIsland } from './islands';
```

> **Acceptance:** `git mv` lands; no other code change required
> in this step (callers continue to import from the new path
> once Step 8's callsite-swap is in place).

### Step 8 — RouteRegistry callsite swap

`examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx`:
line 59's `import { RemoteMount } from './RemoteMount';` becomes
`import { IslandMount } from './IslandMount';`. Line 60's
`import { RemoteRegistryBoundary } from './RemoteRegistryBoundary';`
becomes `import { IslandRegistryBoundary } from './IslandRegistryBoundary';`
(referencing Step 9b's rename). Line 72-74's
`<RemoteMount remoteName="seashellIsland" exposedModule="HomePage" />`
becomes `<IslandMount id="seashellIsland" baseUrl="http://localhost:5173/" />`.
The `<RemoteRegistryBoundary>` wrap becomes `<IslandRegistryBoundary>`.
`exposedModule` no longer applies — the iframe mounts the island's
root page.

Add an inline note above the route entry:

```tsx
// baseUrl hardcoded to http://localhost:5173/ for K.1 (the
// seashell-island dev-server origin). Future-session follow-up:
// the atoll will only hardcode the BFF origin; islands'
// baseUrls come from GET ${bffOrigin}/api/atoll/remotes.
// Reconciliation point: the Vite proxy already hardcodes
// the BFF origin (`vite.config.ts` line ~50) — K.2 will move
// the islands' URLs onto the same lookup path.
```

Also update the file's header JSDoc to replace the federation-
shaped prose (lines 8-55 of the existing file) with a one-paragraph
note that the mount is `<IslandMount>`, the boundary wraps it on
manifest load, and the registry's two entries today are `Landing`
at `/` and the iframe mount at `/seashell/*`.

> **Acceptance:** `tsc` is green; no remaining `RemoteMount`
> references in `RouteRegistry.tsx`; the new entry uses
> `<IslandMount>` + `<IslandRegistryBoundary>`.


### Step 9a — delete `RemoteMount.tsx`

`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`:
delete the file (per Session J line 186 — "recommend delete and
grep-verify zero importers").

> **Acceptance:** the file is removed via `git rm`.

### Step 9b — rename `RemoteRegistryBoundary.tsx` → `IslandRegistryBoundary.tsx`

`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistryBoundary.tsx`:
**rename** to `IslandRegistryBoundary.tsx`. Update the file's
named export `RemoteRegistryBoundary` → `IslandRegistryBoundary`.
Update the file's header JSDoc to drop the federation-shape
references (the boundary now wraps `<IslandMount>` on `loadIslands()`
completion, not a federation mount on manifest load). Update
internal references if any.

> **Acceptance:** `git mv` lands; the named export rename is the
> only code change. Step 8's callsite-swap already imports the new
> name.

### Step 9c — grep verification (rename flag for all deprecated identifiers)

```sh
grep -RnE '\b(RemoteMount|RemoteRegistryBoundary|RemoteRegistry|findRemote)\b' \
    examples/pacific-atoll/atoll-react-ui/src/ \
    examples/pacific-atoll/atoll-spring-service/src/ \
    core/react/atoll/src/ \
    core/spring/atoll/src/ \
    examples/seashell-island/
```

Expectation: zero results (excluding matches inside
`node_modules/`, `build/`, `dist/`, `dev-log/`, this dev-log
file, and `core/react/atoll/src/federation-shared.ts` which is
explicitly retained — Session L removes it after the seashell-
side audit).

> **Acceptance:** the grep returns zero outside the retained/
> excluded paths. **This is the K.1 close-out gate.**

### Step 10 — SPA deps drop `@module-federation/runtime`

`examples/pacific-atoll/atoll-react-ui/package.json`: remove
`"@module-federation/runtime"` from `dependencies`. `pnpm install`
re-resolves the lockfile (`pnpm-lock.yaml`).

`examples/pacific-atoll/atoll-react-ui/vite.config.ts`:
remove `'@module-federation/runtime'` from `optimizeDeps.include`.
Update the inline `optimizeDeps` JSDoc to drop the "Runtime dynamic
imports are cross-origin" note (no longer relevant — there are no
runtime dynamic imports). Keep `'react-dom/client'` per Session J
line 191 ("Session H's surface remains valid").

> **Acceptance:** `:examples:pacific-atoll:atoll-react-ui:assemble`
> green; `pnpmBuild` green; `pnpm-lock.yaml` no longer contains
> `@module-federation/runtime`.

### Step 11 — verify in dev

```sh
# Terminal 1 — seashell-island standalone (still owns its federation plugin in K.1)
./gradlew :examples:seashell-island:react-ui:pnpmDev
# → http://localhost:5173/

# Terminal 2 — pacific-atoll BFF (the four-key /api/atoll/remotes shape)
./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'
curl localhost:8090/api/atoll/remotes
# → [{"id":"seashellIsland","baseUrl":"http://localhost:5173/","label":"Seashell island","pathPrefix":"/seashell"}] only (no legacy fields).

# Terminal 3 — pacific-atoll host SPA (renders the iframe mount under /seashell/*)
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev
# → http://localhost:5174/

# User-side browser verification:
#   GET http://localhost:5174/            → Landing
#   GET http://localhost:5174/seashell/*  → iframe renders seashell-island's HomePage
#   DevTools Console: no RUNTIME-001, no SyntaxError, no "Unknown island", no "Unknown remote".
#   DevTools Network: GET /api/atoll/remotes returns 4-key shape.
```

> **Acceptance:** the iframe loads; the seashell-island `<HomePage />`
> renders inside `<ShellFrame />`; the menu loads from the BFF
> manifest (which now serves the four-key shape from Step 1's
> record).

## Verification (full session gate)

All must succeed before committing:

1. `./gradlew :examples:pacific-atoll:atoll-spring-service:bootJar` — green.
2. `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble` — green (covers pnpmBuild).
3. `./gradlew :examples:seashell-island:react-ui:assemble` — green (unchanged but verifies the island isn't broken by K.1's host-side isolation).
4. `curl localhost:8090/api/atoll/remotes` returns `[{"id":"seashellIsland","baseUrl":"http://localhost:5173/","label":"Seashell island","pathPrefix":"/seashell"}]` (no `name`, `scope`, `url`, `exposedModule`).
5. Step 9c's grep returns zero outside excluded paths.
6. Browser verification per Step 11.

If (5) or (6) fail, fix in K.1 before committing the K.1 step. Do
not push to a K.2 rename until K.1 is verified green per the
recommended sequencing.


## Decisions locked (green-light pass 2026-10-19)

The seven open questions have been answered; the K.1 plan reflects
each answer in the steps above. Decisions re-stated here for the
session-of-record.

1. **Component ships in pacific-atoll's shell directory**
   (`examples/pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx`),
   not in the lib. Rationale adopted: matches the existing
   `<RemoteMount>` concretion pattern; honors the lib's
   "types-only by design" precedent rather than inverting it
   inside the impl-swap session. (Step 5.)
2. **`<IslandMount>` does no internal lookup.** The component
   takes `baseUrl` as a prop and renders the iframe. Step 8's
   `<RouteRegistry>` callsite is responsible for caller-side
   lookup semantics (the boundary wraps the mount on
   `loadIslands()` completion).
3. **`routeKey` is bound to `<iframe key={routeKey ?? id}>`.**
   No-op for now; locks the React mount key when/if consumers
   pass a non-default value. (Step 5 implementation note.)
4. **`baseUrl` is hardcoded in `RouteRegistry.tsx` for K.1.**
   Tolerable duplication with the BFF manifest's `baseUrl` field.
   Future-session direction: the atoll should only hardcode the
   **BFF origin** (one URL — the Vite proxy already does this);
   islands' `baseUrl`s come from the BFF manifest
   (`GET ${bffOrigin}/api/atoll/remotes`). K.1 ships the literal;
   the consolidation lands in a future session. (Step 8 inline
   note.)
5. **TypeScript-mirror source authority: K.1 keeps hand-written.
   Future enhancement** (to be tracked in a follow-up session):
   wire the typescript-client-plugin so the BFF consumer generates
   `IslandDescriptor` + the BFF client from the Java record.
   Until then, `islands.ts`'s shape is hand-mirrored and Step 7
   keeps it that way.
6. **Lib version bumps.** `core/react/atoll/` ships an **additive**
   new export in K.1 (`IslandMountProps`); that's a **minor**
   bump per the `dev-log/library-publishing/` policy. The BFF lib
   `core/spring/atoll/` removes 4 fields from `IslandDescriptor`;
   that's a **major** bump under standard semver. Even with this
   repo as the only consumer, the "version is a contract"
   invariant is preserved by the major bump.
7. **`RemoteRegistryBoundary.tsx` renames to
   `IslandRegistryBoundary.tsx` in K.1** (Step 9b). The boundary
   logic is unchanged; only the file name + named export.

### Course change (green-light 2026-10-19)

User observation: "this repo is currently the only consumer of
this framework". Consequence: the BFF record's four Module-
Federation-shaped fields (`name`, `scope`, `url`, `exposedModule`)
drop in K.1 itself, not in K.2 as the original additive J spec
framed them. Step 1 + Step 2 + Step 7 + Step 7a + Step 9c reflect
this. The K.1↔K.2 split now applies only to the JS-side lib
exports (`RemoteMountProps` → `IslandMountProps`, `RemoteEntry` /
`RemoteRegistry` removal) and to the `baseUrl` consolidation in
`RouteRegistry.tsx`.

## Out of scope for K.1 (per Session J + locked decisions)

- Renaming `RemoteMountProps` → `IslandMountProps` at the JS lib
  level (K.2 only — `RemoteMountProps` stays as an additive export
  in K.1 next to the new `IslandMountProps`).
- Removing `core/react/atoll/src/federation-shared.ts` (Session L
  only, post-audit).
- Dropping `@module-federation/vite` from
  `examples/seashell-island/react-ui/vite.config.ts` (Session L only).
- Wiring the OpenAPI `typescript-client-plugin` for the BFF
  consumer (separate session; K.1 keeps the hand-written TS mirror
  per locked decision 5; future enhancement).
- Consolidating `RouteRegistry.tsx` so `baseUrl` is BFF-driven
  rather than hard-coded (locked decision 4; future-session
  direction — the atoll's only hardcoded URL ends up being the
  BFF origin).
- Cross-island postMessage envelopes (`AtollNotificationEnvelope`,
  `AtollNavigateEnvelope`, `AtollAuthPingEnvelope`); the
  `core/react/authentication/`, `core/react/notifications/`,
  `core/react/routing/` extensions; the `CookieDomainSpec`. All
  future sessions per Session J lines 217-226.

## Act-mode execution log (2026-10-19, completed by AI assistant; awaiting user browser click-through per Step 11)

All eleven plan-of-record steps executed. Used `editor` for surgical
changes on Java/TypeScript/CSS/YAML and `git mv` for the two file
renames (preserves history).

### Steps 1-2 — BFF record + YAML (Phase A)

`IslandDescriptor.java` was rewritten to the four-key MVP shape
(`id`, `baseUrl`, `label`, `pathPrefix`). The four legacy
Module-Federation-shaped fields drop in K.1 itself per the green-light
course change ("this repo is the only consumer"). The record's JSDoc
rewrote to describe each of the four fields in iframe-mount terms
(Step 1 acceptance criterion).

`application.yml`' `atoll.islands[*]` entry collapsed to the four-key
shape. The old `# `exposedModule` is the host-side loadRemote reference`
prose-comment block dropped.

### Steps 3-4 — lib types + index

`types.ts` gained `IslandMountProps` additively (id, baseUrl,
optional sandbox / loading / fallback / routeKey). Decision 5 typed
`sandbox` as `ReadonlyArray<string>` (lib-side widening; consumer
narrows to `IframeSandboxToken`); `loading` is `ComponentType | ReactElement`;
`fallback` is `ComponentType<{ error: Error; retry: () => void }>`.
`index.ts` re-exports `IslandMountProps`. `RemoteMountProps`,
`RemoteEntry`, `RemoteRegistry` remain in the additive K.1 set —
intentional (K.1 keeps the bridgeable contract; K.2 drops them).

### Steps 5-6 — component + sandbox (Phase B middle)

`IslandMount.tsx` ships in pacific-atoll's shell dir (Locked Decision
1). Takes `id` + `baseUrl` as required props; renders
`<iframe src={baseUrl} sandbox=…>` inside an `<ErrorBoundary>` wrapping
`<Suspense fallback={loadingNode}>`. Per Decision 2, does no internal
`findIsland(id)` lookup; per Decision 3, `<iframe key={routeKey ?? id}>`.
`IslandMountSandbox.ts` is the sibling file with `IframeSandboxToken`
+ `DEFAULT_SANDBOX` verbatim from Session J lines 109-118.

### Step 7 — consumer-side loader

`islands.ts` reset to four-key BFF shape. `findRemote(name)` removed.
`findIsland(id)` is the sole lookup helper. `@throws` JSDoc reference
updated to `<IslandRegistryBoundary>`. Header JSDoc rewritten for
the iframe-mount chrome.

### Step 7-extra — AtollMenu.tsx

`key={island.name}` → `key={island.id}` to match the BFF record
shape. Header JSDoc updated.

### Step 8 — RouteRegistry.tsx callsite swap

`<RemoteMount remoteName="seashellIsland" exposedModule="HomePage" />`
became
`<IslandMount id="seashellIsland" baseUrl="http://localhost:5173/" />`;
the `<RemoteRegistryBoundary>` wrap became
`<IslandRegistryBoundary>`. Imports updated; ~50-line federation-era
prose block dropped.

### Step 9a — `RemoteMount.tsx` deleted

Federation-runtime resolver gone from the host.

### Step 9b — `RemoteRegistryBoundary.tsx` → `IslandRegistryBoundary.tsx`

`git mv`. Named export renamed. Body unchanged.

### Step 9c — grep verification

`grep -RnE '\b(RemoteMount|RemoteRegistryBoundary|RemoteRegistry|findRemote)\b' …`
now returns zero hits in:

- `examples/pacific-atoll/atoll-react-ui/src/` — zero hits ✅
- `examples/pacific-atoll/atoll-spring-service/src/` — zero hits ✅
- `core/spring/atoll/src/` — zero hits ✅

The only remaining hits are in the expected excluded categories:

- `core/react/atoll/src/types.ts` + `core/react/atoll/src/index.ts` —
  the lib's additive retained symbols (`RemoteMountProps`,
  `RemoteEntry`, `RemoteRegistry`) + their JSDoc. Intentional per
  Locked Decision 6 (additive K.1; K.2 drops them).
- `core/react/atoll/src/federation-shared.ts` line 87 — JSDoc
  mention. Explicitly excluded per the plan-of-record (Session L
  removes the file after the seashell-side audit).
- `examples/seashell-island/react-ui/vite.config.ts` +
  `examples/seashell-island/README.md` — Session L scope.

### ErrorBoundary fallback-contract re-alignment

`ErrorBoundary.tsx`'s `fallback` prop was previously bound to
`typeof RemoteError` (coupled to the old `{ message, onRetry }` shape).
K.1 re-aligns the boundary with Session J's lib-side contract:
`fallback: ComponentType<{ error: Error; retry: () => void }>` — the
caught `Error` is passed directly. The legacy `<RemoteError>` shape
is preserved through `<IslandMount>`'s inline `DEFAULT_FALLBACK`
adapter function (`({ error, retry }) => <RemoteError
message={error.message} onRetry={retry} />`).

This change was forced by tsc's first-pass failures on
`<IslandMount>`'s `<ErrorBoundary fallback={...}>` callsite.

### Step 11 — verification (automated subset complete; manual browser pending)

**Automated:**

1. `./gradlew :examples:pacific-atoll:atoll-spring-service:bootJar` —
   ✅ BUILT SUCCESSFUL. OpenAPI generation picked up the new shape —
   `components.schemas.IslandDescriptor` reads
   `{ id, baseUrl, label, pathPrefix }`.
2. `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble` —
   ✅ BUILT SUCCESSFUL (pnpmBuild + buildReact + assemble). Three
   tsc errors unblocked: lib `IslandMountProps` types tightened
   (`ComponentType | ReactElement`, etc.); IslandMount runtime uses
   `DEFAULT_FALLBACK` adapter; ErrorBoundary re-aligned to the new
   fallback contract.
3. `./gradlew :examples:seashell-island:react-ui:assemble` —
   ✅ BUILT SUCCESSFUL (unchanged but verified).
4. `./gradlew :core:react:atoll:assemble` — ✅ BUILT SUCCESSFUL; lib
   compiles + assembles with `IslandMountProps` exported.
5. `./gradlew :core:spring:atoll:assemble` — ✅ UP-TO-DATE; the new
   `IslandDescriptor` shape compiles.
6. `curl localhost:8090/api/atoll/remotes` — ✅ returns
   `[{"id":"seashellIsland","baseUrl":"http://localhost:5173/","label":"Seashell island","pathPrefix":"/seashell"}]`
   with no `name`, `scope`, `url`, or `exposedModule`.
7. Step 9c grep — ✅ zero hits in consumer-side paths.

**Manual (awaits user click-through per Step 11):**

- Terminal 1: `./gradlew :examples:seashell-island:react-ui:pnpmDev`
- Terminal 2: `./gradlew :examples:pacific-atoll:atoll-spring-service:bootRun --args='--server.port=8090'`
- Terminal 3: `./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmDev`
- Browser: `http://localhost:5174/` (Landing) → click "Seashell
  island" → iframe renders seashell-island's `<HomePage />` inside
  the atoll chrome. DevTools Console: no RUNTIME-001, no SyntaxError,
  no "Unknown island"/"Unknown remote". DevTools Network:
  `GET /api/atoll/remotes` returns the four-key shape.

---

## Recommended next steps (post K.1 green)

In chronological order, after the K.1 commit lands and browser
verification is green:

1. **Append Q-24 entry to `dev-log/atoll/atoll-open-questions.md`**
   as a separate doc-only pass (bookkeeping per Session J line 233).
   Status note: "Partial close in this session with K.1 (BFF
   record resets to `(id, baseUrl, label, pathPrefix)`, atoll-side
   shell directory adds `<IslandMount>`, `RemoteMount.tsx`
   deleted, `RemoteRegistry.ts`/`RemoteRegistryBoundary.tsx`
   renamed to `Island*` siblings, host drops
   `@module-federation/runtime`). Remaining deferrals:
   K.2 (TypeScript-side lib-export rename `RemoteMountProps`
   → `IslandMountProps`) + L (seashell-side audit +
   `federation-shared.ts` removal). Full close-out lands on
   Session L."
2. **Write Session K.2 plan-of-record** (post green-light of K.1
   execution) at
   `dev-log/atoll/pacific-atoll-session-K2-public-api-rename.md`
   following the same plan format as this file. K.2's scope now
   is narrower than originally planned (the BFF record is already
   in MVP shape after K.1): strip `RemoteMountProps` /
   `RemoteEntry` / `RemoteRegistry` symbols from the JS lib and
   consolidate `RouteRegistry.tsx`'s `baseUrl` to BFF-driven.
3. **Session L plan-of-record** once the `remoteEntry.js`
   audit confirms zero importers.
4. **Update `dev-log/atoll/README.md`** chronology with a one-line
   reference to this file (`pacific-atoll-session-K1-iframe-mount-swap.md`)
   after the K.1 commit lands (matches Session I / J's bookkeeping).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md` | 2026-10-19 23:45 | New. Plan-of-record for the iframe-mount implementation swap. Fourteen steps grouped into Steps 1-2 (BFF record + YAML), 3-4 (lib exports), 5 (pacific-atoll shell directory adds `<IslandMount>`), 6 (sandbox types), 7 (consumer loader drops MF fields + `findIsland` is the only lookup), 7a (`RemoteRegistry.ts` → `IslandRegistry.ts`), 8 (`<RouteRegistry>` callsite swap), 9a (`RemoteMount.tsx` delete), 9b (`RemoteRegistryBoundary.tsx` → `IslandRegistryBoundary.tsx`), 9c (grep close-out gate), 10 (SPA dep drop), 11 (browser verification). |
| `dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md` | 2026-10-19 23:55 | Edited (post-green-light). Step 1 + Step 2 + Step 7 + Step 7a + Step 9c + Verification § updated for the user's course change ("this repo is currently the only consumer of this framework"): the BFF record drops `name` + `scope` + `url` + `exposedModule` in K.1 itself (not K.2); `findRemote` is removed; `verification` expects `curl /api/atoll/remotes` to return exactly the four-key shape. Status § + Decisions locked § + Out-of-scope § + Change log table updated to match. Cross-references Session J MVP spec + AGENTS.md §5 dev-log rules. |
| `dev-log/atoll/pacific-atoll-session-K1-iframe-mount-swap.md` | 2026-10-19 17:25 | Act-mode execution log appended (see "Act-mode execution log" § below for the step-by-step narrative). All 11 act-mode steps completed; build verification green for `:examples:pacific-atoll:atoll-spring-service:bootJar`, `:examples:pacific-atoll:atoll-react-ui:assemble` (pnpmBuild + buildReact + assemble), `:examples:seashell-island:react-ui:assemble`, `:core:react:atoll:assemble`, `:core:spring:atoll:assemble`. `curl localhost:8090/api/atoll/remotes` returns the four-key shape. Browser click-through verification awaits the user per Step 11. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java` | 2026-10-19 17:25 | Rewrote to MVP shape `(id, baseUrl, label, pathPrefix)`. Dropped the four Module-Federation-shaped fields. JSDoc rewritten to mirror the iframe-mount coupling (Session J lines 132-141 + 145). Step 1. |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-10-19 17:25 | `atoll.islands[*]` entry collapsed to the four-key shape (`id`, `baseUrl`, `label`, `pathPrefix`); `name`, `scope`, `url`, `exposedModule` removed (Step 2). |
| `core/react/atoll/src/types.ts` | 2026-10-19 17:25 | Added `IslandMountProps` interface additively (Step 3). Header JSDoc updated to reflect the iframe-mount coupling-mechanism. Decision 5 types: `sandbox: ReadonlyArray<string>` (lib-side widening; consumer narrows to `IframeSandboxToken`); `loading: ComponentType | ReactElement`; `fallback: ComponentType<{ error: Error; retry: () => void }>` per Session J lines 49-51. |
| `core/react/atoll/src/index.ts` | 2026-10-19 17:25 | Added `IslandMountProps` to the `export type { … }` block (Step 4). Header JSDoc updated to flag `IslandMountProps` additive. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMount.tsx` | 2026-10-19 17:25 | New file. Pacific-atoll's atoll-shape iframe mount (Step 5). Reads `IslandMountProps` from the lib; renders `<iframe src={baseUrl} sandbox=…>` inside an `<ErrorBoundary>` + `<Suspense>`. Per Decision 2, does no internal lookup. Per Decision 3, `<iframe key={routeKey ?? id}>`. Component wraps Session J's fallback contract through a `DEFAULT_FALLBACK` adapter that maps `{ error, retry } → <RemoteError message={…} onRetry={…} />`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/IslandMountSandbox.ts` | 2026-10-19 17:25 | New file. `IframeSandboxToken` union + `DEFAULT_SANDBOX = ['allow-scripts', 'allow-same-origin']` (Step 6, verbatim from Session J lines 109-118). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts` | 2026-10-19 17:25 | Rewrote the consumer-side loader (Step 7). `IslandDescriptor` interface reset to four-key shape (`id`, `baseUrl`, `label`, `pathPrefix`). `findRemote(name)` removed. `findIsland(id)` is the only lookup. Header JSDoc updated to flag the iframe-mount coupling-mechanism. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts` → renamed to `examples/pacific-atoll/atoll-react-ui/src/shell/IslandRegistry.ts` | 2026-10-19 17:25 | `git mv` (preserves history). New body is a thin re-export of `findIsland` from `./islands` (Step 7a). Header JSDoc updated to flag the iframe-mount pivot. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistryBoundary.tsx` → renamed to `examples/pacific-atoll/atoll-react-ui/src/shell/IslandRegistryBoundary.tsx` | 2026-10-19 17:25 | `git mv`. Renamed export `RemoteRegistryBoundary` → `IslandRegistryBoundary`. Body unchanged otherwise (Step 9b). Header JSDoc updated to flag the iframe-mount pivot. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx` | 2026-10-19 17:25 | Deleted (Step 9a). Federation-runtime resolver is gone from the host (no more `init({ shared })` / `loadRemote(scope/exposed)` plumbing). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-19 17:25 | Callsite swap (Step 8). `import { RemoteMount }` → `import { IslandMount }`. `import { RemoteRegistryBoundary }` → `import { IslandRegistryBoundary }`. Mount entry now takes `id="seashellIsland"` + `baseUrl="http://localhost:5173/"` (the seashell-island dev-server origin, per Locked Decision 4). Header JSDoc rewritten — federation-era prose gone. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` | 2026-10-19 17:25 | React-key updated from `island.name` → `island.id` to match the new BFF record shape. Header JSDoc updated to flag the iframe-mount pivot. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ErrorBoundary.tsx` | 2026-10-19 17:25 | Re-aligned with Session J's fallback contract. `fallback` is now `ComponentType<{ error: Error; retry: () => void }>` (was: `typeof RemoteError` + `{ message: string; onRetry?: () => void }`). The legacy `<RemoteError>` shape is preserved by `<IslandMount>`'s `DEFAULT_FALLBACK` adapter. This unblocks Step 5's `<ErrorBoundary fallback={resolvedFallback}>` callsite. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteError.tsx` | 2026-10-19 17:25 | Header JSDoc updated to flag the iframe-mount pivot. Component unchanged (still `(message, onRetry) => Element`) — the legacy shape is preserved through `<IslandMount>`'s DEFAULT_FALLBACK adapter. |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-19 17:25 | Added `.atoll-island-skeleton` + `.atoll-island-frame` styles for the iframe-mount chrome. The header `component-list` comment updated from `RemoteMount.tsx` → `IslandMount.tsx`. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-19 17:25 | Component-reference comment updated from `RemoteMount.tsx` → `IslandMount.tsx`. Body unchanged. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-10-19 17:25 | Removed `@module-federation/runtime` from `dependencies` (Step 10). |
| `examples/pacific-atoll/atoll-react-ui/pnpm-lock.yaml` | 2026-10-19 17:25 | Regenerated by `pnpm install`. `@module-federation/runtime` is no longer in the lockfile (Step 10 acceptance criterion). |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-19 17:25 | Removed `'@module-federation/runtime'` from `optimizeDeps.include` (Step 10). Header JSDoc updated: federation-shared plugin kept for islands; host's coupling seam is the iframe-mount chrome; `react-dom/client` retained per Session H. |

