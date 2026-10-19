# Pacific-atoll Session N — Pass C of the data-driven shell extraction plan (federation cleanup)

## Status

Pass C landed 2026-10-19. All three passes of the
[`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md)
(A + B + C) are now closed.

## Summary

Pass C is the federation cleanup: the lib's legacy
`RemoteEntry` / `RemoteRegistry` / `RemoteMountProps` types
and the `federation-shared.ts` stub are deleted; the
`./federation-shared` subpath export is dropped;
`ScaffoldIslandPlugin.groovy` no longer emits Module
Federation scaffolding (no `@module-federation/vite`,
no `vite.config.ts` `federation({})` plugin, no
`module-entry.ts`, no `writeWebpackConfig` MF plumbing);
the four `core/react/atoll/`, build-plugin, and
atoll/pac-atoll/architecture docs lose their stale
federation-era mentions.

What remains after Pass C is **iframe-mount + data-driven
BFF-manifest routing** — the same atoll/island coupling
mechanism Pass B's `useIslands()` + `<AtollIslandsRouter>`
introduced. The terms `RemoteMount`, `federationShared`,
`remoteEntry.js`, and Module Federation are now zero in
code-side refs (`grep -rn` returns zero hits per the plan's
acceptance). Historical mentions dev-log-side stay
verbatim per the Session L precedent.

[`core/react/atoll/`](../../../core/react/atoll/)
transitions from **types + deprecated-types** to
**types + implementations** (no deprecated halo). New
islands scaffold via `scaffoldIsland` get a plain Vite +
React SPA (`react()` only) — no federation coupling layer
imposed on them.

Builds land green across `:build-plugin:assemble`
(the plugin edits), `:core:react:atoll:assemble` (the lib
cuts), and the consumer rebuild path
(`:examples:pacific-atoll:atoll-react-ui:{pnpmBuild,
buildReact, assemble}` + `:examples:pacific-atoll:atoll-
spring-service:assemble`). Sanity rebuild on
`:core:react:routing:assemble` (sibling unaffected).

## Act-mode steps (chronological)

### Step 0 — Created the Session N dev-log skeleton
This file, ahead of the first write operation.

### Step 1 — `core/react/atoll/src/types.ts` — drop deprecated types
Removed the `RemoteMountProps`, `RemoteEntry`,
`RemoteRegistry` *interface* declarations and their
JSDoc. Updated the file's preamble from "types-only by
design" to "types + implementations" post-Pass B
(roll-back per the plan's D1). Cross-referenced Session K.1
inside the `IslandMountProps` JSDoc; updated the
`fallback` JSDoc to reference `<ErrorSurface>` (not the
deleted `<RemoteError>`). Trimmed the `sandbox` JSDoc
since `ReadonlyArray<IframeSandboxToken>` is already
lifted to the lib in `IslandMountSandbox.ts`. Cleaned
an orphan-tails slash-comment block at the file bottom
(pre-existing; merged the `AlertsStrip` impl paragraph
into the top header).

### Step 2 — `core/react/atoll/src/index.ts` — drop deprecated re-exports
Dropped `RemoteMountProps` / `RemoteEntry` /
`RemoteRegistry` from the `export type` block. Updated
the file header "What is NOT in this public surface"
paragraph to drop the "Deprecated; slated for removal in
Pass C" stanza, replaced it with a one-line
"`Pass C` (2026-10-19) dropped the legacy federation-era
re-exports" note that cross-references this dev-log.

### Step 3 — DELETE `core/react/atoll/src/federation-shared.ts`
Ten-line `export {};` stub from Session J; now redundant.

### Step 4 — `core/react/atoll/package.json` — drop subpath
Removed the `./federation-shared` subpath export entry.
The package surfaces only `"."` now.

### Step 5 — `core/react/atoll/README.md` — drop deprecation-history
Removed the "previously-exported federationShared runtime
map ... deprecated 2026-10-19 by Session L" paragraph;
replaced with a forward-looking paragraph noting
`federationShared` is gone (the iframe-mount is the
coupling seam). Removed the "Deprecated exports (slated
for removal in Pass C)" bullet block. Removed the
`## Why federationShared is a runtime export (not just a
type)` section entirely (the rationale is documented in
Session N via cross-reference). Trimmed the trailing
"`federationShared` → `undefined`" stub paragraph.
Updated the public-surface table heading from "Pass B"
to "Pass B + Pass C". Updated `## See also`: dropped three
federation-history cross-references + added Session N.

### Step 6 — `build-plugin/.../ScaffoldIslandPlugin.groovy` — drop MF emission
Six surgical edits inside `scaffoldReactUi`:
- Header JSDoc (line 19-20): `Module Federation remote app`
  → `Self-contained React SPA: pnpm create vite (react-ts)
  + @vitejs/plugin-react + @archipelago/core-react-lib`.
- Step 2 `pnpm add` block (lines 309-315): dropped the
  `-D '@module-federation/vite', '@module-federation/enhanced'`
  call. Section comment shrunk from "Add Module
  Federation and Archipelago dependencies" to "Add
  Archipelago dependencies".
