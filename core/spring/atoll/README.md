# core/spring/atoll

The framework's atoll-shape Spring library. Owns the BFF-side
cross-cutting atoll concerns: the hosted-island descriptor, the
YAML configuration properties, and the auto-configured
`GET /api/atoll/remotes` endpoint.

## What this module owns

| Class | Role |
|-------|------|
| `remotes.IslandDescriptor` | Record carrying `name`, `scope`, `url`, `exposedModule`, `label`, `pathPrefix` — the single POJO the BFF returns to the SPA about each island the atoll hosts. |
| `remotes.AtollRemotesProperties` | `@ConfigurationProperties(prefix = "atoll")` record; the `List<IslandDescriptor> islands` component extends the prefix to `atoll.islands[*].*` so the Binder correctly recognises indexed list binding. |
| `remotes.AtollRemotesAutoConfiguration` | `@AutoConfiguration` registering the properties class + exposing `List<IslandDescriptor>` as a Spring bean. |
| `remotes.AtollRemotesController` | `@RestController` exposing `GET /api/atoll/remotes` returning the bound list. |
| `config.AtollConfigResponse` | Record carrying the atoll's public-by-design SPA-side chrome configuration (`googleClientId`). |
| `config.AtollConfigController` | `@RestController` exposing `GET /api/atoll/config` so the SPA can mount the framework's Google auth entry point without compiling `client_id` into TypeScript — the BFF configures the whole chrome. |
| `config.AtollConfigAutoConfiguration` | `@AutoConfiguration` wiring the `AtollConfigController`; binds `archipelago.security.google.client-id` via `@Value`. |

## Consumer pattern (mirrors `:core:spring:authentication:google`)

A consumer depends on `:core:spring:atoll` via `api project(":core:spring:atoll")`,
declares its `atoll.islands:` list in `application.yml`, and inherits the
endpoint via auto-configuration:

```yaml
atoll:
  islands:
    - id: seashellIsland
      base-url: http://localhost:5173/   # dev; production is the deployed island SPA origin
      label: Seashell island
      path-prefix: /seashell
```

The four fields are bound verbatim into
[`IslandDescriptor(id, baseUrl, label, pathPrefix)`](../../../core/spring/atoll/src/main/java/com/archipelago/core/atoll/remotes/IslandDescriptor.java)
via `AtollRemotesProperties`. See the record's Javadoc for
field rationale + the post-2026-09-23 reshape (the earlier
`scope`, `url` (pointing at `remoteEntry.js`), and
`exposedModule` fields were dropped in Session K.1 when
the atoll/island coupling pivoted from Module Federation
to iframe-mount).

The SPA's chrome fetches `GET /api/atoll/remotes` and renders the atoll menu
by walking the returned list.

## See also

- `dev-log/atoll/pacific-atoll-session-4-mount-seashell-island.md` —
  the session-of-record that lands this lib + the seashell-island mount.
- `core/react/atoll/README.md` — the atoll-shape React sibling.
- `core/spring/authentication/README.md` + `core/spring/authentication/google/README.md` —
  the auto-config + properties pattern this lib mirrors.
- `documentation/architecture/fundamentals.md` §"Glossary" — the
  atoll-vs-island definition.