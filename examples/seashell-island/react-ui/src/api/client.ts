// src/api/client.ts — singleton openapi-fetch client for the
// generated `<Tag>Service` classes in
// `src/api/generated/default/services/<tag>.gen.ts`. HAND-
// MAINTAINED — the generator does not touch it (per the
// Session 3b++ doc pattern). One client per app, the entry
// point for env-var overrides, Storybook fixtures, and
// test doubles.
//
// `baseUrl` resolution order (Session G Act 3 regression
// pickup on top of the Session G Act 2 wiring — pinned on
// 2026-11-05):
//
//   1. `import.meta.env.VITE_BFF_URL` — production
//      override. Set in `.env.production` (or a build-time
//      var) when the SPA ships on a different origin from
//      the BFF. Defined-empty is treated as "no override"
//      because `??` only collapses null/undefined.
//
//   2. Standalone dev (`pnpm run dev` from this dir) →
//      `''. The SDK's path `/api/hello` lands on
//      `${origin}/api/hello`, which `vite.config.ts`'s
//      `/api → :8080` proxy routes to the seashell BFF.
//      Same-origin from the browser, no CORS dance.
//      Standalone access at `http://localhost:5173/seashell/`
//      is identical: Vite's `proxy['/api']` fires on
//      `/api` regardless of incoming prefix.
//
//   3. Iframe-mounted under pac-atoll's nginx dev-proxy
//      (`https://dev.archipelago-architecture.com:8443/
//      seashell/`) → '/seashell'. The SDK's path
//      concatenates to `/seashell/api/hello`, which the
//      apex's `location /seashell/api/` block forwards
//      to the seashell BFF on :8080. Same-origin from the
//      iframe document, no CORS dance.
//
// Why NOT `'http://localhost:8080'` (the pre-Act-3
// fallback): the SPA's iframe-mount document origin is
// …:8443, not localhost; an absolute localhost URL
// becomes cross-origin → CORS preflight → BFF serves no
// `Access-Control-Allow-Origin` → fetch fails with
// `net::ERR_FAILED 401`. Both the Vite dev-proxy and
// nginx dev-proxy are bypassed entirely, hence the
// regression.
//
// Bearer-injection middleware (Session G Act 3
// follow-up, 2026-11-05): openapi-fetch v0.13.8 offers
// no constructor `middleware` option — verified in
// `node_modules/.pnpm/openapi-fetch@0.13.8/.../dist/
// index.js:47` (`createClient`'s destructure pattern
// does not read one). The only seam in this version is
// the post-construction `client.use(...)` registration
// at the bottom of this file. The middleware reads
// `getBearer()` (the framework's SDK-agnostic module-
// level Bearer cache from
// `core/react/authentication/src/AuthContext.ts`) on
// every request and writes
// `Authorization: Bearer <token>` when the cache is
// non-`null`. Reads happen per-request rather than at
// module-load because the cache starts at `null` and
// gains its first value when seashell's
// `<BearerMessageReceiver>` accepts the atoll's
// `<BearerForwarder>` postMessage (after React mount,
// which is after module-load). Cold-boot requests with
// no Bearer go through unchanged so the BFF's
// `permitAll` paths (`GET /api/auth/google/config` read
// by `main.tsx`'s `getGoogleAuthConfig()` boot call)
// keep working. The BFF-side wire protocol
// (`core/spring/authentication/README.md` §"Architecture
// overview" + the framework's `AuthenticationFilter`)
// reads the same header name; cookies / sessions are
// out of scope per
// `core/spring/authentication/README.md` §"Not session-
// cookie-based". Cross-ref
// `documentation/architecture/auth-bearer-across-iframe.md`.

import createClient, { type Middleware } from 'openapi-fetch';
import type { paths } from './generated/default/default';
import { getBearer } from 'archipelago-architecture-core-react-authentication';
import { isStandalone } from '../auth/useStandaloneDetector';

/**
 * Iframe-mount context path (Step 6-B). Single source of
 * truth here and in `main.tsx`'s apex-origin comment —
 * both pins must agree.
 */
const IFRAME_CONTEXT_PATH = '/seashell';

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
        ?? (isStandalone() ? '' : IFRAME_CONTEXT_PATH),
});

client.use(bearerInjectionMiddleware);
