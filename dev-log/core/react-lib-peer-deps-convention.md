# React-lib transitive-dependency convention — **TRACKED 2026-10-07**

> This is a **tracked concern**, not a session-of-record.
> It documents a convention question raised during the
> 2026-10-07 housekeeping session, captures the current
> state of the four `core/react/*/package.json` files,
> and records the recommended target (Pattern C) for a
> future session to land. No code changes in this entry;
> the file's `Status: tracked` block names the triggers
> that would make the migration urgent.

## Why this is tracked

The four shared React libs in `core/react/` —
`form`, `pagination`, `routing`, `atoll` — each declare
their own `dependencies` and `peerDependencies` blocks
in their `package.json`. Today those declarations
follow a **Pattern B ("both") shape**: every peer
(React, react-dom, react-router-dom) is listed in
**both** `dependencies` and `peerDependencies` with
matching version ranges. The third-party runtime
deps that the lib actually needs
(`@mui/material`, `@emotion/react`, `react-hook-form`,
`@mui/x-data-grid`, etc.) live in `dependencies`
only.

A 2026-10-07 review (during the
`pacific-atoll-doc-housekeeping-session`) raised the
question: when an external consumer installs one of
these libs (e.g. `npm install
archipelago-architecture-core-react-atoll`), how do
they know the version / npm target for the
transitive dependencies? Three observations:

1. **npm's transitive resolution handles it.** The
   consumer installs the lib; npm reads the lib's
   `package.json` `dependencies` block; npm
   resolves each entry to a published version from
   the registry. The consumer does not need to
   know what's transitive. This is standard npm
   behavior and is the reason the `dependencies`
   block exists in the first place.

2. **Pattern B is a transitional workaround, not
   best practice.** Listing the same package in
   both `dependencies` and `peerDependencies` was
   the recommended workaround for npm 3 / 4
   versions that did not auto-install peer
   dependencies. As of npm 7+ (released 2020),
   peer deps are auto-installed when missing, and

## What today looks like (verbatim from the libs)

`core/react/atoll/package.json`:

```json
"dependencies": { "react": "^18.2.0", "react-dom": "^18.2.0" },
"peerDependencies": { "react": "*", "react-dom": "*" }
```

`core/react/routing/package.json`:

```json
"dependencies": { "react": "^18.2.0", "react-dom": "^18.2.0", "react-router-dom": "^6.26.0" },
"peerDependencies": { "react": "*", "react-dom": "*", "react-router-dom": "*" }
```

`core/react/form/package.json`:

```json
"dependencies": { "@emotion/react": "^11.11.4", "@emotion/styled": "^11.11.5", "@mui/material": "^7.0.0", "react": "^18.2.0", "react-dom": "^18.2.0", "react-hook-form": "^7.52.0" },
"peerDependencies": { "react": "*", "react-dom": "*" }
```

`core/react/pagination/package.json`:

```json
"dependencies": { "@emotion/react": "^11.11.4", "@emotion/styled": "^11.11.5", "@mui/x-data-grid": "^7.0.0", "react": "^18.2.0", "react-dom": "^18.2.0" },
"peerDependencies": { "react": "*", "react-dom": "*" }
```

## What Pattern C would look like

`core/react/atoll/package.json`:

```json
"peerDependencies": { "react": ">=18.2.0", "react-dom": ">=18.2.0" },
"devDependencies": { "@types/react": "^18.2.0", "@types/react-dom": "^18.2.0", "typescript": "^5.4.0" }
```

`core/react/routing/package.json`:

```json
"peerDependencies": { "react": ">=18.2.0", "react-dom": ">=18.2.0", "react-router-dom": ">=6.26.0" },
"devDependencies": { "@types/react": "^18.2.0", "@types/react-dom": "^18.2.0", "typescript": "^5.4.0" }
```

`core/react/form/package.json`:

```json
"dependencies": { "@emotion/react": "^11.11.4", "@emotion/styled": "^11.11.5", "@mui/material": "^7.0.0", "react-hook-form": "^7.52.0" },
"peerDependencies": { "react": ">=18.2.0", "react-dom": ">=18.2.0" },
"devDependencies": { "@types/react": "^18.2.0", "@types/react-dom": "^18.2.0", "@testing-library/jest-dom": "^6.4.5", "@testing-library/react": "^16.0.0", "jsdom": "^25.0.0", "typescript": "^5.4.0", "vitest": "^2.0.0" }
```

`core/react/pagination/package.json` follows the
same shape with `@mui/x-data-grid` in
`dependencies`.
   the workaround is no longer needed. npm itself
   has documented Pattern B as a transitional
   shape that should be migrated to peer-only
   declarations for things the consumer is
   expected to provide.

