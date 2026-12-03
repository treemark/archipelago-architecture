# AWS manual prerequisites (bootstrap runbook)

## Summary

Every step an operator must take by hand. Pulumi cannot own these: they need an
identity, a domain registrar, or a state store that must exist before any stack
state does (chicken-and-egg). Run once per account or per machine as marked; a
second account repeats only the marked items (MP12).

Status 2026-12-03 (account `273397486240`): MP1–MP5 and MP7 done; MP8–MP10
pending; MP11 belongs to M6. MP6 lost its manual half — D32/D36 landed in code
2026-12-02, so the per-env bucket + KMS key are created by a task and there is no
passphrase any more. **The `dev` backend now exists**: bucket
`archipelago-pulumi-state-273397486240-dev` + key
`alias/archipelago/pulumi-state-dev`, created by `pulumiBootstrapState -Penv=dev`
on 2026-12-03 (green twice, so idempotency is proven); only `pulumiLogin` remains.

**Landed 2026-12-02 (D32–D36):** `awskms` (KMS) replaced `passphrase`; buckets +
KMS keys are per environment (`archipelago-pulumi-state-<account>-<env>`,
default `dev`); the explicit, idempotent `pulumiBootstrapState` task (opt-in
`-Parchipelago.pulumi.autoProvision=true`, option C) replaces the manual MP5 for
new environments. The 2026-12-02 bucket below predates D33 and is no longer what
`dev` derives: it is reachable only through an explicit
`-Parchipelago.pulumi.state-backend` override, so keep it until its state is
migrated or confirmed empty.

## Checklist

### MP1 — Account and root hygiene (once per account) — done
- Create the AWS account; enable root MFA; delete any root access keys.
- Root is for billing and IAM recovery only, never for deployments.

### MP2 — IAM Identity Center (once per account) — done
- Enable Identity Center; create the operator user; create and assign the
  `AdministratorAccess` permission set for the account.
- Verify: the account tile shows `AdministratorAccess` in the portal.

### MP3 — SSO profile and alias (once per machine) — done
```bash
aws configure sso --profile ArchipelagoAdmin     # or reuse an existing session
aws sso login --profile ArchipelagoAdmin
aws sts get-caller-identity --profile ArchipelagoAdmin
```
- `~/.aws/config` alias (reuses the existing `archipelago-admin` session):
  ```ini
  [profile ArchipelagoAdmin]
  sso_session = archipelago-admin
  sso_account_id = 273397486240
  sso_role_name = AdministratorAccess
  region = us-east-2
  ```
- Expect `assumed-role/AWSReservedSSO_AdministratorAccess_*`, never `...:root`.
- Profile names are case-sensitive; `profile=` in the state URL must match.

### MP4 — CLIs (once per machine) — done
```bash
brew install pulumi awscli
pulumi version   # >= 3.100; 3.278.0 installed
aws --version    # 2.43.1 installed
```

### MP5 — Pulumi state bucket (once per account) — done 2026-12-02, now automated
New environments skip this section: `pulumiBootstrapState` (MP6) creates
`archipelago-pulumi-state-<account>-<env>` and
`alias/archipelago/pulumi-state-<env>` idempotently (D36). The bucket below was
made by hand before D33, so it is reachable only through
`-Parchipelago.pulumi.state-backend=s3://archipelago-pulumi-state-273397486240?region=us-east-2`.
```bash
B=archipelago-pulumi-state-273397486240
aws s3api create-bucket --bucket $B --region us-east-2 \
  --create-bucket-configuration LocationConstraint=us-east-2
aws s3api put-bucket-versioning --bucket $B \
  --versioning-configuration Status=Enabled
aws s3api put-public-access-block --bucket $B \
  --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
```
Result of the run: `BucketArn: arn:aws:s3:::archipelago-pulumi-state-273397486240`,
location `us-east-2`.
Verification (all confirmed 2026-12-02):
```bash
aws s3api get-bucket-versioning      --bucket $B --profile ArchipelagoAdmin  # Enabled
aws s3api get-public-access-block    --bucket $B --profile ArchipelagoAdmin  # all four true
aws s3api get-bucket-location        --bucket $B --profile ArchipelagoAdmin  # us-east-2
```
- SSE-S3 default is enough; **not** the platform KMS key (it does not exist yet).
- The S3 backend has no locking: one writer at a time, so CI must never run
  while an operator deploys.
- The bucket is never managed by a Pulumi stack; deleting it deletes all state
  (versioning is the safety net).

