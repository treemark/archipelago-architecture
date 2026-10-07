# Pacific-atoll doc housekeeping + Q3 refresh (Executed 2026-10-07)

## Summary

Markdown-only housekeeping session. Three buckets of
work plus one file-deletion that fell out of the audit.

**1. Dev-log typo fixes.** Three in-folder
references to the historical filename
`pacific-atol-example.md` (missing second "l") —
the file was renamed to `pacific-atoll-example.md`
on 2026-10-07 14:30 in Session 1, but several
body-text references were missed.

- `dev-log/atoll/README.md` line 60: body-text
  reference to the v1 filename; fixed.
- `dev-log/atoll/pacific-atoll-example.md` lines
  168 and 750: body-text references inside
  §"Scope" and §"Acceptance criterion (this
  session)"; both fixed.
- `dev-log/atoll/pacific-atoll-skeleton-session-1.md`
  lines 59 and 131: **reviewed; no edits needed.**
  These references are correctly framed as
  *historical* (pre-rename) filenames — line 59 is
  "X → Y (typo fix)" describing the rename, and
  line 131 is "Renamed from X" recording the
  historical name. Both are intentionally correct.
  The change-log row at line 156 is the audit-trail
  entry for the rename.

The "v3 plan, deferred state until Session 1 lands"
parenthetical at the bottom of `dev-log/atoll/README.md`
was also dropped (Session 1 has long since landed);
the line is now phrased in past tense ("Sessions 1,
2, 3+6, and the port-allocation follow-up have
landed against it").

**2. Repo-doc sweep.** Stale "pending Session 3" /
deleted-`atoll/` / `Master SPA shell` references
patched in the enduring documentation (per the
`pacific-atoll-example.md` plan's §"Follow-up
session 1" deferred-doc-work list):

- `README.md` (repo root) — project tree rewritten
  to drop the `atoll/` subtree and the
  `[pending Session 3]` notes; shows the current
  `examples/pacific-atoll/{atoll-react-ui,
  atoll-spring-service}` shape per pacific-atoll's
  actual layout. The
  `atoll-react-lib` / `atoll-spring-lib` /
  `atoll-pulumi*` rows are dropped (they never
  existed at pacific-atoll's path; the v3 plan
  chose minimal-by-default). The `core/` subtree
  is also updated to reflect the actual per-tier
  shape (`core/react/{atoll,form,pagination,routing}/`
  and `core/spring/{authentication,form,jpa,logger,mockdata,monitor,pagination,web}/`).
- `documentation/modules/README.md` — the two
  "Pending Session 3" rows (in the contents table
  and the module overview) now point at
  `examples/pacific-atoll/` and link the
  `atoll-terminology-and-restructure-plan.md` for
  historical context.
- `documentation/architecture/patterns.md` — the
  naming-convention table's
  `atoll/atoll-spring-lib` and
  `atoll/atoll-react-lib` rows are deleted; a
  post-table note explains that atoll horizontal
  concerns now live in `core/spring/atoll/` and
  `core/react/atoll/`. The artifact-name example
  in the §"Naming Convention" body text below
  the table is updated from a
  `atoll-spring-lib`-shaped example to a
  `core-spring-atoll`-shaped example.
- `documentation/architecture/archipelago-frontend-architecture.md`
  — the `Master SPA shell` table entry in the
  §"Technology Stack Summary" is renamed to
  `Atoll host SPA` (matches the Glossary in
  `fundamentals.md`); the `Monorepo tooling | Nx
  workspace` row is replaced with a
  `Frontend package management | pnpm-workspace
  (per-module)` row that documents the actual
  in-repo pattern. The §"Monorepo and Project
  Structure" section gets a Status callout noting
  that its proposed Nx-monorepo layout is the
  framework-considered-but-not-adopted alternative.
- `documentation/architecture/fundamentals.md` —
  the Glossary §"Pacific-atoll" row is updated:
  the `(root)` parenthetical dropped, the
  `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md`
  citation replaced with the canonical
  `pacific-atoll-example.md` link, the wording
  polished to read as past tense (Session 3 is
  long since executed).
- `documentation/README.md` — new "Documentation
  conventions" section appended that establishes
  the **no line numbers in docs** rule: line
  numbers shift on every edit, so docs use
  stable identifiers (method names, class/type
  names, file paths, section headings, named
  anchors) instead. The rule is documented
  because this session was the trigger.

**3. Q3 (Nx workspace location) close-out.** The
question was raised in 2026-07 against the
pre-2026-10-07 state and had not been updated to
reflect the post-restructure reality. Refreshed
`dev-log/atoll/atoll-open-questions.md` §3 with
the 2026-10-07-correct path references
(`atoll/atoll-react-ui` → `examples/pacific-atoll/atoll-react-ui`),
acknowledgement that **pnpm-workspace is the
active mechanism** (each module is its own
self-contained pnpm workspace; cross-module deps
use `link:`), and **Q3 is now resolved** with
status-quo confirmed: the per-module workspace
pattern stays; the framework's stance is
**workspace-agnostic**; Nx is documented as
considered-and-rejected at this scale (Gradle is
the orchestrator; pnpm is the package manager;
adding Nx would mean two orchestrators
coordinating without paying back at the current
project count). The recommendation text
explicitly lists the three triggers that would
reopen the question.

**4. Aggregator cleanup (file-deletion).** The
empty `core/react/` placeholder package
(`package.json`, `build.gradle`, `tsconfig.json`,
`.pnpmrc`, `.npmrc`, `.gitignore`, `pnpm-lock.yaml`,
`src/index.ts`, `src/api/generated/.gitkeep`) was
deleted. The corresponding `include("core:react")`
in `settings.gradle` was also removed; the four
sub-libraries (`core:react:{form,pagination,routing,atoll}`)
are unaffected. After the change, `:core:react:assemble`
no longer resolves (correct — the project is gone);
`:core:react:atoll:assemble` and
`:examples:pacific-atoll:build` both pass. The
historical `:core:react:assemble` reference in
`dev-log/openapi-static-gen/react-openapi-client-pickup.md`
is a past-tense record of a session and
is left as-is (dev-logs are journals, not
enduring documentation).

## Recommended next steps

- **Session 5** (`core/spring/atoll/` library,
  non-auth BFF cross-cutting concerns) — lands
  next, independent of Session B and unblocks
  Session 7.
- **Session 8** (`core/spring/authentication`
  grows `/api/auth/**` URL surface) — also
  independent; the other Session-7 prerequisite.
- **Session B** (seashell federation per
  `atoll-pagination-federation-plan.md`) —
  prerequisite for Session 4 (mount
  seashell-island).
- **No further housekeeping work scheduled.** The
  enduring docs are now consistent with the
  2026-10-07 state.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react/.gitignore` | 2026-10-07 16:19 | Delete: orphan aggregator-level file (the empty placeholder `core/react/` package has no consumers). |
| `core/react/.npmrc` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `core/react/.pnpmrc` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `core/react/build.gradle` | 2026-10-07 16:19 | Delete: orphan aggregator-level file (the per-tier `core/react/{form,pagination,routing,atoll}/build.gradle` files are unaffected). |
| `core/react/package.json` | 2026-10-07 16:19 | Delete: orphan aggregator-level file (the `core/react/` placeholder package has no `link:` references from any consumer; per-tier `package.json` files are unaffected). |
| `core/react/pnpm-lock.yaml` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `core/react/src/api/generated/.gitkeep` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `core/react/src/index.ts` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `core/react/tsconfig.json` | 2026-10-07 16:19 | Delete: orphan aggregator-level file. |
| `settings.gradle` | 2026-10-07 16:19 | Remove `include("core:react")` (line 22); the four sub-libraries (`core:react:{form,pagination,routing,atoll}`) are unaffected. |
| `README.md` (repo root) | 2026-10-07 16:19 | Project tree rewritten: drop the `atoll/` subtree and the `[pending Session 3]` notes; show `examples/pacific-atoll/{atoll-react-ui, atoll-spring-service}` per pacific-atoll's actual layout. The `core/` subtree is also updated to reflect the actual per-tier shape (`core/react/{atoll,form,pagination,routing}/` and `core/spring/{authentication,form,jpa,logger,mockdata,monitor,pagination,web}/`). |
| `documentation/modules/README.md` | 2026-10-07 16:19 | The two "Pending Session 3" rows (contents table line 15, module overview line 24) now point at `examples/pacific-atoll/`. |
| `documentation/architecture/patterns.md` | 2026-10-07 16:19 | Naming-convention table rows 76–77 (`atoll/atoll-spring-lib`, `atoll/atoll-react-lib`) deleted; the table footer notes that atoll horizontal concerns now live in `core/spring/atoll/` and `core/react/atoll/`. The artifact-name example in the §"Naming Convention" body text below the table is updated from a `atoll-spring-lib`-shaped example to a `core-spring-atoll`-shaped example. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-10-07 16:19 | `Master SPA shell` table entry renamed to `Atoll host SPA`; `Monorepo tooling | Nx workspace` row replaced with `Frontend package management | pnpm-workspace (per-module)` row that documents the actual in-repo pattern. The §"Monorepo and Project Structure" section gets a Status callout noting that its proposed Nx-monorepo layout is the framework-considered-but-not-adopted alternative; the body is preserved for downstream consumers who do choose an Nx-style layout. |
| `documentation/architecture/fundamentals.md` | 2026-10-07 16:19 | Glossary §"Pacific-atoll" row updated: past-tense wording, the `(root)` parenthetical dropped, the canonical `pacific-atoll-example.md` link replaces the `atoll-pacific-atoll-restructure-plan.md` citation. |
| `documentation/README.md` | 2026-10-07 16:19 | New "Documentation conventions" section appended: **no line numbers in docs**; use stable identifiers (method names, class/type names, file paths, section headings, named anchors). The rule was triggered by this session. |
| `dev-log/atoll/README.md` | 2026-10-07 16:19 | Two `pacific-atol-example.md` → `pacific-atoll-example.md` typo fixes (lines 60, 169). The "v3 plan, deferred state until Session 1 lands" line at 168–170 dropped (Session 1 has landed). New chronology entry for this session. |
| `dev-log/atoll/pacific-atoll-skeleton-session-1.md` | 2026-10-07 16:19 | Reviewed; no edits needed. The body-text `pacific-atol-example.md` references at lines 59 and 131 are correctly framed as the *historical* (pre-rename) filename — line 59 is "X → Y (typo fix)" describing the rename, and line 131 is "Renamed from X" recording the historical name. Both are intentionally correct. The change-log row at line 156 is the audit-trail entry. |
| `dev-log/atoll/pacific-atoll-example.md` | 2026-10-07 16:19 | Two `pacific-atol-example.md` → `pacific-atoll-example.md` body-text typo fixes (lines 168, 750). The change-log rows at 877–882 that *describe* the rename are left as-is. |
| `dev-log/atoll/atoll-open-questions.md` | 2026-10-07 16:19 | §3 (Nx workspace location) refreshed: 2026-10-07-correct path references, pnpm-workspace as the active mechanism documented, Q3 closed with status-quo confirmed. |
| `dev-log/atoll/pacific-atoll-doc-housekeeping-session.md` | 2026-10-07 16:19 | New: this file. Session-of-record for the markdown housekeeping + Q3 refresh + aggregator cleanup. Markdown-only except for the `core/react/` file deletions and the `settings.gradle` one-line edit (both explicitly approved in the user message that switched the session to act mode). |

## See also

- [`dev-log/atoll/pacific-atoll-example.md`](pacific-atoll-example.md) — the master plan this session-of-record implements the deferred-doc-work half of (the plan's §"Follow-up session 1" deferred-doc-work list).
- [`dev-log/atoll/pacific-atoll-skeleton-session-1.md`](pacific-atoll-skeleton-session-1.md) — Session 1 of the master plan; this housekeeping session is the second deferred-doc-work pickup after Session 1.
- [`dev-log/atoll/atoll-terminology-and-restructure-plan.md`](atoll-terminology-and-restructure-plan.md) — the prior terminology pass; explains why the `atoll/` root directory and the `atoll/atoll-{react-lib,spring-lib,pulumi*,react-ui,spring-service}` paths are historical.
- [`dev-log/atoll/atoll-open-questions.md`](atoll-open-questions.md) §3 — the Q3 close-out.
- `documentation/architecture/fundamentals.md` §"Glossary" — the canonical atoll-vs-island terminology this session-of-record defers to.
- `documentation/README.md` §"Documentation conventions" — the "no line numbers in docs" rule this session established.