3. **The right pattern (Pattern C: peer-only) is:
   put host-provided packages (React, react-dom,
   react-router-dom) in `peerDependencies` with a
   real version range; put library-bundled
   packages (`@mui/material`, `@emotion/react`,
   `react-hook-form`, `@mui/x-data-grid`) in
   `dependencies`.** Move types-only and build-time
   packages (`@types/react`, `typescript`) to
   `devDependencies`. This produces a smaller,
   more honest `package.json` for external
   consumers and removes the "phantom dep" risk
   (where a consumer can `import` something that
   the lib does not list in `dependencies` because
   the consumer's `node_modules` happens to have

## Tradeoffs

- **External-consumer clarity.** Pattern C
  accurately declares "this lib expects you to
  provide React 18.2+ and react-dom 18.2+; the
  rest is bundled." Pattern B conflates the two
  signals by listing React in `dependencies` (which
  says "we bundle it") and `peerDependencies`
  (which says "you provide it") simultaneously.

- **In-repo convenience.** Pattern B works
  in-repo without changes because the `link:`
  references in
  `pacific-atoll/atoll-react-ui/package.json`
  resolve to sibling directories, and the React
  peer dep is provided by `pacific-atoll`'s own
  `dependencies` block. Pattern C is also
  in-repo-friendly (the consumer still has its
  own `dependencies` block providing React), so
  the in-repo build chain does not change.

- **Module Federation `shared` map is unaffected.**
  `federationShared` (canonical home:
  `core/react/atoll/src/federation-shared.ts`,
  closed in Q15) is the source of truth for
  singleton declarations at federation boundaries.
  Whether React lives in `dependencies` or
  `peerDependencies` in the lib's `package.json`
  is irrelevant to federation's runtime singleton
  enforcement.

- **Phantom-dep risk.** Pattern B can mask missing
  packages: if `core-react-atoll` ships without a
  `dependencies` entry for `react` (e.g. if a future
  edit drops the entry), in-repo consumers can
  still resolve React via the peer-dep path. But
  in a fresh clone with no other libs providing
  React, the build fails. Pattern C removes this
  by making the contract explicit.

## Status: tracked

This is **tracked, not closed.** The Pattern B → C
migration is mechanical and well-scoped, but it
touches four `package.json` files, four lib READMEs
(to document the peer-dep expectations for external
consumers), and the in-repo consumers
(`examples/pacific-atoll/atoll-react-ui/package.json`
+ `examples/seashell-island/react-ui/package.json`)
to verify the in-repo build still works.

The migration is **independent of Sessions 5, 7,
and 8** (the BFF side of pacific-atoll) and
**independent of Session B** (seashell federation).
It can run as a standalone session any time after
this entry is filed.

## Triggers that would make this urgent

1. A real external consumer is on the horizon
   (someone outside the in-repo dev team pulls
   `core-react-atoll` or `core-react-form` from
   GitHub Packages and asks about the dep shape).
2. `fundamentals.md` §"Framework values" adds an
   opinion about peer-vs-bundled dependency
   declarations. This entry is the seed for that
   opinion.
3. Module Federation dual-host conflict: a
   federated remote's transitive React version
   collides with the host's pinned version at
   runtime. Pattern C makes the conflict
   easier to debug because the consumer's
   `peerDependencies` range is explicit.

## Recommended next step (when this lands)

A dedicated session titled e.g.
`core-react-lib-peer-deps-pattern-c.md` that:

1. Updates all four `core/react/*/package.json`
   files to the Pattern C shape.
2. Updates each lib's README to document the
   peer-dep expectations.
3. Verifies in-repo builds still pass:
   `./gradlew :core:react:atoll:assemble
   :core:react:routing:assemble
   :core:react:form:test
   :core:react:pagination:test
   :examples:pacific-atoll:atoll-react-ui:buildReact
   :examples:seashell-island:build`.
4. (Optional) Adds a §"Framework values" entry to
   `documentation/architecture/fundamentals.md`:
   "framework libs use `peerDependencies` for
   host-provided dependencies and `dependencies`
   for library-bundled dependencies; never both."

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/core/react-lib-peer-deps-convention.md` | 2026-10-07 16:35 | New: this file. Tracked concern about the `dependencies` + `peerDependencies` overlap (Pattern B) in the four `core/react/*/package.json` files. Pattern C is documented as the recommended target; no code changes in this session. |
| `dev-log/core/README.md` | 2026-10-07 16:35 | Append: chronology entry for this file. |

## See also

- `core/react/atoll/package.json` — the lib that prompted the question during the 2026-10-07 housekeeping session.
- `core/react/{routing,form,pagination}/package.json` — the other three libs that share the same Pattern-B shape.
- `dev-log/atoll/pacific-atoll-doc-housekeeping-session.md` — the housekeeping session that surfaced this concern.
- `dev-log/atoll/atoll-open-questions.md` §15 — Q15 (canonical home for `federationShared`), closed in this same period; the federation chrome sits adjacent to this concern (federation's `shared` map is the runtime contract; `package.json` is the install-time contract).
- `documentation/architecture/fundamentals.md` §"Framework values" — the place where a future revision may add a peer-vs-bundled dep opinion.
   it).