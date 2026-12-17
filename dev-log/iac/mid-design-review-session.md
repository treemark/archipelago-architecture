# IaC mid-design review — DNS naming and a layered config framework

## Summary

Plan-only review session (2026-12-17). No code, build or config changes.

**Topic:** how atolls, islands, environments and accounts combine into DNS
names, and how the IaC framework supplies sensible defaults that an
environment can override.

**Read:** `dev-log/iac/aws-atoll-deployment-plan.md` (D46–D54, §4.10, §5.1–5.2,
§5.7.3–5.7.4, §6.2, §7.3, §10, M4–M5), `documentation/architecture/deployment-levels.md`,
`core/pulumi/environment/{EnvironmentSpec,DnsLabel}.java`, `StackConfig.groovy`,
`PulumiRunner.applyStackConfig`, `PulumiStackExtension`/`PulumiStackPlugin`,
`PulumiGradleBean`, `examples/environment-stack/Pulumi.{dev,TEMPLATE}.yaml`,
`.gitignore` + `git ls-files`.

**Follow-up (13:00 EST):** operator set the DP1 direction — the environment is
defined in the consuming project alongside its islands and atolls; committed
layered YAML (Spring property-source analogue, applied at deploy time) is
injected into the stack program; overrides use owner namespaces so an
environment needs no compile dependency on an island; the stack layer is
dropped. Details under DP1 below.

### What the plan says today (D49/D50/D54)

| Level | Contributes | Override today |
|---|---|---|
| Account | apex `<domain>` + hosted zone (manual, MP8); env stack looks it up and exports `hostedZoneId`/`hostedZoneName` | `domain` / `hostedZoneName`, `require`d per env yaml |
| Environment | the `<env>` label, held inline in the hostname rule | none |
| Atoll | `atoll.id` → `<atoll>.<env>.<domain>` delegated sub-zone + `*.<atoll>.<env>.<domain>` certs (D26, D49) | `archipelago.atoll.dnsSubdomain` (empty = omit segment) |
| Stack | free-form name → `DnsLabel` (D50) → first hostname label | stack label only |
| Island | nothing — mounted at a path prefix of the atoll origin (`/seashell/`, `/seashell/api/*`) | n/a |

Hostname = `<stack>.<atoll-or-omit>.<env>.<domain>`.

### Findings

1. **No committed home for per-environment config.** `Pulumi.<stack>.yaml` is
   gitignored (`examples/*/Pulumi.*.yaml`, D37); only `Pulumi.TEMPLATE.yaml` is
   tracked, and it is env-agnostic. Every env-specific value today lives in a
   local, unreviewable file — which is exactly the "override per environment"
   the review wants.
2. **The merge is shallow.** `StackConfig.merge` is a top-level `putAll`, so a
   per-env override of a nested map (e.g. `network`) replaces the whole map.
3. **`app.<domain>` drift.** §1, §7.3 (lines 1568/1572/1586), M4–M9 verify
   blocks and `aws-manual-prerequisites.md` use `https://app.<domain>/`; D49
   rules `<stack>.<atoll>.<env>.<domain>`. The two cannot both be the default —
   `app.<domain>` is the shape of a *prod override*.
4. **Sub-zone owner is under-specified.** D49 assigns sub-zone creation to "the
   atoll stack", but the sub-zone + certs are per *(atoll, env)* while §5.7.4
   has two stacks for one atoll in one env (`dev` + `v2`).
5. **Validation is label-only.** `DnsLabel` checks a single label; nothing
   asserts total FQDN length or that a hostname falls inside the wildcard zone.

## Decisions taken this session (provisional)

To fold into plan rev 21 as amendments to D49 (no D-number assigned yet).

| Ref | Question | Decision |
|---|---|---|
| Q1 | Default hostname shape | **Default** `<stack>.<atoll>.<env>.<domain>`; **`app.<domain>` is the prod override.** Reconciles finding 3. |
| Q2 | Per-env override mechanism | Direction accepted: **a layered YAML framework** (module → account → environment; stack layer dropped in the follow-up). Design still open — see DP1. |
| Q3 | Atoll segment override | **Literal segments.** `atoll.dnsSubdomain` is a literal label (`app` → `app.<domain>`); the "empty omits the segment" special case is dropped, so a delegated sub-zone always exists. |
| Q4 | Do islands get DNS names? | **No.** Island public URL = atoll origin + mount path. The atoll exports the origin and `islands[].baseUrl`; islands never re-derive a hostname. |

## Open decision points

### DP1 — layered YAML config framework (was Q2)

Goal: island/atoll modules declare their own IaC defaults; an environment layer
overrides them, committed and reviewable; **no secrets** in these files.

Proposed layering, low → high precedence:

