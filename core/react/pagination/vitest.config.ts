// vitest.config.ts — Vitest config for `core/react/pagination`.
//
// First test framework introduced in any `core/react/*` module
// (no prior test framework exists in `core/react/` or
// `core/react/form/`). Rationale for picking Vitest over Jest:
//   * pnpm-native (Jest needs extra config to play with pnpm).
//   * First-class TypeScript + ESM support (matches this
//     module's `tsconfig.json`).
//   * jsdom is a single dep (no `jest-environment-jsdom`
//     compatibility dance).
//
// jsdom is required for the `<PaginatedTable>` component test
// (which mounts a real MUI `<DataGrid>`). The pure-adapter tests
// would run under Node, but using one environment keeps the
// config simple.

import { defineConfig } from 'vitest/config';

export default defineConfig({
    test: {
        environment: 'jsdom',
        globals: true,
        setupFiles: ['./src/test/setup.ts'],
    },
});
