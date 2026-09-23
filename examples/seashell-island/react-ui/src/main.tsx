// main.tsx — the pagination example UI's Vite entry point.
//
// The example's react-ui is a small dev shell that mounts the
// generated-SDK-consuming <HomePage /> component (see
// src/HomePage.tsx). The home page mounts <HelloPanel /> and
// the placeholder <PaginationPanel /> behind a hand-rolled
// hash router — see dev-log/pre-session3-home-page.md. The
// shell is intentionally minimal: no react-router-dom, no
// global state, no provider tree beyond the
// QueryClientProvider required by the openapi-react-query-
// driven HelloPanel. The eventual atoll-shell host will own
// those concerns and import each panel as a federated module
// (per `ScaffoldIslandPlugin`'s MF template). This dev shell
// is the "see it now" path: run
// `pnpm run dev` from this directory (or
// `./gradlew :examples:seashell-island:react-ui:dev`,
// equivalently `:pnpmDev`) and visit
// http://localhost:5173/ to see the home page
// render against the live BFF on http://localhost:8080/.
//
// The BFF is reached via the Vite dev server's `/api` proxy
// (see `vite.config.ts`), so the SDK's relative `/api/hello`
// fetch resolves to the BFF without any cross-origin CORS
// dance from the browser. The BFF has a defensive CORS
// config (`WebConfig.addCorsMappings`) for the case where
// the proxy is disabled.
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { HomePage } from './HomePage';
import './styles.css';

const queryClient = new QueryClient();

const mountNode = document.getElementById('root');
if (!mountNode) {
    throw new Error(
        'Vite entry: #root mount node missing from index.html'
    );
}

createRoot(mountNode).render(
    <StrictMode>
        <QueryClientProvider client={queryClient}>
            <HomePage />
        </QueryClientProvider>
    </StrictMode>
);
