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
// Modeled on the `ScaffoldIslandPlugin`'s canonical
// `vite.config.ts` template (see
// `build-plugin/src/main/groovy/com/archipelago/plugins/island/ScaffoldIslandPlugin.groovy`).
//
// Key choices:
//   - `server.port: 5173` (matches the docs and saves the
//     developer one mental step; same port serves both the
//     standalone UI at `/` and the federation manifest at
//     `/remoteEntry.js`).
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
//
// Federation choices (Session B):
//   - **Provider scope is `seashell`.** The host's
//     `RemoteRegistry` uses the consumer-facing name
//     `seashellIsland` and points at this scope via
//     `loadRemote('seashell/HomePage')`. Provider scope and
//     consumer name are kept distinct so pacific-atoll can
//     rename its consumer alias without renaming the
//     example's federation namespace.
//   - **`filename: 'remoteEntry.js'`** — the federation
//     manifest path. The host's `RemoteRegistry` URL field
//     points at `${origin}/remoteEntry.js`. Pacific-atoll's
//     dev `remotes.json` will use
//     `http://localhost:5173/remoteEntry.js`.
//   - **`exposes: { './HomePage': ... }`** — one exposed
//     module today. Adding `./PaginationTableDemo` etc. is a
//     deliberate follow-up (see
//     `dev-log/atoll/atoll-pagination-federation-plan.md` §
//     "Planned changes").
//   - **`shared: federationShared`** — the canonical map
//     from `core/react/atoll/src/federation-shared.ts`. MUST
//     match pacific-atoll's host `init({ shared })` exactly.
//     The lib is imported via the `link:` package alias
//     declared in this module's `package.json`; the import
//     resolves at Vite config-evaluation time (Node, not the
//     browser) to the lib's source directory.

import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';
import { federationShared } from 'archipelago-architecture-core-react-atoll/federation-shared';

export default defineConfig({
    plugins: [
        react(),
        federation({
            name: 'seashell',
            filename: 'remoteEntry.js',
            exposes: {
                './HomePage': './src/HomePage.tsx',
            },
            shared: federationShared,
        }),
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
