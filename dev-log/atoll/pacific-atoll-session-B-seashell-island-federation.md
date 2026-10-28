# Seashell-island as MF remote — Session B (Executed 2026-10-07)

## Summary

Seashell-island becomes a Module Federation remote. An atoll host
(e.g. pacific-atoll) can now mount seashell-island's
`<HomePage />` inside its `<ShellFrame />` chrome at runtime via
`loadRemote('seashell/HomePage')` against the federation manifest
served at `http://localhost:5173/remoteEntry.js`. The example's
standalone dev mode (`pnpm run dev`) continues to work — the
federation plugin is additive on top of the existing dev shell.

This is the prerequisite for the master plan's **Follow-up
Session 4** (`pacific-atoll-example.md` line 322, "Mount
seashell-island as the first hosted remote"). Session 4 will
add the seashell-island entry to pacific-atoll's `remotes.json`,
add the `/seashell/*` route to pacific-atoll's `RouteRegistry.tsx`,
and verify the federation boundary lights up end-to-end.

## What landed

### Files modified

| File | Change |
|------|--------|
| `examples/seashell-island/react-ui/package.json` | Added `archipelago-architecture-core-react-atoll: link:../../../core/react/atoll` to `dependencies` (so the `vite.config.ts` can `import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared'`). Added `@module-federation/enhanced@^0.6.0` and `@module-federation/vite@^1.0.0` to `devDependencies`. Resolved versions: `enhanced@0.6.16`, `vite@1.23.2`. |
| `examples/seashell-island/react-ui/src/index.ts` | Appended `export * from './module-entry';` with a comment explaining the federation-vs-package surface split. |
| `examples/seashell-island/react-ui/vite.config.ts` | Added `import { federation } from '@module-federation/vite'` and `import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared'`. Added `federation({ name: 'seashell', filename: 'remoteEntry.js', exposes: { './HomePage': './src/HomePage.tsx' }, shared: federationShared })` to the plugins chain. Updated header comments to reflect the post-Session-B state. |
| `examples/seashell-island/README.md` | Added a "Consumed as a federated remote" section at the end; added a "Federation remote (Session B)" sub-section under the Status block at the top. |

### Files created

| File | Purpose |
|------|---------|
| `examples/seashell-island/react-ui/src/module-entry.ts` | The federation surface. Re-exports `HomePage` only. The host (pacific-atoll) sees this single re-export; the example's internal hash router, panels, SDK client, and dialogs stay on this side of the federation boundary. |

## Acceptance commands run (2026-10-07)

```bash
$ ./gradlew :examples:seashell-island:react-ui:pnpmInstall
> Task :examples:seashell-island:react-ui:pnpmInstall
? Verifying lockfile against supply-chain policies (183 entries)...
Packages: +150 -15
...
dependencies:
+ archipelago-architecture-core-react-atoll <- ../../../core/react/atoll

devDependencies:
+ @module-federation/enhanced 0.6.16
+ @module-federation/vite 1.23.2

Error: ERR_PNPM_IGNORED_BUILDS   # benign; build.gradle already
                                  # handles via ignoreExitValue=true
BUILD SUCCESSFUL in 12s
```

```bash
$ ./gradlew :examples:seashell-island:react-ui:assemble
> Task :examples:seashell-island:react-ui:pnpmBuild    # tsc
> Task :examples:seashell-island:react-ui:buildReact  # Vite build
> Task :examples:seashell-island:react-ui:assemble
BUILD SUCCESSFUL in 5s
```

```bash
$ cd examples/seashell-island/react-ui && node_modules/.bin/vite build
[ Module Federation DTS ] Federated types created correctly
dist/remoteEntry.js       21.33 kB │ gzip:   7.57 kB
dist/HomePage-DleCm1iX.js 1,085.00 kB │ gzip: 343.42 kB
✓ built in 7.33s

$ grep -oE '"\./[A-Za-z]+"' dist/remoteEntry.js | sort -u
"./HomePage"          # ← exactly one exposed module, as planned
```

```bash
$ cd examples/seashell-island/react-ui && node_modules/.bin/vite &
# Vite dev server boots on :5173
  VITE v5.4.21  ready in 427 ms
  ➜  Local:   http://127.0.0.1:5173/

$ curl -sS http://127.0.0.1:5173/remoteEntry.js -w 'HTTP %{http_code}\n'
HTTP 200 | 176,827 bytes (dev-mode manifest includes HMR runtime)

$ curl -sS http://127.0.0.1:5173/ -w 'HTTP %{http_code}\n'
HTTP 200 | 1,338 bytes   (standalone UI still served on /)
```

```bash
$ ./gradlew :examples:pacific-atoll:build
> Task :examples:pacific-atoll:build UP-TO-DATE
BUILD SUCCESSFUL in 894ms
```

**Acceptance is met.** The federation manifest is built and
served. `./HomePage` is the sole exposed module. The standalone
UI still renders on `/`. The host-side pacific-atoll build is
unaffected.

## Decisions and clarifications (vs. the prior plan)

The plan in `atoll-pagination-federation-plan.md` was written
before the 2026-09-23 terminology pass. Three clarifications
landed in this session:

1. **Provider scope is `seashell`, not `pagination`.** The
   post-terminology state renames the example from
   `examples/pagination/` to `examples/seashell-island/`
   (Session 2 of the prior chain, executed 2026-09-23). The
   federation namespace tracks the directory name. The
   terminology-pass note in the plan (lines 357–396) anticipated
   this; Session B is its execution.

2. **Consumer-facing name in the host is `seashellIsland`,
   provider scope is `seashell`.** The host's `RemoteRegistry`
   (pacific-atoll, planned for Session 4) has
   `{ name: 'seashellIsland', scope: 'seashell', url: ... }`.
   The provider namespace and the consumer alias are kept
   distinct so pacific-atoll can rename its alias without
   renaming the example's `vite.config.ts` `name`.

3. **`federationShared` is imported from the lib, not
   redeclared.** The plan's body has `shared: federationShared`
   with a comment about "matches the host's federationShared
   exactly". Today's canonical `federationShared` lives in
   `core/react/atoll/src/federation-shared.ts` (Q15 close-out,
   2026-10-07). The example imports it from
   `archipelago-architecture-core-react-atoll/federation-shared`
   via the lib's `./federation-shared` subpath export. Both
   sides MUST import the same object; the lib is the single
   source of truth. The Session 3+6 host-side SPA does the
   same import.

## What this session does NOT do

- Does NOT wire pacific-atoll's `RouteRegistry` to the
  seashell-island entry. That is Session 4 of the master plan
  (`pacific-atoll-example.md` line 322).
- Does NOT add `archipelago-architecture-core-react-atoll` as a
  `peerDependency` (Pattern B/C choice tracked in
  `dev-log/core/react-lib-peer-deps-convention.md`). The
  `link:` in `dependencies` works for in-repo consumers; the
  peer-vs-bundled choice is a separate concern.
- Does NOT publish seashell-island's federation manifest to a
  CDN. Production is a Session C of the atoll-fundamentals work
  (BFF-mediated SSM lookup); dev is the `remotes.json`-driven
  path.
- Does NOT add automated tests for the federation boundary.
  The plan calls for a manual verify step (boot, curl, fetch).
- Does NOT add an atoll-SPA-level `README.md` for
  `examples/seashell-island/react-ui/`. The plan only specifies
  the parent `examples/seashell-island/README.md` section; a
  `react-ui/` README is out of scope.

## Recommended next steps

- **Session 4** (mount seashell-island as pacific-atoll's first
  hosted remote) — no longer gated. Add the seashell-island
  entry to `examples/pacific-atoll/atoll-react-ui/remotes.json`:
  ```json
  { "remotes": [
      {
        "name": "seashellIsland",
        "scope": "seashell",
        "url": "http://localhost:5173/remoteEntry.js"
      }
  ] }
  ```
  Add a `/seashell/*` route to
  `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx`
  pointing at `RemoteMount({ remoteName: 'seashellIsland',
  exposedModule: './HomePage' })`. Verify the federation
  boundary lights up end-to-end with both dev servers running.

## See also

- [`dev-log/atoll/atoll-pagination-federation-plan.md`](atoll-pagination-federation-plan.md) — the Session B plan this session executes (post-terminology paths applied).
- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan; Session 4 (mount seashell-island) is now unblocked.
- [`dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md`](pacific-atoll-session-3-and-6-spa-concretion.md) — the host-side session that landed `federationShared` in `core/react/atoll/`.
- [`dev-log/atoll/pacific-atoll-port-allocation-and-run-configs.md`](pacific-atoll-port-allocation-and-run-configs.md) — the port-allocation + IDEA run-configs follow-up; seashell-island's `:5173` is the federation manifest URL pacific-atoll fetches.
- [`dev-log/atoll/atoll-open-questions.md`](atoll-open-questions.md) §15 — the Q15 close-out (canonical home for `federationShared`).
- [`dev-log/core/react-lib-peer-deps-convention.md`](../core/react-lib-peer-deps-convention.md) — peer-vs-bundled dep convention; out-of-scope for this session.
- `examples/seashell-island/README.md` §"Consumed as a federated remote" — the user documentation this session lands.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/react-ui/package.json` | 2026-10-07 17:08 | Added `archipelago-architecture-core-react-atoll: link:../../../core/react/atoll` to `dependencies`. Added `@module-federation/enhanced@^0.6.0` and `@module-federation/vite@^1.0.0` to `devDependencies`. Resolved: `enhanced@0.6.16`, `vite@1.23.2`. |
| `examples/seashell-island/react-ui/src/module-entry.ts` | 2026-10-07 17:08 | New: the federation surface. Re-exports `HomePage` only. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-10-07 17:08 | Appended `export * from './module-entry';` with a comment explaining the federation-vs-package surface split. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-10-07 17:08 | Added `@module-federation/vite`'s `federation()` plugin: `name: 'seashell'`, `filename: 'remoteEntry.js'`, `exposes: { './HomePage': './src/HomePage.tsx' }`, `shared: federationShared` (imported from `core/react/atoll`). Header comments updated. |
| `examples/seashell-island/react-ui/pnpm-lock.yaml` | 2026-10-07 17:08 | Updated by `pnpm install` to include the three new deps. |
| `examples/seashell-island/README.md` | 2026-10-07 17:08 | Added "Consumed as a federated remote" section at the end; added "Federation remote (Session B)" sub-section under the Status block. |
| `dev-log/atoll/pacific-atoll-session-B-seashell-island-federation.md` | 2026-10-07 17:08 | New: this file. Session-of-record for Session B. |
| `dev-log/atoll/README.md` | 2026-10-07 17:08 | Append Session B chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 17:08 | Append Session B change-log rows. |