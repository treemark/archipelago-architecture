// vite.config.ts — Vite dev server + production build for the
// pagination example UI.
//
// Modeled on the `ScaffoldIslandPlugin`'s canonical
// `vite.config.ts` template (see
// `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy`),
// minus the Module Federation bits. This testbed isn't an
// MF remote — it's a small dev shell that mounts
// `<HelloPanel />` from `src/HelloPanel.tsx` and consumes
// the generated SDK under `src/api/generated/`.
//
// Key choices:
//   - `server.port: 5173` (Vite's default; matches the docs
//     and saves the developer one mental step).
//   - `server.host: '127.0.0.1'` (binds to localhost only;
//     no LAN exposure by default).
//   - `server.cors: true` (the dev server's own CORS for
//     any cross-origin requests the dev tooling makes).
//   - `server.proxy['/api']: 'http://localhost:8080'` — the
//     generated SDK's `/api/hello` fetch resolves to the
//     running BFF without cross-origin CORS gymnastics in
//     the browser. The BFF has a defensive CORS config
//     (`WebConfig.addCorsMappings`) for the case where the
//     proxy is disabled or a deployed UI is on a different
//     origin from the BFF.
//   - `preview.port: 4173` (Vite's default for `vite preview`,
//     which serves the `vite build` output). Keeps the dev
//     and preview flows on the standard Vite ports.
//   - `build.target: 'es2022'` matches the `tsconfig.json`'s
//     `target: 'ES2022'` so the Vite build doesn't down-level
//     to ES5.

import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
    plugins: [react()],
    server: {
        port: 5173,
        host: '127.0.0.1',
        cors: true,
        proxy: {
            // The generated SDK's `hello()` calls
            // `GET /api/hello` with a relative URL. The
            // Vite dev server resolves `/api/**` to the
            // running BFF on 8080, so the browser sees
            // a same-origin request and doesn't need CORS.
            // Change the BFF URL here if you start it on
            // a different port (e.g. via
            // `./gradlew :examples:seashell-island:spring-service:bootRun --args='--server.port=9090'`).
            '/api': {
                target: 'http://localhost:8080',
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
