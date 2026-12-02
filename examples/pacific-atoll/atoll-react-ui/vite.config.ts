// vite.config.ts — Vite dev server + production build for
// pacific-atoll's master SPA.
//
// Session 1 is the skeleton; Session 3 wires the routing
// chrome (consumed from `core/react/routing/`) and the
// federation chrome (consumed from `core/react/atoll/`).
// The canonical `federationShared` map lives in
// `core/react/atoll/src/federation-shared.ts` (Q15
// close-out). Seashell-island keeps its `vite.config.ts`
// federation plugin in K.1 (it's an ESM remote producer;
// the host is an iframe consumer); Session L audits and
// removes it after grep-verifying zero importers.
// `federation-shared.ts` is retained in K.1 (still the
// canonical map for the island side). The
// `IslandMount.tsx` chrome reads `<iframe
// src={baseUrl}>` only; no runtime dep on the module-
//
//   - server.port: 5174 (one off seashell-island's 5173,
//     avoids port clash when both are running — seashell-
//     island's federation manifest and the atoll host's
//     Vite dev server share a single network namespace;
//     running them on the same port would either fail
//     with EADDRINUSE or, worse, silently re-route
//     pacific-atoll's SPA to seashell-island's app).
//   - server.allowedHosts: ['dev.archipelago-architecture.com']
//     — Step 6-C. Step 6's nginx
//     (`examples/pacific-atoll/dev-proxy/`) forwards
//     `Host: dev.archipelago-architecture.com` to this
//     Vite on `:5174`. With `server.host: '127.0.0.1'`
//     set explicitly Vite engages its host-allow-list
//     and only loopback names pass by default; the
//     real-subdomain `Host` header triggers the
//     "Blocked request. This host … is not allowed."
//     page without this entry. Seashell gets the same
//     edit in its `vite.config.ts`. Loopback access
//     (`http://127.0.0.1:5174/`) is unaffected —
//     loopback names are always allowed. See
//     `dev-log/authentication/atoll-integration-step6-dev-hostname-via-nginx-and-hosts-file.md`
//     §"Step 6-C".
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
// explicit `include` list (see config body).
// Cross-ref dev-log/atoll/pacific-atoll-session-G-mui-data-grid-jsx-runtime.md.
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
        // Step 6-C. See header for rationale. nginx
        // fronts `Host: dev.archipelago-architecture.com`
        // → this Vite on :5174; loopback-only default
        // would block.
        allowedHosts: ['dev.archipelago-architecture.com'],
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
    // One copy of React + react-router across the app and the
    // symlinked core/react/atoll lib; otherwise the Router context
    // is duplicated and <AtollIslandsRouter> throws (blank page).
    resolve: {
        dedupe: [
            'react',
            'react-dom',
            'react-router-dom',
        ],
    },
    build: {
        target: 'es2022',
        // Static bundle served by dev-proxy nginx (bind-mounted).
        // `./gradlew assemble` → pnpmBuild → `pnpm run build`.
        outDir: 'dist-spa',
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
    // Session K.1 (2026-10-19) drops the prior federation-
    // runtime entry: no federation-chunk reaches the
    // host's optimizer path any more. The iframe-mount
    // chrome is the new coupling seam.
    optimizeDeps: {
        noDiscovery: true,
        include: [
            'react',
            'react-dom',
            'react-dom/client',
            'react/jsx-runtime',
            'react/jsx-dev-runtime',
            'react-router-dom',
        ],
    },
});