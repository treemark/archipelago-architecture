# Pacific-atoll restructure (concrete atoll) — Session 3 plan

## Status

**Stub.** This file was created by Session 0
(`atoll-terminology-and-restructure-plan.md`) so the
follow-up session chain is documented. The full plan lands in
Session 3's act-mode execution.

## Summary

Session 3 moves the existing root `atoll/` directory to
`examples/pacific-atoll/`, deletes the empty `*-lib/` siblings,
and creates the `core/<tier>/atoll/` placeholders that the
concrete atoll's horizontal concerns eventually land in.

## Why this session exists

The root `atoll/` directory has been a structural outlier
since the framework's other content moved into `core/` and
`examples/`. Under the new terminology (atoll = a deployment
unit, not a single shell SPA), the directory becomes a
concrete atoll at `examples/pacific-atoll/`. The `*-lib/`
siblings under the old `atoll/` were empty placeholders;
they're deleted. The horizontal concerns that any atoll needs
(federation contracts, MF host chrome, atoll-side auth)
become `core/<tier>/atoll/`.

## Scope (Session 3's act-mode work)

1. **Directory moves**:
   - `git mv atoll/atoll-react-ui examples/pacific-atoll/atoll-react-ui`
   - `git mv atoll/atoll-spring-service examples/pacific-atoll/atoll-spring-service`
   - `git mv atoll/atoll-pulumi examples/pacific-atoll/atoll-pulumi`
   - `git mv atoll/atoll-pulumi-lib examples/pacific-atoll/atoll-pulumi-lib`
2. **Empty-sibling deletions**:
   - `git rm -r atoll/atoll-react-lib` (empty placeholder)
   - `git rm -r atoll/atoll-spring-lib` (empty placeholder)
3. **Root cleanup**:
   - `git rm atoll/build.gradle`
   - `git rm atoll/README.md`
   - The `atoll/` root directory is gone.
4. **`settings.gradle` update**: replace the commented-out
   `atoll:...` includes with `examples:pacific-atoll:...`
   includes. Uncomment the new lines (per the
   `atoll-fundamentals-revisited.md` note that atoll is
   currently commented out).
5. **`core/<tier>/atoll/` placeholder creation**:
   - `core/react/atoll/` — `README.md` describing what will
     eventually live here (federation contracts, MF host
     chrome, atoll-side auth primitives). No source code yet;
     Session A of the atoll-federation work consumes this
     directory once it's real.
   - `core/spring/atoll/` — **deferred**. No content exists;
     no point pre-creating an empty placeholder.
   - `core/pulumi/atoll/` — **deferred**. The atoll pulumi
     stack is IaC-shape, not a library; the horizontal
     pulumi concerns don't exist yet.
6. **Frontend-architecture doc wording update**:
   `documentation/architecture/archipelago-frontend-architecture.md`
   — the line-429 table entry "Master SPA shell | React +
   Vite + `@module-federation/vite` (host)" → "Atoll host SPA
   | React + Vite + `@module-federation/vite` (host)".
   Other "shell" / "host" wording in the doc gets a
   line-by-line pass for terminology consistency.
7. **Repo-root `README.md` project tree update**: drop the
   `atoll/` block; add the `examples/pacific-atoll/` block.
8. **Dev-log file path confirmation**: every reference to
   `atoll/atoll-react-ui/` etc. (in the four files Session 0
   rewrote) resolves to a real file under
   `examples/pacific-atoll/`.

## Acceptance criterion

`./gradlew :examples:pacific-atoll:build` from the repo root
succeeds. `dev-log/atoll/` references all resolve to real
files. `grep -r 'atoll/atoll-' .` (excluding historical
session notes) returns zero hits.

## Ordering

Session 3 lands **last** in the Session 0 → 1 → 2 → 3
chain. Reasoning: the example directory has its final name
(Session 2), the libraries are clean (Session 1), and the
new terminology is documented (Session 0). Session 3 is the
final structural move.

## What this session does NOT do

- Modify any `core/` source. (Session 1 did the cleanup.)
- Rename any example directory. (Session 2.)
- Strip `examples/` references from `core/` comments.
  (Session 1.)
- Update Maven coordinates. (Session 2.)
- Create `core/spring/atoll/` or `core/pulumi/atoll/`
  placeholders. (Deferred until those concerns exist.)
- Wire up `core/react/atoll/` to anything. Session A of the
  federation work does that; Session 3 only creates the
  directory.

## See also

- `dev-log/atoll/atoll-terminology-and-restructure-plan.md` —
  Session 0 plan; documents the chain Session 3 closes.
- `dev-log/atoll/atoll-library-isolation-plan.md` — Session 1.
- `dev-log/atoll/atoll-seashell-island-rename-plan.md` —
  Session 2.
- `dev-log/atoll/atoll-host-shell-mvp-plan.md` — Session A
  of the federation work, which consumes the
  `core/react/atoll/` placeholder Session 3 creates.
