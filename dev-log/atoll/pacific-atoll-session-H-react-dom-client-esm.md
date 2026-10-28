# Pacific-atoll Session H — Vite pre-bundle `react-dom/client.js` doesn't expose `createRoot` (layer-5 RUNTIME-001 surface) — open 2026-10-19

## Status

In progress. Picks up where Session G's Step 1
(`noDiscovery` + 6-entry `include`) closed the
layer-4 RUNTIME-001 surface but left a sibling
regression at a NEW layer. Sessions C → D → E → F → G → H
each closed a distinct layer:

- **C**: BFF-driven `findRemote("seashellIsland")`
  resolution (the "Unknown remote" bug).
- **D**: split-MF-runtime-version (`host 0.6.x` vs
  `island-transitive 2.9.2`) — both sides now resolve
  `runtime@2.9.2`.
- **E**: `type: 'module'` on the host's
  `init({ remotes })` element — routes through
  `loadEsmEntry(...)` (dynamic `import()`) instead of
  `loadEntryScript(...)`.
- **F**: `exposedModule` bare-name form on the host-side
  `loadRemote('${scope}/${exposedModule}')` compose site.
- **G**: layer-4 RUNTIME-001 surface —
  `TypeError: _jsx37 is not a function` on first render
  through a Module Federation boundary. Step 0
  (`cleanViteDepsCache` Gradle task) + Step 1
  (`noDiscovery + include` on the host's
  `vite.config.ts`) landed.
