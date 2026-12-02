// src/test/setup.ts — Vitest setup file for seashell-island
// SPA tests. Imports `@testing-library/jest-dom/vitest` so
// the `.toBeInTheDocument()`-style matchers extend Vitest's
// `expect`. Loading via the `/vitest` subpath ensures the
// matchers register against Vitest's expect (rather than
// against Jest's, which is the root `/` import). Mirrors
// `examples/pacific-atoll/atoll-react-ui/src/test/setup.ts`
// and `core/react/authentication/src/test/setup.ts`.

import '@testing-library/jest-dom/vitest';