### MP6 — Pulumi backend + KMS secrets provider (once per machine) — no passphrase
```bash
# 1. Per-env state bucket + KMS key (idempotent; never deletes anything):
./gradlew :examples:pulumi-smoke:pulumiBootstrapState -Penv=dev

# 2. Log the CLI in to the derived backend:
./gradlew :examples:pulumi-smoke:pulumiLogin -Penv=dev
pulumi whoami        # prints the s3:// URL
```
- Result 2026-12-03 (`-Penv=dev`): bucket `archipelago-pulumi-state-273397486240-dev`
  (versioning `Enabled`, public-access-block all four `true`, SSE AES256), key
  `2c0536b4-c7a3-4712-a522-1c1fda197763` (`CUSTOMER`, `Enabled`, tagged
  `archipelago:env=dev`), alias `alias/archipelago/pulumi-state-dev`. A second run
  reported every step `already present`.
- No `PULUMI_CONFIG_PASSPHRASE` / `archipelago.pulumi.passphrase` any more (D32):
  the stack is created with
  `secretsProvider = awskms://alias/archipelago/pulumi-state-<env>?region=<region>`,
  so state secrets are protected by KMS + IAM instead of a shared secret.
- `~/.gradle/gradle.properties` now holds only optional identity overrides
  (`dev-log/iac/gradle.properties.template`); `chmod 600` it anyway.
- A stack created before D32 keeps its `passphrase` provider —
  `pulumi stack change-secrets-provider awskms://alias/archipelago/pulumi-state-<env>?region=<region>`
  migrates it once.
- The plugin passes the resolved `AWS_PROFILE`/`AWS_REGION` to the CLI, so
  `pulumi login`, the S3 backend and KMS all use the identity that
  `aws sts get-caller-identity` reports.

### MP7 — Domain (once per organisation) — done
- `archipelago-architecture.com` registered at GoDaddy. Apex currently parked
  (NS `ns71/ns72.domaincontrol.com`, A `15.197.148.33`, `3.33.130.190`).

### MP8 — Hosted zone (per account, at the M3 bootstrap)
- `hostedZone.create=true` + `delegated=false` → the platform creates the zone
  (`protect: true`) and exports `hostedZoneNameServers`.
- Alternative (keeps D25 at `create=false`):
  `aws route53 create-hosted-zone --name <domain> --caller-reference $(date +%s)`.

### MP9 — NS delegation at the registrar (per account) — the irreducible manual step
- Paste the four `hostedZoneNameServers` into GoDaddy → DNS → Nameservers →
  "I have my own nameservers" (or replace the NS records).
- No AWS API can do this. Automating it needs the community
  `pulumiverse/godaddy` provider (option D, rejected for v1).
- Expect the GoDaddy parking A records to stop resolving.

### MP10 — Verify DNS and both certificates (after MP9 + `delegated=true`)
```bash
dig +short NS archipelago-architecture.com
aws acm list-certificates --region us-east-1 \
  --query "CertificateSummaryList[?DomainName=='*.<domain>']"
aws acm list-certificates --region us-east-2 \
  --query "CertificateSummaryList[?DomainName=='*.<domain>']"
```

### MP11 — Google OAuth (M6)
- Create the OAuth client; authorized JS origin `https://app.<domain>`; redirect
  URI matching the BFF's login path; store the client secret in Secrets Manager.

### MP12 — Second account (M9 rehearsal)
- Repeat MP1–MP6 and MP8–MP10 only. No code, plan, or build changes.

## Recommended next steps

- MP6 (run `pulumiBootstrapState` then `pulumiLogin`, both `-Penv=dev`; no
  passphrase to copy anywhere).
- M1 close-out: the migrated `dev` override above, plus verification that
  `pulumiUp`/`pulumiDestroy` work against a real S3 backend.
- MP8–MP10 at the M3 bootstrap; MP9 is the only step that needs a human at a
  registrar.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 10:52 | New. Manual bootstrap runbook MP1–MP12 (account, Identity Center, SSO alias, CLIs, state bucket, Pulumi login, domain, zone, NS delegation, verification, OAuth, second account). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 11:15 | MP5 marked **done** with the recorded `create-bucket` output (ARN + `us-east-2`) and the three verification commands; status line now MP1–MP5 + MP7 done. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 18:57 | MP6 rewritten: passphrase in `~/.gradle/gradle.properties` + `pulumiLogin` task (template `dev-log/iac/gradle.properties.template`). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 19:57 | D32–D36 landed in code: MP6 rewritten around `pulumiBootstrapState` + `pulumiLogin` (no passphrase, `awskms` secrets provider); MP5 marked automated; status and next steps updated. |
