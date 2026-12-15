# AWS manual prerequisites (bootstrap runbook)

## Summary

Every step an operator must take by hand. Pulumi cannot own these: they need an
identity, a domain registrar, or a state store that must exist before any stack
state does (chicken-and-egg). Run once per account or per machine as marked; a
second account repeats only the marked items (MP12).

Status 2026-12-03 (account `273397486240`): MP1–MP5, MP7 and **MP8 done**; MP6
done (M1 ran against that backend); **MP9 done** (delegation verified at the `.com`
TLD 2026-12-03 21:57 EST); MP10 half done (certs wait for M3); MP11 belongs to
M6. The per-env bucket + KMS key are created by a task (D32/D36, so no
passphrase any more). **The `dev` backend exists**: bucket
`archipelago-pulumi-state-273397486240-dev` + key
`alias/archipelago/pulumi-state-dev`, created by `pulumiBootstrapState -Penv=dev`
on 2026-12-03 (green twice, so idempotency is proven).

**MP8 done by hand 2026-12-03 21:47 EDT (D38)** — zone `Z0892798WLNH7DIJRVPH`
created with the alternative path below, so the platform is pinned to
`hostedZone.create=false` + `hostedZone.delegated=true`.

**Duplicate zone `Z0574402E4MVK4P9SLYC` deleted 2026-12-08 16:56 EST** — the
by-name lookup D38 depends on is unambiguous again, so M3 is unblocked on the DNS
side. All other status is unchanged.

**Automated since 2026-12-08 (plan rev 16, M1.5), extended 2026-12-10 (M3 Step 1):**
`scripts/aws-bootstrap.sh` owns MP5/MP6's create path, MP8's reuse-or-create, the
MP9 delegation check, the MP10 battery and the account-level IAM task-role
template (D48); `scripts/dev-setup.sh` covers the machine-local half of
MP3/MP4/MP6. MP1, MP2, MP7, the registrar edit in MP9, MP11 and MP12 stay manual
(console only). See `scripts/README.md` and
`dev-log/iac/aws-bootstrap-scripts.md`.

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
- **Automated:** the account-level IAM *task-role template*
  (`archipelago-task-template`, trust policy only, no permissions — D48) is
  created by `./scripts/aws-bootstrap.sh` (step 6, fed by
  `scripts/lib/task-roles.txt`); there is no manual console step for it. The
  environment stack instantiates it per (env, owner) as
  `archipelago-<env>-<owner>-task` and attaches permissions there.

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
- **Automated:** `./scripts/dev-setup.sh --sso-login` checks the four profile keys
  and runs the login; `aws configure sso` itself stays interactive.

### MP4 — CLIs (once per machine) — done
```bash
brew install pulumi awscli
pulumi version   # >= 3.100; 3.278.0 installed
aws --version    # 2.43.1 installed
```
- **Automated:** `./scripts/dev-setup.sh` verifies these versions and refuses
  pulumi < 3.100; it only warns on a docker daemon that is down (needed from M2).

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
- **Automated:** for new environments `./scripts/aws-bootstrap.sh` calls
  `pulumiBootstrapState`; the pre-D33 bucket above is audited (object count
  under `.pulumi/`) and never modified.

