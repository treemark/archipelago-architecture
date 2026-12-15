# Deployment Levels

**Parent:** [documentation/](../README.md) · **Siblings:**
[fundamentals.md](fundamentals.md) · [overview.md](overview.md) ·
[patterns.md](patterns.md)

## Summary

Every Archipelago deployment is described at exactly three levels. The
levels say **who owns a resource and with which tool**, and they are the
shared vocabulary for the IaC plan, the module READMEs and the plugins.
*Platform* is the retired name for the middle level; the current word is
**environment**.

| Level | One per | Owns | Tool |
|---|---|---|---|
| **Account** | AWS account | IAM role *templates*, ECR repositories, the apex hosted zone, the Pulumi state backend + its state KMS key, the operator SSO profile | `scripts/aws-bootstrap.sh` + manual console work |
| **Environment** | (account, env) | VPC + NAT + IGW, the ECS cluster, the runtime KMS key pair, the SSM root, one runtime task role, the apex-zone lookup | a bootstrap step outside Pulumi, then **one** Pulumi stack `archipelago-environment/<env>` |
| **Stack** | one deployment | its own subnets, DNS sub-zone + certificates, edge, SPA bucket, services, data, service-specific config — everything that changes on a normal deploy | Pulumi: one atoll stack plus N island stacks sharing one identity |

`dev`, `qa` and `uat` share the lower account; `prod` lives in its own
account. The account level is therefore the only place where the
prod/dev boundary is structural — nothing inside an environment needs to
know which account it runs in.

A **stack** is an *atoll assembly*: one atoll plus the islands mounted on
it, all sharing `archipelago.atoll.id` (name, DNS label, tags, SSM
prefix). Islands stay independently deployable; the assembly shares
identity, not lifecycle.

## The tool boundary

Two rules keep bash and Pulumi from fighting over state:

1. **Create-only lives outside Pulumi.** Anything Pulumi must not delete
   — the state bucket, its KMS key, ECR repositories, the apex zone — is
   created by an idempotent bootstrap script and only *read* by stacks.
   Pulumi state never mentions it, so `pulumiDestroy` can never take it
   out.
2. **Bootstrap never owns what changes.** Anything that changes on a
   normal deploy is a Pulumi resource. A bootstrap script may not
   "temporarily" create a VPC or a certificate.

The rule exists because of the bootstrap order itself: a stack needs a
secrets provider before it can create any key, ECR cannot rename a
repository after the first push, and certificate validation cannot
succeed before the registrar delegates the zone.

## One stack per environment

The environment stack is a **singleton per (account, env)**, not per
atoll: adding an atoll adds a stack, never a second VPC, NAT gateway,
cluster or runtime key pair. Two consequences are deliberate:

- The environment is a shared blast radius. Its changes are rare,
  preview-reviewed, and hold no per-stack configuration.
- A stack's own resources are additive: a new stack reads the same
  environment exports and creates only its slice of edge and compute.

## Naming at each level

| Level | Artefact | Pattern |
|---|---|---|
| Account | ECR repository | Gradle project path, root project dropped (`examples/pacific-atoll/atoll-spring-service`) |
| Account | task-role template, state key, apex zone | `archipelago-<purpose>` |
| Environment | Pulumi project/stack | `archipelago-environment/<env>` |
| Environment | SSM root | `/archipelago/<env>` |
| Environment | task-role instance | `archipelago-<env>-<owner>-task` (lowercased, ≤64 chars, IAM-safe) |
| Stack | hostname | `<stack>.<atoll-or-omit>.<env>.<domain>` |
| Stack | SSM subtree | `/archipelago/<env>/<atoll-id>/<stack>/<owner>/<property-path>` |

Stack names are **free-form** — a branch, an RC, an operator's name — so a
program-side `DnsLabel` sanitizer maps them to `[a-z0-9-]{1,63}` and
asserts the mapping in `pulumiPreview`. The operator's `-Pstack` value is
never rewritten: a name that cannot be sanitized fails loudly instead of
deploying under a name nobody asked for.

## DNS and certificates

Three levels, each owned by the level above the name it introduces:

```
<domain>                          account     apex zone, delegated once (registrar → NS)
└── <atoll>.<env>.<domain>        stack       delegated sub-zone, one per atoll per env (created by the atoll, NS record in the apex)
    └── *.<atoll>.<env>.<domain>  stack       wildcard cert + concrete A/AAAA records
```

- Certificates are per atoll per environment (`*.<atoll>.<env>.<domain>`),
  so a new atoll costs one validation round-trip and a broken atoll cannot
  invalidate a sibling's certificate. The atoll stack creates the sub-zone and
  both certs, reading `hostedZoneId` from the environment.
- `atoll.dnsSubdomain` overrides the atoll segment; **empty** omits it, so
  `prod` can serve `<stack>.<env>.<domain>` without an atoll label.
- `prod` creates records with `CREATE`, never `UPSERT`: a label collision
  must fail the deploy, not silently repoint another stack's traffic.

## Identity

IAM is a three-step ladder, one step per level:

| Level | Object | Lifetime |
|---|---|---|
| Account | role *template* (trust policy only, no permissions) | manual / bootstrap, create-only |
| Environment | one role *instance* `archipelago-<env>-task`, permissions scoped to `/archipelago/<env>/*` and the runtime keys | as long as the environment |
| Stack | nothing — it *reads* `taskRoleArn` from the environment exports | n/a |

Stacks therefore create no IAM resource at all, which is what lets an
island deploy without touching account-level permissions.

**Accepted risk:** every service in an environment shares one role, so any task
can read any other task's config/secrets at runtime. Intra-environment
isolation between stacks is a convention, not an IAM boundary. The escalation
path — per-stack roles with an environment-level permission boundary — is
deliberately out of scope until a real multi-tenant case appears.

## Environment profiles and the dev cost floor

A profile names what a "cheap" environment actually costs, so thrift is a
decision rather than an accident. Every stack in a dev environment carries
roughly **$30–40/month** before any traffic: an ALB, a CloudFront
distribution and one island RDS instance. The `spa-only` profile (no RDS, a
static SPA behind CloudFront) is the documented way below that floor.

## What a module must declare

A module that belongs to a level says so on one line in its README:

```
Level: environment (aws)
```

Without it the read-before-edit gate cannot tell a bootstrap-time module
from a deploy-time one — and the two have opposite rules about deletion.

