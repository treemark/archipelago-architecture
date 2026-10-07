# Atoll terminology + restructure — Session 0

## Summary

This session lands the **terminology foundation** for the atoll
restructure and documents the four-session plan that follows. It
does **not** move directories or rename packages — those are
Sessions 2 and 3 respectively. It does **not** strip
`examples/` references from `core/` source — that's Session 1.

What Session 0 does:

1. Defines the canonical glossary (atoll, island, horizontal
   concern, concrete instantiation, seashell-island,
   pacific-atoll) in a new "Glossary" section of
   `documentation/architecture/fundamentals.md`.
2. Lifts the **consumer-isolation principle** into a documented
   framework value: a library under `core/` must not reference
   any concrete example in `examples/` from its shipped
   artifacts. This is what justifies Session 1's work as a
   principled cleanup, not a stylistic preference.
3. Rewrites the four dev-log files written earlier this session
   (`atoll-fundamentals-revisited.md`,
   `atoll-host-shell-mvp-plan.md`,
   `atoll-pagination-federation-plan.md`, plus the
   updates to `atoll-scaffolding.md` and
   `atoll-open-questions.md`) to use the new terminology.
4. Updates framework-level READMEs (`README.md` at the repo
   root, `documentation/README.md`,
   `documentation/modules/README.md`,
   `documentation/architecture/overview.md`,
   `documentation/architecture/patterns.md`,
   `documentation/architecture/archipelago-frontend-architecture.md`)
   so the new terms are used consistently across the framework
   docs.
5. Updates `dev-log/atoll/README.md`'s chronology with all the
   new files this session produces.

What this session explicitly does **not** do:

- `git mv` any directory. The directory moves are Session 2
  (`examples/pagination/` → `examples/seashell-island/`) and
  Session 3 (`atoll/` → `examples/pacific-atoll/`).
- Touch any Java/TypeScript source. The package-rename work is
  Session 2; the library-isolation work is Session 1.
- Touch `build-plugin/` test paths. The
  `ConsumerClosureWalkerTest` path fix is Session 2.
- Create `core/<tier>/atoll/` placeholder directories. Those
  land in Session 3 once the concrete atoll move is planned.

The split keeps each session reviewable in isolation. Session 0
is a small, markdown-only pass that establishes the terms every
later session uses. Sessions 1, 2, 3 each touch a different
concern axis (library cleanliness / example rename / concrete
atoll restructure) so their diffs don't overlap.

## Why three follow-up sessions instead of one big one

The work naturally decouples along three axes:

- **Library isolation (Session 1)**: which `core/` files
  reference `examples/`, and what self-sufficient description
  replaces each reference. Independent of directory moves.
- **Concrete rename (Session 2)**: the example directory move,
  Java package migration, Maven coordinate updates, and the
  `build-plugin/` test path fix. Touches `examples/`, `core/`
  consumers (because their tests compile against the example
  package), and `build-plugin/`.
- **Concrete atoll (Session 3)**: the existing `atoll/` root
  directory becomes `examples/pacific-atoll/`. Touches the
  current `atoll/` module, the four dev-log files that
  reference it, and the framework docs that mention the root
  directory.

Each session has a clean blast radius. Session 1's diff is a
list of comment edits in `core/`. Session 2's diff is a directory
move + mechanical package rename + build fix. Session 3's diff
is a directory move + framework-doc edits. None of them require
the other two to land first.

**Library-isolation ordering**: Session 1 lands **first**.
Rationale: stripping `examples/` references from `core/` is a
mechanical, well-scoped cleanup. Doing it before Session 2 means
the library is in a known-clean state when the example directory
moves. If a new `core/` artifact is published between Session 1
and Session 2, it ships clean. The window during which `core/`
source has stale `examples/` references is zero.

## Glossary

The framework's island terminology (already in
`documentation/architecture/fundamentals.md` §"Functional
Organization") is preserved. The new terms fill in the
deployment-unit semantics.

