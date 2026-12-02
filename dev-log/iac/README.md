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
