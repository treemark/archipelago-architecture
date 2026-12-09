# M3 — environment stack (account → environment → stack)

## Summary

Rev 19 of `dev-log/iac/aws-atoll-deployment-plan.md` fixed the deployment model
before any M3 code exists: three levels — **account → environment → stack** — with
the middle tier renamed from "platform" to **environment**. The canonical
vocabulary now lives in `documentation/architecture/deployment-levels.md`, which
the plan links rather than restates.

Decisions added by rev 19 (D46–D51): the rename and level model (D46);
`core/pulumi/environment{,/aws}` with `EnvironmentSpec` / `Environment` /
`EnvironmentFactory`, `create(PulumiGradleBean)` and one stack per env (D47);
task roles instantiated per (env, owner) from an account-level template, so
sub-stacks own no IAM and read `taskRoleArns` (D48); three-level DNS with
per-atoll delegated sub-zones and per-atoll certificates, `atoll.dnsSubdomain`
override, `CREATE`-only records in prod (D49, answers OQ8); a `DnsLabel`
sanitizer for free-form stack names (D50); `vpcCidr` / `natCount` as spec fields
plus a documented dev cost floor (D51).

Three calls taken as "your call" in this session, recorded so M3 has one shape:

1. **Owners config:** `identities.owners` is a flat list of owner ids in
   `Pulumi.<env>.yaml` (`[pacific-atoll, seashell-island]`); an optional
   `identities.owners.<id>.roleName` overrides the derived role name.
2. **Role naming:** the derived name is `archipelago-<env>-<owner>-task`
   (lowercased, ≤64 chars, IAM-safe); stacks never name a role, they read
   `taskRoleArns.<owner>` from the environment exports.
3. **Dev cost floor:** every dev stack carries ~$30–40/mo (ALB + CloudFront +
   island RDS), so the `spa-only` profile (static SPA, no RDS) is documented as
   the cheap path rather than invented later.

### M3 scope (implementation, not yet started)

- `core/pulumi/environment/` — `EnvironmentSpec` (record: `env`, `region`,
  `vpcCidr`, `azCount`, `natCount`, slices, `owners`, `domain`,
  `hostedZoneName`, DNS subdomains), `NetworkOutputs`, `IdentityOutputs`,
  `EnvironmentOutputs`, `Environment` SPI, `EnvironmentFactory` SPI.
- `core/pulumi/environment/aws/` — `AwsEnvironment` `ComponentResource` +
  `AwsEnvironmentFactory` + one `META-INF/services` line.
- `examples/environment/pulumi/` — the ~10-line program; `settings.gradle`
  includes for all three modules.
- Unit tests: CIDR slice validator (overlap, containment, exhaustion) and the
  `DnsLabel` sanitizer (including the failure case).
- READMEs for both new modules, each with a `Level: environment` line.
- Definition of done: one `pulumi up` on `dev` from clean, the verify block in
  the plan's §8 M3, then a **timed** `pulumiDestroy` + one re-up (records cert
  re-issue inside the ACM limit) logged back into this file.

Nothing is blocked on the operator: the apex zone is looked up by name (D38,
duplicate deleted 2026-12-08) and the sub-zone is created by this milestone.

## Recommended next steps

- Confirm the three recorded calls above; each is one config shape, cheap to
  change now and expensive after the first `up`.
- Add the account-level task-role **template** step to
  `scripts/aws-bootstrap.sh` (+ `scripts/README.md`), since M3's environment stack
  only instantiates it.
- Write the two module READMEs and the `settings.gradle` includes before the
  first `pulumiPreview`.
- Land `EnvironmentSpec` + validators + tests first, so `pulumiPreview` fails on
  a bad `vpcCidr`/`natCount` before any AWS call.
- Afterwards: `examples/environment/pulumi/Pulumi.TEMPLATE.yaml` (tracked) and
  the widened ignore (`examples/**/Pulumi.*.yaml` + negation for the template).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `documentation/architecture/deployment-levels.md` | 2026-12-09 | New page: the account → environment → stack model, tool boundary, one-stack-per-env, naming, DNS hierarchy, identity ladder + accepted role-sharing risk, dev cost floor, required `Level:` line. |
| `dev-log/iac/aws-atoll-deployment-plan.md` | 2026-12-09 | Rev 19 — D46–D51; Goal 4, §4.10, §5.1/§5.1.1, §5.2.1–§5.2.2, §5.7.2–§5.7.4, §6 namespace + `policyForOwner`, §7.3 matrix, M3 milestone + destroy-verify, §8 doc list, §11 next steps, risks R22–R23, OQ8 answered, header status. |
| `documentation/architecture/README.md` | 2026-12-09 | Indexed `deployment-levels.md` in the contents table. |
| `README.md` | 2026-12-09 | Root doc index row for `deployment-levels.md`. |
| `dev-log/README.md` | 2026-12-09 | `iac/` bullet: platform tier → environment tier, with the rev 19 rename noted. |
| `dev-log/iac/README.md` | 2026-12-09 | Chronology entry for rev 19 + this session log. |
| `dev-log/iac/m3-environment-stack.md` | 2026-12-09 | New session log (this file). |