### MP6 — Pulumi backend + KMS secrets provider (once per machine) — no passphrase
```bash
# 1. Per-env state bucket + KMS key (idempotent; never deletes anything):
./gradlew :examples:pulumi-smoke:pulumiBootstrapState -Penv=dev

# 2. Log the CLI in to the derived backend:
./gradlew :examples:pulumi-smoke:pulumiLogin -Penv=dev
pulumi whoami --verbose   # shows the s3:// URL (plain whoami prints the user)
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
- **Automated:** `./scripts/dev-setup.sh` seeds those optional overrides (all
  commented, `chmod 600`) and then runs `pulumiLogin` + `pulumi whoami`.

### MP7 — Domain (once per organisation) — done
- `archipelago-architecture.com` registered at GoDaddy. Since 2026-12-03 it no
  longer uses GoDaddy parking: NS point at AWS (the *wrong* set — see MP9), and
  the old parking A records (`15.197.148.33`, `3.33.130.190`) no longer resolve.

### MP8 — Hosted zone (per account) — **done 2026-12-03, alternative path taken**
- Taken: created by hand (the alternative below), so **D38** pins the platform at
  `hostedZone.create=false` + `hostedZone.delegated=true` — lookup only, so
  Pulumi never owns or deletes the zone.
- Zone `Z0892798WLNH7DIJRVPH`, name `archipelago-architecture.com.`, STANDARD,
  2 record sets (SOA + NS), caller reference `archipelago-1796352423`.
- **Delegation set — the four NS for GoDaddy:**
  `ns-786.awsdns-34.net`, `ns-1627.awsdns-11.co.uk`, `ns-1343.awsdns-39.org`,
  `ns-53.awsdns-06.com`.
```bash
aws route53 create-hosted-zone --name archipelago-architecture.com \
  --caller-reference archipelago-$(date +%s) --profile ArchipelagoAdmin \
  --hosted-zone-config '{"Comment":"apex zone, manual bootstrap (D38); Pulumi declares hostedZone.create=false"}'
# tags afterwards — note the resource type has NO hyphen
aws route53 change-tags-for-resource --resource-type hostedzone \
  --resource-id Z0892798WLNH7DIJRVPH --add-tags \
  Key=archipelago:platform,Value=archipelago-platform-dev \
  Key=archipelago:domain,Value=apex \
  Key=archipelago:managed-by,Value=manual-bootstrap
```
- $0.50/mo. No `protect`, but Route53 refuses to delete a zone holding any record
  other than NS/SOA, so `app.<domain>` makes it effectively safe.
- **Duplicate removed 2026-12-08 16:56 EST:** untagged zone
  `Z0574402E4MVK4P9SLYC` shared this name (see MP9); the by-name lookup now
  returns only `Z0892798WLNH7DIJRVPH`.
- **Automated:** `./scripts/aws-bootstrap.sh` reuses the zone found by name or
  creates it with these three tags (idempotent upsert), and **hard-stops** when two
  zones share the name — the exact trap the duplicate above set.

### MP9 — NS delegation at the registrar — **done, verified 2026-12-03 21:57 EST**
- GoDaddy now lists MP8's four. Verified at 8.8.8.8 and 1.1.1.1 **and
  authoritatively at the `.com` TLD** (`dig +norecurse NS … @a.gtld-servers.net`
  returns the same four; note the TLD answer carries a 172800 TTL, so stale
  caches may hold the old set for up to two days). All four AWS servers answer the
  apex SOA (`ns-786.awsdns-34.net. awsdns-hostmaster.amazon.com. 1 …`).
- No DS at the `.com` apex → DNSSEC is off, so the NS swap cannot have broken
  validation. Apex A answers NODATA until M4 adds `app.<domain>`.
- What went wrong first: the registrar had been pointed at a *second* zone's set
  (`ns-25.awsdns-03.com`, `ns-926.awsdns-51.net`, `ns-1531.awsdns-63.org`,
  `ns-1929.awsdns-49.co.uk`). That zone — `Z0574402E4MVK4P9SLYC`, untagged,
  NS+SOA only, caller reference `archipelago-1796349765` — is a **duplicate in
  this same account**, created ~44 min before MP8's by an earlier manual run of
  the same command. (The earlier "another account" reading was wrong; resolvers
  were simply served the duplicate's delegation set, and nothing was ever
  published from it.)
- **Closed 2026-12-08 16:56 EST:** `Z0574402E4MVK4P9SLYC` deleted (change
  `C0527537QPQ82YWRZCW5`); `get-hosted-zone` on it now raises
  `NoSuchHostedZone`, so D38's by-name lookup is unambiguous again.
- No AWS API can set registrar NS; automating it would need the community
  `pulumiverse/godaddy` provider (option D, rejected for v1).
- **Automated (check only):** `./scripts/aws-bootstrap.sh` prints the zone's four
  NS and compares them with what 8.8.8.8 serves, warning on a mismatch or when
  nothing is delegated yet. The GoDaddy edit stays manual.
- `dev.archipelago-architecture.com` still resolves to loopback — `/etc/hosts`
  wins over DNS.

### MP10 — Verify DNS and both certificates (after MP9 + `delegated=true`)
```bash
dig +short NS archipelago-architecture.com @8.8.8.8
aws acm list-certificates --region us-east-1 \
  --query "CertificateSummaryList[?DomainName=='*.<domain>']"
