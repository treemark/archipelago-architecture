# Plan: atoll ↔ samples/hello-atoll split (markdown-only pass)

## Goal of this session (per user)

Start with the **markdown documentation only**. No file moves, no `git mv`,
no Gradle changes, no publishing changes. Reconcile the existing markdown
with the new boundary the user wants:

- `atoll/` should keep generically useful shell-island *conventions*
  (libraries, patterns, plugin-friendly directory shape).
- `samples/hello-atoll/` should host the *concrete* container definitions
  (the master SPA, the BFF with its controllers, the IaC stack).

Concrete code moves happen in a later session. This session is doc-only
so the team can review the proposed boundary and naming before any
directory surgery.

## What the existing markdown says (corroboration)

The user's request is **fully aligned** with the existing guidance. No
conflicts found. Key citations:

- `documentation/architecture/fundamentals.md` line 85–95 — "Framework,
  Not an Application": *"Islands in this repository are for demonstration
  only… No implementation-specific logic belongs here. Business domains,
  product features, RBAC rules, authentication strategies, and other
  application concerns must live in consumer repositories."*
- `atoll/README.md` line 49–51 — already states *"Atoll follows the
  framework, not an application rule… The BFF endpoints are illustrative
  reference implementations; production shared infrastructure lives in
  consumer repos."*
- `documentation/architecture/patterns.md` line 79 — *"The framework never
  hardcodes any consumer-specific value; every name comes from the Gradle
  project hierarchy."*
- `dev-log/library-publishing/library-publishing-to-github-packages.md` "Recommended next
  steps" — *"Add a `samples/` directory (separate session, tracked in the
  open-questions file)."*

So the markdown already declares the rule; the practice hasn't followed.
This session aligns practice-on-paper with rule-on-paper.

## READMEs scanned (AGENTS.md §3 plan field, mandatory)

For every directory whose docs I'll touch:

- `atoll/` — `README.md` (full, in context), `.gitignore` (full, in
  context). No other README in this dir.
- `/` (repo root) — `README.md` (full, in context), `AGENTS.md` (full,
  in context via global.md). No `readme.md` lowercase variant found.
- `documentation/` — `README.md` (full, in context).
- `documentation/architecture/` — `README.md` (full, in context).
- `documentation/architecture/fundamentals.md` — full, in context.
- `documentation/architecture/overview.md` — full, in context.
- `documentation/architecture/patterns.md` — full, in context.
- `documentation/architecture/archipelago-frontend-architecture.md` —
  full, in context.
- `documentation/development/` — `README.md` (full, in context).
- `documentation/development/setup.md` — full, in context.
- `documentation/development/workflow.md` — full, in context.
- `documentation/modules/` — `README.md` (full, in context).
- `documentation/modules/core/` — `README.md` (full, in context). No
  `atoll/` module doc exists yet — I will propose adding one in the
  follow-up plan.
- `build-plugin/` — `README.md` (full, in context).
- `dev-log/` — `atoll-open-questions.md`, `atoll-scaffolding.md`,
  `library-publishing-to-github-packages.md`,
  `pnpm-workspace-react-package-issue.md`,
  `2026-07-30-pnpm-workspace-resolution.md`,
  `agents-md-tooling-note.md` — all full, in context.

No file's content was truncated by the read tool (all under 100k chars;
largest is `atoll-scaffolding.md` at 206 lines, then
`2026-07-30-pnpm-workspace-resolution.md` at 930 lines — both fully
read).

## What "concrete" vs "generically useful" looks like in atoll today

This is the analysis that drives the markdown changes. No code moves
this session — just classification so the markdown can describe the
post-split state correctly.

| Today (`atoll/`)         | Verdict           | Reasoning                                                      |
|--------------------------|-------------------|----------------------------------------------------------------|
| `atoll-react-ui/`        | **Concrete**      | `ShellFrame.tsx`, `main.tsx`, `vite.config.ts`, `index.html`  |
|                          |                   | are an instance of a master shell SPA. Not reusable as-is.     |
| `atoll-spring-service/`  | **Concrete**      | `CurrentUserController` (`/api/shell/user/me`),                |
|                          |                   | `PermissionsController` (`/api/shell/permissions/me`),         |
|                          |                   | `AlertsController` (`/api/shell/alerts`), `application.yml`    |
|                          |                   | named `atoll-shell-service` — all application concerns.        |
| `atoll-spring-lib/`      | **Mixed →         | `Permission` enum has hard-coded app-specific constants       |
|                          |   concrete**      | (`SHELL_VIEW`, `SHELL_ADMIN`, `ALERTS_DISMISS`,                |
|                          |                   | `NAV_CUSTOMIZE`). `Alert`/`AlertSeverity` are generic value    |
|                          |                   | objects but the package convention `com.archipelago.atoll.*`  |
|                          |                   | ties them to the atoll app, not a framework library.           |
| `atoll-react-lib/`       | **Empty**         | `index.ts` is `export {};` only. No content to classify.        |
| `atoll-pulumi-lib/`      | **Empty**         | `Stack.java` is a `private Stack() {}` placeholder.             |
| `atoll-pulumi/`          | **Concrete (when  | Empty `Stack.java` now, but a real Pulumi stack would be       |
|                          |   populated)**    | island-specific infrastructure.                                |