| # | Layer | Where | Examples |
|---|---|---|---|
| 1 | Framework defaults | in code (nullable spec records), like `azCount`/`natCount` today | naming templates, record policy |
| 2 | Module baseline | island/atoll repo, committed | island id, mount path, port, DB engine |
| 3 | Account layer | account owner, committed | domains map (DP4), region, internal suffix (DP2) |
| 4 | Environment layer | environment owner, committed | naming template, domain choice, sizing |
| ~~5~~ | ~~Stack layer~~ | **dropped** (follow-up: no stack-level overrides) | — |
| 6 | CLI `-P` | always wins | `-Penv`, `-Pstack`, region/profile |

Merge semantics under discussion: field-wise; absent = inherit; maps deep-merge
(fixes finding 2); lists keyed by id instead of index (aligns with OQ7); unknown
keys are an error; validation once after resolution via `DnsLabel.requireValid`,
`Cidr`; secret-shaped keys fail.

Transport options for "env overrides an island in another repo":

- **A — build-plugin resolves everything.** Fail-fast in Gradle, but an island
  repo cannot see the environment's YAML → needs a new fetch/artifact. Rejected.
- **B — program-side merge over a `StackReference`.** The environment stack
  exports the env layer as structured output; atoll/island stacks deep-merge it
  under their own file. No new transport; respects repo boundaries; matches
  D46/D49. Cost: env deploy precedes visibility; undeployed stacks keep old
  defaults.
