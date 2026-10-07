// main.tsx — pacific-atoll's Vite entry point.
//
// Session 1 (skeleton) mounts a one-line placeholder so
// `./gradlew :examples:pacific-atoll:atoll-react-ui:build`
// succeeds end-to-end. The real shell lands in
// Session 3 (SPA concretion):
//   - wrap in <BrowserRouter> from core/react/routing
//     (Session 2)
//   - wrap in <ShellFrame> from core/react/atoll/
//     (Session 6)
//   - mount seashell-island's <HomePage /> under the
//     router outlet (Session 4).
//
// See dev-log/atoll/pacific-atoll-example.md §"What the
// act-mode work looks like".

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';

const mountNode = document.getElementById('root');
if (!mountNode) {
    throw new Error(
        'Vite entry: #root mount node missing from index.html'
    );
}

createRoot(mountNode).render(
    <StrictMode>
        <p>pacific-atoll — Session 1 skeleton (Sessions 2-8 wire the real shell).</p>
    </StrictMode>
);