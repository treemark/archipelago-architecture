# scripts

Operator scripts for the AWS/Pulumi bootstrap. They are **not** a Gradle wrapper:
the state bucket and KMS alias stay owned by `<project>:pulumiBootstrapState`
(D36), and these scripts cover only what that task cannot own.

| Script | Purpose |
|--------|---------|
| `aws-bootstrap.sh` | Create-only bootstrap of account-level elements: reuses/creates the apex Route53 zone (D38), creates the ECR repositories listed in `lib/ecr-repos.txt` (D39), creates the IAM task-role template listed in `lib/task-roles.txt` (D48), compares the live registrar delegation (MP9), audits the pre-D33 bucket, runs the MP10 DNS/ACM checks. Delegates the state backend to `pulumiBootstrapState`. |
| `dev-setup.sh` | Machine-local setup: toolchain versions, SSO profile check, `~/.gradle/gradle.properties` identity overrides, `pulumiLogin` + `pulumi whoami`. |
| `lib/common.sh` | Shared shell helpers (logging, dry-run, `awsq` identity wrapper). |
| `lib/ecr-repos.txt` | ECR repository manifest, one per container image. Name = the Gradle project path minus the root project name (`:examples:pacific-atoll:atoll-spring-service` → `examples/pacific-atoll/atoll-spring-service`), which is exactly what `archipelago.publish-container-ecr` derives. |
| `lib/task-roles.txt` | IAM role-template manifest, one per account-level task-role template. A template is **trust-policy-only, no permissions** (D48); the environment stack instantiates it per (env, owner) as `archipelago-<env>-<owner>-task` and attaches permissions there. |

```bash
./scripts/aws-bootstrap.sh --dry-run      # inspect, create nothing
./scripts/aws-bootstrap.sh --yes          # apply (idempotent; never deletes)
./scripts/dev-setup.sh --dry-run          # show the gradle.properties seed
```

Both accept `--env`, `--profile`, `--region`, `--bootstrap-project`,
`--account-id` (assertion only), `--dry-run`, `--yes`, `--help`.
`aws-bootstrap.sh` also takes `--repos-file <path>`, `--skip-repos`,
`--task-roles-file <path>` and `--skip-task-roles`.

Rules baked in:

- **Create-only.** Nothing is ever deleted — retiring an environment or a zone
  stays manual (D36). The single repair is an idempotent tag upsert on the zone.
- **ECR repositories are account-level** (D39). One repo per image, shared by
  every environment; tags carry env/branch. Losing a repo tag breaks a pinned
  deploy, so nothing here deletes a repository or an image.
- **Task-role templates are account-level and permission-less** (D48). The script
  creates `archipelago-task-template` with only its assume-role policy
  (`ecs-tasks.amazonaws.com`); permissions are attached by the environment stack
  to the per-(env, owner) roles it instantiates. Create-only — never deleted or
  rewritten here.
- **Two zones with the same name is a hard stop.** It reports both ids and
  refuses to continue, so the `create=false` by-name lookup D38 relies on can
  never silently pick the wrong zone.
- **Identity is derived, never stored.** No account id, no secrets in the repo
  (D30/D32); `--account-id` only asserts against what STS returns, and root is
  refused.
- **Still manual** (console-only, by design): MP1 account, MP2 Identity Center,
  MP9 registrar NS.

Bash 3.2 compatible (macOS `/bin/bash`): no associative arrays, no `mapfile`.
Only `aws`, `pulumi`, `git`, `gradlew`, `dig` are required — no `jq`; JSON is
read through `aws --query`. Verify syntax with `bash -n scripts/*.sh scripts/lib/common.sh`.
