// vite.config.ts — Vite dev server + production build for
// pacific-atoll's master SPA.
//
// Session 1 is the skeleton; Session 3 wires the routing
// chrome (consumed from `core/react/routing/`) and the
// federation chrome (consumed from `core/react/atoll/`).
// The canonical `federationShared` map lives in
// `core/react/atoll/src/federation-shared.ts` (Q15
// close-out). The SPA's `RemoteRegistry` populator is
// the BFF's `GET /api/atoll/remotes` endpoint, fetched
// at runtime by `src/shell/islands.ts` (Session C,
// 2026-10-07). The earlier dev `remotes.json` source is
// removed in the same pass — the Vite `/api` proxy makes
// a single BFF source serve both dev and production
// without env-switching. The future production SSM path
// (still pending) replaces the BFF's YAML binder behind
// the same URL.
//
// The host does NOT use `@module-federation/vite` — only
// islands use the Vite plugin (it declares the
// `exposes: { ... }` manifest). The host uses
// `@module-federation/runtime`'s `init`/`loadRemote` for
// the runtime resolver (see
// `src/shell/RemoteMount.tsx`). The host's `vite.config.ts`
// is intentionally just the React plugin; the federation
// plumbing is in the `RemoteMount` runtime. The
// `federationShared` map is consumed by **islands**' Vite-
// plugin `federation({ shared: federationShared })` calls
// (Session B for seashell-island, when it lands) — not by
// the host.
//
//   - server.port: 5174 (one off seashell-island's 5173,
//     avoids port clash when both are running — seashell-
//     island's federation manifest and the atoll host's
//     Vite dev server share a single network namespace;
//     running them on the same port would either fail
//     with EADDRINUSE or, worse, silently re-route
//     pacific-atoll's SPA to seashell-island's app).
//   - server.proxy['/api']: 'http://localhost:8090' —
//     the BFF. The pacific-atoll BFF is on 8090 (one off
//     seashell-island's 8080) per the same reason.
//     seashell-island's BFF stays on 8080 so the two
//     can run side-by-side. The atoll's `/api` proxy
//     points at 8090; the atoll-shell hosts islands
//     whose own `/api` proxies point at 8080 (each
//     island manages its own BFF endpoint).
//
// Session G (2026-10-19, layer-4 RUNTIME-001 surface).
// The host's pre-bundle is bounded to its first-party
// deps via `optimizeDeps.noDiscovery: true` and an
// explicit `include` list (see config body). The
// federation runtime's dynamic `import(remoteEntry.js)`
// is cross-origin so it is never crawled by the host's
// optimizer — no orphan `_jsx37` slot binding on the
// host's chunk graph (the layer-4 symptom surfaced as
// `TypeError: _jsx37 is not a function` on first
// federation render after a pnpm-lock rotation).
// Island library choices remain opaque to the atoll;
// new islands with new chunk-reachable libs require
// no atoll-side change. Cross-ref
// dev-log/atoll/pacific-atoll-session-G-mui-data-grid-jsx-runtime.md.
//
// Session H (2026-10-19, layer-5 RUNTIME-001 surface).
// Session G's `noDiscovery + include` shape closed
// layer-4 but inadvertently left `react-dom/client`
// bypassing the pre-bundle: it was missing from
// `include`, so the optimizer served the raw
// `react-dom@18.3.1/client.js` (a CJS file with
// `exports.createRoot = …` and no real ESM `export`
// statement) under a `?v=<browserHash>` pin, and
// `main.tsx:26`'s `import { createRoot } from
// 'react-dom/client'` produced
// `SyntaxError: The requested module '...react-dom/client.js'
// does not provide an export named 'createRoot'`. Fix: add
// `'react-dom/client'` to `include` (the canonical Vite
// convention is single-package-include + per-entry CJS
// include under `noDiscovery`); see the inline
// `optimizeDeps` comment for the rationale. Cross-ref
// dev-log/atoll/pacific-atoll-session-H-react-dom-client-esm.md.

import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
    plugins: [react()],
    server: {
        port: 5174,
        host: '127.0.0.1',
        cors: true,
        proxy: {
            '/api': {
                target: 'http://localhost:8090',
                changeOrigin: true,
            },
        },
    },
    preview: {
        port: 4173,
        host: '127.0.0.1',
    },
    build: {
        target: 'es2022',
    },
    // Pre-bundle is bounded to the host's first-party
    // deps (see header Session-G paragraph for the
    // root-cause rationale). `noDiscovery` blocks the
    // optimizer's transitive crawl — the reach-creep
    // that pulled seashell-island's MUI chunk graph onto
    // the host's `_metadata.json` and produced the
    // orphan `_jsx37` slot binding. The `include` list
    // mirrors the host's package.json runtime deps
    // verbatim. Session H adds `react-dom/client`:
    // `react-dom@18.3.1`'s `client.js` is CJS, so
    // `main.tsx:26`'s named `createRoot` import only
    // resolves once Vite's pre-bundle has CJS→ESM-
    // transpiled the entry — the raw source file
    // exposes only `exports.createRoot = …` (CJS
    // shape), not a real ESM `export` statement, and
    // the browser's strict ESM loader rejects it. The
    // companion `'react-dom'` entry remains because
    // `client.js`'s body does `require('react-dom')`.
    // Federation dynamic imports
    // (`import('http://localhost:5173/remoteEntry.js')`)
    // are cross-origin and excluded by construction.
    optimizeDeps: {
        noDiscovery: true,
        include: [
            'react',
            'react-dom',
            'react-dom/client',
            'react/jsx-runtime',
            'react/jsx-dev-runtime',
            'react-router-dom',
            '@module-federation/runtime',
        ],
    },
});