**Decision on the empty placeholders.** Per user direction earlier in
this session, **delete the three empty placeholders**
(`atoll-react-lib`, `atoll-pulumi-lib`, `atoll-pulumi`) and keep
`samples/hello-atoll/` to **only the three tiers with real content**
(`react-ui`, `spring-service`, `spring-lib`). `atoll/` is left as a
namespace containing only `build.gradle` + `README.md` describing the
shell-island convention role. This keeps the framework repo from
holding placeholders that look like content but are empty.

## Markdown changes this session (the actual work)

The following files are **written or rewritten in this session**. All
edits are markdown only. No `.java`, `.ts`, `.gradle`, or directory
moves.

1. **`atoll/README.md`** — rewrite.
   - Old framing: "Atoll is the Archipelago shell island. It hosts the
     master SPA…". Implies the atoll directory *is* the shell.
   - New framing: "The `atoll/` directory is a **namespace** for the
     **shell-island conventions** the framework recommends. Concrete
     shell deployments live in `samples/hello-atoll/`. This directory
     exists to hold the documentation and any future convention-only
     artefacts (e.g. an `archipelago.shell` plugin, a
     `shell-*-conventions` library, or a `ScaffoldIslandPlugin` archetype
     for shells)."
   - New structure: `atoll/build.gradle` (one-line: applies
     `archipelago.island` and documents the namespace role) +
     `atoll/README.md`. **No tier submodules** (the three empty
     placeholders are deleted in the follow-up session).
   - New "Dependency Rules" section restates the framework-not-app rule
     and points readers to `samples/hello-atoll/` for concrete code.
   - New "How to add a shell to your own project" section: apply
     `archipelago.react-container` for the SPA, `archipelago.spring-service`
     for the BFF, etc. References `ScaffoldIslandPlugin` for full
     automation.

2. **`README.md`** (root) — update the project structure tree.
   - Replace the inline `atoll/` block with a pointer to the new
     `samples/hello-atoll/` directory.
   - Add a new `samples/` block (just a one-liner description for now;
     detailed content lives in `samples/hello-atoll/README.md`).
   - Add a `dev-log/atoll/plan-atoll-samples-split.md` link in the
     "Documentation" block? No — dev-log is internal session history,
     not user-facing docs. Skip.

3. **`documentation/architecture/README.md`** — small wording fix.
   - Line 28: *"Shell Island (name TBD): A separate island (not core)
     will host shared containers such as the master shell SPA…"*
   - Replace with: *"Shell Island namespace: `atoll/` is the
     framework-side namespace for the shell-island conventions. The
     reference shell implementation lives at
     `samples/hello-atoll/`. New shells in consumer repos apply the
     same `archipelago.*` plugins."*

4. **`documentation/architecture/fundamentals.md`** — strengthen the
   "Framework, Not an Application" section.
   - Add a one-sentence example calling out the atoll ↔ hello-atoll
     split as the canonical pattern: *"Reference islands in this repo
     always live under `samples/<name>/`; the `atoll/`, `core/`, and
     other top-level directories hold only libraries, conventions, and
     documentation."*
   - Add a "What goes in a `samples/` island vs. what stays in the
     framework" sub-bullet list. Two or three bullets.

5. **`documentation/architecture/overview.md`** — the whole file
   currently describes a Kotlin project tree (lines 28–40 and 70–80).
   That's stale and unrelated to the atoll split, but it is *in the
   same directory chain* as files I'd touch, so I should at minimum
   add a "samples and references" section pointing to the new layout.
   - New section: "Reference Islands (`samples/`)" — short, links to
     `samples/hello-atoll/README.md`.
   - Out of scope for this session: rewriting the stale Kotlin
     sections. Tracked as a separate follow-up.

6. **`documentation/architecture/patterns.md`** — minor.
   - Line 79 already says "The framework never hardcodes any
     consumer-specific value; every name comes from the Gradle project
     hierarchy." This is exactly the rule that lets
     `samples/hello-atoll/hello-atoll-spring-service` get the right
     artifact name without framework code changes. Add a one-sentence
     example reference: *"For example, the reference shell at
     `samples/hello-atoll/hello-atoll-spring-service` publishes as
     `com.archipelago:archipelago-architecture-samples-hello-atoll-hello-atoll-spring-service`
     with no plugin code change."*

7. **`documentation/architecture/archipelago-frontend-architecture.md`**
   — no change this session. The frontend architecture doc is
   framework-shape-only (it describes the convention, not any specific
   atoll project). Re-evaluated; the line 119 *"An Nx monorepo is
   recommended…"* example tree is still valid as an example. Will
   revisit when we touch Nx in the follow-up session.

