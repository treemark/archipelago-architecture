# AGENTS.md tooling note for ask_followup_question

## Summary

The Cline `ask_followup_question` tool is broken in this environment (it throws `a.includes is not a function` on every call). The global Cline rules already documented this at `~/Documents/Cline/Rules/global.md`, but the repo's own `AGENTS.md` did not, so an agent working only from the repo file would not know to avoid the tool. Added a new top-level section "## Tooling note: ask_followup_question" to `/AGENTS.md`, placed right after the introductory bullet list and before "## 1. Read-before-edit rule", mirroring the global rule's wording. When the broken tool is needed for user input, agents are now instructed to ask in plain text via `plan_mode_respond` instead.

## Recommended next steps

- None outstanding. If the Cline plugin is later patched so `ask_followup_question` works again, remove (or update) the section in both `AGENTS.md` and the global rules file.
- Consider whether other agent-facing tooling notes (e.g. known-bad MCP tools) should also be captured in `AGENTS.md` going forward.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `AGENTS.md` | 2026-07-30 13:09 | Added "## Tooling note: ask_followup_question" section directing agents to use `plan_mode_respond` instead of the broken `ask_followup_question` tool. |
| `dev-log/agents-md-tooling-note.md` | 2026-07-30 13:09 | Created this dev-log entry per Section 5 of `AGENTS.md`. |
