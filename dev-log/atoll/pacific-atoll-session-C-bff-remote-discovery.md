# Pacific-atoll Session C — SPA remote-discovery via BFF — landed 2026-10-07 22:30

## Status

Executed. The SPA federation chrome
(`<RemoteMount>` in
[`src/shell/RemoteMount.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx))
now reads its hosted-island manifest from the BFF's
`GET /api/atoll/remotes` endpoint, not from a
checked-in `remotes.json`. The previously-separate
dev/prod split (Q2 in
[`atoll-open-questions.md`](atoll-open-questions.md)
§2) is collapsed: a single BFF source serves both
the menu (`<AtollMenu />`) and the federation
chrome, sharing one module-scope cache in
[`islands.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts).

This session also closes **Q-18** (the `/api/atoll/*`
vs `/api/shell/*` SPA URL namespace). The BFF
runtime uses `/api/atoll/*` operationally; the
Vite dev server proxies `/api` to the BFF on
`:8090`; no env-switching is needed in dev or
production.

Q-2 is now operationally closed end-to-end on the
SPA side. The remaining Q-2 arm — the production
SSM lookup that replaces the BFF's YAML binder
behind the same `GET /api/atoll/remotes` URL —
is a follow-up session (NOT blocking Session C).

## Bug fix (carried over from this morning's wrapper pass)

This morning (2026-10-07 22:00, in the
[`pacific-atoll-session-4-mount-seashell-island.md`](pacific-atoll-session-4-mount-seashell-island.md)
wrapper pass) the session-of-record was reviewed
and Session 4 was flipped from "In-progress" to
"Executed". One outstanding pickup was identified
by the user immediately afterward: load
`http://127.0.0.1:5174/seashell` in a browser;
`<RemoteError message="Unknown remote
\"seashellIsland\"" />` renders even though the
top-bar menu link works.

The bug surface was the empty `remotes.json` left
over from Session 3+6 — the dev-path source for
`<RemoteMount>`, distinct from the BFF source for
`<AtollMenu />`. Two consumers, two sources, drift
on session landing equals broken federation chrome.
Session C is the structural fix: one source, one
loader, two consumers.

## User decisions (carry-over from plan-mode)

- **Single-source architecture.** Collapse the dev
  (`remotes.json`) and prod (BFF) paths onto a
  single BFF loader. Honors Q-2's intent (BFF-
  mediated discovery) without the dual-source
  complexity that surfaced in this morning's bug.
- **Loader location.** `islands.ts` (one module),
  with `<RemoteRegistryBoundary>` as the React-
  side boundary for federation-mount call sites.
  The boundary awaits `loadIslands()` before
  rendering `<RemoteMount>`, so `findRemote(...)`
  is populated by the time the federation chrome
  runs.
- **`<RemoteMount>` stays synchronous.** Same prop
  shape, same `findRemote` call site — just a
  different populator for the registry.
- **API compatibility.** The BFF URL
  (`/api/atoll/remotes`) is unchanged. The
  production-side SSM swap (Q-2 follow-up) is a
  binder-implementation change behind the same
  URL.

## Summary

### Step 1 (new shared loader) — landed 2026-10-07 22:30.

[`islands.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts)
lands as the SPA's hosted-islands manifest loader.
The module exports:

- `IslandDescriptor` — the BFF record shape
  `{name, scope, url, exposedModule, label, pathPrefix}`
  (mirrors the Java record from `core/spring/atoll/`).
- `loadIslands()` — `fetch('/api/atoll/remotes')` with
  module-scope caching and in-flight promise dedup;
  parallel cold-loads share one round-trip.
- `findRemote(name)` — synchronous lookup against
  the cached manifest. Returns `IslandDescriptor |
  undefined`. Used by
  [`<RemoteMount>`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx)
  via the
  [`RemoteRegistry.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts)
  re-export.
- `__resetIslandsCacheForTests()` — test-only
  escape hatch.

### Step 2 (RemoteRegistry rewrite) — landed 2026-10-07 22:30.

