# Atoll Module

**Parent:** [modules/](../documentation/modules/README.md)

**Type:** Island — the **master shell SPA** plus its supporting tier submodules.

## Summary

Atoll is the Archipelago shell island. It hosts the **master SPA** that island UIs
plug into via Webpack Module Federation, plus the **shell BFF** that the SPA calls
for frame-chrome concerns (current user, permissions, alerts, navigation context).

It is a **full island** in the same shape as every other island (see
`documentation/architecture/fundamentals.md` §"Island Structure"), and is the
first island in this repository to deploy a *host* UI container.

## Island Structure

```
atoll/
├── atoll-react-ui/             # Master SPA — Module Federation HOST
├── atoll-react-lib/            # Shell-only shared React components
├── atoll-spring-service/       # Shell BFF (current user, permissions, alerts)
├── atoll-spring-lib/           # Shell-only shared Java business logic
├── atoll-pulumi-lib/           # Shell-only shared Pulumi components
└── atoll-pulumi/               # IaC stack (CloudFront, ALB, ECS, DNS)
```

## Tooling

- **Frontend bundler:** Vite 5+ with `@module-federation/vite`. Browser floor is
  **chrome 89+** (set by the scaffolder and required for Module Federation's async
  container init).
- **Backend:** Spring Boot 3.4, Java 21, Springdoc OpenAPI.
- **IaC:** Pulumi (Java API), AWS as the initial cloud target.
- **Package manager:** pnpm workspaces.

## Dependency Rules

- Atoll **consumes `core` libraries** (`core-spring-lib`, `core-react-lib`,
  `core-pulumi-lib`) but does **not** depend on `core` being deployed. `core` is
  always library-only.
- Atoll must **not** import another island's backend or shared modules at compile
  time. Cross-island integration happens at runtime via Module Federation remotes
  and asynchronously via messaging.
- The shell BFF (`atoll-spring-service`) exposes **only shell-frame concerns**:
  current user, permissions, alerts, branding. Business logic belongs in
  consumer-island BFFs.
- Atoll follows the **framework, not an application** rule from
  `fundamentals.md`. The BFF endpoints are illustrative reference implementations;
  production shared infrastructure lives in consumer repos.

## Building

```bash
./gradlew :atoll:build
```

## Notes

- This island was scaffolded manually to match the conventions enforced by
  `ScaffoldIslandPlugin`. Once the scaffolder is extended to know the `shell` /
  `atoll` archetype (see dev-log recommended next steps), future shell islands can
  be generated with `./gradlew scaffoldIsland -PislandName=<name> -Parchetype=shell`.
- The Pulumi stack at `atoll-pulumi/` publishes per-island `remoteEntry.js` URLs
  to AWS SSM Parameter Store under
  `/archipelago/${environment}/islands/${islandName}/remoteEntryUrl` so the shell
  can resolve remotes without static configuration.
