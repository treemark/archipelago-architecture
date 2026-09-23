# Add `HomePage` to `examples/seashell-island/react-ui` (pre-Session 3)

## Summary

Pre-Session-3 plumbing for the pagination example UI: a small
`HomePage` component that mounts both `<HelloPanel />` and a
placeholder `<PaginationPanel />` behind a hand-rolled hash router.
The home page is a stopgap so the dev shell has a visible "two
panels, one URL" UX in place before the formal Session 4 consumer
work begins.

Decisions, in-session:

- **Hash routing, no new dep.** A `useHashRoute()` hook in
  `HomePage.tsx` reads `window.location.hash` and returns the
  current segment. Three valid values: `''` / `'/'` (landing),
  `'hello'`, `'pagination'`. Any other value falls back to the
  landing view. Zero new dependencies, matches the existing
  dev-shell ethos ("no router, no global state" per
  `main.tsx`'s comment block), and works as a federated module
  island in the eventual atoll host.
- **`<PaginationPanel />` is a real file, not a stub inline.**
  Session 4 of `dev-log/pagination/pagination-end-to-end-plan.md` will
  replace its body with the MUI X DataGrid consumer; for now
  it's a one-section placeholder that explains the upcoming
  scope. Naming is `PaginationPanel.tsx` (matching
  `HelloPanel.tsx`), not `PaginationTableDemo.tsx` as the plan
  calls the future file — Session 4 can rename on its way in.
- **`<HomePage />` becomes the new mount target in `main.tsx`.**
  The existing `<HelloPanel />` import is removed from
  `main.tsx` (the home page imports it instead). The
  `QueryClientProvider` stays at the root, where the eventual
  `<PaginationPanel />` will need it.
- **CSS: kebab-case classNames, one project-wide stylesheet
  imported from `main.tsx`.** The pre-Session-3 note originally
  said "no new file"; the follow-up session
  (`dev-log/misc/tabs-cosmetic-polish.md`) introduced
  `src/styles.css` because the home page's nav was rendering
  as raw inline anchors with no padding — see that file for
  the rationale. The current vocabulary: `home-page`,
  `home-page__nav`, `home-page__tab`,
  `home-page__tab--active`, `home-page__main`,
  `home-page__landing`. The BEM-ish modifier names are kept
  tight to the element they modify.

## Recommended next steps

- **Session 3** proceeds per plan: `core/react/pagination` shared
  library. The placeholder `<PaginationPanel />` is untouched.
- **Session 4** replaces `<PaginationPanel />` with the MUI X
  DataGrid consumer. Two natural refactor paths:
  1. Keep the file name `PaginationPanel.tsx` and just replace
     the body. `HomePage.tsx` and `main.tsx` are unaffected.
  2. Rename to `PaginationTableDemo.tsx` per the plan. Update
     `HomePage.tsx`'s import and the `index.ts` re-export.
  Option 1 is the smaller diff; recommend defaulting to it.
- The hash router is a dev-shell-only concern. When the atoll
  host is ready, this dev shell becomes a federated module
  island and the host owns routing. No code in the home page
  is host-specific.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/react-ui/src/HomePage.tsx` | 2026-08-23 11:00 | New. Top-level component for the dev shell. Hash-routed nav (`#/`, `#/hello`, `#/pagination`) with active-link styling. Renders `<HelloPanel />` or `<PaginationPanel />` based on the current segment. Exports a `useHashRoute()` hook for testability. |
| `examples/seashell-island/react-ui/src/PaginationPanel.tsx` | 2026-08-23 11:00 | New placeholder. Renders a heading + paragraph explaining that the MUI X DataGrid consumer ships in Session 4. No `useQuery`, no MUI dep, no SDK import. Intended to be replaced by Session 4. |
| `examples/seashell-island/react-ui/src/main.tsx` | 2026-08-23 11:00 | Replaced the direct `<HelloPanel />` mount with `<HomePage />`. Removed the now-unused `HelloPanel` import. Kept the `QueryClientProvider` at the root (the eventual `<PaginationPanel />` will need it). |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-08-23 11:00 | Replaced the auto-generated placeholder export with real exports of `HomePage`, `HelloPanel`, and `PaginationPanel`. |
| `examples/seashell-island/react-ui/index.html` | 2026-08-23 11:00 | Updated the mount-node comment to point at `HomePage` as the new default mount, while keeping the `<div id="root">` and `<script src="/src/main.tsx">` unchanged. |
| `examples/seashell-island/README.md` | 2026-08-23 11:00 | Appended a "Home page" section to the Status section noting the `HomePage` + hash router + placeholder `<PaginationPanel />`. |
| `dev-log/pagination/pagination-end-to-end-plan.md` | 2026-08-23 11:00 | Appended a "Pre-Session-3" row to the Change log. |
| `dev-log/misc/pre-session3-home-page.md` | 2026-08-23 11:00 | New dev-log file (this file). Per AGENTS.md §5. |
