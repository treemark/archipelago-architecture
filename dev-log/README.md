# dev-log

Session progress files, grouped by feature.

## Subfolders

- `pagination/` — end-to-end pagination example: BFF spec, JPA conventions, table skeleton, Java Velocity generator, React consumer, MUI DataGrid validation, class-per-tag SDK, post-session cleanup.
- `openapi-static-gen/` — JVM-side TypeScript/OpenAPI client generator: PoC, three pickup sessions, hello-base approach, JSON null stripping, react-openapi-client research.
- `atoll/` — shell island: open questions, scaffolding, samples split plan.
- `authentication/` — framework's auth aggregator SPI + `:google` provider sibling; Sessions 1–3 plans (foundation, pagination-example integration superseded, atoll integration).
- `dev-environment/` — operator's view of the reference deployment: the dev-proxy nginx as the single TLS front door for the atoll + island SPAs and their two BFFs; nginx-only authentication proof-of-concept bring-up plan.
- `forms/` — forms end-to-end plan and the fieldtype-to-valuesource refactor.
- `core/` — core island infrastructure: Spring/JPA skeleton, react-lib auto-provisioning, spring-lib Lombok wiring.
- `docker-build-plugin/` — `archipelago.docker-image` Gradle plugin + pacific-atoll dev-proxy containerization (initial plan; implementation deferred to a future session).
- `iac/` — infrastructure as code: the `archipelago.pulumi*` plugin family (ported from omega-build), the AWS stack plan for deploying pacific-atoll with seashell-island mounted (independently or as a whole, any single account), the reusable **environment** tier (`core/pulumi/environment/<provider>`: VPC, cluster, KMS, DNS sub-zones, certs, task roles, SSM root, sliced per atoll — renamed from "platform" by plan rev 19), and the cross-provider runtime config/secrets SPI (`core/spring/configuration/<provider>`).
- `library-publishing/` — Gradle publishing of island libraries to GitHub Packages.
- `pnpm/` — pnpm workspace resolution and react-package issues (cross-cutting infra).
- `misc/` — bug investigations and one-off session notes that don't belong to a feature.

The file `agents-md-tooling-note.md` at this root level records the
`ask_followup_question` tooling note that `AGENTS.md` §Tooling references.

## Conventions

See `AGENTS.md` §5 for the per-session writing rules. Each subfolder
has its own `README.md` with a short chronology.
