// archipelago-architecture-examples-seashell-island-react-ui entry point — auto-provisioned by archipelago.react-container.
// Real exports follow. New panels (HelloPanel, the
// PaginationPanel that re-exports <PaginationTableDemo />,
// and the HomePage that routes between them) are added here
// as they land. See dev-log/pre-session3-home-page.md for
// the HomePage work, and dev-log/pagination-end-to-end-plan.md
// for Session 3 (core/react/pagination) and Session 4 (MUI X
// DataGrid consumer that replaces the placeholder
// PaginationPanel).
export {};
export { HomePage } from './HomePage';
export { HelloPanel } from './HelloPanel';
export { PaginationPanel } from './PaginationPanel';
export { PaginationTableDemo } from './PaginationTableDemo';
export { SeashellDialog } from './EditSeashellDialog';
// Session B (dev-log/atoll/atoll-pagination-federation-plan.md):
// exposes the federation surface to MF hosts. The package
// consumer still gets the full surface above; the federation
// consumer sees only the modules in `module-entry.ts`. Adding
// a new exposed module is a deliberate three-step change
// (vite.config.ts exposes block + this file + module-entry
// re-export + host's RouteRegistry route) — all three are
// one logical change.
export * from './module-entry';
