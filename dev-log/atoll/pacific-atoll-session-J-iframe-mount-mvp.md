# Pacific-atoll Session J — iframe-mount MVP spec (<IslandMount> + IframeSandboxSpec + BFF URL-shape change + federation-shared deprecation note) — drafted 2026-10-19

## Status

Drafted, not executed. Picks up Session I's coupling-mechanism pivot (Module Federation → iframe mount) plus the two new framework values landed in
[`documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md) §"Framework values":

- "Library version drift over central pinning (limits cross-island blast radius)" — Session I 2026-10-19 21:30.
- "Generator-mediated cross-tier coupling (single language per tier module)" — this session 2026-10-19 23:00.

Sessions K and L execute this plan in act-mode (recommended split: K.1 implementation swap, K.2 public API rename, L seashell-side audit).

## Scope narrowed (carry-over from the 2026-10-19 plan-mode→act-mode discussion)

Session I's Recommended-next-steps item 3 listed three postMessage envelopes (`AtollNotificationEnvelope`, `AtollNavigateEnvelope`, `AtollAuthPingEnvelope`) and two spec shapes (`CookieDomainSpec`, `IframeSandboxSpec`). The user explicitly narrowed this in the same session when picking option A1 (Auth: A1 — generated TS into a future `core/react/authentication/` module, *not now* per MVP scope) and option B2 (Notifications: deferred as scope-creep):

- Auth integration, the `core/react/authentication/` library, and `CookieDomainSpec` → future session. The principle "tier boundaries are language boundaries; backend is the authority; frontend uses code generation for native objects" lands as the new Generator-mediated value (this session, 23:00). The MVP does not need *any* of these to host seashell-island in pacific-atoll via iframe in dev (single Vite proxy, same-origin cookie).
- Alerts-the-feature → deferred.
- Notification envelopes and `core/react/notifications/` → scope-creep; deferred.
- Cross-island navigate envelopes and the corresponding `core/react/routing/` extension → deferred until a second island needs nav.
- A polygot `core/contracts/` module → rejected (the new Generator-mediated value forbids cross-tier direct imports; cross-tier type sharing goes through generators per-module).

Therefore this plan covers **only** the iframe-mount seam plus its supporting type and BFF-side shape. No new horizontal-concern libraries are created.

## What this plan delivers

The plan describes the design for four artifacts. Sessions K.1 and K.2 (recommended sequencing below) execute them.

### `<IslandMount>` component

**src location:**
[`core/react/atoll/src/IslandMount.tsx`](../../core/react/atoll/src/IslandMount.tsx) (the atoll-shape horizontal-chrome library). Per the "types-only by design" precedent in
[`core/react/atoll/src/types.ts`](../../core/react/atoll/src/types.ts)'s header JSDoc, the lib ships the *type contracts* from `types.ts` and the *component implementation* from this file — the coupling mechanism is atoll-shape chrome, not consumer concretion, so the implementation ships in the lib (any future atoll gets it for free).

**Props:**

```ts
interface IslandMountProps {
    /** Consumer-facing identifier; matches a row in the host's `RemoteRegistry`. */
    id: string;
    /** The island's page URL; `src` of the iframe. */
    baseUrl: string;
    /**
     * Sandbox tokens override; defaults to
     * `['allow-scripts', 'allow-same-origin']` (no top-navigation, no popups).
     */
    sandbox?: ReadonlyArray<IframeSandboxToken>;
    /** Loading placeholder; defaults to a `atoll-island-skeleton` div with "Loading…". */
    loading?: ComponentType | JSX.Element;
    /** Error fallback; defaults to `<RemoteError />` with retry. */
    fallback?: ComponentType<{ error: Error; retry: () => void }>;
    /**
     * Optional `routeKey` reserved for future cross-island navigate plumbing;
     * undefined today (no postMessage nav in MVP). Reserved on the prop surface
     * so `<RouteRegistry>` can pass one without a follow-on breaking change.
     */
    routeKey?: string;
}
```

**Component:**

```tsx
export function IslandMount({
    id,
    baseUrl,
    sandbox,
    loading: Loading,
    fallback: Fallback,
    routeKey,
}: IslandMountProps) {
    if (!findRemote(id)) {
        return (
            <RemoteError
                message={`Unknown island "${id}"`}
                onRetry={() => window.location.reload()}
            />
        );
    }
    return (
        <ErrorBoundary fallback={Fallback ?? RemoteError}>
            <Suspense
                fallback={
                    Loading ?? (
                        <div className="atoll-island-skeleton">Loading…</div>
                    )
                }
            >
                <iframe
                    key={routeKey ?? id}
                    src={baseUrl}
                    sandbox={(sandbox ?? DEFAULT_SANDBOX).join(' ')}
                    className="atoll-island-frame"
                    title={`Island ${id}`}
                />
            </Suspense>
        </ErrorBoundary>
    );
}
```

The component is **the host's coupling seam**, replacing the federation-shaped `<RemoteMount>` entirely.

### `IframeSandboxSpec` type

src location: `core/react/atoll/src/IslandMountSandbox.ts` (a small sibling file; keeping the type adjacent to the component, separately exported so it can be consumed independently).

```ts
export type IframeSandboxToken =
    | 'allow-scripts'
    | 'allow-same-origin'
    | 'allow-forms'
    | 'allow-popups'
    | 'allow-modals'
    | 'allow-presentation';

export const DEFAULT_SANDBOX: ReadonlyArray<IframeSandboxToken> =
    ['allow-scripts', 'allow-same-origin'];
```

The default omits `allow-top-navigation` deliberately: the SPA boots an iframe that hosts the island's page; the island must *not* navigate the top frame out of the atoll. `allow-popups-to-escape-sandbox` is implicitly off.


### BFF `GET /api/atoll/remotes` URL-shape change

Today the endpoint returns
`{ name, scope, url: <remoteEntry.js>, exposedModule, label, pathPrefix }`
(mirrors the `IslandDescriptor` record per
[`pacific-atoll-session-4-mount-seashell-island.md`](pacific-atoll-session-4-mount-seashell-island.md) and Session I's chain).

After this session:

```java
// core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java
public record IslandDescriptor(
    String id,             // was: name
    String baseUrl,        // was: url; semantic shifts from MF remoteEntry to iframe-src
    String label,          // unchanged; menu display
    String pathPrefix      // unchanged; URL prefix the atoll mounts the island under
) {}
```

`scope` and `exposedModule` are removed (MF-only fields). The TypeScript mirror in
[`examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts`](../../examples/pacific-atoll/atoll-react-ui/src/shell/islands.ts) is regenerated from the new OpenAPI via the `typescript-client-plugin` per the Generator-mediated value's workflow — backend as source of truth; frontend consumes generated native-language objects.

### `federation-shared.ts` deprecation note

[`core/react/atoll/src/federation-shared.ts`](../../core/react/atoll/src/federation-shared.ts) is replaced with a one-paragraph redirect stub. Body:

```ts
// federation-shared.ts — DEPRECATED 2026-10-19.
//
// The atoll/island coupling mechanism is now iframe-mount
// (`<IslandMount>`; see IslandMount.tsx + IslandMountSandbox.ts).
// This file is retained as a stub until the seashell-island side
// drops its @module-federation/vite plugin (Session L audit confirms
// zero external MF consumers).
// See dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md
// for the deprecation timeline.
export {};
```

Removal of the file follows when Session L's audit confirms zero `@module-federation` importers anywhere in the repo.

## Name decision: rename `RemoteMount` → `IslandMount`, or keep?

Three options considered:

- **A. Rename (recommended).** Rename
  [`examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/RemoteMount.tsx) to `IslandMount.tsx`;
  [`core/react/atoll/src/types.ts`](../../core/react/atoll/src/types.ts)'s `RemoteMountProps` becomes `IslandMountProps`;
  [`core/react/atoll/src/index.ts`](../../core/react/atoll/src/index.ts) re-exports the new name. The Generator-mediated value's spirit — "tier boundaries are language boundaries; no MF-shaped assumptions re-enter the API surface" — is best served by a rename. `RemoteMount` would read as "still federation-shaped" and invite regression to the old contract.
