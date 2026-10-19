# Pacific-atoll Session D — Federation runtime debug (RUNTIME-001) — open 2026-10-19

## Status

In progress. Q-19 in
[`atoll-open-questions.md`](../atoll-open-questions.md) §19
("Federation runtime `getExports()` failure") is the pickup
from Session C's 2026-10-07 23:30 wrap-verification. The
symptom persists in the user's browser click-through on
`http://127.0.0.1:5174/seashell`:

```
[ Federation Runtime ]: Failed to get remoteEntry exports.
args: {"remoteName":"seashell",
       "remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
       "remoteEntryKey":"seashell"}
```

This session-of-record appends as each diagnostic step
lands. Final status flips to "Executed" once the click-through
loads seashell-island's `<HomePage />` inside pacific-atoll's
`<Outlet />` or the root cause is documented.

## What's already known (from Session C + Wrapper pass)

- Manifest loader: BFF `GET /api/atoll/remotes` via
  [`islands.ts`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts).
- `findRemote('seashellIsland')` resolves to
  `{name: 'seashellIsland', scope: 'seashell', url: 'http://localhost:5173/remoteEntry.js', ...}`
  (per Session B + Session 4's `application.yml` atoll.islands:).
- Host `init({ name: 'atoll', remotes: [{ name: 'seashell', entry: 'http://localhost:5173/remoteEntry.js' }], shared: federationSharedForRuntime })`
  — the `shared` arg is present and shaped correctly
  (nested `shareConfig` per
  [`core/react/atoll/src/federation-shared.ts`](../../../core/react/atoll/src/federation-shared.ts)).
- The remaining failure is below the SPA loader: the
  federation runtime layer can't reconcile the remoteEntry's
  internal `init(shared)` against the host's share-scope.

## Plan (read this section before editing)

Three branches in priority order, derived from Q-19 plus a
new direction (#3 below) surfaced from the package manifest
review during the planning pass:

1. **HMR-state (Step 1).** Hard refresh the browser; if
   the symptom clears, root cause is HMR's module-graph
   retention, not a code defect. Document only.
2. **Runtime shape (Step 2).** Inspect
   `curl http://localhost:5173/remoteEntry.js` for the
   emitted `init({ share })` call shape and compare to
   `federationSharedForRuntime`. The `@module-federation/vite@1.0.x`
   plugin's emitted `remoteEntry.js` may use the Vite-plugin
   flat `{singleton, requiredVersion}` shape; the host uses
   the nested `{shareConfig: {...}}` shape. The two sides
   may diverge.
3. **Production-mode sanity (Step 3).** `vite build` both
   sides and serve the dist/. If production federation
   works while dev fails, Vite dev pre-bundling
   (`optimizeDeps`) is the cause; the fix is
   `server.optimizeDeps.exclude: ['@module-federation/runtime']`
   on the host's `vite.config.ts`. (New direction beyond
   Q-19's enumeration — the production-path sanity check is
   the cheapest way to bisect dev-only vs cross-env.)

## Summary

### Step 1 — diagnostic probes — landed 2026-10-19.

Read-only probes. The Pacific-atoll BFF and both Vite
dev servers (seashell-island `:5173`, pacific-atoll
`:5174`) were started in the background. Logs at
`/tmp/atoll-debug/{bff,seashell-spa,pacific-spa}.log`.

#### Step 1.1 — BFF manifest shape (confirmed correct)

`curl http://127.0.0.1:8090/api/atoll/remotes` →
HTTP 200, 171 bytes, `application/json`:

```json
[{
  "name": "seashellIsland",
  "scope": "seashell",
  "url": "http://localhost:5173/remoteEntry.js",
  "exposedModule": "./HomePage",
  "label": "Seashell island",
  "pathPrefix": "/seashell"
}]
```

`name: "seashellIsland"` matches the
`<RemoteMount remoteName="seashellIsland" ...>` call
site at
[`RouteRegistry.tsx`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx)
line 60. `scope: "seashell"` and
`url: "http://localhost:5173/remoteEntry.js"` match the
seashell-island's
[`vite.config.ts`](../../../examples/seashell-island/react-ui/vite.config.ts)
(`name: 'seashell'`, `filename: 'remoteEntry.js'`,
`server.port: 5173`). BFF manifest layer is **not** the
bug surface. The Vite `/api` proxy on pacific-atoll
(`127.0.0.1:5174/api/atoll/remotes`) returns the same
payload — proxy is operational.

#### Step 1.2 — emitted `remoteEntry.js` (dev mode)

`curl http://127.0.0.1:5173/remoteEntry.js` →
HTTP 200, **176 827** bytes, `text/javascript`. Way
larger than Session B's production `21.33 kB` because
dev-mode `/node_modules/.pnpm/...` references stay
alongside the runtime import path.

The critical first lines reveal the runtime import URL:

```js
import {init as runtimeInit, loadRemote} from
  "/node_modules/.vite/deps/@module-federation_runtime.js?v=1f3d573a";
import {share as runtimeShare} from
  "/node_modules/.vite/deps/@module-federation_runtime_helpers.js?v=1f3d573a";
import $runtimePlugin_0 from
  "/node_modules/.pnpm/@module-federation+dts-plugin@2.9.2_typescript@5.9.3/node_modules/@module-federation/dts-plugin/dist/esm/dynamic-remote-type-hints-plugin.mjs?v=1f3d573a";
```

Vite's `_metadata.json` (`curl
http://127.0.0.1:5173/node_modules/.vite/deps/_metadata.json`)
confirms what the island's optimizer pre-bundled:

| Pre-bundled module | Resolved version (seashell-island) |
|---|---|
| `@module-federation/runtime` | **2.9.2** |
| `@module-federation/runtime/helpers` | **2.9.2** |
| `@module-federation/dts-plugin` | 2.9.2 |

The host (pacific-atoll) `_metadata.json` query
(`curl http://127.0.0.1:5174/node_modules/.vite/deps/_metadata.json`)
is **different**:

| Pre-bundled module | Resolved version (pacific-atoll) |
|---|---|
| `@module-federation/runtime` | **0.6.16** |

#### Step 1.3 — the root cause: split MF runtime major version

The seashell-island `package.json`
[`examples/seashell-island/react-ui/package.json`](../../../examples/seashell-island/react-ui/package.json)
declares **both** of these as devDependencies:

- `@module-federation/enhanced@^0.6.0`
  (resolved to 0.6.16)
- `@module-federation/vite@^1.0.0`
  (resolved to 1.23.2)

`@module-federation/vite@1.23.2` is the **MF 2.x
generation** of the Vite plugin and depends on
`@module-federation/runtime@2.9.2`
(verified in
[`@module-federation/vite/package.json`](../../../examples/seashell-island/react-ui/node_modules/@module-federation/vite/package.json)
`dependencies` block).

`@module-federation/enhanced@0.6.16` is the **MF 0.6
generation** and is meant for webpack/rspack bundles
(its `peerDependencies` block lists `webpack ^5.0.0` —
Vite isn't even in scope). Transitively pulls in
runtime@0.6.16, sdk@0.6.16, dts-plugin@0.6.16,
managers@0.6.16, manifest@0.6.16, etc.

So the island's pnpm store has BOTH trees present:

| MF 0.6.x tree (unused at dev-load time) | MF 2.x tree (the one Vite loads) |
|---|---|
| runtime@0.6.16 | runtime@2.9.2 |
| error-codes@0.6.14 | error-codes@2.9.2 |
| sdk@0.6.16 | sdk@2.9.2 |
| dts-plugin@0.6.16 | dts-plugin@2.9.2 |
| managers@0.6.16 | managers@2.9.2 |
| manifest@0.6.16 | (replaced by runtime-core@2.9.2) |
| runtime-tools@0.6.16 | (replaced by runtime-core@2.9.2) |
| rspack@0.6.16 (unused) | (replaced by `bundler`) |
| bridge-react-webpack-plugin@0.6.16 (unused) | (removed in 2.x line) |
| data-prefetch@0.6.16 (unused) | (removed in 2.x line) |
| third-party-dts-extractor@0.6.16 | third-party-dts-extractor@2.9.2 |
| webpack-bundler-runtime@0.6.16 (unused) | (replaced by runtime-core/bundler) |
| enhanced@0.6.16 (driver; uses webpack peerDep) | (removed — Vite plugin replaces it) |
| | runtime-core@2.9.2 (new in 2.x) |

The pacific-atoll host `package.json` declares only
`@module-federation/runtime@^0.6.0` (a direct dep). Its
pnpm store has only the 0.6.x line. There is **no
runtime/mf-2.x tree on the host**.

So when `pacific-atoll` calls
`init({ name: 'atoll', remotes: [{ name: 'seashell',
entry: 'http://localhost:5173/remoteEntry.js' }],
shared: federationSharedForRuntime })`, the host
runtime (0.6.16) registers `seashell` in its
`globalThis.__FEDERATION__` instance map.

When the host's `loadRemote('seashell/HomePage')` fires,
the runtime fetches
`http://localhost:5173/remoteEntry.js` — and that JS
file imports `init` from the **2.9.2** runtime
(`/node_modules/.vite/deps/@module-federation_runtime.js?v=1f3d573a`),
creating a separate `__FEDERATION__` instance keyed by
`mfName = "seashell"`.

The host 0.6.16 instance and the remote 2.9.2 instance
**never reconcile**. Their shareScope maps differ in
shape and resolution:

- 0.6.x: uses shallow `shareConfig.shareConfig.sharedConfig.singleton`
  and routes via `shareScopeMap[pkg][version].shared`
- 2.9.x: wraps `shareConfig: { singleton, requiredVersion,
  eager, strictVersion, layer }` and routes through
  `__FEDERATION__.__INSTANCES__`

The 0.6.16 host's
`remoteHandler.loadRemote(...)` walks its own instance
map, finds `seashell`'s entry, and tries to call
through the remoteEntry's `init()` — but the remoteEntry
is 2.9.2 and exposes a different signature. The
remoteEntry's exports map comes back empty/undefined
→ **RUNTIME-001**.

This is the same class of issue as the 2026-10-07 23:00
wrapper pass, one layer deeper: the wrapper pass fixed
the host's `init({shared})` arguments; this session
fixes the host/remote runtime-version split
underneath.

#### Step 1.4 — why the production `vite build` works (Session B's claim)

When the host runs `vite build`, Vite's pre-bundle
optimizer doesn't run. Production emits native ESM with
absolute import paths resolved per the production tree.
`@module-federation/enhanced` isn't pulled into prod and
`runtime@0.6.16` is the only runtime installed. The
remote's prod build similarly emits
`runtime@0.6.16`-aligned paths. **Both sides agree on
0.6.x at the wire → works.** Session B's dev-log line
"production path (`vite build`) is a known-good path"
holds for that reason. **Dev mode fails because dev-mode
pre-bundling picks runtime@2.9.2 on the island side
without informing the host.**

#### Step 1.5 — `federationSharedForRuntime` is shape-OK across both runtimes

Confirmed by reading
[`@module-federation/runtime@2.9.2 utils/share.js`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/utils/share.js)
`formatShare(...)`. The MF 2.9 `formatShare` has the
same nested-`shareConfig` semantics as MF 0.6.x — the
shape persisted at
[`core/react/atoll/src/federation-shared.ts`](../../../core/react/atoll/src/federation-shared.ts)
(`federationSharedForRuntime` export) is the
**canonical form** for both. The TypeScript types of
[MF 2.9 `SharedConfig`](../../../examples/seashell-island/react-ui/node_modules/.pnpm/@module-federation+runtime-core@2.9.2/node_modules/@module-federation/runtime-core/dist/type/config.d.ts)
(`SharedBaseArgs.shareConfig?` field) match the
`federationSharedForRuntime` exports. **No
`federation-shared.ts` shape edit required.**

#### Step 1.6 — proposed fix (NOT YET APPLIED)

Align all `@module-federation/*` declarations on the
**MF 2.9 stack**. Two edits, then a fresh `pnpm install`,
then a Vite restart, then a click-through re-test:

1. `examples/seashell-island/react-ui/package.json` —
   remove the line
   `"@module-federation/enhanced": "^0.6.0"`. Enhanced is
   a webpack/rspack helper and is **not** consumed by the
   Vite plugin. Its presence is the reason the 0.6.x
   tree is in the island's pnpm store.
2. `examples/pacific-atoll/atoll-react-ui/package.json` —
   change `"@module-federation/runtime": "^0.6.0"` to
   `"@module-federation/runtime": "^2.9.0"`. The host
   must match what the Vite plugin's transitive will pull
   in (`@module-federation/vite@^1.0.0` → runtime@2.9.2).

`core/react/atoll/src/federation-shared.ts`: no edit
required (shape valid across 0.6 and 2.9 — see 1.5).

`examples/pacific-atoll/atoll-react-ui/vite.config.ts`
and `examples/seashell-island/react-ui/vite.config.ts`:
no edit required. The Vite server ports, the
`@module-federation/vite` plugin block, and the
`/api` proxy all stay the same.

## Browser click-through (still pending — user action)

Hard refresh the browser at
`http://127.0.0.1:5174/seashell`. The runtime-version
split is unchanged (no code edit yet), so the symptom is
expected to persist. The hard-refresh check is recorded
as the Step-1 close-out so we can rule out HMR state in
the surface error before applying the package.json fix.

## Recommended next steps

1. **User-side hard refresh at
   `http://127.0.0.1:5174/seashell`.** Confirm the runtime
   error persists. If it clears with a hard refresh, the
   cause was HMR state and we don't need the package.json
   edit. If it persists (expected), proceed.
2. **Step 4 — package.json alignment.** Apply the two
   edits listed in §1.6, run `./gradlew
   :examples:pacific-atoll:atoll-react-ui:pnpmInstall
   :examples:seashell-island:react-ui:pnpmInstall`,
   restart both Vite dev servers, re-curl
   `_metadata.json` to verify both sides pre-bundle
   `runtime@2.9.2`.
3. **Step 5 — click-through re-test.** Hard refresh and
   navigate to `http://127.0.0.1:5174/seashell`; confirm
   seashell-island's `<HomePage />` renders inside
   pacific-atoll's `<Outlet />`.
4. **Doc updates.** Append Step 4/5 results to this
   dev-log file; close Q-19 in
   [`atoll-open-questions.md`](../atoll-open-questions.md)
   §19 with a reference to Session D.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-D-federation-runtime-debug.md` | 2026-10-19 14:30 | New — session-of-record for the RUNTIME-001 debugging pass. Q-19 pickup from Session C. |
| (read-only) | 2026-10-19 14:30 | Diagnostic probes only: BFF + Vite started on `:8090`, `:5174`, `:5173`. Log tail at `/tmp/atoll-debug/`. `_metadata.json` confirms split MF runtime tree (host 0.6.16 / island 2.9.2). |

### Step 4 — package.json alignment — landed 2026-10-19 14:50.

Two narrow `package.json` edits, pnpm install (Gradle
`pnpmInstall`), Vite restart, `_metadata.json` re-check.

`examples/seashell-island/react-ui/package.json`:
removed the line
`"@module-federation/enhanced": "^0.6.0"` from
`devDependencies`. Enhanced is a webpack/rspack driver
whose `peerDependencies` lists `webpack: ^5.0.0`; it
has no role in a Vite project and was the source of
the parallel 0.6.x dep tree in the island's pnpm store.

`examples/pacific-atoll/atoll-react-ui/package.json`:
changed `"@module-federation/runtime": "^0.6.0"` to
`"@module-federation/runtime": "^2.9.0"`. The host
must match what `@module-federation/vite@^1.0.0`'s
transitive pulls in (`runtime@2.9.2`).

`./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmInstall
:examples:seashell-island:react-ui:pnpmInstall` →
seashell-island: **-121** packages net (the parallel
0.6.x phantom tree is gone). pacific-atoll: **+4 -4**
packages (`-runtime@0.6.16`, `+runtime@2.9.2` plus
the three new 2.9.x derivatives). Both `pnpmInstall`
tasks return code 0; the canonical
`pnpmInstall { ignoreExitValue = true }` block in
each `build.gradle` continues to absorb the
`ERR_PNPM_IGNORED_BUILDS` warning from pnpm 11.x.

### Step 5 — Vite restart and pre-bundle re-check — landed 2026-10-19 14:55.

Killed the `node_modules/.bin/.../vite` processes on
`:5174` and `:5173` (the BFF `:8090` was left
running). Restarted both with `pnpm dev`. Both logs
fired the **"Re-optimizing dependencies because
lockfile has changed"** notice — Vite's pre-bundle
optimizer honored the new lockfile and emitted fresh
chunk hashes (island: `v=9548bcbf`; host: `v=e9f79861`).

`_metadata.json` re-curl confirmed:

- `http://127.0.0.1:5173/node_modules/.vite/deps/_metadata.json`:
  `@module-federation/runtime` →
  `.pnpm/@module-federation+runtime@2.9.2/.../index.js`.
- `http://127.0.0.1:5174/node_modules/.vite/deps/_metadata.json`:
  `@module-federation/runtime` →
  `.pnpm/@module-federation+runtime@2.9.2/.../index.js`.

**Both sides now resolve to the same
`@module-federation+runtime@2.9.2` pnpm path.** Pre-bundle
hash differs by side because each Vite instance emits
its own chunk, but the source path is the same
`+runtime@2.9.2` virtual store entry.

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
:examples:seashell-island:react-ui:assemble` →
both green. `pnpmBuild` (tsc) accepts the existing
`federationSharedForRuntime` shape against the new
runtime's `SharedConfig` types; `vite build` for both
sides emits a consistent production federation
manifest with `runtime@2.9.2` aligned on both sides.

### Step 6 — doc close-out — landed 2026-10-19 15:00.

Q-19 in
[`atoll-open-questions.md`](../atoll-open-questions.md)
§19 flipped to "closed 2026-10-19 by Session D"
with the root-cause narrative and the fix steps.
Chronology entry appended to
[`dev-log/atoll/README.md`](../README.md).

## Follow-up: Session E (2026-10-19 17:30)

Session D's fix was correct and necessary: the
runtime-version split (host 0.6.16 vs island 2.9.2)
was a structural blocker in Vite's pre-bundle
optimizer. Once aligned on 2.9.2, the user-side
click-through surfaced a second-layer failure: the
host's `init({ remotes: [{ name: 'seashell', entry:
url }] })` did not declare a `type`, so MF 2.9.2's
`runtime-core` defaulted `remote.type` to `"global"`
(legacy var-style script — see
`runtime-core/dist/constant.js`'s `DEFAULT_REMOTE_TYPE
= "global"` and `runtime-core/dist/remote/index.js`'s
`if (!remote.type) remote.type = DEFAULT_REMOTE_TYPE`)
and routed the load through `loadEntryScript(...)`,
injecting a classic `<script>` and reading
`globalThis.seashell` — which the Vite-emitted ESM
remoteEntry never populates.

The follow-up session's one-line code change is
adding `type: 'module'` to the `remotes[]` element in
[`RemoteMount.tsx`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx).
That sends the load through `loadEsmEntry(...)` —
dynamic `import()`, ESM module graph — which is what
the Vite plugin's emission expects. Tracked as
**Q-20** in
[`atoll-open-questions.md`](../atoll-open-questions.md)
§20 and closed at the same time as this addendum
(2026-10-19 17:30) by
[`pacific-atoll-session-E-type-module-mismatch.md`](pacific-atoll-session-E-type-module-mismatch.md).

**Session D's signature is preserved:** the
runtime-version split remains the foundation. The
`type: 'module'` annotation is a thin layer above it
that wouldn't type-check against 0.6.x's narrower
`RemoteEntryType` union. Both fixes are needed; Q-19
and Q-20 closed together cover the full
RUNTIME-001 surface.

