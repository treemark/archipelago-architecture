# M2 — ECR publish path

## Summary

Plan rev 17 inserts two ownership decisions ahead of the ECR work: **D39** — ECR
repositories are *account-level* (one per app, shared by every environment; tags
carry env/branch), so `scripts/aws-bootstrap.sh` creates them and the build only
verifies; **D40** — the repository name is the Gradle project path with the root
project name dropped (`:examples:pacific-atoll:atoll-spring-service` →
`examples/pacific-atoll/atoll-spring-service`), derived by
`PublishUtils.determineEcrRepoName` so consumer repos with deeper nesting match
automatically; **D41** — tags are `IMMUTABLE` and re-publishing an existing tag is
a no-op with `-Parchipelago.ecr.tag=` as the iteration escape hatch.

Why not Pulumi: a per-stack resource would either create one repo per environment
(wrong, they are account-wide) or have two stacks fight over one name, and M2 has
to publish *before* any stack exists (M3 is the first `pulumi up`). Creating a repo
also needs ECR admin, which the publish task should not hold.

A real bug surfaced while checking the boundary: `determineEcrRepoName` walked the
parent chain **to the root**, producing
`archipelago-architecture/examples/pacific-atoll/atoll-spring-service`, while its
own javadoc and plan M2's verify command said `island/module`. D40 removes the root
segment; ECR names cannot be renamed, so this had to be settled before anything
created a repository.

Step 1 (script side) is complete: `scripts/lib/ecr-repos.txt` is the manifest,
`aws-bootstrap.sh` gained step 5 with `--repos-file` / `--skip-repos`, and a live
`--dry-run` reports both repositories missing with the exact
`aws ecr create-repository` command and zero mutation. The manifest loop reads on
fd 3 because `confirm` reads stdin — reading the manifest on stdin would have
silently eaten a repo name on the first interactive prompt.

Steps 2–3 (plugin + naming fix) are done and compile clean
(`:build-plugin:compileGroovy` quiet). `archipelago.publish-container-ecr` applies
`archipelago.docker-image`, registers `ecrEnsureRepository` (verify-only unless
`containerPublish { createOnMissing = true }`, with a failure message naming both
the script and the exact `aws ecr create-repository` flags) and
`dockerPublishImage` (`dependsOn ecrEnsureRepository, dockerBuildImage` → probe
`describe-images` for the tag → `get-login-password` piped into
`docker login --password-stdin` → tag → push). Nothing is resolved at
configuration time: repo name from the project path, tag from
`-Parchipelago.ecr.tag` → `tagOverride` → `tag` → `<branch>-<short-sha>`, registry
from `AwsProvider.containerRegistry`, identity from `AwsIdentity` — so no account
id, region or git call is committed or made during sync. Shelling out is
`ShellUtils` only; `EcrSupport.probe` is the non-throwing variant the existence
checks need (an absent repo or tag exits non-zero by design).

`determineEcrRepoName` now tokenizes `project.path` and drops the root, and the
now-unused private `getArtifactParts` walker is gone. Two JUnit tests pin the
contract (`19 tests, 0 failures`): the four-level nesting above yields
`examples/pacific-atoll/atoll-spring-service`, and the root project throws.

Steps 4–6 are done and verified end-to-end against account `273397486240`.

Step 4 (consumers): both `spring-service` modules apply
`archipelago.publish-container-ecr` only — it applies `archipelago.docker-image`
itself — and each gains a `Dockerfile`, `dockerImage { buildContext = projectDir }`
and `dockerBuildImage dependsOn bootJar`. **Deviation from §7.1:** the planned
`COPY build/libs/*.jar app.jar` cannot work, because Spring Boot also writes a
`*-plain.jar` and a dev workspace accumulates versions; the first attempt
(disabling `jar`) still broke on stale jars, so the consumers now pin
`bootJar { archiveFileName = 'app.jar' }` and the Dockerfile copies that one name.
`EXPOSE` is 8090 (atoll) / 8080 (seashell), matching `application.yml`.

Step 6 (verification), in order: `bash -n` clean; `--dry-run` reported both repos
missing with the create command and mutated nothing; the real
`./scripts/aws-bootstrap.sh --yes --skip-state --skip-zone` created both
(`IMMUTABLE`, `scanOnPush=true`) and the second run reported `exists` for both;
`ecrEnsureRepository` on the still-missing repo failed with the script + CLI
commands; `dockerPublishImage` pushed atoll
`…:feature-IaC-0954b706` (`sha256:a9f2d35…`) and seashell
`…:feature-IaC-0954b706` (`sha256:c1acefb…`); `docker run -p 8090:8090 <ref>` +
`curl localhost:8090/api/auth/me` → `401`; the second atoll publish logged the
immutability no-op. `:build-plugin:test` is green (19 tests, incl. the two D40
cases). Docs updated to rev 17 (D39–D41, §4.6, §8 M2) plus the READMEs.

