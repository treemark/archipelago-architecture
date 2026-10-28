# Pacific-atoll Session L — seashell-side federation plugin removal — closes seashell-side RUNTIME-001 virtual-URL surface — executed 2026-10-19

## Status

Executed (2026-10-19). Played the closing pass of the
iframe-mount pivot: Session I introduced the architectural
decision; Session J specified the MVP; Session K.1 did the
host-side implementation swap; **Session L closes the
seashell-side tail** so the island renders cleanly inside
`<IslandMount>`'s iframe without the federation plugin's
`virtual:mf:…__loadShare__` URLs leaking into the seashell's
pre-bundle chunks (closes the layer-5 RUNTIME-001 surface
on the seashell side).

**Click-through verification confirmed by user
2026-10-19:** "the example is working, I can see seashell
island inside of pacific atoll." No `_jsx37 is not a
function` in the iframe console; the `<DataGrid>` inside
the iframe renders.

## Summary

### Plan-mode diagnosis (2026-10-19, sent in chat)

User hit `_jsx37 is not a function` on `http://127.0.0.1:5174/seashell` after a clean restart of all front/back ends. Session K.1's plan kept the seashell's `@module-federation/vite` plugin + `federationShared` import for "any external MF consumer" (per Session I). After K.1's iframe-mount pivot, the atoll shell renders `<iframe src="http://localhost:5173/">`, and the iframe loads the seashell's SPA in a fresh browser context — **no federation runtime in scope**. The `@module-federation/vite` plugin's source rewrite turns `import 'react/jsx-runtime'` into `import 'virtual:mf:…__loadShare__…'`. esbuild preserves that URL verbatim inside the seashell's pre-bundle chunk `node_modules/.vite/deps/@mui_x-data-grid.js?v=088a0b46` (line 20038):
```
import { jsx as _jsx37 } from "virtual:mf:__mfe_internal__seashell__mf_owner__99402748691383__loadShare__react_mf_1_jsx_mf_2_runtime__loadShare__.js";
```
At runtime the iframe's browser tries to fetch that virtual URL; with no federation runtime, `_jsx37` resolves to `undefined`, and the call `_jsx37("path", …)` throws `TypeError: _jsx37 is not a function` on the first MUI render.

Sessions G and H fixed the **host**-side pre-bundle surface (Session G added `optimizeDeps.noDiscovery + include`; Session H added `'react-dom/client'`). Those don't help here because the malformed chunk is on the **seashell**-side pre-bundle (5173), served by seashell's own Vite, and a top-level SPA loaded inside an iframe has no federation runtime to rewrite the `virtual:mf:` URL.

The right structural fix lives in **Session L** (already planned in Session J lines 202-209).

Audit (in-repo, plan-mode):
- `grep -rn 'remoteEntry.js'` — only JSDoc and scaffolding-template references; the only **active code-level** importer of `federationShared` is `examples/seashell-island/react-ui/vite.config.ts`.
- `grep` for `federationShared` and `@module-federation/*` across `examples/seashell-island/react-ui/src` — zero hits. The seashell-side federation plumbing is purely vite-config-time.