| Term | Definition |
|------|------------|
| **Island** | A single domain application: a UI, a BFF, its data, and its IaC. Today's `core/` and `examples/` directories contain islands. `seashell-island` is an island. |
| **Atoll** | A **deployment unit** that hosts a collection of islands. One atoll = one master SPA (the host) + the islands it federates + the horizontal concerns (auth, routes, chrome) that any deployment with multiple federated islands needs. The metaphor is the literal one — a coral atoll is a ring of islands with shared lagoon. **An atoll is not an island.** |
| **Horizontal concern** | A pattern that crosses island boundaries inside one atoll: federation routes, MF host chrome, the `AuthProvider`-wraps-the-federation-boundary contract. Lives under `core/<tier>/<horizontal-name>/`. Not atoll-specific in the sense of "only one atoll uses this" — generic across all atolls. |
| **Concrete instantiation** | A real, runnable example that exercises the framework's conventions. Lives under `examples/<name>/`. Concrete instantiations are reference implementations, not production targets. |
| **Seashell-island** | The concrete instantiation today called `examples/pagination/`. Renamed in Session 2. The seashells-and-beaches domain, demonstrating `core/spring/pagination` + `core/spring/form` + `core/react/pagination` + `core/react/form` + the auth lib. |
| **Pacific-atoll** | The concrete atoll today living at `atoll/` (root). Moved in Session 3 to `examples/pacific-atoll/`. The reference atoll that demonstrates how an atoll hosts islands (initially: `seashell-island`). |

## Consumer-isolation principle

This is the load-bearing framework value that justifies Session
1's cleanup. It belongs in the framework docs, not just this
dev-log file.

**Statement.** A library under `core/` must not reference any
concrete instantiation in `examples/` from its shipped
artifacts — not in source comments, not in Javadoc/TSDoc, not in
test fixtures, not in READMEs.

**Why.** A consumer of `core/spring/form` (a downstream
archipelago-based monorepo, say) pulls that library into their
own repository. They don't have `examples/seashell-island/` on
their classpath — that directory lives in *this* repo, not
theirs. A Javadoc reference from `FormExceptionHandler` to
`examples/pagination/.../PaginationExceptionHandler.java` is a
broken cross-reference from the consumer's perspective: it
points to code that doesn't exist for them.

The references got into `core/` because the example was the
*first* consumer of the libs and the docs were written from the
author's perspective (which includes the example). "I wrote
this and I can see the example" is not "the consumer of this
library can see the example."

**Where this rule lives in the framework docs.** New bullet in
`documentation/architecture/fundamentals.md` §"Functional
Organization", alongside the existing "type at high levels,
feature at low levels" rule and the "Framework, Not an
Application" rule. The principle is the same family — a
boundary rule between `core/` and `examples/` that constrains
the *content* of `core/` shipped artifacts, not just the
build-time dependency direction.

**What "shipped artifact" means.** Anything that ends up in
the published library:

- Source files (the `.java` / `.ts` themselves).
- Javadoc / TSDoc / inline source comments.
- Test fixtures (test classes and resources).
- README files in the library's directory.
- Generated artifacts (e.g. openapi.json in `build/`, if it's
  published).

**What "reference an example" means.** Any text in a shipped
artifact that names a path under `examples/`, an entity or
file inside an `examples/` directory, or any other
example-specific identifier. The replacement text describes
the *concept* without naming a specific consumer's file path.
Example:

- ❌ Javadoc: `@see examples/pagination/.../ShellFormMetadata`
- ✅ Javadoc: `@see the seashell form consumer for an example
  of a binomial-nomenclature renderer`


## Markdown reviewed (AGENTS.md §3 plan field, mandatory)

- `dev-log/atoll/atoll-fundamentals-revisited.md` (full, in
  context — written earlier this session, this plan rewrites
  it).
- `dev-log/atoll/atoll-host-shell-mvp-plan.md` (full, in
  context — same status).
- `dev-log/atoll/atoll-pagination-federation-plan.md` (full,
  in context — same status).
