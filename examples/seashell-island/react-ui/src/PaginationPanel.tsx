// PaginationPanel — the Session 4 mount point for the
// MUI X DataGrid consumer of `POST /api/seashell/page`.
//
// Per `dev-log/pre-session3-home-page.md` "Recommended next
// steps" #1 (the smaller-diff option), the file name is
// kept; the body is now a thin re-export of
// `<PaginationTableDemo />` from `PaginationTableDemo.tsx`.
// The home page's `import { PaginationPanel } from
// './PaginationPanel'` is unchanged.
//
// The pre-Session-3 placeholder (heading + paragraph +
// bullet list) was replaced this session. See
// `dev-log/pagination-consumer-react-ui.md` for the full
// rationale + the in-session decisions.

export { PaginationTableDemo as PaginationPanel } from './PaginationTableDemo';

