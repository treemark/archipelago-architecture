# Session F — Bearer-across-iframe protocol (formalisation + receiver stub)

## Summary

Session F of [`dev-log/authentication/authentication-atoll-integration-plan.md`](authentication-atoll-integration-plan.md)
formalises the atoll-island cross-origin Bearer flow as a
documented, single-source-of-truth protocol with a stub
receiver implementation. The atoll-side sender already
exists (Session E's `examples/pacific-atoll/atoll-react-ui/
src/shell/usePostMessageSender.tsx`); this session lands
its counterpart — the island-side receiver — in the
framework auth lib (`:core:react:authentication`) so the
Bearer `BEARER_MESSAGE_TYPE` constant and the
`AuthBearerMessage` shape have one canonical home that
both tiers import from.

Work lands in three phases; this file is updated between
each phase per AGENTS.md §5.

### Phase 1 — Receiver stub in `:core:react:authentication` (this checkpoint)

Receiver hook + render-noop wrapper component + tests.
The receiver is the island SPA's half of the protocol:
it listens for cross-origin `window.message` events from
its parent frame, validates `event.source === window.parent`
+ the origin against an allow-list + the message-type
discriminator, and routes the parsed Bearer into the
framework's module-level cache via `setBearer`.

Files landed in this phase:

- **NEW [`core/react/authentication/src/usePostMessageReceiver.tsx`](../../core/react/authentication/src/usePostMessageReceiver.tsx)** — the
  receiver hook (`usePostMessageReceiver`) + `<BearerMessageReceiver>`
  render-noop wrapper + `BEARER_MESSAGE_TYPE` /
  `AuthBearerMessage` exports (the canonical wire-format
  types). Strict origin + `event.source` + `type` discriminator
  + token-type validation. The literal `'*'` origin is
  rejected by the architecture doc; the runtime enforces
  the allow-list via `Array.includes`.
- **NEW [`core/react/authentication/src/test/usePostMessageReceiver.test.tsx`](../../core/react/authentication/src/test/usePostMessageReceiver.test.tsx)** —
  Vitest suite (~10 cases) covering the receiver's full
  decision tree (allow-listed origin → setBearer; non-
  allow-listed → drop; non-parent source → drop; wrong
  `type` → drop; non-object `data` → drop; malformed
  payload → drop; `token: null` sign-out path; identical-
  token idempotence via `setBearer`'s existing short-
  circuit; listener cleanup on unmount; empty allow-list
  → safe no-op).
- Updated [`core/react/authentication/src/index.ts`](../../core/react/authentication/src/index.ts) — adds the
  receiver + wire-format exports to the public surface.
- Updated [`core/react/authentication/README.md`](../../core/react/authentication/README.md) — new
  "Bearer-across-iframe protocol" subsection covering
  what the receiver owns, the wire-format shape, and the
  cross-tier coordinate with the atoll-side sender.

Phase 1 verification:

```
./gradlew :core:react:authentication:pnpmTest
# → BUILD SUCCESSFUL; 5 test files, 38 tests, 0 failures
#   (7 AuthContext + 3 Slot + 8 google-jwt + 9 google provider
#    + 11 usePostMessageReceiver).
```

```
./gradlew :core:react:authentication:assemble
# → BUILD SUCCESSFUL; tsc clean; dist/ emits the new exports.
```

The 11 receiver cases cover:
1. Accepts an allow-listed Bearer; writes to cache.
2. Drops a non-allow-listed origin.
3. Drops a message whose `source` is not `window.parent`.
4. Drops a non-matching `type` discriminator.
5. Drops a non-object `data` value (string).
6. Drops a `null` `data` value.
7. Drops a payload missing `issuedAt`.
8. Drops a payload whose `token` is non-string-non-null.
9. Writes `token: null` on sign-out (clears cache).
10. Listener cleanup on unmount (no writes after).
11. Empty allow-list = safe no-op.

Code-level consumer-isolation holds: the receiver imports only from `'./AuthContext'` and `'react'`. The single `examples/` reference is a JSDoc cross-reference to where the atoll-side sender currently lives; Phase 2 will remove it when the sender imports from this lib.

### Phase 2 — Sender imports from the lib + manifest-driven allow-list (this checkpoint)

The atoll SPA side of the protocol lands this phase. Hooked into `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx`:

1. **`BEARER_MESSAGE_TYPE` + `AuthBearerMessage` are imported** from `archipelago-architecture-core-react-authentication` (single source of truth). The duplicate declarations in the sender file go away; renaming either side now fires both ends at compile time.
2. **`allowedOrigins` becomes optional.** When omitted, the hook auto-derives the origin list from `useIslands()` (the BFF's `/api/atoll/remotes` manifest rows' `baseUrl` values), converted via `new URL(baseUrl).origin`. An explicit `allowedOrigins` prop still wins (override path).
3. **`main.tsx` drops the `allowedOrigins={[]}` no-op prop.** The orchestrator no longer threads an empty list; the sender reads the manifest via `useIslands()`, which is already a dep on the SPA (consumed by `<AtollMenu>` + `<AtollIslandsRouter>`).
4. **Manifest resolution is reactive.** When `useIslands()` resolves mid-flight (the typical cold-load case), the effective allow-list transitions from `[]` to populated; the effect re-runs and the Bearer is dispatched to the now-loaded iframe descendants. Pure no-op when the manifest has not loaded.

Files landed in this phase:

- [`examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx) — rewritten:
  imports `BEARER_MESSAGE_TYPE` + `AuthBearerMessage` from the auth lib (no local copies);
  imports `useIslands` from the atoll lib; adds memoised manifest-derived
  defaults via `deriveOriginsFromManifest(islands)`; `allowedOrigins` is now
  optional; the existing iframe-iteration + idempotence-on-token logic is
  unchanged.
