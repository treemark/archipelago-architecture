// Landing.tsx — pacific-atoll's landing page. Renders the
// `RouteRegistry` entries that have a `label` as
// `<NavLink>` items so the user can navigate. Today's
// `RouteRegistry` has one entry (`/` Home), so the nav
// has a single Home link (self-link). Session 4 adds
// `/seashell/*` to `RouteRegistry` and the nav grows
// accordingly.
//
// Per the slim-frontend rule (master plan §"Why pacific-
// atoll stays minimal"), `Landing` is a presentational
// wrapper around the route table; no data fetch, no
// validation, no persistence. The chrome is a thin
// `<NavLink>`-list; data-driven components
// (`<AlertsStrip />`, `<ProfileBadge />`) land as
// per-concretion files once the BFF endpoints exist
// (Sessions 7+).

import { NavLink } from 'react-router-dom';
import { RouteRegistry } from './RouteRegistry';

export function Landing() {
    return (
        <section className="atoll-landing">
            <h1>pacific-atoll</h1>
            <p>
                The reference concrete atoll. Pick a route from
                the navigation above, or from this list:
            </p>
            <ul>
                {RouteRegistry.filter((r) => r.label).map((r) => (
                    <li key={r.path}>
                        <NavLink to={r.path}>{r.label}</NavLink>
                    </li>
                ))}
            </ul>
        </section>
    );
}