- **H** (this session, in progress): the layer-5
  RUNTIME-001 surface, surfaced as
  `SyntaxError: The requested module '...react-dom/client.js'
  does not provide an export named 'createRoot'` at
  module evaluation (before first render — host
  doesn't even mount).

## What's already known

- Console now shows
  `main.tsx:26 Uncaught SyntaxError: The requested module '/node_modules/.pnpm/react-dom@18.3.1_react@18.3.1/node_modules/react-dom/client.js?v=02742f13' does not provide an export named 'createRoot'`.
- `node_modules/.vite/deps/` contains `react-dom.js`
  (pre-bundle of `react-dom/index.js`) but no
  `react-dom_client.js`. `_metadata.json` lists
  `react-dom` (from `index.js`) but no entry for
  `react-dom/client`.
- The host's first-party source has NOT changed
  (Session G's `main.tsx` import on line 26 was
  correct the whole time):
  `import { createRoot } from 'react-dom/client';`.
- This is the *second* regression caused by
  Session G's `noDiscovery` choice. Layer-4 was
  the optimizer *crawling too far*; layer-5 is
  the optimizer *failing to crawl enough*.

## Root cause (this session's finding)

`react-dom@18.3.1`'s `client.js` is CJS:

```js
'use strict';
var m = require('react-dom');
if (process.env.NODE_ENV === 'production') {
  exports.createRoot = m.createRoot;
  exports.hydrateRoot = m.hydrateRoot;
} else {
  ...
  exports.createRoot = function (c, o) { ... };
}
```

No `export` statement — just `exports.createRoot = …`
(CJS module.exports shape). The browser's strict
ESM loader cannot synthesize a named binding from
CJS `exports.foo = …` assignments; it requires
real `export` statements in the served file.

Vite's `optimizeDeps` is the layer that CJS→ESM-
transpiles the file at pre-bundle time so
`createRoot` becomes a real named ESM export on
the resulting chunk. When the entry hits the
`optimized` map in `_metadata.json`, Vite serves
the pre-bundle chunk (e.g.,
`react-dom_client.js?v=…`) which transpiles the
source — the browser sees real `export { createRoot }`
and the import resolves.

Session G's `noDiscovery: true` (Step 1) disabled
Vite's automatic source-scan that would normally
have added `react-dom/client` to the optimizeDeps
list (because `main.tsx:26` does
`import { createRoot } from 'react-dom/client'`).
With `noDiscovery`, only the entries explicitly
listed in `include` get pre-bundled. Because
`react-dom/client` was missing from `include`,
Vite falls back to "non-optimized dependency"
mode: serves the raw source file at
`/node_modules/.pnpm/.../react-dom/client.js?v=<browserHash>`
with no ESM interop transformation. The browser
parses it as ESM, finds no `export` statements,
and the named binding fails at module-evaluation
time — *before* the first render call ever
happens.

## Fix (one-line)

Add `'react-dom/client'` to `optimizeDeps.include`
in `examples/pacific-atoll/atoll-react-ui/vite.config.ts`:

```ts
include: [
    'react',
    'react-dom',
    'react-dom/client',     // Session H — main.tsx:26 named-import target
    'react/jsx-runtime',
    'react/jsx-dev-runtime',
    'react-router-dom',
    '@module-federation/runtime',
],
```

The companion `'react-dom'` entry remains because
`client.js`'s body does `require('react-dom')` —
the inner `require` resolves through the pre-
bundle the `'react-dom'` entry produced. CJS→ESM
interop carries both packages through one
transpile pass.

Vite auto-detects the `optimizeDeps.include`
change on next dev-server start and regenerates
`node_modules/.vite/deps/` accordingly. If a stale
`_metadata.json` blocks re-detection, the
Session-G Step-0 helper is now available:
`./gradlew :examples:pacific-atoll:atoll-react-ui:cleanViteDepsCache`
(wipes `node_modules/.vite/deps/` clean).

Expected next-session start state:
`node_modules/.vite/deps/react-dom_client.js`
exists; `node_modules/.vite/deps/_metadata.json`
has a new `react-dom/client` entry under
`optimized` with `needsInterop: true` (because
the source is CJS).

## Recommended next steps

1. **Click-through verification** (user-side):
   with the dev server running and the updated
   `vite.config.ts` in place, hit
   http://127.0.0.1:5174/. Expect: SPA renders
   `Landing` route, no `createRoot` console
   error, `node_modules/.vite/deps/react-dom_client.js`
   exists. Once confirmed, flip Status to
   "Executed" and add a Q-23 entry to
   `dev-log/atoll/atoll-open-questions.md` §23
   closing the layer-5 surface.
2. **Future hardening** (deferred): the host's
   `include` list now mirrors `package.json`
   runtime deps + the CJS `react-dom/client`
   sub-path. Any future host dep with a CJS
   sub-path (e.g., `react-dom/server`,
   `react-dom/test-utils` if added later) must
   be co-listed. A follow-up could lift the
   canon into a structural check (a vitest pin
   that `grep`s `main.tsx` and `src/**/*.tsx`
   for sub-path imports and asserts each is
   in `include`). Defer to a follow-up unless
   regression surfaces.
3. **`noDiscovery` vs `exclude` revisit**
   (carry-over from Session D Step-3,
   refresh-trigger Session H layers-4+5): whether
   the host should switch to discovery-on + a
   narrow `exclude` list (the inverse shape).
   Session G's choice of `noDiscovery + include`
   was correct as a first pass but is a tight
   coupling: layer-4 was over-crawling, layer-5
   was under-crawling. The `exclude` shape is
   more forgiving (the optimizer still walks the
   host's `src/` graph; we just say which lazy
   island-lib chunks to skip). Defer to a
   follow-up.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-19 20:30 | Modified. Added `'react-dom/client'` to `optimizeDeps.include`. Updated the inline `optimizeDeps` comment block above the array to explain why this entry is needed (the source `react-dom@18.3.1/client.js` is CJS; `main.tsx:26`'s named-import site). Appended a Session-H paragraph to the file's header JSDoc (right after the Session-G paragraph) documenting the layer-5 RUNTIME-001 surface. Cross-references this dev-log file. |
| `dev-log/atoll/pacific-atoll-session-H-react-dom-client-esm.md` | 2026-10-19 20:30 | New. Session-of-record for the layer-5 RUNTIME-001 surface; chain Session C → D → E → F → G → H preserved (Sessions F, G, H are the most-recent debug iterations on the federation wiring). |
| `dev-log/atoll/README.md` | 2026-10-19 20:30 | Appended a one-line Session-H entry to the chronology linking to this dev-log file; cross-references Q-23 (TBD on user click-through verification). |

