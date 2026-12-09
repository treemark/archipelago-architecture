# Untrack the generated Seashell TS client

## Summary

Three generated files under
`examples/seashell-island/react-ui/src/api/generated/default/services/`
(`hello.gen.ts`, `index.ts`, `seashell.gen.ts`) were tracked in git, so every
`./gradlew clean` surfaced them as unstaged deletions. Root cause: commit
`2d0110b` ("Session 2: rename examples/pagination to examples/seashell-island")
committed the generated tree **and** added the `src/api/generated/` ignore rule in
the same commit. `.gitignore` never applies to paths already in the index, so the
rule had no effect on them.

`archipelago.react-typescript-client` wires `clean → cleanTsClient`, which wipes
`src/api/generated/<spec>/` and re-creates only `.gitkeep` — hence the deletions
appeared on the first clean after that commit and persisted as
`" D"` entries until the index was updated.

Fix: `git rm --cached` on the three paths (index only). The ignore rule and the
`.gitkeep` placeholders are unchanged, `generateTsClient` still regenerates the
tree, and `react-container`'s `assemble` depends on it, so nothing is lost.
The other consumers (`core/react/form`, `core/react/pagination`,
`examples/pacific-atoll/atoll-react-ui`) only ever tracked `.gitkeep` and were
unaffected.

## Recommended next steps

- Nothing outstanding for this fix.
- Optional hardening: a "never commit `src/api/generated/**`" line in the local
  `react-ui` README; the plugin already patches `.gitignore` idempotently
  (`TypescriptClientSupport.ensureGitignore`).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/react-ui/src/api/generated/default/services/hello.gen.ts` | 2026-12-08 21:19 EST | Untracked via `git rm --cached` |
| `examples/seashell-island/react-ui/src/api/generated/default/services/index.ts` | 2026-12-08 21:19 EST | Untracked via `git rm --cached` |
| `examples/seashell-island/react-ui/src/api/generated/default/services/seashell.gen.ts` | 2026-12-08 21:19 EST | Untracked via `git rm --cached` |
| `dev-log/openapi-static-gen/untrack-generated-ts-client.md` | 2026-12-08 21:19 EST | New session entry |
| `dev-log/openapi-static-gen/README.md` | 2026-12-08 21:19 EST | Added chronology line |
