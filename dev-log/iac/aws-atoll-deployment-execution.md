# AWS atoll deployment — execution log

## Summary

Execution of `dev-log/iac/aws-atoll-deployment-plan.md` from M0 onward; the plan
is at rev 4 after this session's decisions. Manual bootstrap steps live in
`dev-log/iac/aws-manual-prerequisites.md`.

**M0 steps 1–2 done.** Homebrew provides `pulumi` 3.278.0 and `awscli` 2.43.1
under `/opt/homebrew/bin` (both symlinked into the Cellar, no shell changes).
AWS access is IAM Identity Center: session `archipelago-admin`, account
`273397486240`, role `AdministratorAccess`, region `us-east-2`, profile alias
`ArchipelagoAdmin` added and verified this session
(`aws sts get-caller-identity --profile ArchipelagoAdmin` →
`assumed-role/AWSReservedSSO_AdministratorAccess_fe78864.../treemark`). The
earlier `aws login` session resolved to `arn:aws:iam::273397486240:root` and is
not used for deployments.

Read-only account survey: **zero** Route53 hosted zones;
`archipelago-architecture.com` is registered at GoDaddy and parked (NS
`ns71/ns72.domaincontrol.com`, apex A `15.197.148.33` / `3.33.130.190`); Pulumi
has no backend yet (`pulumi whoami` → not logged in).

**Decisions taken, folded into the plan as D25–D28:** the platform stack owns the
zone lifecycle with lookup-or-create plus a `delegated` gate and `protect:true`
(option C); deploy region `us-east-2` with the CloudFront certificate pinned to
`us-east-1`, which means **two** wildcard certificates and one pinned provider
alias; state backend is **S3** with the `passphrase` secrets provider; the AWS
profile is `ArchipelagoAdmin`.

**M0 step 3 (MP5) done**, run by the operator on 2026-12-02:
`archipelago-pulumi-state-273397486240`, location `us-east-2`, ARN
`arn:aws:s3:::archipelago-pulumi-state-273397486240`. Verified read-only
afterwards: `get-bucket-versioning` → `Enabled`, `get-public-access-block` → all
four flags `true`, `get-bucket-location` → `us-east-2`.

**M0 step 4 (MP6) still open** and is now the only thing left in M0:
`PULUMI_CONFIG_PASSPHRASE` plus
`pulumi login "s3://archipelago-pulumi-state-273397486240?region=us-east-2&profile=ArchipelagoAdmin"`.
The DNS half of the old M0 defers to the M3 bootstrap (`hostedZone.create=true`
→ NS delegation at GoDaddy → `delegated=true`).

**OQ1 answered (D29):** plugin ids are `archipelago.pulumi-lib` (library) and
`archipelago.pulumi-stack` (lifecycle), with `archipelago.pulumi` kept as a
deprecated alias to `pulumi-lib` until M10. §4 of the plan already assumes this
split, so no §4 rewrite is needed; `documentation/architecture/patterns.md` and
`fundamentals.md` (which still describe `pulumi` as the library and `pulumi-lib`
as aspirational) are corrected at M10, and `core/pulumi` +
`atoll/atoll-pulumi-lib` stay green through the alias. This unblocks M1.

## Recommended next steps

- MP6: export `PULUMI_CONFIG_PASSPHRASE` (store it in the password manager),
  then `pulumi login s3://…?region=us-east-2&profile=ArchipelagoAdmin`; M0 closes
  there.
- M1 (unblocked by D29): create the real plugin ids `archipelago.pulumi-lib` /
  `archipelago.pulumi-stack` with `archipelago.pulumi` delegating to the former,
  port §4.1–§4.4, and add `examples/pulumi-smoke`, verified by
  `:examples:pulumi-smoke:pulumiPreview -Pstack=dev`.
- M3 bootstrap: zone → MP9 delegation → `delegated=true` → both certificates.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 10:52 | New. M0 steps 1–2 recorded (CLI versions, SSO principal, account survey, decisions D25–D28); M0 3–4 outstanding. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 10:52 | New. Manual bootstrap runbook MP1–MP12. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 10:52 | Rev 4: D3 amended, D25–D28 added, region sweep to us-east-2, zone lifecycle + two-cert exports, M0 rewritten, R18–R20, OQ2 closed. |
| `dev-log/iac/README.md` | 2026-12-02 10:52 | Chronology bullets for plan rev 4, the execution log, and the runbook. |
| `~/.aws/config` | 2026-12-02 10:52 | Added the `[profile ArchipelagoAdmin]` alias (outside the repo). |
| `dev-log/iac/aws-atoll-deployment-execution.md` | 2026-12-02 11:15 | MP5 (state bucket) recorded as done with the operator's output + read-only verification; OQ1 answer recorded as D29; next steps narrowed to MP6 then M1. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-02 11:15 | Rev 4 continued: D29 added (plugin ids — OQ1 answered), §3 naming note updated, M0 item 3 marked done, §11 notes M1 is unblocked. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 11:15 | MP5 flipped to done with the operator's bucket output plus the three read-only verification commands; status line and change log updated. |
| `dev-log/iac/README.md` | 2026-12-02 11:15 | Chronology: execution-log bullet now records M0 step 3 done, MP6 open, and the OQ1/OQ2 answers. |
