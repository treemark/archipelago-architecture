# core

Core island infrastructure: shared Spring libraries, React libraries,
and the conventions that other islands build on.

## Chronology (abbreviated)

- `core-spring-jpa-skeleton.md` — JPA conventions and skeleton
- `react-lib-auto-provisioning.md` — auto-provisioning of `archipelago.react-lib`
- `spring-lib-lombok-wiring.md` — Lombok wiring for `archipelago.spring-lib`
- `react-pagination-filter-operators-generic.md` — Session 4: makes `archipelagoFilterOperators` in `core/react/pagination/src/adapter.ts` generic over the row type (Bucket A). Bucket C (`@mui/material@5` in `examples/seashell-island/react-ui` and `core/react/form` vs. `@mui/material@7` transitively in `core/react/pagination`) discovered as the actual remaining consumer-side compile blocker; recommended Bucket C fix is the v5 → v7 lift across the two `package.json` files.
- `react-lib-peer-deps-convention.md` — tracked concern (2026-10-07): all four `core/react/*/package.json` files currently use Pattern B (the same package in both `dependencies` and `peerDependencies`); Pattern C (peer-only for host-provided deps, deps-only for library-bundled) is the recommended target. The migration is independent of Sessions 5/7/8 and Session B; runs as a standalone session when an external consumer is on the horizon or the framework's `fundamentals.md` adds a peer-vs-bundled dep opinion.
