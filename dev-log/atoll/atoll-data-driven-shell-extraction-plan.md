# Atoll data-driven shell extraction

## Status

Plan landed 2026-10-19. **All three passes (A + B + C)
landed 2026-10-19**. Pass A + Pass B are session-of-record
[`pacific-atoll-session-M-shell-extraction.md`](pacific-atoll-session-M-shell-extraction.md)
(the session continues; Pass A + Pass B share a session-
of-record because both implement the data-driven shell
extraction lock-in). Pass C's session-of-record:
[`pacific-atoll-session-N-federation-cleanup.md`](pacific-atoll-session-N-federation-cleanup.md).

## Why this plan exists

Per
[`pacific-atoll-session-L-federation-plugin-removal.md`](pacific-atoll-session-L-federation-plugin-removal.md),
the seashell-side federation-plugin tail closed
2026-10-19 and the user click-through confirmed the
iframe-mount is fully viable. Two pieces of downstream
work are now reachable:

1. **Horizontal chrome belongs in `core/react/atoll/`.**
   The shell files in
   `examples/pacific-atoll/atoll-react-ui/src/shell/`
   that weren't lift-and-shift earlier (deferred for
   "two-consumer" justification) are pure-presentational
   and contain zero per-atoll state.
2. **Per-island hand-coding is the wrong shape.** The
   SPA's only per-atoll configurable is the BFF endpoint
   (Vite `server.proxy['/api']`). Each hosted island
   should be discovered from the BFF manifest at runtime,
   not listed by hand in `RouteRegistry.tsx`.

