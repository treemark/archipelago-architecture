// src/api/client.ts — singleton openapi-fetch client for the
// generated `<Tag>Service` classes in
// `src/api/generated/default/services/<tag>.gen.ts`. HAND-
// MAINTAINED — the generator does not touch it (per the
// Session 3b++ doc pattern). One client per app, the entry
// point for env-var overrides, Storybook fixtures, and
// test doubles.
//
// `baseUrl` resolution:
//   1. `VITE_BFF_URL` — override when the SPA ships on a different
//      origin from the BFF.
//   2. `API_BASE` (`/seashell`, from Vite `base`) — the BFF's
//      production mount (`server.servlet.context-path`). Same in
//      standalone and iframe modes; nginx forwards unrewritten.

import createClient, { type Middleware } from 'openapi-fetch';
import type { paths } from './generated/default/default';
import { getBearer } from 'archipelago-architecture-core-react-authentication';
import { API_BASE } from './apiBase';

/**
 * Bearer-injection middleware — the documented seam
 * explicitly named in
 * `core/react/authentication/README.md` §"Purpose"
 * (line 18-21) and the on-file header comment block.
 *
 * Reads `getBearer()` on every request because the SPA
 * may boot with `null` (pre-sign-in standalone, or
 * iframe before the atoll's postMessage lands) and gain
 * a Bearer later (after the atoll's `<BearerForwarder>`
 * posts via the iframe protocol in
 * `documentation/architecture/auth-bearer-across-iframe.md`).
 * The cache is idempotent on equal values
 * (`AuthContext.setBearer` swallows no-op writes).
 *
 * Returns the original `Request` unchanged when signed
 * out so the BFF's `permitAll` cold-start paths (e.g.
 * `GET /api/auth/google/config`, read by `main.tsx`'s
 * `getGoogleAuthConfig()` boot call) still flow
 * through. Protected paths return 401 with the
 * framework's uniform envelope per
 * `core/spring/authentication/security/AuthenticationEntryPoint`
 * and `SeashellSecurityConfig.requestMatchers(...).
 * anyRequest().authenticated()`.
 *
 * openapi-fetch v0.13.8 has no constructor `middleware`
 * option (verified in `node_modules/.pnpm/openapi-fetch@
 * 0.13.8/.../dist/index.js:47` — `createClient`'s
 * destructure pattern does not read one); the only
 * seam is post-construction `client.use(...)` below.
 */
const bearerInjectionMiddleware: Middleware = {
    async onRequest({ request }) {
        const token = getBearer();
        if (token === null) {
            return request;
        }
        const headers = new Headers(request.headers);
        // RFC 6750 §2.1 BEARER scheme, case-sensitive on
        // the header name. Mirrors
        // `AuthenticationFilter.BEARER_PREFIX` on the
        // BFF side, so the seam round-trips literal-for-
        // literal.
        headers.set('Authorization', `Bearer ${token}`);
        return new Request(request, { headers });
    },
};

export const client = createClient<paths>({
    baseUrl:
        import.meta.env.VITE_BFF_URL
        ?? API_BASE,
});

client.use(bearerInjectionMiddleware);