- `dev-log/atoll/atoll-scaffolding.md` (full, in context —
  historical record; updated by Session 0).
- `dev-log/atoll/atoll-open-questions.md` (full, in context —
  updated by Session 0; Q15 wording revisited).
- `dev-log/atoll/plan-atoll-samples-split.md` (full, in
  context — prior split plan; superseded by this one).
- `atoll/README.md` (full, in context — to be deleted in
  Session 3).
- `atoll/atoll-react-ui/vite.config.ts` (full, in context —
  references in dev-log files affected by terminology shift).
- `examples/pagination/react-ui/src/HomePage.tsx` (full, in
  context — the example stays as-is until Session 2; references
  to `examples/pagination/...` in dev-log files shift to
  `examples/seashell-island/...`).
- `examples/pagination/README.md` (full, in context —
  renaming is Session 2's job, but `examples/pagination/` path
  references in framework docs shift now).
- `documentation/architecture/fundamentals.md` (full, in
  context from prior session — new glossary section + new
  consumer-isolation bullet appended).
- `documentation/architecture/overview.md` (full, in context
  this session — terminology update).
- `documentation/architecture/patterns.md` (full, in context
  this session — terminology update).
- `documentation/architecture/archipelago-frontend-architecture.md`
  (full, in context this session — terminology update).
- `documentation/architecture/README.md` (full, in context
  from prior session — minor wording update).
- `documentation/modules/README.md` (full, in context this
  session — add `atoll/` row, update `core/` and `samples/`
  entries).
- `documentation/README.md` (full, in context this session —
  no structural change, terminology update).
- `README.md` (repo root, full, in context this session —
  project structure tree + terminology update).
- `AGENTS.md` (full, in context this session — unchanged, but
  read for the dev-log rules this session follows).

No file's content was truncated by the read tool during this
session.

## Constraints extracted

- **Consumer-isolation principle is load-bearing.** Any
  rewrite of a `core/` source comment that adds an
  `examples/` reference violates the principle. Session 0's
  updates to `core/` READMEs and `core/` source comments are
  themselves subject to the rule — references to the example
  must use the seashell *concept*, not a `seashell-island/...`
  file path.
- **Markdown-only in this session.** No `git mv`, no `git rm`,
  no source edits outside comments, no `settings.gradle`
  edits, no `package.json` edits. The directory moves and
  package renames happen in Sessions 2 and 3.
- **Terminology shifts affect existing dev-log files.** The
  four files written earlier this session use "atoll" in the
  old sense. They need a terminology pass *before* Sessions 1,
  2, or 3 can reference them, because the three follow-ups
  inherit the terms from Session 0's plan file (this file),
  not from the original four.
- **Dev-log chronology stays in `dev-log/atoll/`.** Per the
  user's direction: `dev-log/pagination/` and `dev-log/forms/`
  are horizontal-feature dev-logs that happen to use
  `examples/seashell-island/` as their working example. They
  stay where they are; only their internal references to
  `examples/pagination/` get updated to
  `examples/seashell-island/` for consistency.


## Planned changes (Session 0, markdown-only)

### 1. `documentation/architecture/fundamentals.md`

- Append a new "Glossary" section at the bottom (above the
  existing "See also" if there is one; otherwise at the end).
  Six terms, table format. Uses the same glossary table from
  this plan file.
- Add a new bullet to the existing "Functional Organization"
  section titled "Consumer-isolation principle": a library
  under `core/` must not reference any concrete instantiation
  in `examples/` from its shipped artifacts (code comments,
  Javadoc/TSDoc, test fixtures, READMEs). Rationale + what
  "shipped artifact" means + what counts as a reference. This
  is the load-bearing rule that justifies Session 1.
- Update any existing mentions of "atoll" (none in this file
  today, verified by search) — no change needed.

### 2. `documentation/architecture/overview.md`

