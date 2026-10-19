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
});