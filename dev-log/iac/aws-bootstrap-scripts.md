# M1.5 — operator bootstrap scripts

## Summary

Plan rev 16 inserts **M1.5** between M1 (plugin port) and M2 (ECR publish). Reason:
the account-level AWS elements were still a twelve-step manual runbook
(`aws-manual-prerequisites.md` MP1–MP12), and the 2026-12-08 duplicate hosted zone
(`Z0574402E4MVK4P9SLYC`) came from running the same `create-hosted-zone` command by
hand twice. The scripts make that mistake structurally impossible.

Coverage boundary, taken from source rather than memory: `AwsStateBackend.provision`
creates exactly the per-env S3 bucket (versioning + public-access-block + SSE
AES256) and the per-env KMS key + alias (D36); `pulumiLogin` writes the CLI
credentials. Everything else — apex zone, registrar delegation, the pre-D33 bucket,
the CLI versions, the SSO profile, the Gradle user properties — is outside tooling,
so it lives in `scripts/`.

Decisions (operator picks, 2026-12-08): delegate bucket/KMS to
`pulumiBootstrapState` (one implementation, D36); label the milestone `M1.5`;
scripts at repo root under `scripts/`; `--yes` required for mutations; default
`--bootstrap-project` `:examples:pulumi-smoke` but overridable; **zone tags
re-applied idempotently** (the only drift repaired); **legacy bucket report-only**;
**live-delegation comparison included** (~15 lines, catches the exact failure mode
just cleaned up).

Delivered files: `scripts/lib/common.sh` (logging, `--dry-run`, `q`/`run`,
`confirm`, `awsq` identity wrapper, `clean_hosts`), `scripts/aws-bootstrap.sh`
(7 steps, create-only), `scripts/dev-setup.sh` (toolchain, SSO profile,
`~/.gradle/gradle.properties` seed, `pulumiLogin` + `pulumi whoami`),
`scripts/README.md`. Bash 3.2 compatible (macOS `/bin/bash` 3.2.57), no `jq` — JSON
is read through `aws --query`.

Implementation detail worth recording: a gTLD answers a delegation query in the
**AUTHORITY** section with `ANSWER: 0`, so `dig +short +norecurse … @a.gtld-servers.net`
prints nothing. The TLD check therefore uses
`dig +norecurse +noall +authority` and parses `$4 == "NS"`. The live-delegation
guardrail is read-only, so it runs under `--dry-run` too.

Live results against account `273397486240` (2026-12-08 17:49 EST):
`--dry-run` finds zone `Z0892798WLNH7DIJRVPH`, shows the tag upsert as the only
mutation, reports the live delegation at 8.8.8.8 matching that zone's four NS, and
both ACM lists empty (expected until M3). `--account-id 000000000000` exits 1 at
the identity step before any mutation. `--domain example.invalid` exercises the
create branch in dry-run (no zone, prints the two commands it would run). The
pre-D33 bucket `archipelago-pulumi-state-273397486240` still exists and is **empty**
(0 objects under `.pulumi/`), so retiring it is safe and remains a manual decision
(D36). `dev-setup.sh --dry-run` prints the commented properties seed without
writing it; the live profile is `ArchipelagoAdmin` over session
`archipelago-admin`, and docker's daemon is currently down (warned, not fatal).

Documentation wiring: `scripts/README.md`; root `README.md` (layout line +
Getting-started block); `documentation/development/setup.md` §5; plan rev 16
(header, new §8 M1.5, §11 item 6, change log); every matching MP in
`aws-manual-prerequisites.md` gained an `**Automated:**` line; `dev-log/iac/README.md`
chronology bullet.

## Recommended next steps

- Run `./scripts/aws-bootstrap.sh --yes` once to apply the tag upsert for real
  (dry-run only so far) and confirm the three tags land on `Z0892798WLNH7DIJRVPH`.
- Optionally retire the empty pre-D33 bucket
  `archipelago-pulumi-state-273397486240` by hand (D36: no automation deletes state).
- Run `./scripts/dev-setup.sh` for real if a seeded `~/.gradle/gradle.properties`
  block is wanted (currently absent, so the script would append one).
- **Pause before M2 (ECR publish)** — the standing constraint: do not start M2
  without explicit confirmation.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `scripts/lib/common.sh` | 2026-12-08 17:49 | New. Shared helpers: logging levels, `--dry-run`-aware `run`, `confirm`, `awsq` (one resolved identity), `clean_hosts`, `each_line`. Bash 3.2 only. |
| `scripts/aws-bootstrap.sh` | 2026-12-08 17:49 | New. Create-only bootstrap: preflight, identity (root refused, `--account-id` assertion), state backend via `pulumiBootstrapState`, apex zone reuse/create + tag upsert + two-zone hard stop, live-delegation guardrail, pre-D33 bucket audit, MP10 battery. |
| `scripts/dev-setup.sh` | 2026-12-08 17:49 | New. Machine-local setup: toolchain floor, SSO profile keys, commented `~/.gradle/gradle.properties` seed at `chmod 600`, `pulumiLogin` + `pulumi whoami`. |
| `scripts/README.md` | 2026-12-08 17:49 | New. Purpose, usage, the create-only/never-delete rules, what stays manual, Bash 3.2 note. |
| `README.md` | 2026-12-08 17:49 | Layout line for `scripts/` + a Getting-started bootstrap block pointing at `scripts/README.md`. |
| `documentation/development/setup.md` | 2026-12-08 17:49 | New §5 "AWS / Pulumi Bootstrap (optional)" with the two script invocations and the manual-console caveat. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-08 17:49 | Summary automation paragraph + `**Automated:**` annotations on MP3, MP4, MP5, MP6, MP8, MP9 (check only), MP10; change-log row. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-08 17:49 | Rev 16: header status, new §8 "M1.5 — Operator bootstrap scripts" with verify block, §11 item 6, change-log row. No decision change (D36/D38 now enforced in code). |
| `dev-log/iac/README.md` | 2026-12-08 17:49 | Chronology bullet for M1.5 naming the new session log. |
| `dev-log/iac/aws-bootstrap-scripts.md` | 2026-12-08 17:49 | New. This session log. |
