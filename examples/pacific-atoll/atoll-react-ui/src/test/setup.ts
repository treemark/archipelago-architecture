// src/test/setup.ts — Vitest setup file for pacific-atoll SPA
// tests. Imports `@testing-library/jest-dom/vitest` so the
// `.toBeInTheDocument()`-style matchers extend Vitest's
// `expect`. Loading via the `/vitest` subpath ensures the
// matchers register against Vitest's expect (rather than
// against Jest's, which is the root `/` import). Mirrors
// the `:core:react:authentication` test setup at
// `core/react/authentication/src/test/setup.ts`.

import '@testing-library/jest-dom/vitest';
