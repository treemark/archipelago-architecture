// main.tsx — pacific-atoll's Vite entry point.
//
// Session 3 (this session) wires the SPA concretion:
//   - wrap the mount in `<BrowserRouter>` from
//     `react-router-dom` v6.
//   - render `<Routes>` with a layout `<Route>` whose
//     `element` is `<ShellFrame />` (the chrome layout).
//   - iterate the host's `RouteRegistry` for the inner
//     routes. Today's `RouteRegistry` has one entry
//     (the `Landing` at `/`); Session 4 adds the
//     `/seashell/*` federation mount.
//
// The `RouteEntry` shape (the per-row contract) is
// imported from `core/react/routing/` — the framework-
// level routing chrome. The atoll-shape federation
// chrome (consumed by `RemoteMount.tsx` when Session 4
// adds the seashell-island route) is in
// `core/react/atoll/`. The two libs are siblings; the
// concrete route table and chrome live here in
// pacific-atoll.
//
// See `dev-log/atoll/pacific-atoll-example.md` §"What
// the act-mode work looks like".

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { ShellFrame } from './shell/ShellFrame';
import { RouteRegistry } from './shell/RouteRegistry';
import './styles.css';

const mountNode = document.getElementById('root');
if (!mountNode) {
    throw new Error(
        'Vite entry: #root mount node missing from index.html'
    );
}

createRoot(mountNode).render(
    <StrictMode>
        <BrowserRouter>
            <Routes>
                <Route element={<ShellFrame />}>
                    {RouteRegistry.map((r) => (
                        <Route
                            key={r.path}
                            path={r.path}
                            element={<r.element />}
                        />
                    ))}
                </Route>
            </Routes>
        </BrowserRouter>
    </StrictMode>
);