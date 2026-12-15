# examples

Standalone reference islands that demonstrate a slice of the framework
end-to-end. Each `examples/<name>/` is a self-contained mini-island with
its own `react-ui`, `spring-service`, and (optionally) `spring-lib`
subprojects.

## Examples vs. the framework's own islands

`atoll/` is the framework's production-shaped shell: the master SPA,
the shell BFF, IaC, and so on. It exists to exercise the framework's
own patterns at production scale.

`examples/<name>/` is a *demo*: a single idea, a single feature,
demonstrated with the minimum number of moving parts. Examples are
where new framework conventions are first proven out before they get
folded into `atoll/`. The contract libraries in `core/*/pagination/`,
`core/*/form/`, etc. are the "what to call" half; the examples are
the "here's what it looks like in context" half.

## How to add a new example

1. Create `examples/<name>/{build.gradle, spring-service/, react-ui/}`.
2. `examples/<name>/build.gradle` applies `id 'archipelago.island'`.
3. Add `include("examples:<name>")` and the tier subprojects to
   `settings.gradle`.
4. Mirror the layout of `examples/seashell-island/`. See that example's
   `README.md` for the per-file conventions.

## Conventions

- Examples are **not** deployed anywhere. They are exercised via
  integration tests (`./gradlew :examples:<name>:spring-service:test`)
  and (when present) a `react-ui` Vitest/browser suite.
- Examples **must not** add new framework conventions. If a need arises,
  propose the change in `core/*/...` or `build-plugin/.../...` and
  have the example consume it.
- Examples **may** add libraries or dependencies that the example
  needs (JPA, Flyway, etc.) — the `archipelago.spring-lib` plugin
  deliberately stays JPA-free.

## Deployment-tier example

`examples/pulumi-smoke/` is the one example that is **not** an island: it has no
`react-ui` and no `spring-service`. It is the M1 smoke stack for the
`archipelago.pulumi-*` tier (in-process bean injection, event formatter, task
graph) and applies `archipelago.pulumi-stack` instead of `archipelago.island`.
See its `README.md`.

`examples/environment-stack/` is the second deployment-tier example: the thin
environment stack program (M3). It reads the environment spec from
`Pulumi.<env>.yaml`, resolves the `EnvironmentFactory` by `bean.cloud()`, and
exports the environment outputs. Named `environment-stack` (flat, like
`pulumi-smoke`) rather than `environment/pulumi` because those directory names
collide with `core:pulumi:environment` / `core:pulumi` (see `settings.gradle`).

`examples/pacific-atoll/` and `examples/seashell-island/` are the exception in the
other direction: their `spring-service` modules apply
`archipelago.publish-container-ecr` to publish a container image to ECR (M2 of the
atoll deployment plan). That is *deploy* wiring, not a new convention — the
convention lives in `build-plugin` and these two consume it.