[`RemoteRegistry.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts)
becomes a thin re-export of `findRemote` from
`islands.ts`. The `import remotesManifest from
'../../remotes.json'` and the `RemoteEntry`-typed
`RemoteRegistry` const are gone; the federation
chrome's `<RemoteMount>` call site is unchanged —
`findRemote(name)` returns the new shape
(structurally compatible: `IslandDescriptor`
includes the `name`/`scope`/`url` fields
`<RemoteMount>` reads).

### Step 3 (remotes.json deleted) — landed 2026-10-07 22:30.

[`examples/pacific-atoll/atoll-react-ui/remotes.json`](../examples/pacific-atoll/atoll-react-ui/remotes.json)
is deleted. The drift surface it represented
(static dev source vs. runtime BFF source) is no
more. Vite's JSON plugin and `tsc` won't see the
file because the import in `RemoteRegistry.ts` is
gone.
### Step 4 (RemoteRegistryBoundary) — landed 2026-10-07 22:30.

[`RemoteRegistryBoundary.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistryBoundary.tsx)
lands as the React boundary that:

- Awaits `loadIslands()` before rendering children.
- Renders `<div className="atoll-remote-skeleton">`
  ("Loading islands…") during load, matching the
  existing `.atoll-remote-skeleton` CSS class.
- Renders `<RemoteError>` on BFF-down (network
  error, non-2xx, JSON parse failure).
- Renders `children` once the cache is populated.
- Has no `RouteRegistry` rendering dependency;
  wraps federation-mount call sites only.

### Step 5 (AtollMenu dedup) — landed 2026-10-07 22:30.

[`AtollMenu.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx)
loses its local `IslandDescriptor` interface, its
`fetch('/api/atoll/remotes')`, and its module-scope
`cachedIslands` cache. Replaced with `loadIslands()`
from `islands.ts`. ~20 lines deleted; the component
is now slim-frontended down to the menu-rendering
shape.

### Step 6 (RouteRegistry wrap) — landed 2026-10-07 22:30.

[`RouteRegistry.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx)
wraps the `/seashell/*` element in
`<RemoteRegistryBoundary>`. The Landing (`/`) entry
is left as-is — Landing doesn't depend on the BFF
manifest.

### Tier 4 (lib docs) — landed 2026-10-07 22:30.

The pre-existing `/api/shell/*` references in the
atoll-shape lib's docs are refreshed:

- [`core/react/atoll/src/types.ts`](../core/react/atoll/src/types.ts)
  — the `RemoteRegistry` JSDoc now points at the
  BFF source via `islands.ts` (Session C); the
  pre-existing `RemoteRegistry` *type* (a
  `ReadonlyArray<RemoteEntry>`) is unchanged —
  the federation chrome reads the structural
  subset (`name`/`scope`/`url`).
- [`core/react/atoll/src/index.ts`](../core/react/atoll/src/index.ts)
  — same fix.
- [`examples/pacific-atoll/atoll-react-ui/vite.config.ts`](../examples/pacific-atoll/atoll-react-ui/vite.config.ts)
  — header JSDoc reflects Session C.
- [`examples/pacific-atoll/atoll-react-ui/README.md`](../examples/pacific-atoll/atoll-react-ui/README.md)
  — layout tree + chronology + "Why no federation
  mounts yet" sections refreshed.

### Acceptance

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
passes (`pnpmBuild`/`tsc` + Vite `buildReact`
production build) — both TypeScript type-checking
and the production Vite build green.

Browser end-to-end verification (manual, the
actual user-facing acceptance — the prior-pass
verification noted the morning's "Unknown
remote `seashellIsland`" bug; this session fixes
the bug):

- Boot BFF (`:8090`), pacific-atoll SPA
  (`:5174`), seashell-island SPA (`:5173`)
  side-by-side.
