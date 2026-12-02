# dev-environment

Local bring-up of the framework's reference deployment — the
`examples/pacific-atoll` atoll shell + its hosted
`examples/seashell-island` island, behind the
`examples/pacific-atoll/dev-proxy` TLS reverse proxy.

Distinct from `authentication/` (which owns the *framework*
auth libraries and their contracts) and from
`docker-build-plugin/` (which owns the `archipelago.docker-image`
Gradle plugin). This folder owns the **operator's view**: which
processes must be running, in what order, behind which origin,
and what each layer is responsible for.

## Scope

| In scope | Out of scope |
|---|---|
| The dev-proxy nginx routing (static vs proxied front ends) | The auth libraries' contracts (→ `authentication/`) |
| Process inventory + bring-up order | The Gradle plugin implementation (→ `docker-build-plugin/`) |
| Origin / port / path allocation | Framework architecture decisions (→ `documentation/architecture/`) |

## Chronology (abbreviated)

- `dev-environment-nginx-only-auth-poc.md` — session 1 (plan-only).
  Brings up the authentication proof-of-concept with the dev-proxy
  nginx as the **only** front door: one TLS origin that maps both
  front ends and forwards to the two BFFs. Records the four
  constraints that shape the work (the missing `pnpmDev` Gradle
  task, the `tsc`-not-Vite `dist/` output, the `link:`-to-
  TypeScript-source dependency resolution, and the
  reverse-proxy-only `nginx.conf`), then lays out the phased
  bring-up with explicit verification gates. **No code changes
  in this session.**
- Session 2 (same file, act): nginx serves both SPAs' `dist-spa`
  bundles statically; BFFs own production paths (`/api`,
  `/seashell/api` via context-path). Direct seashell sign-in + Hello
  works. **Open:** blank page when opening Seashell from the atoll
  iframe.
- Session 3 (same file, act): blank iframe traced to duplicate
  `react-router-dom` (Router context lost in `core/react/atoll`);
  fixed with Vite `resolve.dedupe`. Browser re-test pending.


## Conventions

- See `AGENTS.md` §5 for the per-session writing rules. Each
  entry's Change log must include **every** file written or
  modified in the session.
- Cross-reference sibling folders by path, e.g.
  `dev-log/authentication/authentication-atoll-integration-plan.md`.