Plus the federation-plugin block references still left
in code (Session L's deferred tail) should go.

## Decisions (locked, this session)

### D1. Roll back the "types-only" deferral for atoll-shape only

The doctrine "ship types-only until a second atoll
appears" applies cleanly to `core/react/routing/` —
the `<RoutingShell />` is heavy with per-consumer
concretions (browser-router wiring, links). The same
doctrine does **not** fit atoll-shape:

- `<IslandMount>` is a pure iframe-mount. No router,
  no links. Same code in every atoll.
- `IframeSandboxToken` is a literal union the framework
  owns. The `allow-top-navigation` omission (Session J
  line 121) is a framework opinion, not a per-atoll
  choice.
- `<IslandRegistryBoundary>` is the same three states
  (loading | ready | error) in every atoll.
- `useIslands()` is a `GET /api/atoll/remotes` loader
  + dedupe cache. The URL is the framework-level
  contract.

Move them now. The `<RoutingShell />` deferral is
unchanged.

### D2. Data-driven island registry — no codegen

Per-atoll SPA-side wiring collapses to **one** property:
the BFF endpoint URL (Vite `server.proxy['/api']`).
The `RouteRegistry.tsx` hand-coded `/seashell/*` entry
is **deleted**; the route table at runtime is built
from the BFF's `GET /api/atoll/remotes` manifest by a
new lib-side `<AtollIslandsRouter>` (`useIslands()` +
react-router-dom `useRoutes()`).

`AtollShellCodegenTask` is rejected. Hand-coding per-
island entries re-creates the duplication the user is
pushing back on; a separate Gradle codegen task imports
template-drift risk. The right cut is **runtime data
driven by the BFF manifest** — every atoll picks up
new islands for free.

### D3. Remove all federation block references from code

The federation-runtime coupling-mechanism was replaced
across Sessions I → K.1 → L; user click-through confirms
iframe-mount is fully viable. Federation references
still left in *code* are dead weight. Remove in one pass:

- `core/react/atoll/src/types.ts` — drop `RemoteEntry`,
  `RemoteRegistry`, `RemoteMountProps`. The L-doc line
  "deliberately retained through K.2" becomes moot.
- `core/react/atoll/src/federation-shared.ts` — delete
  the deprecation stub.
- `core/react/atoll/src/index.ts` — drop re-exports of
  the dropped types.
- `core/react/atoll/package.json` — drop the
  `./federation-shared` subpath export.
- `build-plugin/.../ScaffoldIslandPlugin.groovy`
  (~lines 335, 343, 524, 534) — drop the
  `@module-federation/vite` plugin-block emission.
  New islands scaffold without the federation plugin.
- `core/react/atoll/README.md` — drop the
  deprecation-history paragraph and the deprecated
  rows in the public-surface table.

Dev-log session-of-record files (`*session-K1-*`,
`*session-L-*`) are kept verbatim — historical record,
not live code.

### D4. New dev-log file (this one) is the plan-of-record

Future sessions-of-record narrate the act-mode
execution of each pass. This MD is the single source
of truth for *intent*; sessions-of-record are the
single source of truth for *what changed*.

## Scope (passes)

### Pass A — Data-driven island routing in pacific-atoll

Files:

- `examples/pacific-atoll/atoll-react-ui/src/main.tsx`
  — drop the hard-coded `/seashell/*` wrap; add
  `<Route path="/*" element={
    <IslandRegistryBoundary>
      <AtollIslandsRouter />
    </IslandRegistryBoundary>
  }>` at the end of the layout child routes.
- `examples/pacific-atoll/atoll-react-ui/src/shell/
  RouteRegistry.tsx` — drop the `/seashell/*` entry.
  The static route table becomes the atoll's only
  per-atoll route (today: `Landing` at `/`).
- `examples/pacific-atoll/atoll-react-ui/README.md` —
  update the `## Layout` block.

### Pass B — Lift framework-shared chrome into `core/react/atoll/`

New files in `core/react/atoll/src/`:

- `IslandMount.tsx` — lift from
  `examples/.../shell/IslandMount.tsx` verbatim.
- `IslandMountSandbox.ts` — lift the
  `IframeSandboxToken` literal union + `DEFAULT_SANDBOX`.
- `ErrorFallback.tsx` — rename of the
  `ErrorBoundary.tsx` + `RemoteError.tsx` pair.
- `IslandRegistryBoundary.tsx` — lift.
- `useIslands.ts` — replaces the module-scope
  `loadIslands()` cache with a hook form. The hook
  returns `ReadonlyArray<IslandDescriptor> | null`;
  `null` is the suspending state.
- `AtollIslandsRouter.tsx` — the data-driven wrapper.
  Walks `useIslands()` and feeds the manifest into
  react-router-dom's `useRoutes(...)`.

Deleted from `examples/.../shell/`:

- `IslandMount.tsx`, `IslandMountSandbox.ts`,
  `ErrorBoundary.tsx`, `RemoteError.tsx`,
  `IslandRegistryBoundary.tsx`,
  `IslandRegistry.ts`, `islands.ts`.

Kept in `examples/.../shell/`:

- `AtollMenu.tsx` — converted to a `useIslands()`
  consumer. CSS classnames stay per-atoll.
- `Landing.tsx`, `ShellFrame.tsx`,
  `RouteRegistry.tsx` — per-atoll, no move.

### Pass C — Federation cleanup (per D3)

Files: see D3 above. One commit-shaped pass.

## Acceptance

```bash
./gradlew :examples:pacific-atoll:atoll-react-ui:{
    pnpmInstall, cleanViteDepsCache, pnpmBuild, buildReact
}
./gradlew :core:react:atoll:{
    pnpmInstall, buildReactLib, assemble
}
./gradlew :core:react:routing:assemble
./gradlew :examples:pacific-atoll:atoll-spring-service:assemble
```

All `BUILD SUCCESSFUL`.

Browser click-through (dev: Vite `:5174`, BFF `:8090`,
seashell-island `:5173`):

1. Direct nav to `/seashell/...` loads seashell-island
   inside the iframe.
2. Nav to `/` shows the Landing page; the menu shows
   "Seashell island" (one manifest entry).
3. Cold reload to `/seashell/...` works without
   flicker (the boundary awaits the manifest before
   the iframe mounts).

Code-side:

- `grep -rn '@module-federation' examples/ core/
  build-plugin/` returns zero hits.
- `grep -rn 'RemoteEntry\|RemoteRegistry\|RemoteMountProps
  \|federationShared' core/react/atoll/src/` returns
  zero hits.
- `grep -rn 'loadIslands\|findIsland\|fetch.*atoll/remotes'
  examples/` returns zero hits (loader moved up).

## Constraints honoured

- **Consumer-isolation.** Pass B is one-way: no new
  dependency from `core/react/atoll/` to the consumer.
  The BFF contract (four-key `IslandDescriptor`) is
  unchanged. The `IslandMountProps` type contract is
  unchanged.
- **Slim-frontend rule.** `<AtollIslandsRouter>` is
  presentational + state hand-off; `IslandDescriptor`
  comes from the BFF.
- **Library version drift.** Major bump on this pass
  for `core/react/atoll` (implementation added;
  deprecated exports removed). Minor bump for the
  consumer (new lib surface; duplicate shell files
  deleted).
- **No `git` operations** run by the agent per AGENTS.md
  §git. The plan proposes commits; the user green-lights.

## Open questions surfaced

1. **Major-version cadence.** Per dev-log/library-
   publishing, removing exports is "major". This pass
   removes `federationShared`, `RemoteEntry`,
   `RemoteRegistry`.
2. **Vitest suite.** `core/react/atoll/`'s plugin wires
   a `pnpmTest` placeholder today. Pass B ships real
   JSX — the natural deadline for adding tests.
3. **`<AtollShell>` stretch.** With `<ShellFrame>`,
   `<Landing>`, `<AtollMenu>` per-atoll, an `<AtollShell>`
   lib component with `brand` / `topBarTrailing` /
   `landing` slots could subsume all of them.
4. **"Second atoll" trigger.** What concrete event
   signals "a second atoll has appeared"? The "rolled-
   back deferral" (D1) rests on the answer.

## Resolutions (2026-10-19, this session)

User-input on the four open questions:

1. **Major-version cadence — DEFER.** Early-dev, no
   external consumers. Version bumping is not a concern
   on this round.
2. **Vitest suite — DEFER.** Real JSX ships in Pass B,
   but no tests land yet. Add in a follow-up session
   once the lib surface stabilises.
3. **`<AtollShell>` stretch — DEFER.** Per-atoll
   `ShellFrame` / `Landing` / `AtollMenu` stay concrete.
4. **"Second atoll" trigger — DEFER.** User will
   create a second atoll when pacific-atoll matures.
   That moment reopens items 2 + 3; until then, D1's
   rolled-back deferral stands with one consumer.

## Execution order

Although this plan lists Pass A first, **Pass B must
land first**: Pass A's `main.tsx` rewrite imports
`<IslandRegistryBoundary>` and `<AtollIslandsRouter>`
from `core/react/atoll/`, both of which are created
or lifted in Pass B. Doing B then A keeps each
act-mode session's build green.

Final order: **B → A → C**.

## Resolution log

| Decision | Date | Resolver |
|----------|------|----------|
| Defer version cadence | 2026-10-19 | user |
| Defer vitest suite | 2026-10-19 | user |
| Defer `<AtollShell>` stretch | 2026-10-19 | user |
| Defer "second atoll" trigger | 2026-10-19 | user |
| Set pass order B → A → C | 2026-10-19 | agent |
| Pass B executed | 2026-10-19 19:00 | agent — [`pacific-atoll-session-M-shell-extraction.md`](pacific-atoll-session-M-shell-extraction.md) §Step 7 |
| Pass A executed | 2026-10-19 18:55 | agent — same file §Step 9 |
| Pass C executed | 2026-10-19 19:30 | agent — [`pacific-atoll-session-N-federation-cleanup.md`](pacific-atoll-session-N-federation-cleanup.md) §Step 9 |

## Cross-references

- [`pacific-atoll-session-K1-iframe-mount-swap.md`](pacific-atoll-session-K1-iframe-mount-swap.md) — host-side iframe pivot.
- [`pacific-atoll-session-L-federation-plugin-removal.md`](pacific-atoll-session-L-federation-plugin-removal.md) — closes seashell-side federation-plugin tail.
- [`pacific-atoll-session-J-iframe-mount-mvp.md`](pacific-atoll-session-J-iframe-mount-mvp.md) — iframe-mount MVP spec.
- [`pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan; this MD is a post-example revision.
- [`../../core/react/atoll/README.md`](../../core/react/atoll/README.md) — current (types-only) state; Pass B + C rewrite this.
- [`../../core/react/routing/README.md`](../../core/react/routing/README.md) — framing precedent for the `library vs implementation` open question.
- [`../../documentation/architecture/fundamentals.md`](../../documentation/architecture/fundamentals.md) §"Glossary" — consumer-isolation principle anchor.