# Atoll host-shell MVP — Session A plan

## Summary

Session A of the atoll-fundamentals work. Goal: Atoll boots as a
**real** Module Federation host with chrome, routing, and a
placeholder federation wiring to the pagination example's remote.
This is the smallest session that exercises the four contracts
defined in `dev-log/atoll/atoll-fundamentals-revisited.md`
(router, federation, mount, remote-discovery). Once this lands,
Atoll is a usable shell — empty chrome around a working
`/pagination` mount — and Session B (making the pagination example
an MF remote) can plug in without further host changes.

The session is host-side only. The pagination example is not
touched in this session; if the example's dev server is not also
running, the `/pagination` route renders a friendly "Example not
running" surface, not a federation crash. That's deliberate: it
keeps Session A reviewable on its own.

## Scope

Files and modules this session touches:

- `atoll/atoll-react-ui/package.json` — add `react-router-dom`
  ^6.x.
- `atoll/atoll-react-ui/vite.config.ts` — populate
  `remotes: { paginationExample: '...' }` from the new
  `remotes.json` (read via Vite's JSON import), add a comment
  pointer to the federation-shared map's canonical location,
  flag the README rotted-text for follow-up.
- `atoll/atoll-react-ui/remotes.json` — **new file**, checked in.
  Lists the pagination example as the dev-default remote.
- `atoll/atoll-react-ui/src/main.tsx` — mount `<BrowserRouter>`
  around `<ShellFrame />`.
- `atoll/atoll-react-ui/src/shell/ShellFrame.tsx` — replace the
  empty `<main>` with `<Outlet />`, add a top-bar slot for a
  future sign-in control (no behavior), wire a
  `<NavLink>`-based top-level nav.
- `atoll/atoll-react-ui/src/shell/RemoteMount.tsx` — **new
  component**. Runtime `loadRemote(...)`, Suspense fallback,
  error boundary.
- `atoll/atoll-react-ui/src/shell/RouteRegistry.ts` — **new
  module**. Typed map of `{ path, remoteName, exposedModule,
  fallback }`. Two seed routes.
- `atoll/atoll-react-ui/src/shell/Landing.tsx` — **new
  component**. A real landing page so the `/` route renders
  something more than empty chrome.
- `atoll/atoll-react-ui/src/shell/RemoteError.tsx` — **new
  component**. Inline error UI with retry button.
- `atoll/atoll-react-ui/src/shell/RemoteRegistry.ts` — **new
  module**. Reads `remotes.json` at module load; exposes a
  typed registry. (Session C replaces this with a BFF-mediated
  SSM lookup; the registry's consumer-facing API stays the
  same.)
- `atoll/atoll-spring-service/` — add a placeholder
  `shell/MeController` exposing `GET /api/me` returning a
  placeholder `MeResponse`. Required so the
  `react-typescript-client` generator has at least one method
  to render.
- `atoll/atoll-spring-service/src/main/java/com/archipelago/atoll/service/shell/MeController.java` — **new file**.
- `atoll/atoll-spring-service/src/main/java/com/archipelago/atoll/service/shell/MeResponse.java` — **new file**, a `record`.
- `atoll/README.md` — minor: correct "via Webpack Module
  Federation" → "via `@module-federation/vite` on Vite 5+".
  (This is the follow-up Session A flags; landing it in the
  same session that touches atoll-react-ui is cheap and avoids
  leaving the rotted text in place.)

## Markdown reviewed (AGENTS.md §3 plan field, mandatory)

- `dev-log/atoll/atoll-fundamentals-revisited.md` (full, in
  context — written in this session).
- `dev-log/atoll/atoll-scaffolding.md` (full, in context this
  session).
- `dev-log/atoll/atoll-open-questions.md` (full, in context
  this session).
- `atoll/README.md` (full, in context this session).
- `atoll/atoll-react-ui/vite.config.ts` (full, in context this
  session).
- `atoll/atoll-react-ui/src/main.tsx` (full, in context this
  session).
- `atoll/atoll-react-ui/src/shell/ShellFrame.tsx` (full, in
  context this session).
- `atoll/atoll-react-ui/src/module-entry.ts` (full, in context
  this session).
- `atoll/atoll-react-ui/package.json` (full, in context this
  session).
- `documentation/architecture/archipelago-frontend-architecture.md`
  (full, in context this session).
- `documentation/architecture/fundamentals.md` (full, in context
  this session — re-read after the rotted-atoll-README analysis).
- `core/spring/authentication/README.md` (full, in context this
  session).
- `examples/pagination/react-ui/src/HomePage.tsx` (full, in
  context this session — referenced for the "keep hash router
  scoped to the federation boundary" decision).
- `dev-log/authentication/authentication-pagination-integration-plan.md`
  (partial, lines 1–470, in context from prior session — used
  for the `MeController` precedent).

No file's content was truncated by the read tool during this
session. Every plan file written in this session is well under the
16 KB edit-tool limit.

## Constraints extracted

- **Framework-not-application rule.** The atoll BFF's `MeController`
  is a placeholder, not a feature. It exists only so the
  generated client has a method. The real `/api/me` lands in
  the auth-on-the-shell session.
- **Operational independence.** The host does not import the
  pagination example at build time. `loadRemote` is the only
  federation call; `RemoteMount` is the only component that
  uses it.
- **Federation-shared map is single-source.** The
  `federationShared` constant stays in
  `atoll/atoll-react-ui/vite.config.ts` until Open Question #15
  lands.
- **`react-router-dom` v6.** Specifically the `BrowserRouter`,
  `Routes`, `Route`, `Outlet`, and `NavLink` exports. No
  data-router (`createBrowserRouter`) yet — the routing config
  is static and small.
- **Dev port `:3000`.** Atoll stays on 3000; the pagination
  example stays on 5173 (with its MF manifest served from
  the same port per Session B's recommendation).
- **No auth in this session.** The top-bar slot is a
  placeholder; the "Sign in" text is rendered but has no
  click handler. The auth-on-the-shell session wires the
  actual flow.
- **Atoll README's Webpack→Vite correction is in-scope.** It's
  a one-line change in a markdown file the session reads
  anyway.

## Planned changes

### `atoll/atoll-react-ui/package.json`

- Add `"react-router-dom": "^6.26.0"` to `dependencies`.
- No other changes. The `@treemark/core-react-lib`,
  `@tanstack/react-query`, and `@module-federation/vite`
  deps stay as-is.

### `atoll/atoll-react-ui/remotes.json` (new)

```json
{
  "remotes": [
    {
      "name": "paginationExample",
      "scope": "pagination",
      "url": "http://localhost:5173/remoteEntry.js"
    }
  ]
}
```

- One remote, the pagination example. URL is the example's
  dev server (`:5173`), which Session B will also serve the
  federation manifest from. (`:5174` was the original draft;
  this plan recommends Session B serve both from `:5173` so
  there's one dev command, not two.)
- `scope` is the federation scope (defaulted from the example's
  package.json name); the host-side `RemoteRegistry` reads it
  and feeds it to `loadRemote`.

### `atoll/atoll-react-ui/vite.config.ts`

- Import `remotes.json` at the top of the file.
- Replace the empty `remotes: {}` block with a derived
  `Object.fromEntries(remotes.remotes.map(r => [r.name,
  { type: 'module', name: r.scope, entry: r.url, entryGlobalName:
  r.scope, shareScope: 'default' }]))`.
- Add a comment header on the `federationShared` constant:
  "CANONICAL SOURCE — see
  dev-log/atoll/atoll-fundamentals-revisited.md. Migration to
  `core/core-react-lib` tracked as Open Question #15."
- No changes to `build.target`, `server.port`, or the React
  plugin.

### `atoll/atoll-react-ui/src/shell/RemoteRegistry.ts` (new)

A typed module that reads `remotes.json` and exposes the
registry to the rest of the host. Skeleton:

```ts
import remotesManifest from '../../remotes.json';

export interface RemoteEntry {
  name: string;
  scope: string;
  url: string;
}

export const RemoteRegistry: ReadonlyArray<RemoteEntry> =
  remotesManifest.remotes;

export function findRemote(name: string): RemoteEntry | undefined {
  return RemoteRegistry.find(r => r.name === name);
}
```

Session C replaces this module's body with a BFF-fetched
loader; the consumer API stays the same.

### `atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` (new)

Typed route config. Note the file is `.tsx` because it returns
JSX. Skeleton:

```tsx
import type { ComponentType } from 'react';
import { RemoteMount } from './RemoteMount';

export interface RouteEntry {
  path: string;
  element: ComponentType;
  label?: string;
}

export const RouteRegistry: ReadonlyArray<RouteEntry> = [
  { path: '/', element: Landing, label: 'Home' },
  {
    path: '/pagination/*',
    element: () => (
      <RemoteMount
        remoteName="paginationExample"
        exposedModule="./HomePage"
      />
    ),
    label: 'Pagination example',
  },
];

import { Landing } from './Landing';
```

(The `import` at the bottom is the workaround for the `element`
field referencing `Landing` before its declaration; cleaner
refactors are deferred until more routes are added.)

### `atoll/atoll-react-ui/src/shell/RemoteMount.tsx` (new)

Runtime resolver. Skeleton:

```tsx
import { lazy, Suspense } from 'react';
import { init, loadRemote } from '@module-federation/runtime';
import { findRemote } from './RemoteRegistry';
import { RemoteError } from './RemoteError';

interface RemoteMountProps {
  remoteName: string;
  exposedModule: string;
}

const initializedScopes = new Set<string>();

function ensureScopeInitialized(scope: string, url: string) {
  if (initializedScopes.has(scope)) return;
  init({ name: 'atoll', remotes: [{ name: scope, entry: url }] });
  initializedScopes.add(scope);
}

export function RemoteMount({ remoteName, exposedModule }: RemoteMountProps) {
  const remote = findRemote(remoteName);
  if (!remote) {
    return (
      <RemoteError
        message={`Unknown remote "${remoteName}"`}
        onRetry={() => window.location.reload()}
      />
    );
  }

  const Component = lazy(async () => {
    ensureScopeInitialized(remote.scope, remote.url);
    const mod = (await loadRemote<{ default: ComponentType }>(
      `${remote.scope}/${exposedModule}`
    )) as { default: ComponentType };
    return { default: mod.default };
  });

  return (
    <Suspense fallback={<div className="atoll-remote-skeleton">Loading…</div>}>
      <ErrorBoundary fallback={RemoteError}>
        <Component />
      </ErrorBoundary>
    </Suspense>
  );
}
```

`ErrorBoundary` is a tiny inline class (no need for `react-error-
boundary` yet; one dependency at a time).

### `atoll/atoll-react-ui/src/shell/RemoteError.tsx` (new)

A small functional component with a retry button. Skeleton:

```tsx
interface RemoteErrorProps {
  message: string;
  onRetry?: () => void;
}

export function RemoteError({ message, onRetry }: RemoteErrorProps) {
  return (
    <div className="atoll-remote-error">
      <h2>Couldn't load this island</h2>
      <p>{message}</p>
      {onRetry && (
        <button type="button" onClick={onRetry}>Retry</button>
      )}
    </div>
  );
}
```

The chrome stays visible because `RemoteError` is rendered
*inside* `<ShellFrame />`'s `<main>` content area, not as a
route replacement.

### `atoll/atoll-react-ui/src/shell/Landing.tsx` (new)

A real landing page. Renders a list of registered routes (from
`RouteRegistry`) as `<NavLink>` items so the user can navigate.
Skeleton:

```tsx
import { NavLink } from 'react-router-dom';
import { RouteRegistry } from './RouteRegistry';

export function Landing() {
  return (
    <section className="atoll-landing">
      <h1>Atoll</h1>
      <p>Pick a route from the navigation above, or from this list:</p>
      <ul>
        {RouteRegistry.filter(r => r.label).map(r => (
          <li key={r.path}>
            <NavLink to={r.path}>{r.label}</NavLink>
          </li>
        ))}
      </ul>
    </section>
  );
}
```

### `atoll/atoll-react-ui/src/shell/ShellFrame.tsx`

Two changes:

1. Add `<Outlet />` from `react-router-dom` inside the existing
   `<main className="atoll-content" />`.
2. Replace the static `<header>` text with a `<NavLink>`-based
   nav that walks `RouteRegistry` for entries with a `label`.
   Add a placeholder `<span className="atoll-signin-slot">Sign
   in</span>` on the right side; no click handler, no auth
   wiring. The auth-on-the-shell session replaces this.

The full file becomes ~30 lines.

### `atoll/atoll-react-ui/src/main.tsx`

```tsx
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { ShellFrame } from './shell/ShellFrame';
import { RouteRegistry } from './shell/RouteRegistry';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <Routes>
        <Route element={<ShellFrame />}>
          {RouteRegistry.map(r => (
            <Route
              key={r.path}
              path={r.path}
              element={<r.element />}
            />
          ))}
        </Route>
      </Routes>
    </BrowserRouter>
  </StrictMode>
);
```

Note: `<r.element />` only works if `RouteRegistry` entries
have `element: ComponentType`. Adjust if the type ends up being
a function — minor TypeScript friction the session resolves.

### `atoll/atoll-spring-service/src/main/java/com/archipelago/atoll/service/shell/MeController.java` (new)

```java
package com.archipelago.atoll.service.shell;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@Tag(name = "shell-me", description = "Placeholder shell frame user")
public class MeController {
    @GetMapping
    public MeResponse me() {
        return new MeResponse(
            "anonymous",
            "atoll-shell",
            null,
            false,
            "Anonymous",
            null
        );
    }
}
```

This is **deliberately** not the auth-aware controller the
example session lands. The auth-on-the-shell session replaces
this controller's body with a real lookup against the
authenticated principal.

### `atoll/atoll-spring-service/src/main/java/com/archipelago/atoll/service/shell/MeResponse.java` (new)

```java
package com.archipelago.atoll.service.shell;

public record MeResponse(
    String id,
    String provider,
    String email,
    Boolean emailVerified,
    String displayName,
    String pictureUrl
) {}
```

Same six fields as the example's planned `MeResponse` for
consistency. The auth-on-the-shell session keeps this shape.

### `atoll/README.md`

One change: line 11 "via Webpack Module Federation" → "via
`@module-federation/vite` on Vite 5+". No other edits; the
README is otherwise accurate.

## Why a placeholder BFF controller

The host's `package.json` `prebuild` script regenerates
`src/api/generated/` from `atoll-spring-service/build/openapi/
openapi.json`. If the BFF exposes zero endpoints, the generated
client is empty and the host has no way to demonstrate "the
shell BFF is consumable from the shell SPA." Adding a single
`MeController` (even a placeholder) makes the SDK generator
produce a real `MeService` class, and the host can call it from
`Landing.tsx` as a "this works end-to-end" smoke test.

The auth-on-the-shell session replaces the controller body.
Until then, the controller is honest: it returns
`{ id: 'anonymous', provider: 'atoll-shell', ... }`, no
fabricated user data.

## Recommended next steps

- **Verify locally (Session A's verify step):**
  1. `./gradlew :atoll:atoll-spring-service:bootRun` — BFF
     starts on `:8080`.
  2. `./gradlew :atoll:atoll-spring-service:generateOpenApi` —
     confirms `build/openapi/openapi.json` includes
     `/api/me` on the `shell-me` tag.
  3. `./gradlew :atoll:atoll-react-ui:dev` — Vite starts on
     `:3000`.
  4. Open `http://localhost:3000/` → see `<Landing />` with
     the route list.
  5. Open `http://localhost:3000/pagination` → see "Couldn't
     load this island" with the friendly error (the
     pagination example is not yet an MF remote; that's
     Session B).
  6. After Session B lands: navigate to `/pagination` → see
     the example's `<HomePage>` rendered inside
     `<ShellFrame>` chrome.
  7. Open browser dev tools, MF debug panel → confirm
     `pagination` scope is loaded and `react` is a single
     instance.

- **Session A leaves for Session B:**
  - A working MF host with chrome, routing, and a
    `RemoteMount` ready to consume any remote named in
    `remotes.json`.
  - A placeholder BFF controller that the auth session can
    replace in place.
  - The atoll README's Webpack→Vite correction landed.
  - The `remotes.json` file as the dev-default source.

- **Risks and open questions:**
  - **`@module-federation/runtime` version pinning.** The host
    pins to a specific version; the remote must agree. Session B
    must verify the version matches before claiming federation
    works.
  - **HMR across the federation boundary.** When the
    pagination example's source changes, does Atoll's dev
    server pick it up? If not, this is a Session B debugging
    session. The MF docs claim it works; verify in practice.
  - **`<r.element />` TypeScript friction.** The plan notes
    this; if it doesn't type-check cleanly, the session
    adjusts the `RouteRegistry` shape (e.g., `element:
    () => JSX.Element` with the route definition as a factory).
  - **No tests in Session A.** The components are small, the
    integration is manual (boot both services, navigate).
    Adding tests is a Session D (test coverage pass) candidate.
  - **`@tanstack/react-query` is in `package.json` but unused
    on the host side.** Session A either wires it (so
    `Landing.tsx` can `useQuery('/api/me')` as the smoke
    test) or removes it. Recommended: wire it. The auth-on-
    the-shell session needs it for `AuthProvider` and the
    `/api/me` bootstrap probe; Session A setting it up now
    saves a follow-up edit.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-host-shell-mvp-plan.md` | 2026-09-23 17:55 | New: Session A plan. Host-side SPA gets `react-router-dom` v6, `RemoteMount`, `RouteRegistry`, `RemoteRegistry`, placeholder BFF `MeController` + `MeResponse`, dev `remotes.json`. Atoll README's "Webpack MF" line corrected to `@module-federation/vite`. Markdown-only file; no code change yet. |

---

## Terminology pass (2026-09-23)

The body of this file (lines 1–end) was written before the
terminology shift documented in
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`.
This section is the translation layer.

**Path updates the body assumes (apply at act-mode time of
Session A):**

| Body says | After Sessions 2 + 3 |
|-----------|----------------------|
| `atoll/atoll-react-ui/` | `examples/pacific-atoll/atoll-react-ui/` |
| `atoll/atoll-spring-service/` | `examples/pacific-atoll/atoll-spring-service/` |
| `atoll/atoll-spring-lib/` | (deleted in Session 3) |
| `atoll/atoll-react-lib/` | (deleted in Session 3) |
| `atoll/build.gradle`, `atoll/README.md` | (deleted in Session 3) |
| `examples/pagination/` | `examples/seashell-island/` |
| `examples/pagination/spring-service/` | `examples/seashell-island/seashell-island-spring-service/` |
| `examples/pagination/react-ui/` | `examples/seashell-island/seashell-island-react-ui/` |

**Shared types move target.** The body puts `RouteRegistry`,
`RemoteMount`, `RemoteRegistry` directly inside
`atoll-react-ui/src/shell/`. Under the new terminology these
are atoll horizontal concerns and belong in
`core/react/atoll/` (created by Session 3). Session A's
act-mode execution should consume them from `core/react/atoll/`
rather than redeclaring them inside the concrete atoll.

**The atoll-README Webpack-correction line** at the end of
the body becomes moot: Session 3 deletes the atoll README
entirely. The Webpack reference dies with it; no correction
needed.

**The four contracts (router, federation, mount,
remote-discovery) survive unchanged.** What changes is where
the implementation files live, not the contract surface.

**Other renames the body uses implicitly:**
- `atoll-react-ui/src/shell/MeController.java` →
  `examples/pacific-atoll/atoll-spring-service/.../MeController.java`
- `atoll-spring-service/src/main/java/com/archipelago/atoll/service/shell/MeResponse.java` →
  `examples/pacific-atoll/atoll-spring-service/.../MeResponse.java`
- Java package: `com.archipelago.atoll.service.shell` (today)
  → `com.archipelago.pacific.atoll.shell` (after Session 3).

Session A's act-mode execution should re-read this plan with
the path table above applied before writing any code.
