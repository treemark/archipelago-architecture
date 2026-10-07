# Pagination example as MF remote — Session B plan

## Summary

Session B of the atoll-fundamentals work. Goal: the pagination
example (`examples/pagination/react-ui/`) becomes a Module
Federation **remote** that the atoll host (Session A) can mount
inside its `<ShellFrame />` chrome. Once this lands, the example
stops being only a self-contained dev shell and gains a second
deployment shape: as a federated module consumed by the atoll
shell.

The session is example-side only. The atoll host does not change;
if Session A hasn't landed yet, this session's verify step shows
the example's `remoteEntry.js` being served correctly, and the
end-to-end mount is deferred to whichever session runs both
dev servers.

## Scope

Files and modules this session touches:

- `examples/pagination/react-ui/package.json` — add
  `@module-federation/vite` and
  `@module-federation/enhanced` (for typed contracts).
- `examples/pagination/react-ui/vite.config.ts` — declare
  `federation({ name, filename: 'remoteEntry.js', exposes,
  shared })`. Reuse the example's existing dev port `:5173`;
  the federation manifest is served from the same port
  (`/remoteEntry.js`).
- `examples/pagination/react-ui/src/module-entry.ts` —
  **new file**. Re-exports the public surface the host cares
  about.
- `examples/pagination/react-ui/src/index.ts` — small addition:
  re-export `./module-entry` so the package's main entry
  exposes both the React panel components and the federation
  entry.
- `examples/pagination/README.md` — short section on the new
  federation shape: "This example can also be consumed as an
  MF remote by an atoll host. Run `pnpm run dev` from this
  directory; the federation manifest is served at
  `/remoteEntry.js`."

The example's BFF (`spring-service`) is **not** touched. Its
existing CORS config already permits the atoll origin in dev
(`allowedOriginPatterns("*")` in `WebConfig`); the production
scoping of the CORS allow-list is a separate session.

## Markdown reviewed (AGENTS.md §3 plan field, mandatory)

- `dev-log/atoll/atoll-fundamentals-revisited.md` (full, in
  context this session).
- `dev-log/atoll/atoll-host-shell-mvp-plan.md` (full, in
  context this session).
- `examples/pagination/react-ui/vite.config.ts` (full, in
  context from prior session).
- `examples/pagination/react-ui/package.json` (full, in
  context from prior session).
- `examples/pagination/react-ui/src/main.tsx` (full, in
  context from prior session).
- `examples/pagination/react-ui/src/HomePage.tsx` (full, in
  context from prior session).
- `examples/pagination/react-ui/src/index.ts` (full, in
  context from prior session).
- `examples/pagination/react-ui/src/api/client.ts` (full, in
  context from prior session).
- `atoll/atoll-react-ui/vite.config.ts` (full, in context this
  session — Session A's `remotes` block references the URL
  this session pins).
- `dev-log/authentication/authentication-pagination-integration-plan.md`
  (partial, lines 1–470, in context from prior session — the
  Session C/D auth integration must continue to work after
  this session lands).
- `documentation/architecture/archipelago-frontend-architecture.md`
  (full, in context this session).

No file's content was truncated by the read tool during this
session.

## Constraints extracted

- **Operational independence.** The example does NOT publish to
  npm as part of this session. The federation manifest is a
  local dev convenience; production islands publish their own
  `remoteEntry.js` to a CDN via their own Pulumi stack. This
  session's `vite.config.ts` therefore exposes over the local
  dev port, not via a registry-resolved URL.
- **Federation-shared map is single-source.** The example's
  `vite.config.ts` MUST declare the same `shared` entries as
  the host's `federationShared` constant. Today that's just
  `react` + `react-dom` (both `singleton: true`). The example
  does NOT add `react-query`, MUI, `@emotion/*`, or any other
  dep to `shared` — those are example-only deps that ship with
  the example. If they need to be singletons in the future,
  that's a Session D-future addition to the canonical
  `federationShared`.
- **Hash router stays scoped.** The example's hand-rolled hash
  router continues to manage `window.location.hash` *inside*
  the federation boundary. The host's `BrowserRouter` owns
  the URL pathname. The two coexist because they manage
  disjoint URL spaces — see "Why the example keeps its hash
  router when hosted" below.
- **Auth integration is not regressed.** The example's auth
  integration (Session D of the original auth plan) injects
  Bearer tokens via an `openapi-fetch` middleware. When the
  example is consumed by atoll, the host's `AuthProvider`
  (a separate session) provides the same injection above the
  federation boundary. The example's local middleware stays
  intact; it falls back to "no token" when none is in the
  `AuthProvider` context (which is the case for the example's
  standalone dev mode).
- **One exposed module per federation boundary.** Session A
  declares `{ remoteName: 'paginationExample', exposedModule:
  './HomePage' }`. The example exposes `('./HomePage',
  './src/HomePage.tsx')` and nothing else at this session.
  Future sessions can add `('./MePanel', ...)`,
  `('./PaginationTableDemo', ...)` etc. as the host's
  `RouteRegistry` grows, but the rule is that every exposed
  module is a deliberate, named surface.