Two open threads, both recorded rather than silently fixed: ECR now holds untagged
manifests beside each tagged image (BuildKit provenance attestations — harmless,
and there is no lifecycle policy by design yet), and `pulumi-stack` does **not**
yet depend on `dockerPublishImage` (§4.6 marks this as M4 work).

## Recommended next steps

- M3: the platform stack (§8), now unblocked — nothing in M2 holds it.
- Wire `pulumi-stack`'s pulumi tasks to `dockerPublishImage` when M4 first
  references an image (the bean's `imageRef` already points at the new names).
- Decide on an ECR lifecycle policy separately: it is the one thing that would
  delete images, so it needs its own decision rather than riding on D39.
- CI: a branch-sha tag is unique per commit, so a re-run on the same commit is the
  no-op case; a release job would want `-Parchipelago.ecr.tag=<version>`.

## Follow-up (rev 18)

The `archiveFileName` rename + `COPY build/libs/app.jar` wiring above was
superseded: tiers now scaffold a stock Dockerfile and stage the bootJar into a
single-file `build/docker/` context (D42/D43), and the image declares no port
(D45). See `dev-log/iac/m2-ecr-container-staging.md`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `scripts/lib/ecr-repos.txt` | 2026-12-08 18:20 | New. ECR repository manifest: the two container images, with the naming rule (D40) and the "plugin derives the same string" contract. |
| `scripts/aws-bootstrap.sh` | 2026-12-08 18:20 | Step 5 "ECR repositories": describe → create (`scanOnPush`, `IMMUTABLE`), read-only under `--dry-run`, manifest on fd 3, new `--repos-file` / `--skip-repos`; later steps renumbered 6–8; usage + header updated for D39. |
| `scripts/README.md` | 2026-12-08 18:20 | Manifest row, `--repos-file` / `--skip-repos`, and the account-level ECR rule (D39). |
| `dev-log/iac/m2-ecr-publish.md` | 2026-12-08 18:20 | New. This session log. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/PublishUtils.groovy` | 2026-12-08 18:52 | `determineEcrRepoName` is now the project path minus the root project (D40), throws for the root, javadoc explains D39/D40; dead `getArtifactParts` removed. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/ecr/ContainerPublishPlugin.groovy` | 2026-12-08 18:52 | New. `ecrEnsureRepository` (verify, create only on explicit opt-in) + `dockerPublishImage` (login → tag → push, IMMUTABLE no-op, skip property). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/ecr/ContainerPublishExtension.groovy` | 2026-12-08 18:52 | New. `containerPublish { repo, tag, tagOverride, createOnMissing }`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/ecr/EcrSupport.groovy` | 2026-12-08 18:52 | New. AWS/ECR + docker command builders, `probe`/`run` via `ShellUtils`, `defaultTag`. |
| `build-plugin/build.gradle` | 2026-12-08 18:52 | Registers `archipelago.publish-container-ecr`. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/publish/PublishUtilsTest.groovy` | 2026-12-08 18:52 | Two D40 tests: root dropped from the repo name, root project throws. |
| `examples/pacific-atoll/atoll-spring-service/Dockerfile` | 2026-12-08 18:44 | New. `eclipse-temurin:21-jre`, `COPY build/libs/app.jar`, `EXPOSE 8090`, `java -jar`. |
| `examples/seashell-island/spring-service/Dockerfile` | 2026-12-08 18:44 | New. Same shape, `EXPOSE 8080`. |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-12-08 18:48 | Applies `archipelago.publish-container-ecr`; `bootJar { archiveFileName = 'app.jar' }`, `dockerImage { buildContext }`, `dockerBuildImage dependsOn bootJar`. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-12-08 18:48 | Same wiring. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 18:58 | Rev 17: header status, D39–D41, §4.6 rewritten to the shipped shape, §8 M2 marked done with evidence, §11 item 3, revision-table row. |
| `build-plugin/README.md` | 2026-12-08 19:02 | "Container Image Publishing (ECR)" section + `spring-service` table row now points at it. |
| `documentation/architecture/patterns.md` | 2026-12-08 19:02 | "Container Image Publishing" (D39–D41) + the "no publish plugin" rule scoped to *library* artifacts. |
| `examples/README.md` | 2026-12-08 19:02 | Deploy-wiring exception for the two islands' `spring-service` modules. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-08 19:00 | M2 marked done; ECR has no manual console step (script step 5). |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-08 19:00 | New "M2 — ECR publish path" section (repos, pushes, runtime check, the `app.jar` deviation, untagged attestation manifests) + next-steps update. |
| `dev-log/iac/README.md` | 2026-12-08 19:00 | M2 bullet pointing at this session log. |