- Replace any use of the term "shell island" with "atoll" if
  present. (None verified, but the search ran against a regex;
  a literal check is Session 0's verify step.)
- The diagram in §"System Architecture" doesn't mention
  atolls; no structural change.

### 3. `documentation/architecture/patterns.md`

- The "Library Publishing" section already lists `core/` and
  the publish plugins. Add a one-sentence note pointing at the
  consumer-isolation principle in `fundamentals.md`.
- No other changes; the dependency-direction rules already
  cover the build-time side of `core/` vs. `examples/`.

### 4. `documentation/architecture/archipelago-frontend-architecture.md`

- Update any use of "host" or "shell" in the island-mounted-
  by section to use "atoll" terminology. The doc is long; a
  careful pass replaces "the shell SPA" with "the atoll's
  host SPA" or "the atoll SPA" where appropriate.
- Update the line 429 table entry "Master SPA shell | React +
  Vite + `@module-federation/vite` (host) | Orchestrates
  island mounting and routing" to "Atoll host SPA | React +
  Vite + `@module-federation/vite` (host) | Orchestrates
  island mounting and routing".
- **Recommendation: defer the line-by-line rewording to
  Session 3** (when the concrete atoll restructure is being
  documented). Session 0 just adds the glossary section to
  `fundamentals.md` and notes that the frontend doc's wording
  needs a pass in Session 3.

### 5. `documentation/modules/README.md`

- Add a row to the "Module Overview" table: `atoll/`
  namespace — documentation-only; concrete atolls live under
  `examples/<name>/`. (In Session 3 the `atoll/` root
  directory is deleted; in Session 0 we leave the row but note
  it's slated for deletion.)
- Add a row for `examples/` (referenced by the new atoll
  entry).
- The existing `core/` row stays; the principle-level rules
  land in `fundamentals.md`.

### 6. `README.md` (repo root)

- Update the project structure tree: the line `atoll/`
  (Shell island) gets renamed to `examples/pacific-atoll/`
  (Concrete reference atoll, slated to move in Session 3).
  Add a one-line note that the move is pending Session 3.
- The `examples/` block stays structurally; the
  `examples/pagination/` entry gets renamed to
  `examples/seashell-island/`, with a one-line note that the
  rename is pending Session 2.
- These edits update the tree to *show the target state* in
  markdown, even though the directories themselves haven't
  moved yet. This is deliberate: the docs describe the
  intended structure, and Session 2/3 bring the filesystem in
  line with the docs.

### 7. `dev-log/atoll/atoll-fundamentals-revisited.md`

- Add a "Terminology updated 2026-09-23" callout near the top,
  pointing at this plan file. The plan file defines the
  canonical terms; this file used the old "atoll = a single
  shell SPA" sense.
- Update inline references from "atoll" (in the old sense) to
  the new terms. Examples:
  - "Atoll today has no auth wiring" → "The concrete atoll
    (pacific-atoll, after Session 3) has no auth wiring".
  - "Atoll is the production-shaped shell" → "pacific-atoll is
    the production-shaped concrete atoll".
- The contracts (router, federation, mount, remote-discovery)
  themselves don't change — the contracts are independent of
  where the things live in the directory tree. Section content
  stays; only the framing changes.

### 8. `dev-log/atoll/atoll-host-shell-mvp-plan.md`

- The plan describes changes to `atoll/atoll-react-ui/`. Under
  the new model, that's `examples/pacific-atoll/atoll-react-ui/`
  (after Session 3). Update every path reference.
- The shared types the plan describes (`RouteRegistry`,
  `RemoteMount`, `RemoteRegistry`) — under the new model
  these live in `core/react/atoll/`. Add a note that Session 3
  establishes this directory, and Session A's plan gets
  re-edited to import from there once it lands.
- The BFF placeholder controller (`atoll-spring-service/`)
  becomes `examples/pacific-atoll/atoll-spring-service/`.
- The atoll README's "via Webpack Module Federation" → "via
  `@module-federation/vite`" correction still lands in
  Session A; under the new model, the atoll README is
  deleted in Session 3, so the correction is moot. Replace
  the README-correction line with "Session 3 deletes the atoll
  README; the Webpack reference dies with it."

### 9. `dev-log/atoll/atoll-pagination-federation-plan.md`

- The plan describes changes to `examples/pagination/`. Under
  the new model, that's `examples/seashell-island/` (after
  Session 2). Update every path reference.
- The plan's "one exposed module: `./HomePage`" decision
  stands; the federation manifest URL changes from
  `http://localhost:5173/remoteEntry.js` to whatever Session
  2's act-mode session decides (probably the same URL, but
  on the renamed directory).
