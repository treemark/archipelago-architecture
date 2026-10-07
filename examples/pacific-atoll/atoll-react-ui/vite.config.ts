// vite.config.ts — Vite dev server + production build for
// pacific-atoll's master SPA.
//
// Session 1 is the skeleton; federation chrome and the
// Module Federation host wiring land in Sessions 5/6 (see
// dev-log/atoll/pacific-atoll-example.md §"What the act-mode
// work looks like"). The config is the no-federation
// baseline, modeled on
// examples/seashell-island/react-ui/vite.config.ts:
//
//   - server.port: 5173 (Vite default).
//   - server.proxy['/api']: 'http://localhost:8080' — the
//     BFF. The shell's future chrome endpoints (the
//     placeholder MeController, the
//     /api/shell/remotes endpoint) resolve via this proxy
//     in dev. In dev, the Vite origin and the BFF origin
//     are different; the proxy makes the SDK's
//     `fetch('/api/...')` calls same-origin from the
//     browser's perspective.

import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
    plugins: [react()],
    server: {
        port: 5173,
        host: '127.0.0.1',
        cors: true,
        proxy: {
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