- `description` literal (line 322): dropped "Module
  Federation remote UI for" → `Self-contained React SPA
  for the ${islandName} island (mounted by an atoll host
  via <IslandMount>)`.
- `vite.config.ts` heredoc (lines 325-347): dropped both
  federation imports + the `federation({...})` plugin
  block + the MF-only `build.target: 'chrome89'` +
  `modulePreload: { polyfill: false }` (and their
  justification comment). Result: a plain Vite + React SPA
  config (`import { defineConfig }`, `import react from
  '@vitejs/plugin-react'`, `plugins: [react()]`, server
  block intact).
- `src/module-entry.ts` heredoc (lines 341-346): DELETED
  entirely (the file was MF-only — `remoteEntry.js`).
- ASCII banner (line 635): `MF remote UI (vite +
  @module-federation/vite)` → `Self-contained SPA (vite
  + @vitejs/plugin-react)`.

Also updated `writeWebpackConfig` (lines 492-509) — the
method body drops the two MF imports (`ModuleFederationPlugin
from '@module-federation/enhanced'` +
`federationShared from '../../libs/webpack-shared-config/
src/federation-shared'`) and the `ModuleFederationPlugin({})`
block inside `plugins:`. The method shell stays;
`plugins: [`] is empty. The `entry` flips from
`'./src/module-entry.ts'` → `'./src/main.tsx'` (the
post-MF default). Comment block above the heredoc
explains the change and notes that future plugin-slot
extensions have an obvious insertion site.

### Step 7 — Doc sweep (per user's "Pass C scope plus the doc sweep" answer)
Three follow-on doc edits beyond the plan's D3 file list:
- `examples/pacific-atoll/atoll-react-ui/README.md`:
  dropped the 24-line `## Why no federation mounts yet`
  paragraph (lines 62-85); the section is now obsolete —
  federation is replaced by `<IslandMount>` +
  `<AtollIslandsRouter>`.
- `examples/pacific-atoll/README.md`: trimmed the
  `## Layout` block (lines 31-42) to drop the four
  deleted filenames + updated the `remotes.json` caption.
  Updated the `## Status` block (lines 51-74) to drop
  the `RemoteMount` / `RemoteRegistry` / `federationShared`
  mentions; rewrote the Session C + K.1 + L + M + N
  landing list.
- `documentation/architecture/fundamentals.md` lines
  124-135: replaced the parenthetical example `Module
  Federation's federationShared map` in the
  central-pinning framework-opinion paragraph with `a
  federation runtime's shared-singleton map`. The
  conceptual argument is preserved; only the
  symbol-name example is generalized.
- `documentation/README.md` lines 64-66: dropped
  `RemoteMountProps` from the "Class / type names"
  example list (added `IslandMountProps`); changed
  `core/react/atoll/src/federation-shared.ts` example
  to `core/react/atoll/src/AtollIslandsRouter.tsx`.
- `/README.md` line 12: `atoll/ # Atoll-shape federation
  chrome + slim-frontend prop types` → `atoll/ # Atoll-
  shape iframe-mount chrome + BFF-manifest-driven registry`.

### Step 8 — `AtollMenu.tsx` comment cleanup
Updated the Pass-B annotation comment block (lines 8-12)
that still referenced `loadIslands` → reworded to skip
the deleted symbol. Without this, the plan's grep
acceptance would have one residual hit.

### Step 9 — Verify
Builds + greps all green:
- `pnpm -C core/react/atoll run build` — tsc OK.
- `:build-plugin:assemble` — 8s BUILD SUCCESSFUL.
- `:core:react:atoll:clean :core:react:atoll:assemble` —
  1s BUILD SUCCESSFUL.
- `:core:react:routing:assemble` — sanity rebuild OK.
- `:examples:pacific-atoll:atoll-spring-service:assemble`
  — BUILD SUCCESSFUL.
- `:examples:pacific-atoll:atoll-react-ui:clean
  :examples:pacific-atoll:atoll-react-ui:assemble` —
  2s BUILD SUCCESSFUL.
- Greps: federation runtime refs return zero hits in
  code (annotation-comment hits are intentional Pass C
  markers).

### Step 10 — Update the plan + dev-log index
- `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`:
  Status § flipped to "All passes (A + B + C) landed".
  Resolution log gains "Pass C executed" row.
- `dev-log/atoll/README.md`: Session N chronology entry
  appended.

## Recommended next steps

1. **Vitest suite** — `core/react/atoll/` has a `pnpmTest`
   placeholder. With the deprecated-exports halo gone
   (Pass C), the lib surface is now stable enough to add
   tests for `<IslandMount>`, `ErrorBoundary` +
   `ErrorSurface`, `<IslandRegistryBoundary>`,
   `<AtollIslandsRouter>`, and `useIslands` /
   `useIslandsState`. Per the plan's §Resolutions §2
   the user deferred this until the surface stabilises;
   post-Pass C is the moment.
