// vitest.config.ts — Vitest config for `core/react/authentication`.
// jsdom is required for `<Slot>` and `<AuthProvider>` component
// tests. The cache tests are pure and would run under Node, but
// using one environment keeps the config simple (matches
// `core/react/pagination/vitest.config.ts`).

import { defineConfig } from 'vitest/config';

export default defineConfig({
    test: {
        environment: 'jsdom',
        globals: true,
        setupFiles: ['./src/test/setup.ts'],
    },
});