- **C — hybrid (proposed).** Env YAML committed with the env stack (e.g.
  `examples/environment-stack/environments/<env>.yaml`); the plugin resolves
  `-Penv`/`-Pstack` and merges committed files; the env stack exports the env
  layer; programs do the final merge + validation. `Pulumi.<stack>.yaml`
  shrinks to the secrets provider only (D37's concern).

Sub-questions still open: (a) transport B or C; (b) IaC-only, or also the
authoring surface for the §6.2 SSM runtime namespace; (c) is a `defaults.yaml`
on the classpath ever acceptable vs defaults in code; (d) provenance printing in
`pulumiPreview` (e.g. `naming.hostnameTemplate = {zone} (env: prod)`)?
(a) narrowed by the follow-up: resolve in the consuming project; a
`StackReference` export is only needed if an environment spans repos.

#### DP1 direction — operator follow-up (13:00 EST)

- **Ownership.** The environment is defined in the consuming project alongside
  its islands and atolls. Legacy/SaaS integrations belong at the environment
  level and are modules taking typed env-layer inputs — not YAML-declared
  resources.
- **Source vs injection.** Committed YAML is the source; the resolved document
  is injected into the Pulumi program before preview/up. `Pulumi.<stack>.yaml`
  stays machine-owned (secrets provider, `aws:region`) — Pulumi state handling
  unchanged (D37).
- **Analogy.** Spring property sources, at deploy time: module defaults
  overridden per environment (sizing, DNS naming template), merged and validated
  once before any cloud call. Not a runtime config system.
- **Namespace model** — two halves, so no compile dependency env ↔ island:
  - `archipelago.*` — closed, framework/env-owned (`domain`, `hostedZoneName`,
    `network.*`, naming template, account assertions). Static schema; key →
    allowed-layer policy can live here (D30/§7.3 "assert, never set").
  - `overrides.<owner>.*` — open, owner-namespaced (`seashell`,
    `pacific-atoll`; same ids as the §6.2 `<owner>` segment). The environment
    writes keys under an owner namespace without knowing the owner's classes;
    the owner binds the namespace to its own typed record at the merge site
    (Spring `@ConfigurationProperties` analogue; the
    `spring-configuration-metadata.json` analogue is optional published schema
    metadata).

  ```yaml
  archipelago:                       # closed, framework/env-owned
    domain: archipelago-architecture.com
    naming: { hostnameTemplate: "{stack}.{atoll}.{env}.{domain}" }
  overrides:
    seashell: { rds: { instanceClass: db.t4g.small } }    # island-owned
    pacific-atoll: { atollBff: { desiredCount: 3 } }      # atoll-owned
  ```

- **Validation, two phases.** Environment-owned keys validate early (closed
  schema; env-repo CI can run it). Owner overrides validate at the merge site —
  the island/atoll stack build, in `pulumiPreview`, still pre-cloud; an unknown
  owner key fails there. Optional `validateEnvironment` task checks owner keys
  against published module metadata once module versions are pinned (BOM).
- **Layers:** framework defaults (code) → module baseline → account →
  environment (profile selected by `-Penv`) → CLI `-P`. No stack layer.

#### DP1 proposed mechanics (not yet called)

- **Injection shape.** One key (`archipelago:resolved`, JSON) carrying the
  resolved document + per-leaf origin + hash, rather than flattening keys into
  Pulumi config — `setAllConfig` persists into the local, gitignored
  `Pulumi.<stack>.yaml`, which would then shadow committed layers, and removed
  keys stay sticky.
- **Merge semantics.** Maps per-leaf, lists replaced wholesale, explicit
  removal tombstone, duplicate keys and anchors rejected, exact keys (no
  relaxed binding).
- **Secrets.** None in layers; secret-shaped keys rejected; a `secretRef` type
  names a store path/ARN.
- **Provenance.** Print value + origin layer in `pulumiPreview`; export a
  resolved-config hash as a stack output.
- **Key policy.** Per-key allowed layers at merge time; `identity` vs
  `tunable` tags so an identity change (naming template, `atoll.id`) cannot
  silently replace resources.

### DP2 — backend service DNS names (was Q4b)

Islands have no public name, but RDS / Redis / internal services still need one.
Current plan (§5.5) addresses them by the AWS-generated endpoint.

- **Opaque endpoint** (today): zero DNS ownership, no certs; names are unstable
  and per-stack config.
- **Private zone + stable CNAME (proposed):** the environment owns a private
  hosted zone (`enableDnsSupport` / `enableDnsHostnames`); each stack creates
  `<service>.<atoll>.<env>.<internal-suffix>` → the AWS endpoint. Same naming
  policy, second zone; the name survives instance replacement.
- **Cloud Map:** ECS-to-ECS only; does not cover RDS.

### DP3 — record lifecycle with `CREATE`-only (was Q5)

Destroy/recreate is not the problem: records are stack-owned, so
`pulumiDestroy` removes them and recreate is a plain create. The risks are
**orphans** (lost state / `pulumiStackRm` → `CREATE` fails forever) and
**collisions** (`DnsLabel` is not injective: `feature/x` ≡ `feature-x`); a bare
`CREATE` cannot tell "mine, stale" from "someone else's".

Proposal: keep `prod=CREATE` / `dev=UPSERT` as the env policy, and add a
universal ownership preflight — a TXT marker `_archipelago.<host>` carrying
`stack`/`project` (Route53 records cannot be tagged) — failing on someone else's
record and recovering on your own orphan.

### DP4 — multiple domains per account (was Q6)

`domain` should not be a single env scalar. Make the account layer a map
(`domains: {primary: …, legacy: …}` plus `zones:`); the env layer selects one
(or an alias list for a second host). The wildcard cert, key and zone lookups
key off the selected domain instead of the `domain`/`hostedZoneName` pair. Each
extra domain per atoll multiplies certificates.

### DP5 — sub-zone and certificate ownership (new)

The `<atoll>.<env>.<domain>` zone and its certs are per *(atoll, env)*; several
stacks of one atoll share them (§5.7.4). Options:

- **(a)** the environment owns per-atoll zones from a declared atoll list —
  reintroduces env → atoll knowledge (M3 Step 4 removed it);
- **(b)** a dedicated per-(env, atoll) "zone" stack;
- **(c)** keep atoll-owned, guarded so only the first stack creates it.

Needs a call before the literal-segment decision (Q3) lands.

### DP6 — FQDN-level validation (new, small)

Assert in `pulumiPreview`: total hostname ≤ 253 chars; every label via
`DnsLabel.requireValid`; the hostname ends with the wildcard zone suffix.

## Recommended next steps

- Operator calls, in this order (DP1 first — it shapes the rest):
  - **DP1** — direction set (ownership, injection, namespace model; stack layer
    dropped). Remaining calls: transport for a multi-repo environment,
    IaC-only vs SSM authoring surface, and acceptance of the proposed mechanics.
  - **DP5** — sub-zone owner, before M4 names anything.
  - **DP4** — account domain map, because it changes `EnvironmentSpec`.
  - **DP3** — record policy + ownership marker, before M4 creates records.
  - **DP2** — internal DNS, before M5 adds RDS.
- Then plan **rev 21**: amend D49 (default hostname + literal segments), add the
  naming-policy and config-layering decisions, reconcile every `app.<domain>`
  usage (§1, §7.3 lines 1568/1572/1586, M4–M9 verify blocks) and the MP runbook,
  refresh `documentation/architecture/deployment-levels.md` (§Naming, §DNS) and
  §7.3.
- No code change until DP1 is called. The first code touch would be hostname
  template resolution in `core/pulumi/environment` (defaults in `EnvironmentSpec`
  parsing) plus the DP6 assertions and their tests.

## Change log

| File | Date/Time (EDT) | Description |
|---|---|---|
| `dev-log/iac/mid-design-review-session.md` | 2026-12-17 12:04 | New: mid-design review — findings, Q1–Q4 decisions, DP1–DP6 open points, next steps. |
| `dev-log/iac/README.md` | 2026-12-17 12:04 | Chronology entry for the mid-design review session. |
| `dev-log/iac/mid-design-review-session.md` | 2026-12-17 13:00 | DP1 direction (operator follow-up): ownership, injection, namespace model (`archipelago.*` closed / `overrides.<owner>.*` open), two-phase validation, stack layer dropped; proposed mechanics listed separately. |
| `dev-log/iac/README.md` | 2026-12-17 13:00 | Chronology note for the DP1 direction follow-up. |