- [`examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx) — hoisted-mocked `useIslands` from the atoll
  lib so each test controls the manifest. The 6 pre-existing explicit-override
  cases still pass unchanged; 4 new cases cover (manifest-derived default;
  override wins; manifest-null no-op; manifest resolves mid-flight).
- [`examples/pacific-atoll/atoll-react-ui/src/main.tsx`](../../examples/pacific-atoll/atoll-react-ui/src/main.tsx) — `<BearerForwarder
   allowedOrigins={[]} />` → `<BearerForwarder />`. Doc-block suffix updated
  to reference Session F Phase 2 + the auto-derivation.
- [`examples/pacific-atoll/atoll-react-ui/README.md`](../../examples/pacific-atoll/atoll-react-ui/README.md) — Section "Auth wiring (Session E)"
  updated to reflect Phase 2's manifest default + single-source import;
  Vitest-suite line updated from 14 → 17 cases.
- [`examples/pacific-atoll/README.md`](../../examples/pacific-atoll/README.md) — Status block gains a Session F
  paragraph + the Subsequent-sessions checklist marks Session F landed.
  Sessions D and E entries get `(landed)` markers for consistency.

Phase 2 verification:

```
./gradlew :examples:pacific-atoll:atoll-react-ui:pnpmTest
# → BUILD SUCCESSFUL; 2 test files, 17 tests, 0 failures
#   (8 getAtollConfig + 9 usePostMessageSender).
```

```
./gradlew :examples:pacific-atoll:atoll-react-ui:assemble
# → BUILD SUCCESSFUL; tsc + Vite build clean.
```

The 9 sender cases now break down as: 5 pre-existing explicit-override
cases + the renamed `allowedOrigins={[]}` override case + 4 new
manifest-derivation cases. No regressions.

### Phase 3 — Protocol doc + master-plan + subfolder README (this checkpoint)

The framework's Bearer-across-iframe protocol is captured
in a single, navigable doc; cross-references propagated to
the documentation table-of-contents, the master plan's
Change log, and the auth subfolder's chronology.

Files landed in this phase:

- **NEW [`documentation/architecture/auth-bearer-across-iframe.md`](../../documentation/architecture/auth-bearer-across-iframe.md)** — the
  framework-driven protocol doc. Sections: Purpose;
  Terms; Wire format (the `AuthBearerMessage` shape +
  target-origin pin); Sender (atoll side, with derivation
  order + dispatch loop + idempotence); Receiver (island
  side, with full validation order + listener cleanup);
  Configuration source-of-truth (no new BFF endpoint
  needed; the existing `/api/atoll/remotes` manifest is
  sufficient); Threat model (sibling-frame injection;
  compromised-island self-spoof; same-origin attacker;
  stolen-Bearer replay; accidental third-party mount;
  origin-spoofed iframe src; sandbox token stripping);
  Wire-format source-of-truth
  (`archipelago-architecture-core-react-authentication`);
  Sandbox tokens (the `allow-scripts` + `allow-same-origin`
  preconditions); Cross-references (master plan §F, this
  dev-log entry, `fundamentals.md` Glossary).
- [`documentation/architecture/README.md`](../../documentation/architecture/README.md) — Contents table
  gains the `auth-bearer-across-iframe.md` row.
- [`dev-log/authentication/authentication-atoll-integration-plan.md`](../../dev-log/authentication/authentication-atoll-integration-plan.md) — Session
  F Change-log block with 13 rows (5 Phase 1 + 5 Phase 2
  + 3 Phase 3) appended after Session E's block.
- [`dev-log/authentication/README.md`](../../dev-log/authentication/README.md) — Chronology gains
  a "Sessions A–F dev-log entries" bullet that lists all
  six session files with a one-line summary per session
  and a bolded Session F entry describing the protocol
  formalisation.

Phase 3 has no code or test changes — it is documentation
+ cross-references. Verification = doc-render sanity +
doc-toc link check:

- `documentation/architecture/auth-bearer-across-iframe.md`
  → 143 lines, 10 sections, tables renderable in both
  plain markdown and a docs viewer.
- `documentation/architecture/README.md` Contents table →
  updated; the new row's relative link resolves to the
  new file (verified by `grep -n 'auth-bearer-across-iframe'`.
- Master plan Change log → 13 new append-only rows;
  no deletions from the prior Session-E block.
- Auth subfolder READMA chronology → 1 new bullet;
  existing three bullets preserved verbatim.

## Recommended next steps

- Session G — seashell-island near-clone pass: wire
  `<BearerMessageReceiver>` into
  `examples/seashell-island/react-ui/src/main.tsx`; pin a
  trusted-origin constant for the receiver; bump the
  seashell `:core:spring:authentication[+:google]` deps
  on the BFF; add the BFF-level `PaginationSecurityConfig`
  + `SeashellSecurityIT` (mirrors Session D's pac-atoll
  work). The standalone fallback (no `<iframe>` parent)
  uses seashell's existing `useHashRoute` + a per-island
  `<SignInShell>` concretion as G's (b2) design.
- Session H — dev-experience docs + JWKS hardening for
  both atoll and seashell (consent screen, production
  `client-id`, offline-laptop JWKS failure mode).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-f-bearer-across-iframe-protocol.md` | 2026-10-30 11:30 | New: Session F dev-log entry, Phases 1 + 2 + 3. |
| `core/react/authentication/src/usePostMessageReceiver.tsx` | 2026-10-30 11:30 | New (Phase 1): receiver hook + `<BearerMessageReceiver>` + `BEARER_MESSAGE_TYPE` + `AuthBearerMessage`. |
| `core/react/authentication/src/test/usePostMessageReceiver.test.tsx` | 2026-10-30 11:30 | New (Phase 1): 11 Vitest cases. |
| `core/react/authentication/src/index.ts` | 2026-10-30 11:30 | Updated (Phase 1): exports the receiver + wire-format surface. |
| `core/react/authentication/README.md` | 2026-10-30 11:30 | Updated (Phase 1): new "Bearer-across-iframe protocol" subsection + public-surface row + new file-table row. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.tsx` | 2026-10-30 14:30 | Updated (Phase 2): imports `BEARER_MESSAGE_TYPE` / `AuthBearerMessage` from `:core:react:authentication`; auto-derives `allowedOrigins` from `useIslands()`; explicit prop still overrides; `allowedOrigins` is now optional. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/usePostMessageSender.test.tsx` | 2026-10-30 14:30 | Updated (Phase 2): hoisted-mocks `useIslands` from the atoll lib; 6 pre-existing cases still pass; 4 new manifest-derivation cases (default, override, no-op, mid-flight). |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-10-30 14:30 | Updated (Phase 2): `<BearerForwarder allowedOrigins={[]} />` → `<BearerForwarder />`; boot-sequence comment updated to reference Session F Phase 2 auto-derivation. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-30 14:30 | Updated (Phase 2): "Auth wiring (Session E)" entry rewritten to reflect Phase 2; Vitest count 14 → 17. |
| `examples/pacific-atoll/README.md` | 2026-10-30 14:30 | Updated (Phase 2): Session F status block + Subsequent-sessions checklist item. Sessions D and E checklist entries gain `(landed)` markers for consistency. |
| `documentation/architecture/auth-bearer-across-iframe.md` | 2026-10-30 14:50 | New (Phase 3): the protocol doc. |
| `documentation/architecture/README.md` | 2026-10-30 14:50 | Updated (Phase 3): Contents table gains the new doc row. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 14:50 | Updated (Phase 3): Session F Change-log block (13 rows). |
| `dev-log/authentication/README.md` | 2026-10-30 14:50 | Updated (Phase 3): chronology "Sessions A–F" bullet with Session F summary. |
