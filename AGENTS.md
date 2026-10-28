# Agent Workflow and Ground Rules

**Never modify git state without explicit approval:** the user must be in Act mode and must explicitly ask for the action in the current session; agents must not switch branches, move HEAD, create, amend, reset, revert, or push commits, run `git add`, or use `git stash`/`git tag` (create/move/delete) without that explicit approval, and read-only inspection (`git status`, `git log`, `git show`, `git diff`, `git blame`, `git remote -v`) is always permitted.
**README hard gate:** Before relying on any file — whether for planning, summarizing, or editing — you must have read all `.md` files in that file's directory **and** each parent directory up to the project root. This applies during information gathering and planning passes, not only when proposing writes. If you cannot honestly say you have read those Markdown files, you are not allowed to use the file as a source of truth or draw conclusions from it.
**Keep text added to markdown files or source file comments brief and concise to conserve tokens**
**Stop ask the user when unexpected issues arise during ACT mode execution** 
**When acting on steps defined in a markdown file, stop and update the dev-log between each step and then ask for user feedback**
**Edit-tool size limit (verified 2026-07-10 in finance project, same IDE/Cline plugin):** the in-IDE `replace_in_file` and `write_to_file` tools silently clip payloads that exceed roughly **16 KB** (confirmed by bisection: 15.4 KB works, 16.6 KB fails, 50 KB truncates mid-line). Above the threshold the tool may report success but leave the file unchanged, or write a partial result ending mid-line. **Workaround:** for any edit that might exceed the threshold, break it into several smaller `replace_in_file` or `write_to_file` calls, each well under 16 KB. `write_to_file` of a full file is the documented fallback when `replace_in_file` fails 3 times in a row on the same edit; the file must still be under 16 KB to avoid the same clipping. **Always read the file back after each call** to verify the write actually took effect.
**Response-size limit on long plans (observed 2026-08-17, Session 17):** the `plan_mode_respond` (and `attempt_completion`) tools can also be silently truncated mid-bullet if the response is too long. Confirmed concretely when the Session 17 plan was cut off at the second bullet of "Key risks and open questions". **Workaround:** for long plans, end the first `plan_mode_respond` call with a clear "(continued in next message)" marker and issue a follow-up `plan_mode_respond` for the next chunk. Keep each chunk under ~3 KB of prose to stay safely below the threshold.
These guidelines are for AI agents (and humans) making changes in this repo.

## 1. Read-before-edit rule

1. Identify the directory of the file you want to read or change.
2. Read **all `README.md` files** in:
   - that directory, and
   - each parent directory up to the project root
3. Extract constraints:
   - Module purpose and boundaries.
   - Allowed / disallowed dependencies.
   - Any notes about migration or deprecation.

If there is no Markdown guidance in scope, note that explicitly in your plan.

## 2. Architectural values

The framework's opinions on architecture, organisation, and
code style are the source of truth for code review. Before
proposing or accepting a change, read the **Framework values**
section of
[`documentation/architecture/fundamentals.md`](documentation/architecture/fundamentals.md#framework-values).

## 3. Plan format for agents

Every non-trivial change should start with a plan that includes:

- **Scope**: what files and modules you expect to touch.
- **Markdown reviewed**: explicit list of `.md` files you read.
- **Constraints extracted**: one or two bullets per module (intent, allowed deps, special rules).

- Example:

> Plan:
> - Scope: `lumenarium/app/desktop`, wiring new menu actions.
> - Markdown reviewed: `lumenarium/readme.md`, `lumenarium/app/README.md`, `lumenarium/app/desktop/README.md`.
> - Read completeness: no files exceeded the 100,000-character budget; no tool output was truncated.
> - Planned Changes:
>   - 'lumenarium/app/src/main/java/com/appliedvillainy/lumenarium/app/teensy/protocol/RgbFramePayload.java' detailed instructions about the change and why. 
> - Constraints:
>   - JME deps live in `app:desktop`; graphics comes via `:graphics`.

## READMEs scanned — required plan field

For every file you read or intend to change, confirm you have walked the full directory chain and read every `README.md` file in it. List each directory and which `README.md` files were found and read. If a directory had no `README.md` file, state that explicitly so the reader knows you checked.

Example entry:

> - READMEs scanned:
>   - `lumenarium/app/desktop/` — `README.md` (full)
>   - `lumenarium/app/` — `README.md` (full)
>   - `lumenarium/` — `readme.md` (full)
>   - `/` (root) — `README.md` (full), `AGENTS.md` (full)
>   - `build-plugin/` — `README.md` (full)

This field must appear in every plan. If you cannot fill it in honestly, you are not ready to edit.

If you can’t produce a plan at this level, you’re not ready to edit.

## 4. Conflicts and gaps

If you encounter:

- **Conflicting guidance** between Markdowns and source files:
  - Prefer the source for factual truth.
  - Propose a Markdown update that reconciles the conflict.
- **Missing guidance** in a module that clearly needs it:
  - Add or extend the local README with:
    - Module purpose
    - Dependency rules
    - Any migration notes

Do **not** guess architecture; propose docs first, then code.

## 5. Development log

Every session that makes one or more write operations **must** maintain a progress file in `dev-log/`.

### Layout

`dev-log/` is **grouped by feature** into subfolders. Pick the subfolder that matches the work; if no feature fits, use `misc/`. Current subfolders (see `dev-log/README.md` for the full list):

- `pagination/`, `openapi-static-gen/`, `atoll/`, `forms/`, `core/`, `library-publishing/`, `pnpm/`, `misc/`

The single file `dev-log/agents-md-tooling-note.md` lives at the root because `AGENTS.md` links to it by name.

### File naming

- **Continuing an existing session**: write to the same file that was created at the start of the current logical task (identified by topic, e.g. `pagination-end-to-end-plan.md`).
- **New session**: derive the filename from the primary topic of the conversation so far (lowercase, hyphenated, `.md` extension). Place it under the chosen feature subfolder. Example: `pagination-new-rate-limiter.md`.
- When picking a new subfolder, add or update the subfolder's `README.md` with a one-line entry; the top-level `dev-log/README.md` does not need an edit (it lists the subfolders, not the files).

### Required file structure

```markdown
# <Task title>

## Summary

<A running narrative of steps taken so far. Append new paragraphs as work continues — do not overwrite earlier progress.>

## Recommended next steps

<Bulleted list of outstanding work at the time of the last write.>

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `path/to/file` | YYYY-MM-DD HH:MM | Brief description of change |

### Rules

- Update the dev-log file at the end of each task in a session.
- Append to the Summary section rather than replacing it, so the file tells the full story of the session.
- The Change log table must include **every file written or modified** during the session, with the date/time and a one-line description. For dev-log file moves or cross-reference rewrites, list the affected files under their new paths.
- Cross-reference other dev-log entries by their new path, e.g. `dev-log/pagination/pagination-end-to-end-plan.md`.
- If the dev-log file itself does not yet exist, create it before or immediately after the first write operation.