aws acm list-certificates --region us-east-2 \
  --query "CertificateSummaryList[?DomainName=='*.<domain>']"
```

- Status 2026-12-03 21:57 EST: NS half **verified** (`dig +short NS … @8.8.8.8`
  → MP8's four, confirmed at the TLD too); the certificate half is pending M3's
  first up — both lists read empty today.
- **Automated:** `./scripts/aws-bootstrap.sh` runs this battery: NS at 8.8.8.8 and
  1.1.1.1, the `.com` TLD authority section, apex SOA, and ACM counts in
  `us-east-1` + the working region.

### MP11 — Google OAuth (M6)
- Create the OAuth client; authorized JS origin `https://app.<domain>`; redirect
  URI matching the BFF's login path; store the client secret in Secrets Manager.

### MP12 — Second account (M9 rehearsal)
- Repeat MP1–MP6 and MP8–MP10 only. No code, plan, or build changes.

## Recommended next steps

- M2 is **done** (2026-12-08). The ECR publish path exists end-to-end and the two
  repositories are created by `./scripts/aws-bootstrap.sh` (step 5, fed by
  `scripts/lib/ecr-repos.txt`), so there is **no manual console step** for ECR —
  MP1–MP12 never gain one. Next: M3.
- M3 with `hostedZone.create=false` + `delegated=true` (D38): **one** `pulumiUp`
  issues both wildcard certs; MP10's certificate half then closes.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 10:52 | New. Manual bootstrap runbook MP1–MP12 (account, Identity Center, SSO alias, CLIs, state bucket, Pulumi login, domain, zone, NS delegation, verification, OAuth, second account). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 11:15 | MP5 marked **done** with the recorded `create-bucket` output (ARN + `us-east-2`) and the three verification commands; status line now MP1–MP5 + MP7 done. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 18:57 | MP6 rewritten: passphrase in `~/.gradle/gradle.properties` + `pulumiLogin` task (template `dev-log/iac/gradle.properties.template`). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-02 19:57 | D32–D36 landed in code: MP6 rewritten around `pulumiBootstrapState` + `pulumiLogin` (no passphrase, `awskms` secrets provider); MP5 marked automated; status and next steps updated. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-03 21:55 | **MP8 done by hand** (zone `Z0892798WLNH7DIJRVPH`, delegation set, `--resource-type hostedzone` gotcha, D38 pin to `create=false`); **MP9 rewritten as blocked** — the registrar publishes a foreign AWS delegation set that answers SOA, so another account's zone is live; MP10 status + public-resolver note; MP6 status reconciled (M1 ran against S3); next steps reordered (MP9 → M2 → M3); MP7 parking note refreshed. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-03 21:57 | **MP9 verified done**: registrar now serves MP8's four (checked at 8.8.8.8, 1.1.1.1 and the `.com` TLD), apex SOA from `ns-786`, no DS; corrected the "another account" inference — the old set came from untagged duplicate zone `Z0574402E4MVK4P9SLYC` in this account; **delete it before M3** (ambiguous by-name lookup); MP10 NS half done; MP8 gets the duplicate note; next steps reordered. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-08 16:56 | **Duplicate zone deleted** (MP8 duplicate note, MP9 open action → closed with change id, status header line, next steps reordered to M2-first). |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-08 17:49 | M1.5 automation wiring: summary paragraph naming the split, and a `**Automated:**` line on MP3, MP4, MP5, MP6, MP8, MP9 (check only) and MP10 pointing at `scripts/aws-bootstrap.sh` / `scripts/dev-setup.sh`. |
| `dev-log/iac/aws-manual-prerequisites.md` | 2026-12-11 10:21 | M3 Step 1: summary "Automated since" now names the account-level IAM task-role template (D48); MP2 gains an `**Automated:**` line for `archipelago-task-template` (bootstrap step 6, `scripts/lib/task-roles.txt`). |
