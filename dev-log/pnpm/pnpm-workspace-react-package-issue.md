# Pre-existing pnpm workspace issue: `react@workspace:*` not resolvable

## Summary

During the 2026-07-30 session that wired the BFF→UI OpenAPI contract into
`archipelago.react-{lib,container}`, a pre-existing scaffold issue surfaced in
`./gradlew assemble` from the repo root: the `pnpmInstall` task for the atoll
react modules fails with `ERR_PNPM_WORKSPACE_PKG_NOT_FOUND` because
`atoll/atoll-react-{lib,ui}/package.json` declares `react@workspace:*` as a
dependency, but no `react` package exists in the pnpm workspace.

This file is a single-topic record so the next session can address it without
having to re-derive the context. The BFF→UI contract wiring itself is
complete and correct; this is a downstream blocker for
`./gradlew assemble` on a clean clone.

## Symptoms

Running `./gradlew assemble` from the repo root reaches
`atoll:atoll-react-lib:pnpmInstall` and fails:

```
> Task :atoll:atoll-react-lib:pnpmInstall FAILED
[ERR_PNPM_WORKSPACE_PKG_NOT_FOUND] In : "react@workspace:*" is in the
dependencies but no package named "react" is present in the workspace

This error happened while installing a direct dependency of
/Users/treemark/Development/git-repos/archipelago-architecture/atoll/atoll-react-lib

Packages found in the workspace: @archipelago/atoll-react-lib
```

`./gradlew :atoll:atoll-spring-service:assemble` (BFF only) succeeds.
`./gradlew :atoll:atoll-react-lib:buildReactLib` fails at the same pnpmInstall
step. The `generateApiClient` task runs and resolves the BFF correctly (the
"no BFF project found" warning that appeared earlier in the session is gone);
the failure is downstream of all the BFF→UI wiring.

## Root cause

There is no `pnpm-workspace.yaml` and no top-level `package.json` in this
repository. The pnpm workspace root is therefore implicitly the current working
directory of the `pnpm install` invocation, which (for the atoll react modules)
is `atoll/atoll-react-{lib,ui}/`. pnpm auto-detects workspace packages by
walking up looking for a `pnpm-workspace.yaml`; with none present, it only
finds the one package being installed.

The two consumer `package.json` files declare `react@workspace:*` and
`react-dom@workspace:*` as direct dependencies. With no `react` package in
the workspace, pnpm cannot resolve these references and fails.

The two consumer files are at:
- `atoll/atoll-react-ui/package.json` (line 14: `"react": "workspace:*"`,
  line 15: `"react-dom": "workspace:*"`)
- `atoll/atoll-react-lib/package.json` (line 16: `"react": "workspace:*"`,
  line 17: `"react-dom": "workspace:*"`)

## Why this wasn't surfaced earlier

The previous atoll-scaffolding session ran `./gradlew :atoll:atoll-react-ui:assemble`
at a time when the `npm_install` / `pnpmInstall` task chain had a different
shape (it referenced npm tasks that don't exist on a pnpm-provisioned
project — a separate latent bug fixed in this session). The `pnpmInstall`
task that runs today is the real one; the previous failure mode was the npm
task reference, not the workspace package. So the workspace-package issue
has been latent from the day the atoll scaffold was hand-rolled.

The atoll `package.json` also declares `"@archipelago/core-react-lib": "workspace:*"`
and `"react": "workspace:*"` (atoll-react-ui) and `"@archipelago/core-react-lib": "workspace:*"`
would also be unresolvable. The `core/react-lib/` directory exists but has no
`package.json`, so it's not a valid pnpm workspace package either.

## Pre-existing vs. introduced by this session

This issue is **pre-existing** — it predates the 2026-07-30 BFF→UI wiring
work. Specifically:

- The 2026-07-27 atoll-scaffolding session hand-rolled the atoll submodule
  `package.json` files with `react@workspace:*` references but never
  created a `pnpm-workspace.yaml` or a top-level `package.json` to anchor
  the workspace. (See `dev-log/atoll/atoll-scaffolding.md` line 80–81 and
  `atoll-open-questions.md` Q3, which is now closed by the BFF→UI work.)
- The 2026-07-30 session did not introduce the `react@workspace:*`
  references. It only:
  1. Changed the `generate:api` script target from `openapi.yaml` to
     `openapi.json` (no dependency-graph impact).
  2. Added a `"prebuild": "pnpm run generate:api"` npm script (no
     dependency-graph impact — npm auto-invokes `prebuild` before
     `build`; this is a runtime-time hook, not a pnpm-resolve-time one).

## Recommended fix (for the next session)

Three viable approaches, in order of how invasive they are.

### Option A: Add a `pnpm-workspace.yaml` at the repo root (smallest fix)

Create a workspace anchor that lists the existing react modules and the
future `core/react-lib`:

```yaml
# /Users/treemark/Development/git-repos/archipelago-architecture/pnpm-workspace.yaml
packages:
  - 'atoll/*-react-*'
  - 'core/*-react-*'
```

This makes the implicit workspace explicit and tells pnpm to scan
`atoll/*-react-*` and `core/*-react-*` directories for workspace packages.
The current `react@workspace:*` references will then resolve to *something*
found in the workspace — but only if there's actually a `react` package in
the workspace tree. With the current consumer `package.json` files, the
`react` and `react-dom` workspace references would still fail unless:

- the `core/react-lib/package.json` is created with a `react` re-export, OR
- the consumer `package.json` references are changed to use a non-workspace
  version (e.g., `^18.2.0`).