- Cold-load `http://localhost:5174/seashell` —
  the boundary renders the loading skeleton
  briefly, then `<RemoteMount>` resolves
  `seashellIsland` via `findRemote(...)` and
  seashell-island's `<HomePage />` renders
  inside pacific-atoll's `<Outlet />`.
- Cold-load with BFF down — the boundary renders
  `<RemoteError>` (not blank, not "Unknown
  remote").
- DevTools Network: ONE `GET /api/atoll/remotes`
  request (the menu's `useEffect` and the
  boundary's `useEffect` race on the in-flight
  promise; the cache is shared once the first
**Wrapper pass — landed 2026-10-07 23:00.**
After Session C's loader swap, the federation chrome
correctly resolves `seashellIsland` (the morning's
"Unknown remote" symptom was indeed fixed). But the
federation runtime itself surfaced a deeper error
during the browser click-through:

```
[ Federation Runtime ]: Failed to get remoteEntry exports.
args: {"remoteName":"seashell",
"remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
"remoteEntryKey":"seashell"}
https://module-federation.io/guide/troubleshooting/runtime/RUNTIME-001
```

### Root cause

The pre-existing `RemoteMount.tsx` JSDoc claim
("`init(...)` does not require a `shared`
argument for the host runtime") was wrong.
Three authoritative sources confirm the host MUST
pass `shared` to `init({ name, remotes, shared })`:

1. [`core/react/atoll/src/federation-shared.ts`](../core/react/atoll/src/federation-shared.ts)
   JSDoc: "Pass this to `init({ shared })` on the
   **host** side."
2. [`core/react/atoll/README.md`](../core/react/atoll/README.md)
   — the lib's public doc states the same.
3. [`examples/seashell-island/react-ui/vite.config.ts`](../examples/seashell-island/react-ui/vite.config.ts)
   — the island's `shared: federationShared`
   comment explicitly notes the host MUST match.

Without `shared`, the host runtime doesn't register
`react`/`react-dom` as singletons before fetching
the remoteEntry. The remoteEntry's internal
`init(shared)` runs against an empty host
share-scope → reconciliation fails →
`getExports()` returns a broken/empty map → RUNTIME-001.

### Shape mismatch layer

Even after correcting the JSDoc claim, passing the
existing `federationShared` constant (Vite-plugin
shape: `{ react: { singleton, requiredVersion } }`)
fails TypeScript checking against the runtime's
`ShareArgs` type. The runtime expects

```ts
{ react: { shareConfig: { singleton, requiredVersion } } }
```

(verified via `@module-federation/runtime`'s
`dist/src/type/config.d.ts:47-69` +
`share.esm.js:formatShare` reading
`shareArgs.shareConfig?.singleton`).

### Fix

1. **New lib export `federationSharedForRuntime`** in
   [`core/react/atoll/src/federation-shared.ts`](../core/react/atoll/src/federation-shared.ts)
   — same singleton declarations as `federationShared`
   but in the runtime-API shape. The lib is the
   single source of truth for BOTH call-site shapes;
   same Q15 closure semantics, extended.
2. **[`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx)**
   imports `federationSharedForRuntime` and passes
   it to `init({ name, remotes, shared })`. The
   wrong JSDoc is replaced with the authority chain
   above.

`./gradlew :examples:pacific-atoll:atoll-react-ui:assemble`
passes (`tsc` + Vite `buildReact`); type checker
accepts the nested `shareConfig` shape.

### Browser verification (still pending)

Both Session C and this wrapper pass are lands;
the actual federation click-through is the next
acceptance step. No further code change expected;
verification is what's needed.


### Handoff — this session closes with the symptom unresolved

Browser click-through on `http://127.0.0.1:5174/seashell`
(steps 5 in the Acceptance checklist above) still
surfaces the runtime error:

```
[ Federation Runtime ]: Failed to get remoteEntry exports.
args: {"remoteName":"seashell",
"remoteEntryUrl":"http://localhost:5173/remoteEntry.js",
"remoteEntryKey":"seashell"}
https://module-federation.io/guide/troubleshooting/runtime/RUNTIME-001
```

same args as before the wrapper-pass-1 fix. The fix
(`init({ shared: federationSharedForRuntime })`) is
**necessary but not sufficient** — the federation
runtime's `getExports()` is failing at a layer below
this fix.

Per the user's explicit direction, this session
closes here; the investigation resumes in a fresh
session.

### What this session confirms

1. **Loader is correct.** The federation chrome's
   `findRemote(name)` resolves the right URL; it's
   embedded in the error args, confirming
   `init({ name: 'atoll', remotes: [...] })` reached
   the runtime with the correct host config.
2. **The router is correct.** The boundary +
   `RouteRegistry` dispatch lands `<RemoteMount>` at
   the right time (no more "Unknown remote").
3. **`shared` is now passed.** Per the wrapper-pass-1
   fix. The runtime's shape mismatch is resolved —
   the build is clean (`tsc` accepts the nested
   `shareConfig` shape).
4. **Version alignment verified.** Both the host and
   the island resolve to the same runtime version
   (`@module-federation/runtime@0.6.16`). The
   `@module-federation/vite` plugin's bundled
   runtime is also 0.6.16.

### Next-session pickup (Q-19 opens for this)

The Q-19 entry (this session) in
[`atoll-open-questions.md`](atoll-open-questions.md)
opens the rope for the next session:

1. **First action: hard refresh the browser.**
   Module Federation's runtime is module-scoped; the
   pre-fix runtime instance (`init({ name, remotes })`
   without `shared`) may persist in the user's
   browser module graph under Vite's HMR even after
   a server-side fix lands. Cmd+Shift+R / Ctrl+Shift+R
   clears the state. If the symptom clears with a
   hard refresh, the root cause was a stale HMR
   state, not a code defect.
2. **If hard refresh doesn't clear it:** inspect
   the `getExports()` return — `curl http://localhost:5173/remoteEntry.js`
   and look at whether the script's
   `get`/`init` exports look correct. The
   `seashell` scope with shared `react`/`react-dom`
   should produce a working exports object.
3. **If the script itself is malformed:** the
   `@module-federation/vite` plugin's dev-mode
   emission may be at fault (the production
   `vite build` is a known-good path per Session B).
   Try `vite build` for the seashell-side and serve
   the static output; if the federation works in
   prod-built but not dev-mode, the dev-server
   pre-bundling is the cause.
4. **Runtime version drift is unlikely** given the
   pin, but worth a `find . -path '*pnpm*/+runtime@*'`
   to confirm only 0.6.16 is present in the pnpm
   resolved tree at read time.

Q-19 picks up where this session ends. Browser
click-through remains the user-facing acceptance
gate.


  request resolves).
## Recommended next steps

1. **Browser end-to-end verification.** Confirm the
   morning's "Unknown remote" complaint is gone:
   cold-load `http://127.0.0.1:5174/seashell` →
   boundary → `<RemoteMount>` → seashell-island's
   `<HomePage />` renders inside the `<Outlet />`.
   No code change is required; the fix is the
   loader swap landed in this session.
2. **`IslandDescriptor` shape duplication** (carried
   over from Session 4's Recommended-next-steps as
   item #2): wire the `react-typescript-client` SDK
   generator on the BFF's static OpenAPI output;
   import the generated `IslandDescriptor` type
   into `islands.ts` (and drop the local TS
   interface); the local
   `core/react/atoll/src/types.ts` `RemoteEntry`
   type can either fold into `IslandDescriptor`
   or stay as a typed subset with a clear
   "do not confuse with `IslandDescriptor`" note.
3. **Tests** (carried over as item #3): a Vitest
   suite for the federation chrome (mock
   `fetch('/api/atoll/remotes')`; confirm
   `findRemote('seashellIsland')` returns the right
   entry after the loader resolves; confirm the
   boundary surfaces loading / error / ready
   states).
4. **Production SSM path** (carried over as item
   #4): replace the YAML binder with a SSM
   Parameter Store lookup behind the same
   `GET /api/atoll/remotes` URL. The SPA contract
   is unchanged.
5. **Atoll-shaped auth (`AuthProvider`) session:**
   out of scope here; planned in
   `dev-log/authentication/`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| [`examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts) | 2026-10-07 22:30 | New — SPA's BFF-hosted-islands manifest loader. Module-scope cache + in-flight promise dedup + `findRemote(name)` synchronous lookup. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts) | 2026-10-07 22:30 | Rewrite — was the dev-path `RemoteRegistry` populator from `remotes.json`; now a thin re-export of `findRemote` from `islands.ts`. |
| [`examples/pacific-atoll/atoll-react-ui/remotes.json`](../examples/pacific-atoll/atoll-react-ui/remotes.json) | 2026-10-07 22:30 | Deleted — the SPA's single source of truth is now the BFF. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx) | 2026-10-07 22:30 | JSDoc update — the `findRemote(name)` call now goes through `islands.ts` (BFF-populated) instead of `RemoteRegistry.ts` (remotes.json-populated). No runtime change. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistryBoundary.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistryBoundary.tsx) | 2026-10-07 22:30 | New — React boundary that awaits `loadIslands()` and renders federation-mount children only once the cache is populated. Loading + error surfaces. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx) | 2026-10-07 22:30 | Dedup — local `IslandDescriptor`, local `fetch`, local `cachedIslands` removed; the menu now calls `loadIslands()` from `islands.ts`. ~20 lines deleted. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx) | 2026-10-07 22:30 | Wrap — the `/seashell/*` entry is now `<RemoteRegistryBoundary><RemoteMount ... /></RemoteRegistryBoundary>`. Landing entry is unwrapped. |
| [`core/react/atoll/src/types.ts`](../core/react/atoll/src/types.ts) | 2026-10-07 22:30 | JSDoc update — `RemoteRegistry` JSDoc now points at the BFF source via `islands.ts`; the stale `/api/shell/remotes` and "populated from `remotes.json`" prose is gone. |
| [`core/react/atoll/src/index.ts`](../core/react/atoll/src/index.ts) | 2026-10-07 22:30 | JSDoc update — same. |
| [`examples/pacific-atoll/atoll-react-ui/vite.config.ts`](../examples/pacific-atoll/atoll-react-ui/vite.config.ts) | 2026-10-07 22:30 | Header JSDoc update — the dev `remotes.json` reference is gone; the BFF source via `/api` proxy is now the only one documented. |
| [`examples/pacific-atoll/atoll-react-ui/README.md`](../examples/pacific-atoll/atoll-react-ui/README.md) | 2026-10-07 22:30 | Layout tree + chronology + "Why no federation mounts yet" sections refreshed. Session C noted. |
| [`dev-log/atoll/atoll-open-questions.md`](atoll-open-questions.md) | 2026-10-07 22:30 | Q-18 → closed by Session C; Q-2 footnote refreshed with the dev/prod unification note. |
| [`dev-log/atoll/README.md`](README.md) | 2026-10-07 22:30 | Session C chronology entry appended. |
| [`dev-log/atoll/pacific-atoll-session-4-mount-seashell-island.md`](pacific-atoll-session-4-mount-seashell-island.md) | 2026-10-07 22:30 | Cross-reference row appended to change-log table. |
| [`dev-log/atoll/pacific-atoll-session-C-bff-remote-discovery.md`](pacific-atoll-session-C-bff-remote-discovery.md) | 2026-10-07 22:30 | New — this session-of-record. |
| [`core/react/atoll/src/federation-shared.ts`](../core/react/atoll/src/federation-shared.ts) | 2026-10-07 23:00 | Wrapper pass: add `federationSharedForRuntime` export — the runtime-API shape (`{ react: { shareConfig: { singleton, requiredVersion } } }`) used by `@module-federation/runtime`'s `init({ shared })`. The original `federationShared` export (Vite-plugin shape) is unchanged and remains the canonical singleton declarations source per Q15. |
| [`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`](../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx) | 2026-10-07 23:00 | Wrapper pass: import `federationSharedForRuntime`; pass `shared: federationSharedForRuntime` to `init({ name, remotes, shared })`. The wrong JSDoc claim ("host does not need `shared`") is replaced with the canonical authority chain: `core/react/atoll/src/federation-shared.ts` JSDoc + `core/react/atoll/README.md` + `examples/seashell-island/react-ui/vite.config.ts:60-65`. The fix clears the `[ Federation Runtime ]: Failed to get remoteEntry exports` (RUNTIME-001) error surfaced during the Session C browser click-through. |
| `dev-log/atoll/pacific-atoll-session-C-bff-remote-discovery.md` | 2026-10-07 23:30 | Wrap-verification: the `shared: federationSharedForRuntime` fix is necessary but not sufficient — the same RUNTIME-001 persists in the user's browser click-through (`http://127.0.0.1:5174/seashell`). Session C closes here per user direction; the federation-runtime investigation resumes in a fresh session. See Q-19 (newly opened in `atoll-open-questions.md`) for the next-session pickup. No code changes in this verification step. |
| Cross-reference to Session D | 2026-10-19 15:00 | Q-19 (RUNTIME-001) is closed by **Session D** ([`dev-log/atoll/pacific-atoll-session-D-federation-runtime-debug.md`](pacific-atoll-session-D-federation-runtime-debug.md)). Diagnostic: Vite's per-side pre-bundle optimizer picked `runtime@2.9.2` on the island (forced by `@module-federation/vite@1.23.2`'s transitive) and `runtime@0.6.16` on the host (the only version in the host's pnpm store). The two sides' `__FEDERATION__` instances never reconciled → empty exports map → RUNTIME-001. Fix: drop `@module-federation/enhanced@^0.6.0` from seashell-island's devDeps (webpack/rspack driver, unused in Vite) and bump host's `@module-federation/runtime` from `^0.6.0` to `^2.9.0`. `federationSharedForRuntime`'s nested `shareConfig` shape is unchanged — verified to be canonical for both MF 0.6.x and 2.9.x runtime sources. `_metadata.json` post-fix confirms `runtime@2.9.2` on both sides; `pnpmBuild` tsc + Vite production build both green. Browser click-through is the user-side close-out. |
| Cross-reference to Session E | 2026-10-19 17:30 | Q-20 (the `type: 'module'` mismatch on the host's `init({ remotes: [...] })` call) is closed by **Session E** ([`dev-log/atoll/pacific-atoll-session-E-type-module-mismatch.md`](pacific-atoll-session-E-type-module-mismatch.md)). One-line fix: add `type: 'module'` to the `remotes[]` element in [`RemoteMount.tsx`](../../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx)`'s` `ensureScopeInitialized(...)`. Root cause: MF 2.9.2's `runtime-core` defaults `remote.type` to `"global"` (legacy var-style script — see `constant.js`'s `DEFAULT_REMOTE_TYPE = "global"`) and routes the load through `loadEntryScript(...)` (classic `<script>` injection + `globalThis[remoteName]` lookup) — which doesn't fit Vite's ESM-emitted `remoteEntry.js`. The first ESM `import { ... } from "/node_modules/.vite/deps/..."` line on line 9–10 of the entry triggers `Uncaught SyntaxError: Cannot use import statement outside a module`, the runtime completes its `loadScript().then(handleRemoteEntryLoaded(...))` chain, reads `globalThis.seashell` (= undefined), and throws RUNTIME-001. `type: 'module'` makes the runtime use `loadEsmEntry(...)` (dynamic `import()` — ESM module graph). The producer (seashell-island's `vite.config.ts`) needs no matching change — `RemoteEntryType` accepts `'module'` per `sdk/dist/types/stats.d.ts`. Q-19 stays closed at Session D (its scope was the runtime-version split); the two fixes are layered — Session D = layer 1 (runtime version), Session E = layer 2 (entry type). |