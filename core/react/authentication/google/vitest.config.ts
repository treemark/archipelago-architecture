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

import { defineConfig } from 'vitest/config';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const configDir = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig({
    root: configDir,
    test: {
        environment: 'jsdom',
        globals: true,
        setupFiles: [path.resolve(configDir, 'src/test/setup.ts')],
    },
});
