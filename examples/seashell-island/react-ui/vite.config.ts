// vite.config.ts — Vite dev server + production build for the
// seashell-island example UI.
//
// Pre-Session-B: this example was a self-contained dev shell
// (the "see it now" path while the framework was being built
// up). Session B of
// `dev-log/atoll/atoll-pagination-federation-plan.md` adds
// the federation plumbing so pacific-atoll's host can mount
// seashell-island's `<HomePage />` inside its `<ShellFrame />`
// chrome. The example still works as a standalone dev shell
// at `/`; the federation manifest is now served from the same
// port at `/remoteEntry.js`.
//
// Session L (2026-10-19): federation plumbing removed. The
// atoll/island coupling mechanism now goes through
// `<IslandMount>`'s iframe (`pacific-atoll/atoll-react-ui/`
// `src/shell/IslandMount.tsx`); the seashell is consumed as a
// top-level SPA at `http://localhost:5173/`. With no
// federation runtime in the iframe's browser context, the
// `@module-federation/vite` plugin's source rewrite
// (`react/jsx-runtime` → `virtual:mf:…__loadShare__…`) was
// producing a malformed `_jsx37 is not a function` chunk
// on the seashell's pre-bundle. Dropping the plugin + the
// `federationShared` import closes the layer-5 RUNTIME-001
// surface on the seashell side. `core/react/atoll/src/
// federation-shared.ts` is replaced with the Session J
// deprecation stub. Cross-ref
// dev-log/atoll/pacific-atoll-session-L-federation-plugin-removal.md.
// The `ScaffoldIslandPlugin.groovy` template strings are out
// of L's scope; new-island scaffolding retemplating is a
// future session.
//
// Modeled on the `ScaffoldIslandPlugin`'s canonical
// `vite.config.ts` template (see
// `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy`).
//
// Key choices:
//   - `server.port: 5173` (matches the docs and saves the
//     developer one mental step; the same port serves the
//     standalone UI at `/`).
//   - `server.host: '127.0.0.1'` (binds to localhost only;
//     no LAN exposure by default).
//   - `server.cors: true` (the dev server's own CORS for
//     any cross-origin requests the dev tooling makes).
//   - `server.proxy['/api']: 'http://localhost:8080'` — the
//     generated SDK's `/api/hello` fetch resolves to the
//     running BFF without cross-origin CORS gymnastics in the
//     browser. The BFF has a defensive CORS config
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
    plugins: [
        react(),
    ],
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
