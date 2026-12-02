# iac

Infrastructure-as-code for archipelago deployments: the `archipelago.pulumi*`
Gradle plugin family (ported from omega-build's `ShipwellPulumi`) and the
concrete cloud stacks that deploy the reference atoll with its islands mounted.
AWS first; GCP/Azure are extension points only.

## Chronology

- `aws-atoll-deployment-plan.md` — **plan-only** session (2026-12-02). Locked
  decisions D1–D16 (AWS shape, `us-east-1`, real ECR images, plugin split, bean =
  build facts, atoll stack owns the shared AWS layer); designed the
  `ShipwellPulumi` → `archipelago.pulumi-lib` / `archipelago.pulumi-stack` /
  `archipelago.publish-container-ecr` port; mapped `dev-proxy/nginx.conf` onto
  the CloudFront behavior table (default + six ordered behaviors); laid out
  milestones M0–M7 with verification commands. No code, build, or config
  changes made.
- `aws-atoll-deployment-plan.md` — **rev 2**, same session. Added two goals:
  (G2) the atoll and every island are independently deployable — individually or
  as a whole, into any single AWS account — captured as D17/D18 with the
  ownership + destroy-order matrix, the root `pulumiUpAll`/`pulumiDestroyAll`
  aggregator, one shared SPA bucket with per-island prefixes, and the residual
  CloudFront behavior coupling stated openly (§5.6); and (G3) cross-provider
  configuration and secrets — D19–D21 plus a new §6 defining the
  `core/spring/configuration` aggregator, `core/spring/configuration/<provider>`
  siblings (AWS first: SSM Parameter Store + Secrets Manager), the
  `/archipelago/<atoll>/<stack>/<owner>/…` property-name namespace, the
  `EnvironmentPostProcessor` attach point, and the matching
  `CloudProvider.config()` / `.secrets()` seam. Milestones became M0–M9
  (M6 = config/secrets SPI, M8 = orchestration + second-account rehearsal, M9 =
  docs); risks R11–R14 and open questions OQ6–OQ7 added.
- `aws-atoll-deployment-plan.md` — **rev 3**, same session. Added a **platform
  tier** (D22–D24, Goal 4): one stack per account+region owns the VPC + shared
  NAT, ECS cluster, KMS config/secrets CMKs, hosted zone + wildcard cert and the
  SSM root, carving a CIDR slice per atoll; the atoll **re-exports** those values
  so islands still read only the atoll. The tier ships as a library —
  `core/pulumi/platform` + `core/pulumi/platform/aws` (`PlatformSpec`, `Platform`,
  a `ServiceLoader` `PlatformFactory`, `ComponentResource`) — with
  `examples/platform/pulumi` as a thin program (§4.10, §5.7). Also: §5.1/§5.2
  rewritten for three tiers, §5.6 matrices extended (destroy order islands →
  atolls → platform; second residual coupling = a new atoll's CIDR slice), a new
  milestone **M3 = platform** (M3–M9 → M4–M10), risks R15–R17, open questions
  OQ8–OQ9 (OQ5 updated).
