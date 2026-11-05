// vitest.config.ts — Vitest config for seashell-island SPA
// tests. The `root = configDir` pin mirrors
// `core/react/authentication/google/vitest.config.ts`'s
// rationale: without it, the `link:` deps on sibling
// frameworks (`:core:react:authentication:google`,
// `:core:react:authentication`, etc.) would pull vitest's
// config resolution toward those libs and the `setupFiles`
// paths would resolve against the wrong directory. Pinning
// keeps the resolution local to this SPA.
//
// jsdom is required because the post-mount tests
// (e.g. `<SignInShell>`) mount React components and may
// stub `window.postMessage`; the purely-functional tests
// (e.g. `isStandalone` config) would run under Node, but
// using one environment keeps the config simple.
//
// `resolve.dedupe: ['react', 'react-dom']` is required
// because the `link:`-resolved framework libs
// (`:core:react:authentication`, `:core:react:atoll`, …)
// each carry their own pinned `react` / `react-dom` in
// their `node_modules` trees (pnpm's `link:` isolation).
// Without dedupe, Vite/Vitest would resolve `react` to
// the consumer's copy and `react-dom` to (one of) the
// framework libs' copies, producing the
// "Cannot read properties of null (reading 'useState')"
// error inside `useBearerToken` — React's `useState` is
// `null` when called within a renderer registered against
// a different React copy than the one the hook was
// resolved against. Session E / Phase 2 in pac-atoll
// landed this exact block; pac-atoll's vitest config is
// the canonical reference for seashell's.

import { defineConfig } from 'vitest/config';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const configDir = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig({
    root: configDir,
    resolve: {
        dedupe: ['react', 'react-dom'],
    },
    test: {
        environment: 'jsdom',
        globals: true,
        setupFiles: [path.resolve(configDir, 'src/test/setup.ts')],
    },
});