So this fix is necessary but not sufficient.

### Option B: Pin `react` / `react-dom` to versions in the consumer `package.json`

This is the cleanest fix. Replace the `workspace:*` references in
`atoll/atoll-react-{lib,ui}/package.json` with concrete version ranges:

```json
"react": "^18.2.0",
"react-dom": "^18.2.0"
```

This eliminates the workspace resolution entirely for the runtime
dependencies. The `peerDependencies` block (already present in both files)
still declares the same ranges, so consumers of these modules get the
correct expectations either way.

Trade-off: the `atoll-react-lib` and `atoll-react-ui` packages no longer
share a single `react` instance via the pnpm workspace. In a
Module Federation context this can cause "two Reacts" runtime errors if
the host and remote disagree on version. Mitigation: pin both
`atoll-react-lib` and `atoll-react-ui` to the **same** `react` and
`react-dom` versions so the singleton is preserved by Vite's
`federationShared` config in `vite.config.ts`.

The `prebuild` script added in this session (calling `pnpm run generate:api`)
works correctly with this approach — it doesn't care how `react` is
resolved.

### Option C: Create a `react` workspace package at the repo root

Add a `package.json` at the repo root with at least:

```json
{
  "name": "react",
  "version": "18.2.0",
  "private": true,
  "main": "node_modules/react/index.js"
}
```

(or a proper re-export package) and a `pnpm-workspace.yaml` listing it.
This is the most "correct" pnpm workspace pattern (single source of
truth for shared deps) but requires either (a) vendoring React into the
repo, or (b) using a `nodeLinker: hoisted` setting so pnpm hoists
`react` to the workspace root from each consumer's hoisted
`node_modules`. Approach (b) is what pnpm does by default if no
`package.json` declares `react` explicitly; but the `workspace:*`
references still need a `react` package in the workspace graph to resolve.

**Recommendation: Option B (pin to versions).** It is the smallest
behavioural change, has no impact on the BFF→UI contract wiring, and
aligns with how a "real" production Vite + MF shell would resolve
React anyway. The Module Federation `federationShared` config in
`atoll-react-ui/vite.config.ts` (lines 13–16) already declares
`react` and `react-dom` as singletons with `requiredVersion: '^18.0.0'`,
which is consistent with pinning the same version in every consumer's
`package.json`.

After applying Option B, the atoll consumer `package.json` files would
look like:

```json
{
  "name": "@archipelago/atoll-react-ui",
  "version": "0.1.0",
  "private": true,
  "type": "module",
  "scripts": { ... },
  "dependencies": {
    "react": "^18.2.0",
    "react-dom": "^18.2.0",
    "@archipelago/core-react-lib": "workspace:*"
  },
  ...
}
```

(`@archipelago/core-react-lib` would still need a real workspace
package to resolve — that's a separate concern tracked in
`atoll-open-questions.md` Q3 / Q2.)

## Verification after the fix

```sh
cd /Users/treemark/Development/git-repos/archipelago-architecture
./gradlew assemble --console=plain
```

Expected: every project's `assemble` task runs, including
`atoll-react-lib:assemble` and `atoll-react-ui:assemble`, and the
`generateApiClient` task fires the `pnpm run generate:api` script for
each, producing a populated `src/api/generated/index.ts` from the
BFF's `build/openapi/openapi.json`.

## Related open questions

- `atoll-open-questions.md` Q3 (now closed) — BFF→UI contract
  wiring. The wiring itself is done; this file documents the
  remaining downstream blocker.
- `atoll-open-questions.md` Q7 (now closed) — `npm_install` /
  `npm_run_build` task names in `ReactContainerPlugin` were replaced
  with the correct pnpm equivalent (`pnpmInstall` + concrete
  `pnpmBuild` task) in this session. The pnpm-install step now runs
  for real; this is the issue that blocks it from succeeding.
- `atoll-open-questions.md` Q2 — Nx workspace location. The
  pnpm-workspace question is independent of Nx, but if the team
  decides to relocate the frontend to a top-level `nx/` directory,
  the workspace structure should be re-thought at that time.

## Resolution

Closed 2026-07-30 16:20 in the session recorded at
`dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md`.

**What was done:** the original recommendation (Option B: pin
`react` / `react-dom` to versions) was applied, plus Option 1 from
that session's discussion for the `@archipelago/core-react-lib` cross-island
dep (registry-driven consumption, not workspace).

**Why both:** React/React-DOM are third-party; pinning to versions is
the only correct answer for them. Cross-island consumption of our own
libraries is registry-driven because `archipelago.publish-github-packages-npm`
exists and makes the in-monorepo and out-of-monorepo flows identical.

**Outcome:** `./gradlew assemble` from the repo root should now build
`core-react-lib`, `atoll-react-lib`, and `atoll-react-ui` end-to-end.
The pnpm-workspace reference in the consumer `package.json` files is
gone.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pnpm/pnpm-workspace-react-package-issue.md` | 2026-07-30 14:15 | New: documents the pre-existing pnpm-workspace issue surfaced by the BFF→UI wiring work. Provides symptoms, root cause, three fix options, and a recommendation (Option B: pin `react`/`react-dom` to versions in the consumer `package.json` files). Flagged for the next session. |
| `dev-log/pnpm/pnpm-workspace-react-package-issue.md` | 2026-07-30 16:20 | Appended "Resolution" section. Issue closed. |
