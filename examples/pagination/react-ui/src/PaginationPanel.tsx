// PaginationPanel — placeholder for the Session 4 consumer
// of POST /api/seashell/page.
//
// Pre-Session-3 plumbing (see
// dev-log/pre-session3-home-page.md): this file exists so the
// home page's `#/pagination` link resolves end-to-end and
// Session 4 has a clear, single file to fill in. The
// eventual body is a <PaginatedTable<ShellRow>> instance
// from the new `core/react/pagination` shared library
// (Session 3) driven by a hand-rolled `useQuery` wrapper
// around the generated `postSeashellPage` SDK function
// (matching `HelloPanel`'s Bug 8 workaround pattern).
//
// For now: no `useQuery`, no MUI dep, no SDK import. Just a
// heading + paragraph so the home page link resolves and the
// dev shell can be exercised end-to-end.

export function PaginationPanel() {
    return (
        <div className="pagination-panel">
            <h1>Pagination panel</h1>
            <p>
                The MUI X DataGrid consumer of{' '}
                <code>POST /api/seashell/page</code> ships in
                Session 4 of{' '}
                <code>dev-log/pagination-end-to-end-plan.md</code>.
            </p>
            <p>
                Session 3 builds the{' '}
                <code>core/react/pagination</code> shared library
                (generic <code>&lt;PaginatedTable&gt;</code> +
                structural adapter over MUI X DataGrid) that this
                panel will use. The eventual panel will:
            </p>
            <ul>
                <li>
                    Render 100 seeded shells from the BFF (1 beach
                    × 100 shells) in a server-paginated MUI grid.
                </li>
                <li>
                    Drive a hand-rolled <code>useQuery</code>{' '}
                    wrapper around the generated{' '}
                    <code>postSeashellPage</code> SDK function
                    (matching <code>HelloPanel</code>'s pattern;
                    see the Bug 8 dev-log).
                </li>
                <li>
                    Map MUI's <code>paginationModel</code> +{' '}
                    <code>sortModel</code> to the framework's{' '}
                    <code>PaginationRequest</code> via the
                    library's pure adapter module.
                </li>
            </ul>
        </div>
    );
}
