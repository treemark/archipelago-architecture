# Session G Act 2 — Seashell SPA authentication wiring (mirror of Session E + (b2) standalone fallback)

> **Plan supersession on 2026-11-05.** The narrative
> below describes the (b2) baked-const design that was
> drafted before Session I redirected the auth-config
> surface onto the framework lib
> (`getGoogleAuthConfig` from
> `core/react/authentication/google`, served at
> `GET /api/auth/google/config`). The (b2) baked-
> const `src/auth/clientId.ts` file that point 4 below
> references was **never created**. Phase 1 below
> (build/test infra, link-deps on
> `:core:react:authentication[+:google]`, vitest
> plumbing + `pnpmTest`) is preserved as load-bearing
> for the post-Session-I wiring. Resumption in the
> next session reads
> [`atoll-integration-session-I-google-auth-config-refactor.md`](atoll-integration-session-I-google-auth-config-refactor.md)
> for the actual architecture before continuing
> Phase 3 (seashell SPA's `main.tsx` adoption of the
> lib wrapper).

## Summary

Session G's SPA-side half. The BFF mirror (`…-g-act1-…`)
landed green on 2026-11-05; this Act wires the SPA side of
seashell-island's authentication so G.3's live cross-iframe
round-trip has its receiver + standalone fallback in place.

Architectural mirrors + decisions:

1. **Mirror Session E** — pac-atoll SPA `package.json` link
   deps on `:core:react:authentication` and
   `:core:react:authentication:google`; same
   `vitest.config.ts` + `resolve.dedupe` discipline; same
   `pnpmTest` + `test` alias wiring in `build.gradle`. No
   direct `@react-oauth/google` import — single chokepoint
   preserved (consumer-isolation principle,
   `fundamentals.md` line 91–122; provider-isolation
   principle).
2. **(b2) standalone fallback** — per the master plan's
   `dev-log/authentication/authentication-atoll-integration-plan.md`
   §G → §"Standalone fallback": when seashell mounts outside
   pac-atoll's iframe (`window.parent === window.self`), the
   SPA presents a per-consumer `<SignInShell>` chrome that
   wraps `<Slot>` + `<GoogleSignInButton>` +
   `<MePanel>`. Successful sign-in clears the hash back to
   `''`; failed sign-in stays on `'signin'`. Extends the
   existing `useHashRoute` segment list with `'signin'` —
   no `:core:react:routing` import, no `react-router-dom`
   swap.
3. **`@BearerMessageReceiver` mount** — the island-side
   half of the Bearer-across-iframe protocol (Session F).
   Pinned allow-list `['https://dev.archipelago-architecture.com:8443']`
   per Step 6-C (single apex host; loopback-only dev mode
   is documented as OAuth-impractical in Step 6).
4. **Typed wrapper adoption** — `getGoogleAuthConfig()`
   from `core/react/authentication/google` (Session I's
   hand-rolled typed wrapper for `GET
   /api/auth/google/config`). The wrapper is the
   canonical TS contract; seashell's standalone-mode
   `main.tsx` calls it on the same boot sequence as
   pac-atoll's (registered during Phase 3 of this Act).
   BFF-as-source-of-truth per the master-plan rewrite
   of (b2): the literal `clientId` is in `application.yml`
   only; nothing in TypeScript carries it. No (b2) baked-
   const file was ever created; point 4 was rewritten
   2026-11-05 to reflect that decision.

### Phase 0 lifted

No diagnostic logging needed: G.1 verified the BFF-side
filter + entry-point and the OpenAPI tag are green, so the
SPA-side bearer-into-cache + standalone-OAuth pair is the
sole remaining unknown. Phase 0's purpose is logging
unsupported-shaped incoming messages; the framework's
`<BearerMessageReceiver>` already does strict-validation
and writes through `setBearer`.

## Recommended next steps

- **Act G.3** — Live cross-iframe round-trip + doc sweep:
  start pac-atoll + seashell + dev-proxy; sign in at
  pac-atoll; verify `<BearerForwarder>` posts the Bearer;
  verify seashell's `<BearerMessageReceiver>` writes
  through `setBearer`; verify seashell `GET /api/auth/me`
  returns 200 with seashell-BFF-validated identity. README
  sweep closes master-plan OQ #5. (Out of scope for this
  Act.)
- **Session H** — JWKS-offline-laptop dev-experience docs;
  OAuth consent-screen + production `client-id` setup
  checklist; pin-doc the standalone-vs-iframe rule.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` | 2026-11-05 13:00 | New: this file. Created before Phase 1's first write per AGENTS.md §5. |
| `examples/seashell-island/react-ui/package.json` | 2026-11-05 13:01 | Phase 1: add `link:` deps on `:core:react:authentication` + `:core:react:authentication:google` (transitive `@react-oauth/google` via the `:google` sibling — single chokepoint preserved per consumer-isolation principle). Add to scripts: `test: "vitest run"` + `test:watch: "vitest"`. devDependencies gain `@testing-library/{jest-dom,react}`, `jsdom`, `vitest`; mirrors atoll-react-ui's versions. |
| `examples/seashell-island/react-ui/vitest.config.ts` | 2026-11-05 13:01 | New: Phase 1. Mirror of `examples/pacific-atoll/atoll-react-ui/vitest.config.ts`. `root = configDir` pin (defeats `link:`-resolution drift); `resolve.dedupe: ['react', 'react-dom']` (REQUIRED per atoll's documented pre-flight — without dedupe the framework auth hooks' `useState` resolves to `null`); `environment: 'jsdom'`; `globals: true`; `setupFiles: [path.resolve(configDir, 'src/test/setup.ts')]`. |
| `examples/seashell-island/react-ui/src/test/setup.ts` | 2026-11-05 13:01 | New: Phase 1. Vitest setup. Single line `import '@testing-library/jest-dom/vitest';` so the `/vitest` subpath registers matchers against Vitest's `expect` (not Jest's). Same canonical block as atoll-react-ui's. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-11-05 13:01 | Phase 1: append `pnpmExecProvider` + `pnpmTest` + `test` alias tasks (the canonical consumer pattern atoll-react-ui uses per Session E). Allows `./gradlew :examples:seashell-island:react-ui:test` to gate the Vitest suite. `tsClient` generated types under `src/api/generated/` are captured by the existing `inputs.dir('src')` block.