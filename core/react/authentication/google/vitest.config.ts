// vitest.config.ts — Vitest config for
// `core/react/authentication/google`.
//
// `root` is pinned to the config file's directory rather
// than vitest's auto-detected root. Without this, the
// `link:` dep on the parent aggregator pulls vitest into
// resolving the parent's workspace and configures setup-
// file paths against the parent (we observed
// "/core/react/authentication/src/test/setup.ts" being
// resolved instead of this lib's own). Pinning
// `root = configDir` keeps the resolution local.
//
// jsdom is required for the SPI-compliance tests
// (mounting test-bench React components); the pure
// `google-jwt` tests would run under Node, but using one
// environment keeps the config simple.
//
// `resolve.dedupe: ['react', 'react-dom']` makes the
// `link:`-resolved parent lib's React copy resolve to this
// lib's own copy. Without dedupe, mounting tests render
// this lib's components against one React copy and the
// parent lib's `<AuthProvider>` against another — React's
// `useState` is `null` because the inner-hook-call site's
// React is not the renderer-registered one, surfacing as
// "Cannot read properties of null (reading 'useState')" at
// the first `<AuthProvider>` boundary inside the tree.
// The 9 SPI-compliance cases here mock
// `@react-oauth/google` (so `<GoogleAuthProvider>` never
// renders Reaction against the wrong copy), which is why
// dedupe was not previously diagnosed here. The 2 new
// structural-mount cases added in
// `atoll-integration-step3-googleoauth-context-order-fix.md`
// unmock the SDK, so they fail without this dedupe and
// pass with it.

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