Conclusion: drop the federation plugin from seashell's `vite.config.ts`, drop the `federation-shared` import, drop both `@module-federation/*` deps from `package.json`, regenerate the lockfile, replace `core/react/atoll/src/federation-shared.ts` body with Session J's deprecation stub (zero non-doc importers → stub's `export {};` resolves safely for any future accidental referent).

### Act-mode execution (chronological)

Started 2026-10-19 in this session.

**Step 1 — Created this dev-log file** (drafted → in-progress).

**Step 2 — Dropped the federation plugin from seashell's vite.config.ts.**
- Full file rewrite: removed `import { federation } from '@module-federation/vite'` and `import { federationShared } from '…/federation-shared'`; removed the `federation({ … })` plugin block from `plugins: [react(), federation({ … })]`. New `plugins: [react()]`.
- Replaced the Federation-ch-choices JSDoc block (lines 41-65 of the original) with a Session-L rationale paragraph cross-referencing this dev-log file.
- Kept all the canonical port/proxy/target settings (`server.port: 5173`, `/api` proxy on 8080, preview port 4173, `build.target: 'es2022'`).

**Step 3 — Dropped both `@module-federation/*` deps from seashell's package.json.**
- `devDependencies`: dropped `"@module-federation/vite": "^1.0.0"`.
- `dependencies`: `@module-federation/runtime` was already absent (K.1 cleared it client-side, but the seashell-side ran into the problem via the vite plugin's source rewrite, not by importing the runtime directly).

**Step 4 — Replaced `core/react/atoll/src/federation-shared.ts` body with the Session J deprecation stub.** The stub is verbatim from Session J lines 150-161: a 9-line header (the only content) ending in `export {};`. The previous runtime-value-exports + type-exports are gone; any future accidental importer gets `undefined`.

**Step 5 — Updated `core/react/atoll/src/index.ts`'s "What is NOT in this public surface" JSDoc.** Dropped the four-line federation-shared note and replaced it with a four-line atoll-shape coupling chrome note pointing at pacific-atoll's `<IslandMount>` concretion. No actual exports changed (the file does not re-export `federationShared`).

**Step 6 — Rewrote `core/react/atoll/README.md` (multiple targeted edits).**
- Dropped the canonical `federationShared` map reference from the header paragraph.
- Dropped the runtime-export mention from the "Why this library exists" body.
- Replaced the two `federationShared` import code-block examples in `## Public surface` with a single `<IslandMount>` example that imports `IslandMountProps`.
- Marked the "Why `federationShared` is a runtime export" section as **Deprecated 2026-10-19** and gave it historical-marker context (kept the body so subsequent readers see the original Q15 reasoning).
- Updated the "Why no tests yet" to reflect that the stub's `undefined`-return is the type-safe replacement.
- Updated the table to flag `RemoteMountProps` / `RemoteEntry` / `RemoteRegistry` as **Deprecated 2026-10-19** (K.2 will rename/remove); introduced `IslandMountProps` (K.1) at the top of the table.
- Added `## See also` cross-references to Session J / K.1 / L.

**Step 7 — Added Q-23 + Q-24 to `dev-log/atoll/atoll-open-questions.md`.**
- Q-23 = `Click-through verification after Session H` (TBD on user confirmation; independent of L). Session J recommended Q-24 be added as a future-session pass; combined that pass with Session L's RESOLVED-by-L pass.
- Q-24 = `Atoll/island coupling-mechanism migration`. Captures both the original open question and the Session L resolution. The entry cross-references this dev-log file.

**Next: lockfile regeneration + cleanViteDepsCache + assemble + click-through verification.**

**Step 8 — Lockfile regenerated.** `./gradlew :examples:seashell-island:react-ui:pnpmInstall` ran; removed `@module-federation/vite 1.23.2` from the lockfile along with 11 transitively-unique dependencies (the "Packages: -12" / `devDependencies: - @module-federation/vite 1.23.2` line in the install output). The `ERR_PNPM_IGNORED_BUILDS` warning is the known benign one (build.gradle lines 38-48 declare `pnpmInstall { ignoreExitValue = true }`); build finished `BUILD SUCCESSFUL`.

**Step 9 — Pre-bundle cache wiped.** `./gradlew :examples:seashell-island:react-ui:cleanViteDepsCache` ran; `node_modules/.vite/deps/` is now empty (`total 0`); the parent `node_modules/.vite/` is preserved so Vite doesn't need to re-mkdir on the next dev-server start (Session G's gradle-level clean behavior).

**Step 10 — TypeScript + Vite build verified on both sides.**
- `./gradlew :examples:seashell-island:react-ui:pnpmBuild` → 26 actionable → `BUILD SUCCESSFUL`.
- `./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmBuild` → 9 actionable → `BUILD SUCCESSFUL`. (The atoll side does not import `federationShared` — K.1 dropped that import — but the `tsc` step still type-checks the new public surface including the deprecated `RemoteEntry` / `RemoteRegistry` / `RemoteMountProps` exports retained for K.2.)
- `./gradlew :examples:seashell-island:react-ui:buildReact` → `BUILD SUCCESSFUL` (full production Vite build, no federation plugin transform on the seashell side).
- `./gradlew :examples:pacific-atoll:atoll-react-ui:buildReact` → `BUILD SUCCESSFUL`.

**Remaining (user-side):** click-through verification. The dev server on each side needs to start fresh; the browser then hits `http://localhost:5173/` (seashell standalone) and `http://127.0.0.1:5174/seashell` (atoll in iframe). Acceptance: no `_jsx37 is not a function`, no `virtual:mf:` console errors, the `<DataGrid>` inside the iframe renders.

### Session close-out (2026-10-19)

User confirmed: "the example is working, I can see
seashell island inside of pacific atoll." Status flips
to Executed. Per AGENTS.md §git, no `git add` /
`git commit` was run — K.1's stagings + Session L's
unstaged/modified + untracked files remain in the
working tree, ready for the user's commit-shape
decision in a future session (the K.1 dev-log / L
dev-log "Recommended next steps" item 3 already records
this). User indicated they will tackle the next
steps in another session; this session-of-record
closes here.

## Recommended next steps

- Click-through: hit `http://localhost:5173/` (seashell standalone) and `http://127.0.0.1:5174/seashell` (atoll in iframe). Acceptance: no `_jsx37 is not a function`, no `virtual:mf:` console errors, the `<DataGrid>` inside the iframe renders.
- After click-through green, flip Status to "Executed".
- The user decides commit shape: K.1 (currently staged) and Session L (currently unstaged + untracked dev-log file) can be one commit ("k.1 + L coupling-mechanism pivot") or two (K.1 dev-log's plan recommended one commit per session; the L work landing in the same commit is the user's call). The user must explicitly authorize `git commit`/`git add` per AGENTS.md §git.
- `core/react/atoll/src/types.ts` `RemoteEntry` interface (with its three MF-shaped fields `name`, `scope`, `url`) is **deliberately untouched** in Session L — Session K.2 will rename it to `IslandEntry` and drop the MF-shaped fields in one pass; touching it now would create a half-state where the type contract and the seashell's runtime diverge.
- `ScaffoldIslandPlugin.groovy` template strings still emit the federation plugin block for new islands (lines 335, 343, 524, 534 per plan-mode `grep`); retemplating the scaffold to skip the federation plugin by default is a deferred follow-up session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md` | 2026-10-19 18:00 | New. Session-of-record for the seashell-side federation plugin removal. Plan-mode diagnosis (in chat) + act-mode execution narrative. Cross-references Session J's MVP spec, Session K.1's host-side implementation swap, Session G's `cleanViteDepsCache` Gradle task. |
| `examples/seashell-island/react-ui/vite.config.ts` | 2026-10-19 18:00 | Modified. Drop `import { federation } from '@module-federation/vite'` and `import { federationShared } from '…/federation-shared'`. Drop the `federation({ … })` plugin block from `plugins: [react(), federation({ … })]` → `plugins: [react()]`. Replace Federation-choices JSDoc with a Session-L rationale paragraph. |
| `examples/seashell-island/react-ui/package.json` | 2026-10-19 18:00 | Modified. Drop `"@module-federation/vite": "^1.0.0"` from `devDependencies`. (No need to touch `dependencies` — `@module-federation/runtime` was already absent.) |
| `core/react/atoll/src/federation-shared.ts` | 2026-10-19 18:00 | Modified. Body replaced with the Session J deprecation stub (lines 150-161 verbatim). The four exports (`federationShared`, `federationSharedForRuntime`, `FederationShared`, `FederationSharedForRuntime`) are gone; the file is now `export {};`. |
| `core/react/atoll/src/index.ts` | 2026-10-19 18:00 | Modified. "What is NOT in this public surface" JSDoc: replaced the four-line `federationShared` note with a four-line `<IslandMount>` concretion note. No exports change (the file never re-exported `federationShared`). |
| `core/react/atoll/README.md` | 2026-10-19 18:00 | Modified. Header paragraph, "Why this library exists" body, `## Public surface` code-block examples (replace two `federationShared` imports with one `IslandMountProps` import), `## Why \`federationShared\` is a runtime export` (now a deprecation marker), `## Why no tests yet`, `## See also` cross-references, and the orphan public-surface table at the file tail are all updated to reflect the Session L state. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-19 18:00 | Modified. Append Q-23 (`Click-through verification after Session H`, TBD) and Q-24 (`Atoll/island coupling-mechanism migration`, RESOLVED by Session L) — combines Session J's "append Q-24" pass with Session L's RESOLVED-by-L pass. |
| `examples/seashell-island/react-ui/pnpm-lock.yaml` | 2026-10-19 18:10 | Regenerated by `./gradlew :examples:seashell-island:react-ui:pnpmInstall`. Removed `@module-federation/vite` and 11 transitively-unique deps (`Packages: -12`). The downstream `@module-federation/runtime`, `@module-federation/sdk`, `@module-federation/runtime-core`, `@module-federation/error-codes`, `@module-federation/webpack-bundler-runtime`, and `@module-federation/dts-plugin` packages are also gone from the lockfile. |
| `dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md` | 2026-10-19 18:20 | Status flipped to Executed; Session-close-out paragraph appended (user click-through confirmation + AGENTS §git note that no commit was run). |
| `dev-log/atoll/README.md` | 2026-10-19 18:20 | Append Session L chronology entry. |