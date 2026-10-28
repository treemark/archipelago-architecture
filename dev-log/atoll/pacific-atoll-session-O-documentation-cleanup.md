# Pacific-atoll Session O — Federation-pivot doc sweep (2026-10-19)

## Summary

Markdown-only cleanup session. Pass C of
[`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md)
(landing commit `35a45ae01c4b646c9427b33c5b515dff0201677f`,
2026-10-19 19:03) closed the *code-side* federation cleanup:
`core/react/atoll/src/federation-shared.ts` and its subpath
export are deleted; `RemoteEntry` / `RemoteRegistry` /
`RemoteMountProps` types are dropped from the lib's public
surface; `ScaffoldIslandPlugin.groovy` no longer emits
Module Federation scaffolding; six MF-related cross-references
in four docs were updated in-line. The commit captured the
code-side work but left several enduring docs describing the
federation era. This session picks up the stragglers:
enduring README files, the `fundamentals.md` Glossary rows
that referenced "federation routes" / "MF host chrome" in
plain prose, the `archipelago-frontend-architecture.md`
frontend-architecture doc structurally about Module
Federation, the `examples/seashell-island/` §"Consumed as a
federated remote" section, and the `core/spring/atoll/`
consumer-pattern YAML example (which still described a
deprecated `scope` + `url` + `exposedModule` shape after
[`core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java`](../../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java)
was narrowed to `id` + `baseUrl` + `label` + `pathPrefix` in
Session K.1).

The session is **markdown-only**. No code, Gradle, package.json,
or `application.yml` files touched. Acceptance criterion:
`grep -rn -E '(federation|Federation|federated|RemoteMount|RemoteRegistry|RemoteError|federationShared|federation-shared|@module-federation|RemoteEntry)' documentation/ examples/*/README.md core/react/*/README.md core/spring/atoll/README.md README.md`
returns zero hits. (Dev-log history — Sessions B/C/D/E/F/G/H/I/J/K.1/L/M/N — and the `node_modules/`
+ `.gradle/` trees are out of scope per Session L's
"historical mentions dev-log-side stay verbatim" precedent.)

The pivot rationale is documented in
[`documentation/architecture/fundamentals.md`](../../../documentation/architecture/fundamentals.md)
§"Library version drift over central pinning" (added by
Session N): centralized version-sync mechanisms force every
consumer into one version pair and turn a library update
into a multi-island coordinated migration. The iframe-mount
+ BFF-manifest mechanism lets each island pin its own
versions; the atoll/island coupling is a static
`<iframe src={baseUrl}>` seam.

## Recommended next steps

1. **Re-test dev-side run instructions** in
   `examples/seashell-island/README.md` and
   `examples/pacific-atoll/README.md` against the
   post-Session N state. Standalone seashell-island on
   `:5173` + pac-atoll on `:5174` keeps working; the
   iframe-mount seam + BFF manifest will be the only
   addition once the BFF-discovery surface is documented
   end-to-end.
2. **Forward-port `core/spring/atoll/README.md`** if the
   `IslandDescriptor` shape changes again. Today's YAML
   example matches the current record; any future field
   addition must update the README and the
   `IslandDescriptor` Javadoc in tandem.
3. **Schedule a separate sweep for
   `documentation/development/{setup,workflow}.md`.** These
   were stale (Kotlin-only) before the federation pivot.
   Out of scope for this session.
## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/pacific-atoll-session-O-documentation-cleanup.md` | 2026-10-19 19:30 | New: this file. Session-of-record for the federation-pivot doc sweep. Markdown-only. |
| `dev-log/atoll/README.md` | 2026-10-19 19:30 | Append one-line chronology entry for Session O. |
| `README.md` | 2026-10-19 19:35 | Project tree: `atoll-react-ui/  # Atoll host SPA (Module Federation host)` → `atoll-react-ui/  # Atoll host SPA (iframe-mount chrome + BFF-manifest-driven registry)`. |
| `documentation/architecture/fundamentals.md` | 2026-10-19 19:40 | Glossary rows `Atoll` + `Horizontal concern` rephrased off federation-era wording. `Library version drift over central pinning` value line 129 federation-runtime example neutralized. |
| `documentation/architecture/README.md` | 2026-10-19 19:45 | Contents-table row for `archipelago-frontend-architecture.md` updated. |
| `documentation/architecture/patterns.md` | 2026-10-19 19:50 | §"Multi-Module Project Pattern" — two `federation chrome` + `federation manifest` references replaced with `atoll-shape iframe-mount` + `BFF-manifest relay`. |
| `documentation/architecture/archipelago-frontend-architecture.md` | 2026-10-19 20:00 | Full rewrite. 526-line MF-architecture doc replaced with ~200-line iframe-mount + BFF-manifest doc. Predecessor approach preserved as a Status/history sidebar citing Sessions I → K.1 → L → M → N. |
| `documentation/modules/README.md` | 2026-10-19 20:05 | §Contents row + §"Module overview" row for `examples/pacific-atoll/` updated. |
| `core/react/routing/README.md` | 2026-10-19 20:10 | Three-section rewrite. |
| `core/react/pagination/README.md` | 2026-10-19 20:15 | §Version policy line ~249 — "Federation singleton entry for `@mui/x-data-grid`" rephrased to a generic "single React/Radix instance requirement". |
| `core/react/atoll/README.md` | 2026-10-19 20:20 | §"Public surface" §"Why no tests yet" condensed; the "previously-exported federationShared runtime map" paragraph collapsed to one sentence (forward note). |
| `core/spring/atoll/README.md` | 2026-10-19 20:30 | §"Consumer pattern" YAML example rewritten to match the post-Session-K.1 `IslandDescriptor(id, baseUrl, label, pathPrefix)` shape. Federation-era comment block replaced with `IslandDescriptor` Javadoc cross-reference. |
| `examples/seashell-island/README.md` | 2026-10-19 20:35 | §"Consumed as a federated remote" (lines 273-311) rewritten as §"Hosted by pacific-atoll" — iframe-mount baseUrl + BFF-manifest entry + standalone-vs-hosted dev-mode split. |
| `examples/pacific-atoll/README.md` | 2026-10-19 20:40 | §"Status" + §"Contents" rows updated. "Hosts seashell-island via Module Federation" → iframe-mount seam against the BFF's `/api/atoll/remotes` manifest. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-10-19 20:45 | Header prose, status blurb, vite.config description, and See-also cross-reference updated off MF / federation-chrome language. |

## See also

- [`atoll-data-driven-shell-extraction-plan.md`](atoll-data-driven-shell-extraction-plan.md) — the master plan whose Pass C closed the code-side federation cleanup.
- [`pacific-atoll-session-N-federation-cleanup.md`](pacific-atoll-session-N-federation-cleanup.md) — Pass C's session-of-record; this session picks up the doc sweep Pass C documented but didn't complete.
- [`atoll-terminology-and-restructure-plan.md`](atoll-terminology-and-restructure-plan.md) — the prior terminology pass; explains why the atoll-root directory and the atoll-lib paths are historical.
- [`documentation/architecture/fundamentals.md`](../../../documentation/architecture/fundamentals.md) §"Library version drift over central pinning" — the framework value the pivot is grounded in.