8. **`documentation/modules/README.md`** — small wording fix.
   - Add `atoll/` and `samples/` to the module table. Currently the
     table only lists `core/` and `build-plugin/`. The new table:
     - `core/` — Foundational Island (library only).
     - `atoll/` — Shell-island convention namespace (library and
       documentation only; no concrete containers).
     - `samples/` — Concrete reference islands. Currently
       `hello-atoll/` (the reference shell).
     - `build-plugin/` — Gradle plugin definitions.
   - Add a new subdirectory in `documentation/modules/`:
     `documentation/modules/atoll/` and
     `documentation/modules/samples/`. Initial contents: pointer
     READMEs to the existing `atoll/README.md` and
     `samples/hello-atoll/README.md`.

9. **New file: `samples/README.md`** — directory creation, initial
   contents.
   - What `samples/` is for: concrete reference islands that
     demonstrate the framework's conventions, kept separate from the
     framework libraries so application concerns never leak into the
     framework.
   - The "framework not an application" rule restated.
   - List of samples: currently just `hello-atoll/`.
   - Conventions for adding a new sample: each `samples/<name>/` is a
     full Gradle island (applies `archipelago.island`); naming
     follows `<name>-<tier>` like any island; published Maven/npm
     coordinates flow through the same plugin path with no code
     change.

10. **New file: `samples/hello-atoll/README.md`** — directory
    creation, initial contents.
    - What `hello-atoll` is: a "hello world" shell island that
      demonstrates the framework's atoll-shape (master SPA + BFF +
      IaC). It is **the only reference shell** in this repo; new
      shells in consumer repos start from this template and replace
      the placeholders.
    - Structure: lists the 3 tiers that will be in the sample
      (`hello-atoll-react-ui`, `hello-atoll-spring-service`,
      `hello-atoll-spring-lib`).
    - What's in each tier at the level the markdown can describe
      before the code move: the SPA's `ShellFrame.tsx` chrome, the
      BFF's three shell-frame endpoints, the spring-lib's
      `Permission` enum and `Alert`/`AlertSeverity` types.
    - Build commands (`./gradlew :samples:hello-atoll:build`).
    - Note: the directory is created in the follow-up session; the
      README is created now (empty README or note that the directory
      will be populated shortly). I prefer **note that the directory
      will be populated shortly** so the markdown describes the
      target state.

11. **`dev-log/atoll/atoll-open-questions.md`** — close Q1, Q3, Q7, Q11
    where the answer is now defined, and add a new top-level
    open-question referencing this plan.
    - Q1 (bundler): unchanged — already DECIDED, no action.
    - Q3 (BFF→UI wiring): already closed by the 2026-07-30 pnpm
      session. No change.
    - Q7 (`npm_install` → pnpm task names): closed by the 2026-07-30
      pnpm session. No change.
    - Add a new question: *"The atoll directory currently contains a
      mix of framework-shape libraries and concrete shell
      deployments. A planned split moves the concrete
      containers to `samples/hello-atoll/`. See
      `dev-log/atoll/plan-atoll-samples-split.md` for the markdown
      plan and the follow-up code-move session."*
    - Status: open until the code-move session lands.

12. **`dev-log/atoll/atoll-scaffolding.md`** — no edits. It is historical
    record of the original atoll scaffolding. The new
    `samples/hello-atoll/` build session will create a *new* dev-log
    file (`dev-log/samples-hello-atoll-scaffolding.md` or similar) so
    the two events are chronologically distinct.

## What this session does NOT do

- No `git mv` of any source tree.
- No changes to `settings.gradle`, `build.gradle`, or any
  `build-plugin/` source.
- No changes to `gradle.properties`.
- No changes to any `.java`, `.ts`, or `.gradle` file.
- No new directory creation on disk (the markdown changes use
  forward-references; the actual directories are created in the
  follow-up session).
- No changes to `core/`, `build-plugin/`, or any existing tier
  README that doesn't need updating.
- No new dev-log entry other than this plan file.
- No new tests.

## Open question for the user before we proceed

I need a decision on one point before the markdown write phase. The
follow-up code-move session will need it, and it affects what the
markdown says *now*. The user can answer this in the next message.

- **Where does `Alert` / `AlertSeverity` go?** They are reusable value
  objects (an alert has an id, a severity, a message, a timestamp)
  with no atoll-specific fields. Two options:
  - (A) **Move to the sample BFF** (`samples/hello-atoll/hello-atoll-spring-lib`)
    and the sample's domain. Treats them as sample-domain types.
  - (B) **Move to `core/core-spring-lib`** as framework-level value
    objects. Treats them as generally useful to any BFF that needs
    to surface alerts.

  My recommendation is **(A)** because (1) they live under the
  `com.archipelago.atoll.spring.alerts` package today and have no
  precedent in `core/`, (2) the "shell-frame alerts" use case is
  shell-specific, and (3) pulling them into `core` would invite
  consumer repos to depend on `core` for application-shaped DTOs
  instead of defining their own. The user can override.

## Verification after the markdown changes

- Re-read each touched file in full (the AGENTS.md 16KB tool limit
  applies; my edits are well under that).
- Diff against git to confirm only markdown files were modified.
- Ensure no other file in the workspace was touched.
-