- **B. Keep the file name, swap the body.** Smaller diff; same `package.json`; reads as "we still call it RemoteMount but it isn't a remote anymore". The Generator-mediated value denies this: the name is an architectural statement, not just an identifier.
- **C. Keep `<RemoteMount>` as the public name, replace the implementation.** Worst of both worlds — the public name retains its old meaning while the type contract shifts.

**Plan recommendation: A.** Cost: one cross-repo import rewrite + one TypeScript type-rename + one OpenAPI regen. Win: clean signal in source that the coupling mechanism is iframe-mount, not federation.


## Session K sequencing (recommended)

Session K is the act-mode execution of this plan. Two passes are recommended to isolate the implementation swap from the public-API rename, maximizing the chance of green browser verification at each step.

### Session K.1 — implementation swap

- Pacific-atoll's [`src/shell/`](../../examples/pacific-atoll/atoll-react-ui/src/shell/) directory adds a new `IslandMount.tsx` with the iframe implementation.
- Pacific-atoll's `src/shell/RemoteMount.tsx` is deleted (or kept as a single-call delegate to `<IslandMount>` for one session — recommend delete and grep-verify zero importers).
- [`core/react/atoll/src/types.ts`](../../core/react/atoll/src/types.ts) adds `IslandMountProps` alongside the existing `RemoteMountProps` (kept for one session for type-checking the deletion).
- [`core/react/atoll/src/index.ts`](../../core/react/atoll/src/index.ts) re-exports `IslandMountProps`.
- BFF-side: Java record `IslandDescriptor` gains the new fields `id` + `baseUrl`; legacy fields `name` + `scope` + `url` + `exposedModule` retained *temporarily* to keep type compatibility with K.1's pacific-atoll SPA code.
- [`examples/pacific-atoll/atoll-react-ui/package.json`](../../examples/pacific-atoll/atoll-react-ui/package.json): drop `@module-federation/runtime`.
- [`examples/pacific-atoll/atoll-react-ui/vite.config.ts`](../../examples/pacific-atoll/atoll-react-ui/vite.config.ts): drop `'@module-federation/runtime'` from `optimizeDeps.include`. Note: keep `'react-dom/client'` — the host still calls `createRoot` from `main.tsx` (Session H's surface remains valid).
- Browser verify: `/seashell/*` route renders the seashell-island `<HomePage />` inside an iframe inside the atoll chrome.

### Session K.2 — public API rename

- [`core/react/atoll/src/types.ts`](../../core/react/atoll/src/types.ts) deletes `RemoteMountProps`; `IslandMountProps` becomes the canonical export.
- [`core/react/atoll/src/index.ts`](../../core/react/atoll/src/index.ts) drops `RemoteMountProps`, keeps `IslandMountProps`.
- BFF-side: [`IslandDescriptor.java`](../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java) drops the legacy fields. Regenerate the OpenAPI client via the typescript-client-plugin.
- Pacific-atoll: `<RouteRegistry>` call sites update `<RemoteMount>` → `<IslandMount>`.
- Browser verify again.

### Session L — seashell-island side audit

- Audit external consumers of seashell-island's `remoteEntry.js` URL.
- If zero importers anywhere in the repo:
  - Drop `@module-federation/vite` from
    [`examples/seashell-island/react-ui/vite.config.ts`](../../examples/seashell-island/react-ui/vite.config.ts).
  - Delete [`core/react/atoll/src/federation-shared.ts`](../../core/react/atoll/src/federation-shared.ts).
  - Update Q-24 in [`atoll-open-questions.md`](atoll-open-questions.md) from "open" to "RESOLVED by Session L".


## Q-23 / Q-24 status from this plan

- **Q-23** (Session H click-through verification) is *not* closed by Session J — only by manual browser verification, which the user has not yet performed. Q-23's `dev-log/atoll/atoll-open-questions.md` entry remains TBD on user click-through. Independent of the coupling-mechanism pivot.
- **Q-24** (coupling-mechanism migration) is *partially closed* by this plan — the design is now specified; the act-mode execution lands in Sessions K.1/K.2/L. Q-24's full close-out lands when Session L's audit confirms zero importers and the federation-shared file is removed. The Q-24 entry must be appended to `atoll-open-questions.md` in a follow-up session per AGENTS.md §5.

## What this plan explicitly defers (future sessions)

- **Cross-island postMessage envelopes** (`AtollNotificationEnvelope`, `AtollNavigateEnvelope`, `AtollAuthPingEnvelope`). Defer until a real second-island consumer or WAF/CSP corporate target requires them.
- **`core/react/authentication/`** library. Defer until the BFF's auth-routing surface is wired end-to-end; the user's A1 direction means the TS types land via OpenAPI codegen into this lib when authentication is added.
- **`core/react/notifications/`** library. Defer until a real second-island cross-broadcast use case.
- **`core/react/routing/`** extension for cross-island navigation. Defer until a second island needs nav.
- **`CookieDomainSpec`** shape and the cross-BFF cookie-domain protocol. Defer until auth integration lands.
- **Web-component adapter** for `<IslandMount>` (the alternative noted in Session I's Recommended-next-steps item 2). Defer until the iframe boundary proves too constraining for WAF/CSP targets.

These belong to dedicated sessions; none are scope-creep within MVP J/K/L.


## Recommended next steps (act-mode follow-up)

1. **Session K.1 plan-of-record (planning only).** Write a plan file under `dev-log/atoll/` (e.g. `pacific-atoll-session-K1-iframe-mount-swap.md`) listing each step of Session K.1 with explicit acceptance criteria. Per AGENTS.md §5, the plan-of-record is created before the act-mode execution begins.
2. **Session K.1 execution (act-mode).** Implement; `./gradlew :examples:pacific-atoll:atoll-react-ui:assemble` passes; `pnpmBuild` is green; browser verification of the iframe-mounted seashell-island `<HomePage />`.
3. **Append Q-24 to `atoll-open-questions.md`** as a separate pass (bookkeeping; pure doc).
4. **Session K.2 plan + execution.** Rename pass; same verification.
5. **Session L.** Seashell-island-side audit and plugin removal.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-J-iframe-mount-mvp.md` | 2026-10-19 23:30 | New. Plan-of-record for the iframe-mount MVP scope: `<IslandMount>` props + `IframeSandboxSpec` + BFF `GET /api/atoll/remotes` URL-shape change + `federation-shared.ts` deprecation note + Session K.1/K.2 sequencing. Cross-references Session I's framework-value additions and the user's 2026-10-19 plan-mode→act-mode narrowing of the MVP scope. |

