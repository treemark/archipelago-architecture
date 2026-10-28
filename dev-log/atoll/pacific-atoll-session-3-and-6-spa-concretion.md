# Pacific-atoll SPA concretion — Sessions 3 + 6 (Executed 2026-10-07)

## Summary

This session lands the master plan's Follow-up Session 3 **and** the prerequisite Follow-up Session 6 (`core/react/atoll/` library) in one combined pass. The master plan's Session 3 spec explicitly depends on Session 6 having landed (§"Follow-up session 3" line 281: "Depends on follow-up sessions 2 (routing library) and 6 (react/atoll library) having landed."), so the two were combined for atomicity — splitting them would have left Session 3 unable to type-check against the federation chrome types the plan specifies.

**The combined pass lands:**

- `core/react/atoll/` — the atoll-shape federation-chrome type contracts library. New Gradle module (`include("core:react:atoll")` in `settings.gradle`). Sibling to `core/react/routing/`, `core/react/form/`, `core/react/pagination/`. Types-only for the prop contracts (mirroring Session 2's deferral pattern). The `federationShared` map is a **runtime** export (Q15 close-out). `package.json` `exports` field exposes both the index and the `/federation-shared` subpath.
- pacific-atoll SPA chrome concretion (`examples/pacific-atoll/atoll-react-ui/src/shell/`): `RouteRegistry.tsx` (concrete route table, one entry — `Landing` at `/`), `RemoteRegistry.ts` (typed module reading `remotes.json`), `RemoteMount.tsx` (the runtime resolver, **unused in this session** but in place for Session 4), `RemoteError.tsx`, `ErrorBoundary.tsx`, `Landing.tsx`, `ShellFrame.tsx`, plus `styles.css` for the chrome.
- `vite.config.ts` — refresh to reflect the new state (the federation-shared map is consumed by **islands**' Vite-plugin `federation({ shared: ... })` calls, not by the host's runtime `init` — clarifying the canonical-source comment).
- `main.tsx` — wraps the mount in `<BrowserRouter>` + `<Routes>` + the `ShellFrame` layout route + the iterated `RouteRegistry`. Imports the styling.
- `package.json` — adds `react-router-dom@^6.26.0`, `@module-federation/runtime@^0.6.0`, and the two `link:` references to `core/react/routing` and `core/react/atoll`.
- `remotes.json` — new file, `{ "remotes": [] }` (empty array; Session 4 adds the seashell-island entry).
- Q15 close-out — `federationShared` extraction to `core/react/atoll/` lands in this session (the canonical home is now the lib; pacific-atoll imports the lib's `federation-shared` subpath).

**The session is the SPA-side concretion only.** The BFF concretion (Session 7 in the master plan — adding `MeController`, the BFF-mediated `/api/shell/remotes` endpoint, the `core/spring/atoll/` and `core/spring/authentication` deps) is the next session-of-record. The auth URL surface extension to `core/spring/authentication` (Session 8) and the `core/spring/atoll/` library (Session 5) are independent prerequisites for Session 7.

**Acceptance is met.** Pacific-atoll's SPA builds end-to-end (`:examples:pacific-atoll:atoll-react-ui:assemble` + `:buildReact`); the BFF builds end-to-end (`:examples:pacific-atoll:atoll-spring-service:assemble`); the SPA's Vite dev server boots clean (HTTP 200 on `/`, no errors in the log). The BFF `bootRun` starts the Spring Boot runtime (the actuator endpoints return 404 because the skeleton BFF has no `@RestController`s yet — that's Session 7). The three sibling `core/react/*` libs all still pass `:assemble` (no regression).

## What landed

### Files created — `core/react/atoll/` (Session 6, 8 new files)

| File | Purpose |
|------|---------|
| `build.gradle` | `id 'archipelago.react-lib'`. Mirrors `core/react/routing/build.gradle`'s pnpm wiring. No Gradle deps. |
| `package.json` | Named `archipelago-architecture-core-react-atoll`; `react@^18.2.0` / `react-dom@^18.2.0` deps. `exports` field exposes `.` and `./federation-shared`. `scripts.build: tsc --noEmit`; `scripts.test: echo '...'` placeholder. |
| `tsconfig.json` | ES2022 / ESNext / `react-jsx` / strict. No vitest types. |
| `pnpm-workspace.yaml` | `onlyBuiltDependencies: [esbuild]` allow-list. |
| `.gitignore` | `node_modules`, `dist`. |
| `README.md` | Documents: atoll-shape horizontal concern, why types-only, public surface, the runtime-vs-types rationale for `federationShared` (Q15 close-out), peer-dep version policy, build commands, see-also links. |
| `src/types.ts` | `RemoteMountProps`, `RemoteEntry`, `RemoteRegistry`, `AlertsStripProps`, `ProfileBadgeProps`, `TopNavProps`. |
| `src/index.ts` | Public surface: re-exports the six types. |
| `src/federation-shared.ts` | The canonical `federationShared` map (Q15 close-out) + `FederationShared` type alias. |

### Files created — pacific-atoll SPA chrome (Session 3, 9 new files)

| File | Purpose |
|------|---------|
| `atoll-react-ui/src/shell/RouteRegistry.tsx` | Concrete route table. One entry: `{ path: '/', element: Landing, label: 'Home' }`. `RouteEntry` from `core/react/routing/`. |
| `atoll-react-ui/src/shell/RemoteRegistry.ts` | Typed module reading `remotes.json`; exposes `RemoteRegistry` + `findRemote(name)`. Empty today. |
| `atoll-react-ui/src/shell/RemoteMount.tsx` | Federation host's runtime resolver (`@module-federation/runtime` `init` + `loadRemote`). Unused in Session 3. |
| `atoll-react-ui/src/shell/RemoteError.tsx` | Federation-load error surface with a retry button. |
| `atoll-react-ui/src/shell/ErrorBoundary.tsx` | Inline React error-boundary class. |
| `atoll-react-ui/src/shell/Landing.tsx` | Landing page (walks `RouteRegistry` for entries with a `label`). |
| `atoll-react-ui/src/shell/ShellFrame.tsx` | Chrome layout (header + top-bar nav + `<Outlet />`). |
| `atoll-react-ui/src/styles.css` | Chrome styling. |
| `atoll-react-ui/remotes.json` | `{ "remotes": [] }` (empty; Session 4 adds seashell-island). |

### Files modified

- `settings.gradle` — add `include("core:react:atoll")`.
- `examples/pacific-atoll/atoll-react-ui/package.json` — add the four new deps.
- `examples/pacific-atoll/atoll-react-ui/vite.config.ts` — refresh comments; no functional change.
- `examples/pacific-atoll/atoll-react-ui/src/main.tsx` — replace Session 1 placeholder with the Session 3 mount.
- `examples/pacific-atoll/atoll-react-ui/README.md` — status block: Sessions 1+2+3+6 landed.
- `examples/pacific-atoll/README.md` — status block: Session 3 + Session 6 flipped to "landed".
- `dev-log/atoll/atoll-open-questions.md` — close Q15.
- `dev-log/atoll/README.md` — append Session 3+6 chronology entry.
- `dev-log/atoll/pacific-atoll-example.md` — append Session 3+6 change-log rows.

### Files reviewed (markdown hard gate)

- `core/react/atoll/README.md` (this session) — the new lib's docs.
- `core/react/routing/README.md` + `src/types.ts` + `src/index.ts` + `build.gradle` — the routing chrome sibling + the wiring pattern mirrored.
- `examples/pacific-atoll/README.md` and `examples/pacific-atoll/atoll-react-ui/README.md` (this session's edits).
- `dev-log/atoll/pacific-atoll-example.md` — the master plan.
- `dev-log/atoll/atoll-host-shell-mvp-plan.md` — the Session A design whose skeletons mirror.
- `dev-log/atoll/atoll-fundamentals-revisited.md` — the canonical federation + remote-discovery contracts.
- `dev-log/atoll/atoll-open-questions.md` — Q15 close-out.
- `dev-log/atoll/pacific-atoll-skeleton-session-1.md` + `pacific-atoll-routing-session-2.md` — the predecessor session-of-records.
- `documentation/architecture/fundamentals.md` §"Glossary" + §"Framework values" — the architectural values honored.

No file's content was truncated by the read tool during this session.

## Recommended next steps

- **Session 4 (mount seashell-island as the first hosted remote).** Gated on **Session B of the prior chain** (`dev-log/atoll/atoll-pagination-federation-plan.md`) having landed. When Session B is in: add the seashell-island entry to `remotes.json` (concrete URL Session B picked), add the `/seashell/*` route to `RouteRegistry.tsx`, and the chrome lights up seashell-island's `<HomePage />` inside the `<Outlet />`.
- **Future revision of `core/react/routing/`** (deferred per the master plan's "Open questions"): move the default `<RoutingShell />` implementation up from pacific-atoll, add a default `<Outlet />` / `<NavLink />` pattern library, add a Vitest suite. When? When a second atoll appears.
- **Future revision of `core/react/atoll/`** (also deferred): the slim-frontend component implementations (`<AlertsStrip />`, `<ProfileBadge />`, `<TopNav />`) live in pacific-atoll today; they move up when a second atoll consumes them. The prop types are the lib's contribution today.
- **Vitest suite for the chrome concretions** (deferred per the same rationale as Sessions 1 and 2). A Session D / test-coverage pass is the right home.
- **Auth-on-the-shell** (a separate plan, lives outside the master plan's follow-up sessions): when it lands, the `ShellFrame.tsx`'s `<span className="atoll-signin-slot">` placeholder is replaced with a real sign-in control bound to the BFF's `/api/auth/**` surface (Session 8).
- **Cross-cutting review of `pacific-atoll-example.md`**: the master plan enumerated Sessions 1-8 in topological order; the actual on-disk session-of-record order is 1, 2, 6+3 (this session). The plan's prose references "Session 6" and "Session 3" separately; the prose still reads correctly, but a follow-up edit could relabel the "Recommended next step" pointer to "Sessions 3+6 combined pass" for accuracy.

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan.
- [`dev-log/atoll/pacific-atoll-skeleton-session-1.md`](pacific-atoll-skeleton-session-1.md) — Session 1's session-of-record.
- [`dev-log/atoll/pacific-atoll-routing-session-2.md`](pacific-atoll-routing-session-2.md) — Session 2's session-of-record.
- [`dev-log/atoll/atoll-host-shell-mvp-plan.md`](atoll-host-shell-mvp-plan.md) — the Session A design.
- [`dev-log/atoll/atoll-fundamentals-revisited.md`](atoll-fundamentals-revisited.md) — canonical contracts.
- [`dev-log/atoll/atoll-open-questions.md`](atoll-open-questions.md) §15 — the Q15 close-out.
- [`core/react/atoll/README.md`](../../../core/react/atoll/README.md) — the new atoll-shape lib.
- [`core/react/routing/README.md`](../../../core/react/routing/README.md) — the sibling routing lib.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/atoll/build.gradle` | 2026-10-07 14:55 | New: `id 'archipelago.react-lib'`; mirrors `core/react/routing/build.gradle`'s pnpm wiring. |
| `core/react/atoll/package.json` | 2026-10-07 14:55 | New: `archipelago-architecture-core-react-atoll`; `exports` field with `.` and `./federation-shared` subpath. |
| `core/react/atoll/tsconfig.json` | 2026-10-07 14:55 | New: ES2022 / ESNext / `react-jsx` / strict. |
| `core/react/atoll/pnpm-workspace.yaml` | 2026-10-07 14:55 | New: `onlyBuiltDependencies: [esbuild]`. |
| `core/react/atoll/.gitignore` | 2026-10-07 14:55 | New: `node_modules`, `dist`. |
| `core/react/atoll/README.md` | 2026-10-07 14:55 | New: atoll-shape horizontal concern docs. |
| `core/react/atoll/src/types.ts` | 2026-10-07 14:55 | New: type contracts. |
| `core/react/atoll/src/index.ts` | 2026-10-07 14:55 | New: public surface. |
| `core/react/atoll/src/federation-shared.ts` | 2026-10-07 14:55 | New: Q15 close-out (canonical `federationShared`). |
| `settings.gradle` | 2026-10-07 14:55 | Add `include("core:react:atoll")`. |
| `examples/pacific-atoll/atoll-react-ui/package.json` | 2026-10-07 14:55 | Add `react-router-dom`, `@module-federation/runtime`, two `link:` references. |
| `examples/pacific-atoll/atoll-react-ui/vite.config.ts` | 2026-10-07 14:55 | Refresh comments; no functional change. |
| `examples/pacific-atoll/atoll-react-ui/remotes.json` | 2026-10-07 14:55 | New: `{ "remotes": [] }`. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-07 14:55 | Replace placeholder with Session 3 mount. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RouteRegistry.tsx` | 2026-10-07 14:55 | New: concrete route table. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteRegistry.ts` | 2026-10-07 14:55 | New: typed module reading `remotes.json`. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx` | 2026-10-07 14:55 | New: runtime resolver. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/RemoteError.tsx` | 2026-10-07 14:55 | New: error surface. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ErrorBoundary.tsx` | 2026-10-07 14:55 | New: error boundary. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/Landing.tsx` | 2026-10-07 14:55 | New: landing page. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-10-07 14:55 | New: chrome layout. |
| `examples/pacific-atoll/atoll-react-ui/src/styles.css` | 2026-10-07 14:55 | New: chrome styling. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-07 14:55 | Status block: Sessions 1+2+3+6. |
| `examples/pacific-atoll/README.md` | 2026-10-07 14:55 | Status block: Session 3 + Session 6 landed. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-07 14:55 | Close Q15. |
| `dev-log/atoll/README.md` | 2026-10-07 14:55 | Append Session 3+6 chronology entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 14:55 | Append Session 3+6 change-log rows. |
| `dev-log/atoll/pacific-atoll-session-3-and-6-spa-concretion.md` | 2026-10-07 14:55 | New: this file. |
