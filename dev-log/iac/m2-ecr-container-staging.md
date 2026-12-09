# M2 ECR publish — container scaffolding + staged contexts (follow-up)

## Summary

Follow-up to the M2 ECR publish path (`m2-ecr-publish.md`): make
`archipelago.publish-container-ecr` source-agnostic and replace the fragile
`build/libs` jar-glob / fixed-name Docker build context in the two BFFs.

Design decisions (to be recorded in the plan as D42–D45, rev 18):
- **D42 — tiers scaffold the Dockerfile.** A shared `ContainerScaffoldingSupport`
  auto-provisions a stock `Dockerfile` (+ `nginx.conf` for react) at configuration
  time when `archipelago.docker-image` is applied, plus a
  `scaffoldContainerDockerfile` task for regeneration (`-Poverwrite=true`).
  Escape hatch `-Parchipelago.<tier>.scaffoldDockerfile=false`.
- **D43 — staged context.** Image content is staged into `build/docker/` by a
  `stageContainerContext` `Sync` task; the Dockerfile COPYs one fixed name
  (`app.jar` / `dist/`). No globs, no `node_modules` in the context.
- **D44 — one image per module** (unchanged; multi-image deferred).
- **D45 — port ownership.** The Java image declares no port (`application.yml`
  owns dev, deployment injects `SERVER_PORT`); nginx listens on 80.

Implemented:
- New `ContainerScaffoldingSupport` (Dockerfile/nginx templates, idempotent
  provision, scaffold task, context-dir helper).
- `DockerImageExtension.dependsOn` + `DockerImagePlugin` afterEvaluate wiring.
- `SpringServicePlugin` + `ReactContainerPlugin` `configureContainerPackaging`,
  gated on `withPlugin('archipelago.docker-image')` so plain `assemble` never
  needs Docker. `ReactContainerPlugin.buildImage` placeholder retired.
- Both BFF `build.gradle` (dropped `archiveFileName` + hand-wired
  `dockerBuildImage`) and `Dockerfile` (now the scaffolded shape).

Verified: `:build-plugin:test` green (13 new tests); `stageContainerContext`
produces exactly one `app.jar` in `build/docker`; `dockerBuildImage` succeeds;
`docker run -p 8090:8090` + `curl /api/auth/me` → 401 with "Tomcat started on
port 8090".

Doc sweep complete: plan rev 18 (D42–D45 + §4.6/§7.1/§8 + change log),
`m2-ecr-publish.md` follow-up note, `aws-atoll-deployment-execution.md`
deviation superseded, `build-plugin/README.md` (ECR section + scaffold knobs),
`patterns.md` (six rules incl. D42–D45), `atoll-open-questions.md` §11 resolved.

## Operator acceptance (2026-12-08 21:22 EST)

The operator ran the publish path against the staged `build/docker/` contexts and
confirmed it behaves as designed (tag-immutable re-push stays a logged no-op).
The M2 ECR path is **accepted**; no further code changes.

## Recommended next steps

- None for M2. The untagged-manifest lifecycle policy stays postponed (D41) and
  is deferred to **M8** by operator decision (2026-12-08).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/container/ContainerScaffoldingSupport.groovy` | 2026-12-08 20:30 | New: stock Dockerfile/nginx.conf templates + idempotent provision + scaffold task + context dir |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImageExtension.groovy` | 2026-12-08 20:30 | Add `dependsOn` field |
| `build-plugin/src/main/groovy/com/archipelago/plugins/dockerimage/DockerImagePlugin.groovy` | 2026-12-08 20:30 | Wire `dockerImage.dependsOn` in afterEvaluate |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-12-08 20:30 | Opt-in container packaging: stage bootJar → build/docker/app.jar |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-12-08 20:30 | Opt-in container packaging: stage dist → build/docker/dist; retire buildImage placeholder |
| `build-plugin/src/test/groovy/com/archipelago/plugins/container/ContainerScaffoldingSupportTest.groovy` | 2026-12-08 20:30 | New: 9 tests (templates + idempotency + escape hatch) |
| `build-plugin/src/test/groovy/com/archipelago/plugins/dockerimage/DockerImagePluginTest.groovy` | 2026-12-08 20:30 | New: 2 tests (dependsOn wiring + buildContext default) |
| `build-plugin/src/test/groovy/com/archipelago/plugins/spring/SpringServicePluginTest.groovy` | 2026-12-08 20:30 | New: 2 tests (opt-in gating + staging/scaffold) |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-12-08 20:30 | Drop archiveFileName + hand-wired dockerBuildImage |
| `examples/pacific-atoll/atoll-spring-service/Dockerfile` | 2026-12-08 20:30 | Scaffolded shape; no EXPOSE |
| `examples/seashell-island/spring-service/build.gradle` | 2026-12-08 20:30 | Drop archiveFileName + hand-wired dockerBuildImage |
| `examples/seashell-island/spring-service/Dockerfile` | 2026-12-08 20:30 | Scaffolded shape; no EXPOSE |
| `dev-log/iac/m2-ecr-container-staging.md` | 2026-12-08 21:22 EST | Operator acceptance recorded: staged-context publish confirmed; ECR path accepted; lifecycle policy (D41) deferred to M8 |