- **Dev port stays `:5173`.** The federation manifest is served
  from `/remoteEntry.js` on the same port. A developer who
  runs `pnpm run dev` from the example directory gets both
  the standalone UI on `/` AND the federation manifest on
  `/remoteEntry.js` from one process.

## Planned changes

### `examples/pagination/react-ui/package.json`

- Add to `devDependencies`:
  - `"@module-federation/vite": "^1.0.0"` (matches the atoll
    host's pinned version).
  - `"@module-federation/enhanced": "^0.6.0"` (matches the
    host; used for typed contracts if/when the example
    generates federation-aware types).
- No changes to `dependencies`. React, react-dom, MUI, and
  the rest stay as-is.
- No changes to `scripts`. The existing `dev`, `build`,
  `build-vite`, `preview` scripts continue to work.

### `examples/pagination/react-ui/vite.config.ts`

Add the federation plugin to the existing `plugins: [react()]`
chain. The full updated file:

```ts
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';

// MUST match the host's federationShared exactly.
// See dev-log/atoll/atoll-fundamentals-revisited.md "The
// federation contract". The host's atoll-react-ui/vite.config.ts
// is the canonical source; this file mirrors it. Any addition
// here MUST be mirrored on the host and vice versa.
const federationShared = {
  react: { singleton: true, requiredVersion: '^18.0.0' },
  'react-dom': { singleton: true, requiredVersion: '^18.0.0' },
};

export default defineConfig({
  plugins: [
    react(),
    federation({
      name: 'pagination',
      filename: 'remoteEntry.js',
      exposes: {
        './HomePage': './src/HomePage.tsx',
      },
      shared: federationShared,
    }),
  ],
  server: {
    port: 5173,
    host: '127.0.0.1',
    cors: true,
    // Existing /api proxy to the BFF stays.
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  preview: {
    port: 4173,
    host: '127.0.0.1',
  },
  build: {
    target: 'es2022',
  },
});
```

Key points:

- **Federation name is `pagination`** (not
  `paginationExample`). The host references the remote by
  `remoteName: 'paginationExample'`, but the federation scope
  it actually loads is `pagination`. The host's
  `RemoteRegistry` has `{ name: 'paginationExample', scope:
  'pagination', url: '...' }` so the two namespaces stay
  distinct (consumer name vs. provider name). This was the
  Session A plan's design.
- **One exposed module: `./HomePage`.** Future sessions can
  add `./MePanel`, `./PaginationTableDemo`, etc. as the host
  needs more routes.
- **`shared` mirrors the host.** Same `react`/`react-dom`
  singleton declarations. If the host later adds
  `@tanstack/react-query` to `federationShared`, this file
  adds the same.

### `examples/pagination/react-ui/src/module-entry.ts` (new)

```ts
// Federation entry point for the pagination example.
//
// The host (atoll) consumes this example as an MF remote and
// mounts `./HomePage` inside its <ShellFrame /> chrome. This
// file is the *single* surface the host can rely on — anything
// not re-exported here is internal to the example.
//
// Adding a new exposed module is a deliberate decision:
//  1. Add the module name to the `exposes` block in
//     vite.config.ts.
//  2. Add a re-export below.
//  3. Add a route to the host's RouteRegistry.
// All three are one logical change; do them together.
export { HomePage } from './HomePage';
```

That's it. One re-export. The host mounts `<HomePage />`
directly; the example's internal hash router, the panels, the
generated SDK client — none of that crosses the federation
boundary. The host sees a single React component.

### `examples/pagination/react-ui/src/index.ts`

Append one line:

```ts
export * from './module-entry';
```

The example's existing `index.ts` exports `HomePage`,
`HelloPanel`, `PaginationPanel`, `PaginationTableDemo`, and
`SeashellDialog` for the package's main entry. The new
`module-entry.ts` re-exports `HomePage` only. The federation
consumer gets the surface it needs; the package's npm consumer
(if any) gets the full surface.

If the npm package is published in a future session, the two
exports diverge intentionally — federation consumers see
exactly the named modules they asked for; package consumers
see the full public surface.

## Why the example keeps its hash router when hosted

The federation boundary scopes the example's `<HashRouter>`.
The host's `<BrowserRouter>` and the example's `<HashRouter>`
coexist in the same DOM tree because they manage disjoint URL
spaces:

- The host's `BrowserRouter` reads `window.location.pathname`.
  When the URL is `/pagination/...`, the host's `RouteRegistry`
  matches the `'/pagination/*'` route and mounts `<RemoteMount>`
  with the example's `<HomePage />` rendered inside.
- The example's `useHashRoute` reads `window.location.hash`.
  When the URL hash is `#/hello` or `#/pagination`, the
  example's internal panel switching fires.

The two routers don't fight because:

- The host's pathname is `/pagination/...` regardless of what
  hash the example sets.
- The example's hash is `#/hello` (or whatever) regardless of
  what pathname the host set.
- A full URL like `http://localhost:3000/pagination#/hello`
  is unambiguous: pathname → host route, hash → example
  panel.

The alternative — drop the example's hash router and use the
host's `BrowserRouter` context — would require the host to
forward React Router context across the federation boundary
(via `window.__REACT_ROUTER_CONTEXT__` or similar hacks). That
breaks encapsulation and pulls a host-specific concern into
every island. Keeping the hash router scoped inside the
federation boundary is simpler, more decoupled, and matches
the convention the federation community uses for "remote owns
its internal navigation."

## Recommended next steps

- **Verify locally (Session B's verify step):**
  1. `./gradlew :examples:pagination:react-ui:dev` — Vite
     starts on `:5173`.
  2. `curl http://localhost:5173/remoteEntry.js | head` —
     returns a real federation manifest with the
     `pagination` scope and the `./HomePage` exposed module.
  3. Open `http://localhost:5173/` → example UI renders as
     before; hash routing still works internally.
  4. With Session A's atoll dev server also running on
     `:3000`, open `http://localhost:3000/pagination` →
     example's `<HomePage>` mounts inside `<ShellFrame>`,
     hash router still works, federation console shows a
     single React instance.
  5. Open browser dev tools, Network panel → confirm
     `/remoteEntry.js` is fetched once on host boot and
     cached.

- **Session B leaves for Session C:**
  - The example serves `/remoteEntry.js` from its existing
    dev port.
  - The host's `RemoteRegistry` reads the URL from
    `remotes.json` (Session A's file).
  - The host's `RemoteMount` resolves the manifest and
    mounts the example's `<HomePage>`.
  - React singleton verified (one React instance across
    host + remote).

- **Risks and open questions:**
  - **Vite version mismatch.** The host and the remote must
    run on the same Vite minor version. Both are on Vite
    5+ per the atoll scaffolding; verify when the example's
    `vite` dep is bumped in a future session.
  - **MUI deduplication.** The example uses MUI; the host
    doesn't (today). If the host later adds MUI to its own
    chrome, both must add MUI to `federationShared` or each
    island ships its own MUI. Session D-future tracks this.
  - **`pnpm-workspace.yaml` interaction.** The example
    declares `link:` references for
    `archipelago-architecture-core-react-form` and
    `archipelago-architecture-core-react-pagination`. With
    federation enabled, these still resolve locally, but
    the published federation manifest references them by
    path. Session D-future (if/when the example is published
    as a remote) would resolve them differently.
  - **Generated SDK client is host-agnostic.** The example's
    `src/api/generated/` is regenerated from its own BFF.
    When mounted by atoll, the fetches go through Vite's
    `/api` proxy to the example's BFF on `:8080`. The
    example's BFF CORS config already permits the atoll
    origin in dev. Production scoping is a separate session.
  - **No tests in Session B.** The verify step is manual
    (boot both servers, navigate). Tests for the federation
    boundary itself are a Session D (test coverage pass)
    candidate.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-pagination-federation-plan.md` | 2026-09-23 18:00 | New: Session B plan. The pagination example becomes an MF remote: adds `@module-federation/vite` + `@module-federation/enhanced`, declares `exposes: { './HomePage': ... }`, serves the manifest from the existing `:5173` dev port, adds `src/module-entry.ts`. Hash router stays scoped inside the federation boundary. Markdown-only file; no code change yet. |

---

## Terminology pass (2026-09-23)

The body of this file (lines 1–end) was written before the
terminology shift documented in
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`.
This section is the translation layer.

**Path updates the body assumes (apply at Session B's
act-mode time):**

| Body says | After Session 2 |
|-----------|------------------|
| `examples/pagination/` | `examples/seashell-island/` |
| `examples/pagination/react-ui/` | `examples/seashell-island/seashell-island-react-ui/` |
| `examples/pagination/react-ui/src/HomePage.tsx` | `examples/seashell-island/seashell-island-react-ui/src/HomePage.tsx` |
| `examples/pagination/spring-service/` | (unchanged structure; consumer of this file doesn't see it) |

**The host-side references** in this plan (the atoll SPA's
`vite.config.ts` `remotes` block, the `RemoteMount`, the
`RouteRegistry`) — under the new terminology these live in
`examples/pacific-atoll/atoll-react-ui/` (after Session 3)
with shared types in `core/react/atoll/` (also Session 3).
The example-side `vite.config.ts` changes the federation
`name` from `pagination` to whatever the example chooses
after the rename (probably `seashell`). The host's
`remotes.json` `scope` field updates to match.

**The hash-routing decision survives unchanged.** The
federation boundary still scopes the example's internal
`<HashRouter>`. The path-namespace split between host pathname
and example fragment doesn't depend on either directory's
name.

**Session B's verify step** (curl `/remoteEntry.js`, see the
manifest, navigate to the example from the host) is
independent of the rename. The verify step's URLs change
slightly (the example's dev port stays `:5173`, but the
federation `name` becomes `seashell` rather than
`pagination`). The verify step's *contract* — confirm the
manifest, confirm one React instance — is unchanged.

Session B's act-mode execution should re-read this plan with
the path table above applied before writing any code.