- Add a note that the host's `remotes.json` (Session A's
  file) gets the URL updated as part of Session A's act-mode
  execution.

### 10. `dev-log/atoll/atoll-scaffolding.md`

- Append a "Subsequent decisions" subsection (already exists
  from this session's earlier work) with a "Terminology and
  restructure (2026-09-23)" pointer to this plan file. The
  historical record above stays untouched.
- The "Subsequent decisions" section's reference to "Session
  A plan" and "Session B plan" stays valid — the file
  pointers survive the rename.

### 11. `dev-log/atoll/atoll-open-questions.md`

- Q15 (added this session): "extract `federationShared` to
  `core/core-react-lib`" → reword to "establish
  `core/react/atoll/` as the canonical home for atoll-shaped
  React concerns (federation contracts, MF host chrome, the
  shared `AuthProvider`-for-atolls)". The underlying need
  ("single source of truth for shared singletons") survives
  the rename.
- Q2 (closed earlier this session): the answer already says
  "dev `remotes.json` + BFF-mediated SSM". Under the new
  terminology, "atoll SPA" is the right term (replacing
  "shell"). Update the wording.
- Add a new top-level entry "Q16: Consumer-isolation
  cleanup. Reference: Session 1's plan file. Closed by
  Session 1." (Once Session 1 lands, this entry becomes
  closed; for now it tracks the upcoming work.)
- No other Q's change.

### 12. `dev-log/atoll/README.md`

- Append to the chronology: this session (Session 0),
  `atoll-terminology-and-restructure-plan.md`. Future entries
  for Sessions 1, 2, 3 added by those sessions.


## Follow-up sessions (Session 0 documents these; does not execute them)

### Session 1 — Library isolation (consumer-isolation cleanup)

**Scope**: `core/` source comments, Javadoc/TSDoc, test
fixtures, and READMEs. **No directory moves, no `git rm`.**

**Plan file** (created by this Session 0 act-mode execution):
`dev-log/atoll/atoll-library-isolation-plan.md`. Contents to
include:

- The exact list of `examples/` references in `core/` source
  (currently found in:
  - `core/react/pagination/README.md`
  - `core/react/pagination/src/adapter.ts`
  - `core/react/form/README.md`
  - `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormErrorResponse.java`
  - `core/spring/form/src/main/java/com/archipelago/core/form/web/FormExceptionHandler.java`
  - `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java`
  - `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java`
  - and any others surfaced by `grep -r 'examples/' core/`).
- For each reference, the replacement text (concept-only, no
  path).
- The verify step: `grep -r 'examples/' core/` returns
  nothing.
- Acceptance: a downstream consumer can read `core/` source
  without seeing any reference to a specific consumer's
  filesystem layout.

**Ordering**: Session 1 lands **first**. Reasoning in the
"Library-isolation ordering" subsection above.

### Session 2 — Seashell-island rename (concrete example rename)

**Scope**: directory move, Java package migration, Maven
coordinate updates, `build-plugin/` test path fix.

**Plan file** (created by this Session 0 act-mode execution):
`dev-log/atoll/atoll-seashell-island-rename-plan.md`. Contents
to include:

- The `git mv` command: `git mv examples/pagination/
  examples/seashell-island/`.
