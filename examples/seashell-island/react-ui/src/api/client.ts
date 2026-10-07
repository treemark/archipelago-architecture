// src/api/client.ts — the singleton openapi-fetch client used
// by the generated `<Tag>Service` class instances in
// `src/api/generated/default/services/<tag>.gen.ts`.
//
// This file is HAND-MAINTAINED. The generator does not touch
// it. The motivation is to keep the base URL out of generated
// code: a single client instance is the entry point for env-var
// overrides, Storybook fixtures, and test doubles.
//
// In production builds, `import.meta.env.VITE_BFF_URL` is
// expected to be set at build time (Vite inlines it). In
// dev (`pnpm run dev`), the fallback `http://localhost:8080`
// matches the Vite proxy target in `vite.config.ts`, so the
// browser-side SDK calls resolve to the running BFF
// without cross-origin CORS gymnastics.
//
// The Vite proxy is the primary path; this client's base URL
// is the fallback for the case where the proxy is disabled or
// the UI is deployed on a different origin from the BFF.
import createClient from 'openapi-fetch';
import type { paths } from './generated/default/default';

export const client = createClient<paths>({
    baseUrl: import.meta.env.VITE_BFF_URL ?? 'http://localhost:8080',
});