2. **Browser click-through** — Vite `:5174` SPA + BFF
   `:8090` + seashell-island `:5173`. User dev-runs all
   three; confirms `<AtollIslandsRouter>` populates the
   manifest row from `GET /api/atoll/remotes`; cold
   direct-nav to `/seashell/...` resolves without
   flicker. This is the Session M-style smoke test the
   user runs to declare the data-driven shell extraction
   end-to-end closed.
3. **Future architecture-revision session** — the
   framework-level doc sweep is partial; Pass C trimmed
   the `documentation/architecture/fundamentals.md`
   line 129 example, `documentation/README.md` line 65-66
   naming-convention examples, and the stale `## Why no
   federation mounts yet` paragraph in
   `examples/pacific-atoll/atoll-react-ui/README.md` and
   the deleted-file references in
   `examples/pacific-atoll/README.md`. Out-of-scope for
   this pass: `documentation/architecture/archipelago-
   frontend-architecture.md` (heavily federation-titled;
   needs an architecture-revision alignment pass) and
   the `fundamentals.md` Glossary row (line 770) + lines
   163, 175 (conceptual federation-history references).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-N-federation-cleanup.md` | 2026-10-19 19:30 | New. Session-of-record for Pass C. |
| `core/react/atoll/src/types.ts` | 2026-10-19 19:30 | Pass C: dropped `RemoteMountProps`, `RemoteEntry`, `RemoteRegistry` interfaces + JSDocs. Header rewritten to "types + implementations, post-Pass B". Orphans (the `AlertsStrip` impl paragraph + the `sandbox`/`fallback` outdated refs) cleaned. File 240 → 154 lines. |
| `core/react/atoll/src/index.ts` | 2026-10-19 19:30 | Pass C: dropped `RemoteMountProps`/`RemoteEntry`/`RemoteRegistry` re-exports + "What is NOT" pipeline paragraph. Replaced with a one-line Pass C pointer. |
| `core/react/atoll/src/federation-shared.ts` | 2026-10-19 19:30 | Pass C: DELETED (10-line `export {};` stub from Session J). |
| `core/react/atoll/package.json` | 2026-10-19 19:30 | Pass C: dropped `./federation-shared` subpath export. Package surfaces only `"."` now. |
| `core/react/atoll/README.md` | 2026-10-19 19:30 | Pass C: dropped the "deprecated 2026-10-19 by Session L" paragraph + the "Deprecated exports (slated for removal in Pass C)" block + the `## Why federationShared is a runtime export` section + the stub-`export {}` paragraph. Updated `## See also` (dropped 3 federation-history refs, added Session N). Public-surface table heading: "Pass B" → "Pass B + Pass C". |
| `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy` | 2026-10-19 19:30 | Pass C: six surgical edits. Header JSDoc — `react-ui` mentions `@vitejs/plugin-react` not `@module-federation/vite`. Step 2 — dropped `pnpm add -D @module-federation/vite,@module-federation/enhanced`. `description` literal — `Self-contained React SPA` not `Module Federation remote UI`. `vite.config.ts` heredoc — plain `react()` Vite config; dropped both MF imports + `federation({...})` plugin + `build.target`/`modulePreload` MF-only settings. `src/module-entry.ts` heredoc — DELETED. `writeWebpackConfig` — dropped MF imports + MF plugin block; comment block above notes the change. ASCII banner — `Self-contained SPA (vite + @vitejs/plugin-react)` not `MF remote UI`. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-19 19:30 | Pass C: dropped the 24-line `## Why no federation mounts yet` paragraph (lines 62-85); the section is obsolete post iframe-mount + `<AtollIslandsRouter>`. |
| `examples/pacific-atoll/README.md` | 2026-10-19 19:30 | Pass C: trimmed `## Layout` (deleted filenames dropped, `remotes.json` caption updated). `## Status`: dropped federation-era mentions; rewritten Session C → M → N landing list. |
| `documentation/architecture/fundamentals.md` | 2026-10-19 19:30 | Pass C: replaced `Module Federation's federationShared map` example (line 129) with `a federation runtime's shared-singleton map` — drop the deleted symbol from the parenthesized example list. |
| `documentation/README.md` | 2026-10-19 19:30 | Pass C: dropped `RemoteMountProps` from the "Class / type names" naming-convention example (added `IslandMountProps`). Changed `core/react/atoll/src/federation-shared.ts` to `core/react/atoll/src/AtollIslandsRouter.tsx` in the "File paths" line. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/AtollMenu.tsx` | 2026-10-19 19:30 | Pass C: comment cleanup — the Pass-B annotation references `loadIslands`; reworded to skip the deleted symbol. |
| `/README.md` | 2026-10-19 19:30 | Pass C: root project-structure tree annotate `atoll/` changed from `federation chrome + slim-frontend prop types` to `iframe-mount chrome + BFF-manifest-driven registry`. |
| `dev-log/atoll/atoll-data-driven-shell-extraction-plan.md` | 2026-10-19 19:30 | Status § flipped to "All passes (A + B + C) landed". Resolution log gains "Pass C executed" row. |
| `dev-log/atoll/README.md` | 2026-10-19 19:30 | Session N chronology entry appended. |