- The directory-internal renames:
  `examples/pagination/spring-service/` →
  `examples/seashell-island/seashell-island-spring-service/`,
  `examples/pagination/react-ui/` →
  `examples/seashell-island/seashell-island-react-ui/`,
  `examples/pagination/build.gradle` →
  `examples/seashell-island/build.gradle` (no rename).
  Same shape for the `react-ui` and `spring-service`
  submodules.
- The Java package migration:
  `com.archipelago.pagination.example.*` →
  `com.archipelago.seashell.example.*`. Update every source
  file, every test file, every `package` declaration, every
  import statement. The `staticOpenApi.controllerPackages`
  Gradle DSL entry in `examples/pagination/spring-service/build.gradle`
  (which has `com.archipelago.pagination.example` as the
  package prefix) gets updated to
  `com.archipelago.seashell.example`.
- The Maven coordinate update: the published artifact name
  becomes
  `archipelago-architecture-examples-seashell-island-seashell-island-spring-service`.
  The framework's
  Gradle hierarchy-name convention (per
  `documentation/architecture/patterns.md` §"Naming
  Convention") handles this automatically once the directory
  names are correct; no plugin code change.
- The `build-plugin/` test path fix:
  `ConsumerClosureWalkerTest.java`'s `EXAMPLE_CLASSES_DIR`
  constant becomes
  `"../examples/seashell-island/seashell-island-spring-service/build/classes/java/main"`,
  and its `CONTROLLER_PACKAGES` constant becomes
  `Collections.singletonList("com.archipelago.seashell.example")`.
- The `settings.gradle` update: the `include(...)` lines for
  `examples:pagination:spring-service` and
  `examples:pagination:react-ui` become
  `examples:seashell-island:seashell-island-spring-service`
  and `examples:seashell-island:seashell-island-react-ui`.
- The `examples/pagination/README.md` →
  `examples/seashell-island/README.md` move; content
  reviewed for terminology consistency (mostly already
  correct; rename any `pagination` references that are
  actually about the island concept).
- Dev-log `examples/pagination/` path updates in
  `dev-log/pagination/` and `dev-log/forms/` — mechanical
  `sed` of `examples/pagination/` →
  `examples/seashell-island/` in those files.

**Verify**: `./gradlew :examples:seashell-island:build` from
the repo root succeeds; `./gradlew :build-plugin:test`
succeeds (the renamed `ConsumerClosureWalkerTest` finds the
renamed example classes).

### Session 3 — Pacific-atoll restructure (concrete atoll)

**Scope**: the existing root `atoll/` directory becomes
`examples/pacific-atoll/`; the four follow-up dev-log files
get re-edited to point at the new paths; `core/<tier>/atoll/`
placeholders get created.

**Plan file** (created by this Session 0 act-mode execution):
`dev-log/atoll/atoll-pacific-atoll-restructure-plan.md`.
Contents to include:

- The `git mv` commands:
  - `git mv atoll/atoll-react-ui examples/pacific-atoll/atoll-react-ui`
  - `git mv atoll/atoll-spring-service examples/pacific-atoll/atoll-spring-service`
  - `git mv atoll/atoll-pulumi examples/pacific-atoll/atoll-pulumi`
  - `git mv atoll/atoll-pulumi-lib examples/pacific-atoll/atoll-pulumi-lib`
- The deletions: `atoll/atoll-react-lib/` (empty placeholder,
  no content), `atoll/atoll-spring-lib/` (empty placeholder,
  no content). `git rm -r` for both.
- The root cleanup: `git rm atoll/build.gradle`,
  `git rm atoll/README.md`. The `atoll/` root directory is
  gone.
- The `settings.gradle` update: replace the commented-out
  `atoll:...` includes with `examples:pacific-atoll:...`
  includes. Per the `atoll-fundamentals-revisited.md` note,
  atoll is still commented out in `settings.gradle` —
  Session 3 uncomments the new `examples:pacific-atoll:*`
  lines.
- The `core/<tier>/atoll/` placeholder creation. Per the
  recommendation in earlier discussion: only
  `core/react/atoll/` is created now (it's where the
  federation contracts land). `core/spring/atoll/` is
  deferred until there's real content. Each placeholder
  directory has a `README.md` explaining what will eventually
  live there.
- The dev-log file path updates: every reference to
  `atoll/atoll-react-ui/` becomes
  `examples/pacific-atoll/atoll-react-ui/`, etc. The four
  dev-log files Session 0 rewrote are the canonical
  references; Session 3 just confirms they survived Session 2.
- The frontend architecture doc's "Master SPA shell" →
  "Atoll host SPA" wording update (deferred from Session 0).
- The repo-root `README.md` project tree update: drop the
  `atoll/` block, add the `examples/pacific-atoll/` block.

**Verify**: `./gradlew :examples:pacific-atoll:build` from the
repo root succeeds; `dev-log/atoll/` references all resolve to
real files.

## What this session does NOT do

- `git mv` any directory. Sessions 2 and 3.
- Touch any Java/TypeScript source. Sessions 1 and 2 (the
  former for comment cleanup, the latter for package rename).
- Touch `build-plugin/` test paths. Session 2.
- Create `core/<tier>/atoll/` placeholder directories.
  Session 3.
- Uncomment `atoll:` from `settings.gradle`. Session 3
  uncomments `examples:pacific-atoll:`.
- Modify `dev-log/pagination/` or `dev-log/forms/` content
  beyond path-rename mechanical updates in Session 2.
- Add new dependencies to any module. No `package.json`
  edits.

## Recommended next steps

- **Verify locally (Session 0's verify step):**
  1. `grep -r 'examples/pagination' dev-log/atoll/` returns
     zero hits after the rewrite (the term is fully
     replaced with `examples/seashell-island/`).
  2. `grep -r 'examples/' core/` is unchanged from
     before Session 0 (Session 1's job, not Session 0's).
  3. `git diff --stat` shows changes only in markdown
     files (no `git mv`, no Java/TypeScript edits).
  4. The four new "planned changes" subsections above have
     corresponding edits in the target files.
  5. The glossary section is present in
     `documentation/architecture/fundamentals.md` and
     contains the six terms in the order defined in this
     plan.
  6. The consumer-isolation bullet is present in the
     "Functional Organization" section of
     `documentation/architecture/fundamentals.md`.

- **Session 0 leaves for Session 1:**
  - A canonical glossary in the framework docs.
  - A documented consumer-isolation principle.
  - Four dev-log files rewritten with new terminology.
  - Framework-level READMEs updated.
  - Three follow-up plan files documented (Sessions 1, 2,
    3) — to be created in this same act-mode session.

- **Risks and open questions:**
  - **Dev-log `pagination` references in
    `dev-log/authentication/`**. The auth foundation's
    session-2 plan (`authentication-pagination-integration-plan.md`)
    references `examples/pagination/`. The user directed
    that `dev-log/pagination/` and `dev-log/forms/` get
    path-rename updates in Session 2; the same mechanical
    update applies to `dev-log/authentication/`. Session 0
    doesn't touch `dev-log/authentication/` content; Session
    2's path-update pass covers it.
  - **Five existing dev-log folders that might reference
    the example** (`atoll`, `pagination`, `forms`,
    `authentication`, `core`, `misc`). Each gets a different
    level of attention. Session 0 only touches `atoll/`.
    Session 2 path-updates `pagination/`, `forms/`,
    `authentication/`, `core/`, `misc/`. The user confirmed
    `pagination/` and `forms/` content stays; only path
    references get renamed.
  - **The consumer-isolation principle is new**. Session 1
    validates it against the existing `core/` source. If
    any reference can't be cleanly replaced with a
    concept-only description, that's a finding Session 0
    should have surfaced — but Session 1 will discover it
    if Session 0 misses it.
  - **Four dev-log file rewrites is a lot of work in one
    session**. If the rewrites balloon (because the
    terminology shift is more invasive than expected),
    Session 0 can be split: Session 0a (glossary +
    principle + framework docs) and Session 0b (dev-log
    rewrites). The split point is the "Planned changes"
    section of this plan: items 1–6 are 0a; items 7–12
    are 0b.


## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-terminology-and-restructure-plan.md` | 2026-09-23 18:35 | New: Session 0 plan. Defines the canonical glossary (atoll, island, horizontal concern, concrete instantiation, seashell-island, pacific-atoll). Lifts the consumer-isolation principle into a documented framework value. Documents the rewrite plans for the four existing dev-log files (Session 0's actual act-mode work) and the three follow-up sessions (1: library isolation; 2: seashell-island rename; 3: pacific-atoll restructure) that Session 0 documents but does not execute. Markdown-only. |
| `dev-log/atoll/atoll-library-isolation-plan.md` | 2026-09-23 18:35 | Stub: Session 1 plan. Lists the `examples/` references in `core/` source that get stripped. The full plan lands in Session 1's act-mode execution. Stub created so Session 0 documents the full chain. |
| `dev-log/atoll/atoll-seashell-island-rename-plan.md` | 2026-09-23 18:35 | Stub: Session 2 plan. Lists the directory moves, package migration, Maven coordinate updates, and `build-plugin/` test fix. Full plan in Session 2's act-mode. |
| `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md` | 2026-09-23 18:35 | Stub: Session 3 plan. Lists the `atoll/` → `examples/pacific-atoll/` moves, the empty-`*lib/` deletions, the `core/<tier>/atoll/` placeholder creation, the frontend-architecture doc wording update. Full plan in Session 3's act-mode. |
| `documentation/architecture/fundamentals.md` | 2026-09-23 18:35 | Append: new "Glossary" section (six terms from this plan) + new "Consumer-isolation principle" bullet in the "Functional Organization" section. |
| `documentation/architecture/overview.md` | 2026-09-23 18:35 | Minor: terminology update — replace any "shell island" with "atoll" if present. |
| `documentation/architecture/patterns.md` | 2026-09-23 18:35 | Minor: one-sentence note in "Library Publishing" pointing at the consumer-isolation principle in `fundamentals.md`. |
| `documentation/modules/README.md` | 2026-09-23 18:35 | Add `atoll/` and `examples/` rows to the Module Overview table. |
| `README.md` (repo root) | 2026-09-23 18:35 | Project tree: rename `atoll/` block to `examples/pacific-atoll/`, rename `examples/pagination/` to `examples/seashell-island/`. Note that directory moves happen in Sessions 2 and 3. |
| `dev-log/atoll/atoll-fundamentals-revisited.md` | 2026-09-23 18:35 | Terminology pass: add a "Terminology updated 2026-09-23" callout; update inline references from old-sense "atoll" to the new terms. Section content (contracts) unchanged. |
| `dev-log/atoll/atoll-host-shell-mvp-plan.md` | 2026-09-23 18:35 | Terminology pass: rename every `atoll/atoll-react-ui/` reference to `examples/pacific-atoll/atoll-react-ui/`, every `atoll-spring-service/` reference to `examples/pacific-atoll/atoll-spring-service/`. Add note that shared types move to `core/react/atoll/` in Session 3. The atoll-README Webpack-correction line is moot under Session 3's deletion; replace accordingly. |
| `dev-log/atoll/atoll-pagination-federation-plan.md` | 2026-09-23 18:35 | Terminology pass: rename every `examples/pagination/` reference to `examples/seashell-island/`. |
| `dev-log/atoll/atoll-scaffolding.md` | 2026-09-23 18:35 | Append "Terminology and restructure (2026-09-23)" pointer to this plan file. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-09-23 18:35 | Q15 reword: `core/core-react-lib` → `core/react/atoll/`. Q2 wording: "shell SPA" → "atoll SPA". Add new Q16 entry for Session 1's consumer-isolation cleanup. |
| `dev-log/atoll/README.md` | 2026-09-23 18:35 | Chronology: append this session (Session 0) and the three follow-up session stubs. |
