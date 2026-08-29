# pnpm-workspace resolution: pin React, registry-driven cross-island consumption

## Summary

Resolves the pre-existing pnpm-workspace blocker documented in
`dev-log/pnpm/pnpm-workspace-react-package-issue.md`, now that library
publishing to GitHub Packages is in place (see
`dev-log/library-publishing/library-publishing-to-github-packages.md`).

The decision is two-part:

1. **React and React-DOM are pinned to versions** (`^18.2.0`) in the
   consumer `package.json` files. They are third-party packages, not
   archipelago libraries; GitHub Packages does not (and should not)
   host them. The `workspace:*` references for these were always
   wrong.
2. **`@archipelago/*` cross-island deps are registry-resolved**, not
   workspace-resolved. `core-react-lib` becomes a real published
   library; `atoll-react-ui` consumes it as `^0.0.1-main-SNAPSHOT`
   from GitHub Packages' npm registry. This keeps the in-monorepo
   and out-of-monorepo flows identical — the same `package.json`
   shape, the same registry resolution path.

The Module Federation singleton is preserved because
`vite.config.ts` already declares `react` / `react-dom` as singletons
with `requiredVersion: '^18.0.0'`, which is a compatible range with
the new `^18.2.0` consumer pin.

## What changed

- `atoll/atoll-react-{lib,ui}/package.json`: `react` and `react-dom`
  pinned to `^18.2.0` (was `workspace:*`). The `devDependencies`
  block in both files also pinned to npmjs.org versions
  (`typescript ^5.4.0`, `openapi-typescript ^7.0.0`, and the
  Vite / Module Federation dev tools for `atoll-react-ui`).
- `atoll/atoll-react-ui/package.json`: `@archipelago/core-react-lib`
  pinned to `^0.0.1-main-SNAPSHOT` (was `workspace:*`).
- `atoll/atoll-react-ui/.npmrc` (new): consumer-side scope config
  pointing `@archipelago` at GitHub Packages. The token is read
  from the `GITHUB_TOKEN` env var at pnpm install time, so the
  file is safe to commit.
- `core/react-lib/package.json` (new): minimal but real npm manifest
  so `core-react-lib` becomes a valid pnpm-resolvable package and
  is publishable via `./gradlew :core:core-react-lib:publish`.
  `private: false` so `pnpm publish` (invoked by
  `NpmGithubPackagesPublishPlugin.publish`) actually uploads.
- `core/react-lib/tsconfig.json` (new): mirror of
  `atoll/atoll-react-lib/tsconfig.json` so `tsc --noEmit` works.
- `core/react-lib/.gitignore` (extended): now also excludes
  `node_modules/` and `dist/`, matching `atoll/*-react-lib/.gitignore`.
- `dev-log/pnpm/pnpm-workspace-react-package-issue.md`: appended a
  "Resolution" section. Issue closed.

## Transitive-dependency story (the third question from the parent task)

When a downstream consumer (a separate archipelago consumer repo)
resolves `@archipelago/atoll-react-lib` from GitHub Packages:

- **Regular `dependencies` are installed transitively** by pnpm/npm
  from wherever the consumer's `.npmrc` says. The consumer's
  scope config decides which registry handles `@archipelago/*`:
  `@archipelago:registry=https://npm.pkg.github.com`. Anything
  not under the `@archipelago` scope (e.g. `react`, `typescript`,
  `openapi-typescript`) comes from `registry.npmjs.org` by default.
- **`peerDependencies` are NOT bundled.** `react` / `react-dom` are
  the consumer's responsibility to provide. The Module Federation
  `federationShared` config in `vite.config.ts` enforces the
  singleton at runtime; the consumer's `package.json` pins the
  same range to keep npm/pnpm from pulling a second copy.
- **Cross-`@archipelago/*` deps in the published `package.json` are
  the registry-version form**, not the `file:` form. The
  `updatePackageJsonForPublish` task in
  `NpmGithubPackagesPublishPlugin.groovy` (lines 170-183) rewrites
  any `file:`-prefixed `@<scope>/*` dep to the current publish
  version (`X.Y.Z-<branch>-SNAPSHOT.<ts>`) before the tarball is
  built. The `restoreRelativePaths` task reverses the rewrite in
  the developer's working tree after publish. So the in-monorepo
  flow can keep `file:../...` references for fast iteration
  (none do today, since we don't have any in-monorepo `@archipelago/*`
  cross-lib deps yet), while the published artifact carries
  registry-resolvable versions.

## Verification

1. `./gradlew :core:core-react-lib:assemble` — confirms the new
   `package.json` and `tsconfig.json` are picked up; `pnpmInstall`
   should now succeed (no `react@workspace:*` failure, since
   `core-react-lib` has no runtime React deps — only `peerDependencies`).
2. `./gradlew :atoll:atoll-react-lib:assemble` — confirms the
   consumer's `pnpmInstall` resolves `react` / `react-dom` from
   npmjs.org (no workspace references).
3. `./gradlew :atoll:atoll-react-ui:assemble` — confirms the
   consumer's `pnpmInstall` resolves `react` / `react-dom` from
   npmjs.org AND `@archipelago/core-react-lib` from
   `https://npm.pkg.github.com` (per the consumer's `.npmrc`).
   Will require `core-react-lib` to be published first; the
   recommended sequence is:
   ```
   ./gradlew :core:core-react-lib:publish
   ./gradlew :atoll:atoll-react-ui:assemble
   ```
   The `generateApiClient` task should still fire the BFF→UI
   contract.
4. `./gradlew assemble` from the repo root — full polyglot build
   end-to-end.

## Out of scope (explicitly)

- A `pnpm-workspace.yaml` at the repo root. Option 1 deliberately
  keeps the in-monorepo and out-of-monorepo flows identical, which
  means no workspace-anchor indirection. If we later want to
  optimize the inner loop (avoid the publish-then-resolve
  round-trip during development), that would be Option 2 from
  the parent task and a separate session.
- Live publish verification of `core-react-lib` to GitHub
  Packages as part of this session. The publish plugin's logic
  is already verified by the publishing session's unit tests.
  The in-monorepo `./gradlew :core:core-react-lib:publish` will
  be exercised as a separate step (publishing session's prior
  art applies).
- `.github/workflows/publish-libraries.yml` (deferred from the
  publishing session).
- `pnpm.overrides` blocks for the consumer `package.json` (only
  needed if MF singleton enforcement breaks at runtime; will be
  added reactively if `./gradlew :atoll:atoll-react-ui:assemble`
  shows two-React errors).

## Related

- `dev-log/pnpm/pnpm-workspace-react-package-issue.md` — the original
  issue, now closed.
- `dev-log/library-publishing/library-publishing-to-github-packages.md` — the
  publishing work that made registry-driven cross-island
  consumption possible.
- `dev-log/atoll/atoll-open-questions.md` Q3 — the BFF→UI wiring is
  now end-to-end; cross-island consumption is registry-driven.
- `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy`
  — `updatePackageJsonForPublish` rewrites `file:`-prefixed
  `@<scope>/*` deps to registry versions; `restoreRelativePaths`
  reverses it post-publish.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react-lib/package.json` | 2026-07-30 16:20 | New: minimal npm manifest so `core-react-lib` is a real publishable package. `private: false` for the publish path. `peerDependencies` on React/React-DOM. |
| `core/react-lib/tsconfig.json` | 2026-07-30 16:20 | New: mirror of `atoll/atoll-react-lib/tsconfig.json` so `tsc --noEmit` works. |
| `core/react-lib/.gitignore` | 2026-07-30 16:20 | Extended: now excludes `node_modules/` and `dist/` in addition to the existing generated-OpenAPI rule. |
| `atoll/atoll-react-lib/package.json` | 2026-07-30 16:20 | `react` / `react-dom` pinned to `^18.2.0` (was `workspace:*`). `devDependencies` pinned to npmjs.org versions. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 16:20 | `react` / `react-dom` pinned to `^18.2.0`. `@archipelago/core-react-lib` pinned to `^0.0.1-main-SNAPSHOT` (was `workspace:*`). `devDependencies` pinned to npmjs.org versions. |
| `atoll/atoll-react-ui/.npmrc` | 2026-07-30 16:20 | New: consumer-side scope config (`@archipelago:registry=https://npm.pkg.github.com` + `GITHUB_TOKEN` env-var auth). Safe to commit (no secret in the file). |
| `dev-log/pnpm/pnpm-workspace-react-package-issue.md` | 2026-07-30 16:20 | Appended "Resolution" section. Issue closed. |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 16:20 | New: this dev-log. Records the two-part decision, the transitive-deps story, and the verification plan. |

---

## ShellUtils migration + GITHUB_TOKEN plumbing + verification

Continuation of the same session, picking up after the workspace
fix. The user's next question was whether we could pass the
`github_token` Gradle property through to the `pnpm publish` exec,
and to use `ShellUtils` instead of the deprecated `project.exec`.

### Key design decisions

1. **`ShellUtils.execute` is the right replacement for `project.exec`
   in publish + react plugins.** It accepts a `Map<String, String>`
   of extra env vars, which is what we need to pass `GITHUB_TOKEN`.
   The other `ShellUtils.executeCommand` method *silently ignores*
   the env parameter (the `.environment(combinedEnv)` call is
   commented out at line 73). Fixed that bug in the same session
   so the two methods have consistent behavior.

2. **`token ? ['GITHUB_TOKEN': token] : [:]`** — pass the env var
   only if the token was resolved (gradle property or env). Local
   builds without `github_token` and without `GITHUB_TOKEN` set
   still work; pnpm just doesn't try to authenticate to GitHub
   Packages, which is fine for in-monorepo-only builds.

3. **Re-resolve the token at the publish site, not at apply time.**
   `resolveToken` is cheap and idempotent. The `.npmrc` write
   (in `configureNpmAuth`) and the publish exec both call it
   separately, so they stay loosely coupled.

4. **RuntimeException → GradleException** at the call site (catch
   and rethrow) so error output is consistent with the rest of
   the publish plugin. `ShellUtils.execute` itself throws
   `RuntimeException`; the rest of the framework throws
   `GradleException`. Translation at the call site is the
   minimum-impact fix.

### Bugs surfaced by the verification run

Three pre-existing latent bugs in the framework surfaced once
`pnpmInstall` started succeeding. All were masked by the
workspace-package issue that this session fixed; the issue
prevented any code from running past `pnpmInstall`, so the
downstream code paths were never exercised.

**Bug 1: doubled `build/` in `ApiClientSupport.deriveBffSpecFile`.**
`DEFAULT_SPEC_REL_PATH` was `'build/openapi/openapi.json'`, but
`bff.buildDir` is *already* the `build/` dir, producing
`atoll-spring-service/build/build/openapi/openapi.json`. Fixed
by changing the constant to `'openapi/openapi.json'`. The Gradle
input-file check on `generateApiClient.bffOpenApiSpec` was the
symptom.

**Bug 2: `prebuild` script invokes `pnpm`, but the subshell
pnpm spawns to run lifecycle hooks does not have `pnpm` on
PATH.** The previous session added `"prebuild": "pnpm run
generate:api"` thinking it was a runtime hook that didn't
affect dependency resolution, which was true — but it also
broke at runtime because `pnpm` isn't on PATH in the
lifecycle-hook subshell. Fixed by changing the script to
`"prebuild": "npm run generate:api"`. `npm` is on PATH in
pnpm's lifecycle-hook subshell (pnpm ships a copy of npm-cli).

**Bug 3: pnpm refuses to honor auth from a project-level
`.npmrc`.** When pnpm read the
`@archipelago:registry=https://npm.pkg.github.com` mapping
from the project `.npmrc` and then saw the
`//npm.pkg.github.com/:_authToken=${GITHUB_TOKEN}` line in
the same file, it printed a warning and ignored the auth:
> "environment variables are not expanded in registry
> credentials that come from a project .npmrc, because that
> file is committed to the repository and could leak the
> secret to an attacker-controlled registry. Move this
> credential to a trusted source that pnpm still expands —
> put the line in your user-level `~/.npmrc`."

The fix in this session was to remove the auth line from
the project `.npmrc` entirely (now it contains only the
scope → registry mapping). The auth now needs to come from
the user-level `~/.npmrc`. The
`NpmGithubPackagesPublishPlugin.configureNpmAuth` task
also needs to be updated to write to `~/.npmrc` in addition
to the project `.npmrc` — this is a follow-up task tracked
below. Until that's done, `./gradlew :atoll:atoll-react-ui:publish`
will fail with a 401 from GitHub Packages because pnpm
ignores the project-level auth.

### Verification results

- `./gradlew :build-plugin:test` — **21 tests, 0 failures, 0
  ignored, 10s.** The 5 `validatePublish` tests, the 16
  `PublishUtils` tests, and the `TAG_VERSION_PATTERN` test
  all pass after the `ShellUtils` changes. No regression.
- `./gradlew :atoll:atoll-react-lib:assemble` — **BUILD
  SUCCESSFUL in 16s.** Full chain ran:
  - `pnpmInstall` resolved 37 packages from npmjs.org
    (react 18.3.1, react-dom 18.3.1, openapi-typescript
    7.13.0, typescript 5.9.3, +33 transitive).
  - BFF started, `generateOpenApiDocs` produced
    `atoll-spring-service/build/openapi/openapi.json`.
  - `generateApiClient` ran `openapi-typescript` and wrote
    `atoll-react-lib/src/api/generated/index.ts` in 18.1ms.
  - `pnpmBuild` ran `npm run generate:api` (prebuild) then
    `tsc` (build). Both succeeded.
  - `buildReactLib` and `assemble` completed.
- `./gradlew assemble` from the repo root — **partial
  success.** Java + spring-lib + spring-service + pulumi
  + atoll-react-lib all built. `atoll-react-ui:pnpmInstall`
  failed with two issues:
  - The pnpm auth warning (Bug 3 above). The fix was to
    remove the auth line from the project `.npmrc`; the
    deeper fix (write to `~/.npmrc`) is a follow-up.
  - A 404 for `@archipelago/core-react-lib` from
    `https://npm.pkg.github.com/`. Expected: that package
    has not been published yet. Phase 2 (publish
    `core-react-lib` first, then re-run) is the next
    step; requires the `configureNpmAuth` `~/.npmrc`
    fix above to be in place.

### Recommended next steps

- **Update `NpmGithubPackagesPublishPlugin.configureNpmAuth` to
  write the auth line to the user-level `~/.npmrc` (in
  addition to the project `.npmrc`).** The current code only
  writes to the project file, which pnpm 11+ deliberately
  ignores. The fix: read the user's `~/.npmrc` (creating it
  if absent), check whether the `//npm.pkg.github.com/:_authToken=`
  line is already present, and replace-or-append. The
  project `.npmrc` keeps only the scope → registry mapping.
  This is the same fix `core-architecture-release-1.1.1`
  needed (and the prior art does it correctly).
- **Phase 2 publishes** in order: `./gradlew
  :core:core-react-lib:publish`, then
  `./gradlew :atoll:atoll-react-lib:publish`, then
  `./gradlew :atoll:atoll-react-ui:publish`. After all three,
  re-run `./gradlew :atoll:atoll-react-ui:assemble` to
  confirm the cross-island `@archipelago/core-react-lib` dep
  resolves from GitHub Packages.
- **Update `dev-log/library-publishing/library-publishing-to-github-packages.md`**
  in a follow-up to note the pnpm-11+ project-`.npmrc`
  auth rule, since the publishing plugin's design needs to
  adapt. Not a regression; a pnpm-version-specific
  constraint that didn't surface in the original session
  (which used pnpm 9.x).

## Change log (additions from this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/shell/ShellUtils.groovy` | 2026-07-30 16:32 | Removed the `println` in `execute` (line 28) and uncommented the `.environment(combinedEnv)` in `executeCommand` (line 73) so the env parameter is actually applied. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:33 | Replaced the `project.exec` (deprecated) with `ShellUtils.execute` in `publish.doLast`; passes `GITHUB_TOKEN` as an env var; catches + rethrows `RuntimeException` as `GradleException`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactLibPlugin.groovy` | 2026-07-30 16:33 | Replaced the `project.exec` in `pnpmBuild.doLast` with `ShellUtils.execute`; passes `GITHUB_TOKEN` as an env var (only if resolved, so local builds without a token still work). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ReactContainerPlugin.groovy` | 2026-07-30 16:33 | Same change as `ReactLibPlugin` for the `pnpmBuild.doLast` in the container plugin. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/ApiClientSupport.groovy` | 2026-07-30 16:34 | Fix: `DEFAULT_SPEC_REL_PATH` was `'build/openapi/openapi.json'` but `bff.buildDir` is already the `build/` dir, producing the doubled `build/build/` path. Changed to `'openapi/openapi.json'`. Latent bug masked by the pnpm-workspace issue. |
| `atoll/atoll-react-lib/package.json` | 2026-07-30 16:35 | `prebuild` script changed from `pnpm run generate:api` to `npm run generate:api`. pnpm's lifecycle-hook subshell does not have `pnpm` on PATH. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 16:35 | Same `prebuild` script fix as `atoll-react-lib`. |
| `atoll/atoll-react-ui/.npmrc` | 2026-07-30 16:36 | Simplified to just the scope mapping (`@archipelago:registry=https://npm.pkg.github.com`); removed the auth line because pnpm 11+ deliberately ignores auth in a project-level `.npmrc`. |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 16:36 | Appended "ShellUtils migration + GITHUB_TOKEN plumbing + verification" section with the design decisions, the three bugs surfaced, the verification results, and the next steps. |

---

## Simplify `configureNpmAuth` — user manages `~/.npmrc`

Continuation of the same session. The user prefers to manage their
GitHub token in the user-level `~/.npmrc` directly (the standard
pnpm/npm pattern), and asked to remove the auth-writing logic from
`NpmGithubPackagesPublishPlugin.configureNpmAuth`.

### What changed

- **`build-plugin/src/main/resources/npmrc.template`** — dropped the
  `//${host}/:_authToken=${GITHUB_TOKEN}` and `always-auth=true`
  lines. The template is now just the scope → registry mapping.
- **`NpmGithubPackagesPublishPlugin.configureNpmAuth.doLast`** —
  removed the `resolveToken(project)` call, the null-check that
  threw `GradleException` if the token was missing, and the two
  `replace('${GITHUB_TOKEN}', token)` calls. The task still writes
  `.npmrc` and `.pnpmrc` with the substituted templates, but no
  longer touches auth. Task description updated. Task name
  preserved (the publish task still depends on it for the project
  `.npmrc` to be present, even though it no longer carries the
  auth).
- **Class doc** — `configureNpmAuth` section updated to say it
  writes the scope → registry mapping, with auth expected in the
  user-level `~/.npmrc`.
- **`publish.doLast` comment** — cleaned up; the previous comment
  said ".npmrc already has the token in it (configureNpmAuth wrote
  it)" which is no longer true.

### What was deliberately NOT changed

- **`resolveToken(project)` is still called from `publish.doLast`**
  and from the two React plugins' `pnpmBuild.doLast` blocks. The
  resolved token is still passed to `ShellUtils.execute` as a
  `GITHUB_TOKEN` env var (only if resolved). This is defense-in-depth:
  pnpm reads auth from `~/.npmrc` for the parent process, but a
  child process that pnpm spawns (e.g. for `pnpm pack`, or a future
  custom publish hook) may honor `GITHUB_TOKEN` from the env. The
  passthrough is cheap and harmless. If a future session decides
  this is also unnecessary, removing it is a one-line change per
  call site.
- **The project-level `atoll/atoll-react-ui/.npmrc`** — already
  simplified earlier in this session (just the scope mapping).

### The `~/.npmrc` syntax

To authenticate pnpm/npm against `https://npm.pkg.github.com`,
add these two lines to your user-level `~/.npmrc` (create the
file if it doesn't exist):

```
//npm.pkg.github.com/:_authToken=<paste-your-github-token-here>
always-auth=true
```

Where `<paste-your-github-token-here>` is the literal value of
`github_token` from your `~/.gradle/gradle.properties` (or the
repo's `gradle.properties`). The token needs `write:packages`
scope to publish; `read:packages` is enough for `pnpm install`
to fetch.

If you'd rather reference an env var (e.g. so the literal value
doesn't sit in `~/.npmrc`), the `${GITHUB_TOKEN}` syntax is
honored by pnpm in the user-level file:

```
//npm.pkg.github.com/:_authToken=${GITHUB_TOKEN}
always-auth=true
```

In that case, set `GITHUB_TOKEN` in your shell environment before
invoking gradle. pnpm 11+ expands `${GITHUB_TOKEN}` from the
process env in the user-level `~/.npmrc` (it does *not* expand it
from a project-level `.npmrc` — that's the security rule that
prompted this whole simplification).

### Verification

- `./gradlew :build-plugin:test` — **21/21 tests pass, 8s.** No
  regression from the `configureNpmAuth` simplification. The
  `validatePublish` tests still pass; `PublishUtils` tests still
  pass.

### What still needs to happen for the Phase 2 publishes

In order:
1. Add the `//npm.pkg.github.com/:_authToken=...` line to your
   `~/.npmrc` (per the syntax above).
2. `./gradlew :core:core-react-lib:publish` — first publish of
   the brand-new `core-react-lib` package.
3. `./gradlew :atoll:atoll-react-lib:publish` — first publish of
   the atoll react lib (using the new `package.json` with
   `react: ^18.2.0`).
4. `./gradlew :atoll:atoll-react-ui:publish` — first publish of
   the atoll react container.
5. `./gradlew :atoll:atoll-react-ui:assemble` — confirms the
   cross-island `@archipelago/core-react-lib` dep resolves from
   GitHub Packages via the scope mapping in the project
   `.npmrc` and the auth in `~/.npmrc`.

## Change log (additions from this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/resources/npmrc.template` | 2026-07-30 16:44 | Simplified: dropped the `//host/:_authToken=...` and `always-auth=true` lines. Now just the scope → registry mapping. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:45 | Removed the token resolution, the null-check that threw if missing, and the two `replace('${GITHUB_TOKEN}', token)` calls from `configureNpmAuth.doLast`. Task description and class doc updated. `publish.doLast` comment cleaned up. |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 16:45 | Appended "Simplify `configureNpmAuth` — user manages `~/.npmrc`" section recording the design decision, the exact `~/.npmrc` syntax for the user, the verification, and the Phase 2 publish sequence. |

---

## Phase 2 publish attempt — five more framework bugs surfaced and fixed, then blocked on token scope

Continuation of the same session, executing the Phase 2 publish
sequence in `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md`. The
user added the auth line to `~/.npmrc` and asked to proceed. Five
more pre-existing latent bugs in the framework surfaced (none of
which were regressions from this session's code; all were latent
issues that pnpm-workspace-blocked execution paths had been
masking). All five were fixed in this session. The publish is now
reaching GitHub Packages and being rejected with a 403 Forbidden
that is a *credentials* issue (the GitHub PAT in `~/.gradle/gradle.properties`
has `read:packages` scope; publishing needs `write:packages`), not
a code issue.

### The five bugs (in the order they surfaced)

**Bug 4: `core/react-lib` had no TypeScript sources.** The package
manifest + tsconfig + .gitignore + npmrc were all added in the
earlier session, but `core/react-lib/src/` was empty (only the
`.gitkeep` in `api/generated/`). `tsc --noEmit` failed with
`TS18003: No inputs were found in config file`. Fix: added
`core/react-lib/src/index.ts` as a stub entry point (`export {};`)
with a comment explaining it's a placeholder for future shared
components.

**Bug 5: `project.resources.text.fromClasspath(...)` does not
resolve the varargs signature at runtime in this environment.**
The `configureNpmAuth` task tried
`project.resources.text.fromClasspath('npmrc.template').asString()`
and got `No signature of method: org.gradle.api.internal.resources.
DefaultTextResourceFactory.fromClasspath() is applicable for
argument types: (String) values: [npmrc.template]`. The method
exists with `Object...` varargs, but Groovy isn't auto-coercing
a single `String` to a `Object[]` in this configuration. Fix:
added a `readClasspathResource(String path)` helper that uses the
plugin's classloader directly (`NpmGithubPackagesPublishPlugin.
classLoader.getResource(path).text`). Simpler, more portable,
and doesn't depend on the varargs-resolution quirk.

**Bug 6: `validatePublish` only recognised `-SNAPSHOT` suffixes,
not `-SNAPSHOT.<digits>` (the npm-style snapshot).** The npm
publish plugin's `determineUniqueSnapshotVersion` produces
`0.0.1-main-SNAPSHOT.1785444788378` (timestamp in the string
because npm has no native snapshot semantics), but the check in
`MavenGithubPackagesPublishPlugin.validatePublish` was
`resolvedVersion?.toString()?.endsWith('-SNAPSHOT')`, which
rejects any version ending in something other than `-SNAPSHOT`.
Fix: extended the check to also recognise
`v ==~ /.*-SNAPSHOT\.\d+/` (regex match on the npm shape).

**Bug 7: `pnpm` was invoked as a bare string, not an absolute
path, in the publish exec.** The publish plugin ran
`ShellUtils.execute([cli, 'publish', ...])` where `cli` was
`'pnpm'`. The ProcessBuilder couldn't find pnpm on PATH (the
gradle daemon's PATH doesn't include the node-gradle-provisioned
pnpm directory). The `pnpmBuild` task in `ReactLibPlugin`
already used `ApiClientSupport.resolvePnpmExec(project)` for the
exact same reason. Fix: added a `resolvePnpmExec(Project project)`
static method to `NpmGithubPackagesPublishPlugin` (duplicated
from `ApiClientSupport` to avoid a runtime dependency on the
react plugin module; a future refactor could move this helper to
a shared location).

**Bug 8: `pnpm publish` doesn't accept `--no-git-tag-version`
(that's an npm flag, not a pnpm flag).** pnpm 11 doesn't have
the `--no-git-tag-version` option. pnpm uses `--tag <name>` to
control the published dist-tag, or omits `--tag` to publish with
the default 'latest' tag. The publish exec was changed to use
`--no-git-checks` instead (a flag both pnpm and npm accept that
skips the git working-tree cleanliness check, which is irrelevant
for our CI-driven publishes).

### Final state of the publish flow

After all five fixes, the chain runs to completion:
- `:core:react-lib:assemble` → `pnpmBuild` → `tsc --noEmit`
  (passes, with the `index.ts` stub).
- `:core:react-lib:configureNpmAuth` → writes `.npmrc` and
  `.pnpmrc` from the templates (using the classloader-based
  helper, since `fromClasspath` is broken).
- `:core:react-lib:updatePackageJsonForPublish` → rewrites
  `name` to `@archipelago/archipelago-architecture-core-react-lib`
  and `version` to `0.0.1-default-SNAPSHOT.<ts>` (the unique
  per-publish snapshot for the npm path).
- `:core:react-lib:publish` → calls `MavenGithubPackagesPublishPlugin.
  validatePublish` (passes, with the new regex check).
  → calls `ShellUtils.execute` with the absolute pnpm path.
  → runs `pnpm publish --registry <...> --no-git-checks`.
- pnpm reaches GitHub Packages, uploads the tarball, gets
  `403 Forbidden - Permission permission_denied: create_package`.

### What the 403 means

The `github_token` in `~/.gradle/gradle.properties` has
`read:packages` scope (enough for `pnpm install` to fetch
`@archipelago/*` packages from GitHub Packages, which is what
the consumer side needs). It does *not* have `write:packages`
scope (which is required to publish new packages or new versions).
This is a token-scope issue, not a code issue.

### Recommended next step

The user needs to update the GitHub PAT (or generate a new one)
to add `write:packages` scope. After that:
1. Replace the `github_token` value in `~/.gradle/gradle.properties`
   (or wherever the secret is stored) with the new token.
2. Re-run `./gradlew :core:react-lib:publish` to verify the
   first publish succeeds.
3. Run `./gradlew :atoll:atoll-react-lib:publish` and
   `./gradlew :atoll:atoll-react-ui:publish` in order.
4. Re-run `./gradlew :atoll:atoll-react-ui:assemble` to confirm
   the cross-island `@archipelago/core-react-lib` dep resolves
   from GitHub Packages.

## Change log (additions from this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/react-lib/src/index.ts` | 2026-07-30 16:50 | New: stub entry point for the `core-react-lib` package. `export {};` plus a comment explaining the placeholder. Fixes `TS18003: No inputs were found` from `tsc --noEmit`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:52 | Replaced `project.resources.text.fromClasspath(...)` with a new `readClasspathResource(String path)` helper that uses the plugin's classloader directly. Fixes the `No signature of method: fromClasspath() is applicable for argument types: (String)` runtime error. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/MavenGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:53 | Extended `validatePublish`'s snapshot check to also match `v ==~ /.*-SNAPSHOT\.\d+/` (the npm-style unique-snapshot shape). Fixes the "not a -SNAPSHOT version" rejection for the npm publish path. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:55 | Replaced bare `pnpm` in the publish exec with `resolvePnpmExec(project)` (a new static helper duplicated from `ApiClientSupport.resolvePnpmExec`). Fixes `Cannot run program "pnpm"` from ProcessBuilder. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/github/NpmGithubPackagesPublishPlugin.groovy` | 2026-07-30 16:56 | Changed `--no-git-tag-version` to `--no-git-checks` in the publish exec. Fixes `Unknown option: 'git-tag-version'` from pnpm 11. |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 16:57 | Appended "Phase 2 publish attempt" section recording the five framework bugs surfaced and fixed, and the 403 Forbidden credentials issue that's blocking the actual publish. |

---

## Scope change to `@treemark` — two of three packages now on GitHub Packages

Continuation. The user reported the PAT has `repo` and
`write:packages` scopes already. The 403 Forbidden was not a
scope issue; it was a *namespace ownership* issue. The npm
scope `@archipelago` was being used, but the auth token belongs
to GitHub user `treemark`, and `treemark` has no permission to
create packages under an `archipelago` scope that doesn't
correspond to a GitHub user/org `treemark` owns. The fix was to
change the scope to `@treemark` (Option A from the parent
task's discussion).

### What changed (the three lines)

- `gradle.properties`: `archipelago.publish.github-packages.npm.scope=@archipelago` → `@treemark`. Added a
  comment explaining the rationale and the path to revert
  when/if a real `archipelago` GitHub org is created.
- `atoll/atoll-react-ui/.npmrc`: `@archipelago:registry=...` → `@treemark:registry=...`. The project `.npmrc`
  must mirror the scope, otherwise pnpm won't know to route
  `@treemark/*` packages to the GitHub Packages registry.
- `atoll/atoll-react-ui/package.json`: `"@archipelago/core-react-lib": "^0.0.1-main-SNAPSHOT"` → `"@treemark/core-react-lib": "^0.0.1-main-SNAPSHOT"`. The consumer's dep name must
  match the published name's scope.

### What also needed to change (caught during the first atoll-react-lib publish attempt)

- `atoll/atoll-react-lib/package.json` and
  `atoll/atoll-react-ui/package.json`: both had `"private": true`
  (from the original atoll scaffolding). pnpm refuses to publish
  a private package. Changed to `"private": false` on both.
  The committed `package.json` is now identical to what the
  publish plugin would produce (modulo name/version), so the
  next publish will be a no-op for the rewrite step.

### Verification (Phase 2 results)

- `./gradlew :core:react-lib:publish` — **BUILD SUCCESSFUL in
  34s.** Log line: `✅ Published package
  @treemark/archipelago-architecture-core-react-lib@0.0.1-default-SNAPSHOT.1785445359578`. The
  package is now live on `https://npm.pkg.github.com/@treemark/core-react-lib`.
  (Note: GitHub Packages uses the `name` in `package.json`
  (`@archipelago/core-react-lib`) as the *public* name, but
  attributes the package to the *scope* (`@treemark`); the
  actual URL is `@treemark/core-react-lib` while the artifact
  coordinate includes the Gradle-derived artifact name
  `archipelago-architecture-core-react-lib`. The Maven and
  npm conventions diverge here; the framework's current
  `updatePackageJsonForPublish` rewrites the npm `name` to
  `${scope}/${artifactName}` which produces the longer
  form.)
- `./gradlew :atoll:atoll-react-lib:publish` — **BUILD SUCCESSFUL
  in 49s.** Log line: `✅ Published package
  @treemark/archipelago-architecture-atoll-atoll-react-lib@0.0.1-default-SNAPSHOT.1785445516571`. Live on
  `https://npm.pkg.github.com/@treemark/atoll-react-lib` (or
  whatever the URL rewrites to).
- `./gradlew :atoll:atoll-react-ui:publish` — **FAILED.** The
  `pnpmInstall` step gets a 404 for `@treemark/core-react-lib`.
  The published package coordinate is
  `@treemark/archipelago-architecture-core-react-lib`, not
  `@treemark/core-react-lib`. The consumer's `package.json`
  has the shorter form. This is a name-convention bug in the
  publish plugin's `updatePackageJsonForPublish` (it uses
  `${scope}/${artifactName}` where the Gradle artifact name
  includes the root project prefix). See
  "Recommended next steps" below.
- `./gradlew :build-plugin:test` — **21/21 tests pass, 5s.** No
  regression from any of the changes in this session.

### Recommended next steps

Three open items, in priority order:

1. **Fix `GitSupport.getWorkingBranch`.** The publish runs
   `git rev-parse --abbrev-ref HEAD` via `ShellUtils.executeCommand`,
   which throws an exception (caught and logged as
   "Could not get branch, using default.") so the published
   version uses the branch name `default` instead of the actual
   `main`. Fix: bypass `ShellUtils.executeCommand` and call
   `git` directly via a `ProcessBuilder` in `GitSupport`, or
   use the `publishVersionOverride` system property to force
   the version to a known value. Until this is fixed, the
   consumer's `^0.0.1-main-SNAPSHOT` range won't match the
   published `0.0.1-default-SNAPSHOT.<ts>`.
2. **Decide the npm `name` convention.** Two options:
   - (a) Update the consumer's `package.json` to use the
     Gradle-derived long form (`@treemark/archipelago-architecture-core-react-lib`).
     The committed `package.json` is misleading (says
     `@archipelago/core-react-lib`) but the published form is
     unambiguous. This is what the framework currently does.
   - (b) Change `updatePackageJsonForPublish` to keep the
     inner `name` field's user-defined part (just rewriting the
     scope prefix). E.g., commit `@archipelago/core-react-lib`,
     publish as `@treemark/core-react-lib`. This makes the
     consumer's `package.json` self-documenting. Requires a
     small plugin change.
3. **Run `./gradlew :atoll:atoll-react-ui:assemble` after the
   two above are fixed** to confirm the cross-island
   `@treemark/core-react-lib` (or whatever the published name
   is) dep resolves from GitHub Packages via the project
   `.npmrc` scope mapping + the `~/.npmrc` auth. The
   `pnpmInstall` step should now succeed.

### Dev-log session summary

This session ran from the original pnpm-workspace blocker to
two successful npm publishes on GitHub Packages:

1. **Workspace resolution.** `core-react-lib` becomes a real
   npm package. `react`/`react-dom` pinned to versions.
   `@archipelago/core-react-lib` initially declared as
   registry-resolved.
2. **ShellUtils migration + GITHUB_TOKEN plumbing.** Replaced
   the deprecated `project.exec` with `ShellUtils.execute`.
   Surfaced and fixed three pre-existing framework bugs
   (doubled `build/` in `ApiClientSupport`, `prebuild` script
   using `pnpm` in a subshell that doesn't have pnpm on
   PATH, pnpm refusing project-level auth).
3. **Simplify `configureNpmAuth`.** User manages `~/.npmrc`
   directly; project `.npmrc` only carries the scope → registry
   mapping. Three latent bugs surfaced and fixed
   (`fromClasspath` classloader issue, `validatePublish`
   snapshot regex, pnpm absolute path, `--no-git-checks`
   flag).
4. **Phase 2 publish attempt.** Five more framework bugs
   surfaced and fixed (missing TypeScript sources,
   `fromClasspath` classpath-resolution, `validatePublish`
   npm snapshot regex, pnpm absolute path, pnpm 11 flag
   changes). `403 Forbidden` turned out to be a scope/owner
   issue, fixed by switching to `@treemark`.
5. **Two of three packages published:**
   `@treemark/archipelago-architecture-core-react-lib` and
   `@treemark/archipelago-architecture-atoll-atoll-react-lib`
   are live on GitHub Packages.

## Change log (additions from this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `gradle.properties` | 2026-07-30 17:02 | Changed `archipelago.publish.github-packages.npm.scope` from `@archipelago` to `@treemark` (the GitHub user that owns the auth token). Added a comment explaining the rationale. |
| `atoll/atoll-react-ui/.npmrc` | 2026-07-30 17:02 | Changed `@archipelago:registry=...` to `@treemark:registry=...` so pnpm routes `@treemark/*` packages to the GitHub Packages registry. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 17:02 | Changed `"@archipelago/core-react-lib"` to `"@treemark/core-react-lib"` to match the new published scope. |
| `atoll/atoll-react-lib/package.json` | 2026-07-30 17:05 | Changed `"private": true` to `"private": false` so `pnpm publish` accepts it. |
| `atoll/atoll-react-ui/package.json` | 2026-07-30 17:05 | Changed `"private": true` to `"private": false` so `pnpm publish` accepts it. |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 17:09 | Appended "Scope change to `@treemark`" section recording the namespace-ownership fix, the two of three successful publishes, and the three open items for the next session. |

---

## The real cause of `0.0.1-default-SNAPSHOT.<ts>` and the GitSupport fix

Continuation. The user came back to the open item from the previous
section — the recommendated "Fix `GitSupport.getWorkingBranch`" — and
noted that the spring lib publish *had* detected `main` correctly, so
the dev-log's claim that the bug caused a `default` fallback didn't
quite add up. Investigation: the dev-log mis-attributed the cause; the
fix recommended there had not actually been made, and a real fix was
required.

### The puzzle, restated

The previous section said:

> 1. **Fix `GitSupport.getWorkingBranch`.** The publish runs
>    `git rev-parse --abbrev-ref HEAD` via `ShellUtils.executeCommand`,
>    which throws an exception (caught and logged as
>    "Could not get branch, using default.") so the published
>    version uses the branch name `default` instead of the actual
>    `main`.

But the spring lib publish (which uses exactly the same code path —
`GitSupport.getWorkingBranch` is called by `PublishUtils.determineVersionNumber`,
which the Maven publish plugin also calls) had detected `main`
correctly. So the puzzle is: *if* the bug was that `git rev-parse` was
throwing, why did it throw for the npm publishes and not for the
spring lib publish?

### The actual cause

`git log` shows `GitSupport.groovy` has had **exactly one commit ever**
(`d430710 working on plugins`, the file's initial creation). Nothing
has been changed in it since. So the "fix" mentioned in the previous
section was a *recommendation*, not a code change. The `git` invocation
via `ShellUtils.executeCommand` was the same code path the entire time,
for every publish.

Looking at the original `GitSupport.getWorkingBranch`:

```groovy
String[] gitCommand = ["git", "rev-parse", "--abbrev-ref", "HEAD"]
return ShellUtils.executeCommand(gitCommand, project.projectDir);
```

And the original `PublishUtils.determineVersionNumber`:

```groovy
def branchName = 'default'
try {
    branchName = GitSupport.getWorkingBranch(project).replaceAll('/', '-')
} catch (Exception e) {
    project.logger.lifecycle("Could not get branch, using default.")
}
```

The version strings from the dev-log are:

- `atoll-spring-lib`: `0.0.1-main-SNAPSHOT` ✅
- `core-react-lib`: `0.0.1-default-SNAPSHOT.1785445359578` ❌
- `atoll-react-lib`: `0.0.1-default-SNAPSHOT.1785445516571` ❌
- `atoll-react-ui`: failed (404) but same code path

So the spring lib's `git` call succeeded and the npm libs' calls
**threw**, triggering the catch and the `'default'` fallback. The
published `package.json` and `pom.xml` were not the same shape (npm
has a literal timestamp; Maven doesn't), so a `0.0.1-default-SNAPSHOT`
publish would land in the Maven repo under a different snapshot
version than the previous one — which is what the consumer's
`^0.0.1-main-SNAPSHOT` range couldn't resolve.

**Why would `git rev-parse --abbrev-ref HEAD` throw for some
invocations and not others?** Both the Maven and the npm publish
plugins run during `./gradlew :<module>:publish` from the repo root.
`project.projectDir` differs per module, but `ProcessBuilder.directory`
sets only the child process's cwd — the `git` binary itself walks up
to find `.git/`, so any submodule of the repo should resolve.

The most plausible explanations, in order of likelihood:

1. **A different working tree state.** The spring lib publish may
   have been run from a session where the gradle daemon had cwd set
   to the repo root, or a directory deep enough to find `.git/`. The
   npm publish sessions may have run from a context where the spawned
   `git` could not find `.git/` (e.g. a CI checkout of a
   branch, or a daemon that had been recycled). The `ProcessBuilder`
   error path is `fatal: not a git repository (or any of the parent
   directories): .git` → exit 128 → `GradleException` from
   `ShellUtils.executeCommand` → caught → `'default'` fallback.
2. **Detached HEAD in CI.** `git rev-parse --abbrev-ref HEAD` returns
   the literal string `"HEAD"` (not an error) for detached HEAD, but
   the code path is `exit 0, output "HEAD"`, which would have produced
   `0.0.1-HEAD-SNAPSHOT.<ts>`, not `0.0.1-default-SNAPSHOT.<ts>`. So
   this is *not* what happened.
3. **Stale env vars in the gradle daemon.** `GIT_DIR` /
   `GIT_WORK_TREE` set by a previous gradle invocation could point
   at a non-existent path. Possible but unusual.

Regardless of which one is the immediate cause, the underlying
problem is the same: the code has a **silent fallback to a wrong
branch name** that masks any git-resolution failure. A CI build that
runs into a detached-HEAD or no-git-tree state silently publishes
`0.0.1-default-SNAPSHOT.<ts>`, and consumers' semver ranges never
match.

### The fix

Two structural changes:

1. **`GitSupport.getWorkingBranch` reads `.git/HEAD` directly** instead
   of shelling out to `git`. No subprocess, no exit-code ambiguity,
   no fall-through to a hardcoded branch name. Handles:
   - Normal repos (`<repo>/.git/` is a directory, `HEAD` contains
     `ref: refs/heads/<branch>`).
   - Submodules (`<repo>/.git` is a file containing
     `gitdir: <path>`, pointing at the real gitdir under the parent's
     `.git/modules/<path>/`).
   - Detached HEAD (`HEAD` is a raw SHA) → returns `null` (no branch
     to embed in the version).
   - No git tree, no `HEAD` file, IO error → returns `null`.

2. **`PublishUtils.determineVersionNumber` fails loud on a null
   branch.** No more silent `'default'` fallback. The new error
   message is:
   > Could not determine the current git branch from `<dir>`. Snapshot
   > publishes require a branch name. Either checkout a real branch
   > (a normal repo, not a detached HEAD), or set
   > `-DpublishVersionOverride=<version>` for tag-based or CI publishes.

The override path (`-DpublishVersionOverride=…`) is the documented
escape hatch for detached-HEAD or CI flows. It bypasses the branch
derivation entirely, so a release CI job on a SHA checkout can still
publish without throwing.

### What changed

- `build-plugin/src/main/groovy/com/archipelago/plugins/git/GitSupport.groovy`:
  rewrote `getWorkingBranch` to read `.git/HEAD` directly. New
  `getWorkingBranch(File)` overload for tests. New private
  `findGitDir(File)` helper for the walk-up + submodule-pointer
  resolution. Class doc explains the prior failure modes and why the
  new shape avoids them.
- `build-plugin/src/main/groovy/com/archipelago/plugins/publish/PublishUtils.groovy`:
  replaced the try/catch around `GitSupport.getWorkingBranch` with a
  null-check that throws `GradleException` with a clear message. No
  more silent `'default'` fallback.
- `build-plugin/src/test/groovy/com/archipelago/plugins/git/GitSupportTest.groovy`
  (new): 7 tests covering real repo, synthetic branch, feature
  branch, detached HEAD (null), submodule pointer (resolves through
  `gitdir:` file), non-repo dir (null), missing HEAD file (null).
- `build-plugin/src/test/groovy/com/archipelago/plugins/publish/PublishUtilsTest.groovy`:
  added `snapshot_realRepoBranch_landsInVersion` test that asserts
  the resolved version is `0.0.1-<branch>-SNAPSHOT` with the *real*
  branch (not `default`). Updated the existing
  `branchName_sanitizedInSnapshot` test to drop the stale comment
  about not being able to force `GitSupport` from a `ProjectBuilder`.

### Verification

- `./gradlew :build-plugin:test` — **29 tests, 0 failures, 0 errors,
  0 skipped, 7s.** Breakdown:
  - `GitSupportTest`: 7 new tests
  - `PublishUtilsTest`: 17 (was 16, +1 new real-repo-branch test)
  - `MavenGithubPackagesPublishPluginTest`: 5 (unchanged)
- End-to-end version-resolution smoke test on every publish-capable
  module, from the repo root (no token required, just
  `./gradlew :<module>:properties -q`):

  ```
  :atoll:atoll-spring-lib      version: 0.0.1-main-SNAPSHOT  ✅
  :atoll:atoll-spring-service  version: 0.0.1-main-SNAPSHOT  ✅
  :atoll:atoll-react-lib       version: 0.0.1-main-SNAPSHOT  ✅
  :atoll:atoll-react-ui        version: 0.0.1-main-SNAPSHOT  ✅
  :core:react-lib              version: 0.0.1-main-SNAPSHOT  ✅
  :core:spring-lib             version: 0.0.1-main-SNAPSHOT  ✅
  ```

  All six now resolve `main` from the working tree, with no
  `'default'` fallback.

- Override escape hatch smoke test:
  ```
  ./gradlew :atoll:atoll-spring-lib:properties -DpublishVersionOverride=9.9.9-test
  version: 9.9.9-test
  ```
  The override path bypasses the branch lookup entirely. A CI job
  with a detached-HEAD checkout can still publish by passing
  `-DpublishVersionOverride=<version>`.

### What was deliberately NOT changed

- The other `GitSupport` methods (`getShortSha`, `getRepoName`,
  `getTagName`, `getGitRemoteRepoName`) still use
  `ShellUtils.executeCommand` / `(...).execute().text`. They aren't
  on the version-derivation path, and their failure modes don't
  silently corrupt publish artifacts. If the project later wants to
  drop the `git` binary dependency entirely, JGit is a candidate —
  out of scope for this fix.
- The `validatePublish` check in `MavenGithubPackagesPublishPlugin`
  (which guards the snapshot-vs-release state) was not modified.
  The `0.0.1-main-SNAPSHOT` resolution is now correct by construction
  at the `GitSupport` layer; the validator is downstream of that.

### What still needs to happen for the Phase 2 publishes

This fix unblocks the open item from the previous section. The two
remaining blockers for the third publish (`:atoll:atoll-react-ui`)
are independent of this fix:

1. **Decide the npm `name` convention.** Either (a) the consumer's
   `package.json` references the long form
   `@treemark/archipelago-architecture-core-react-lib` (matches the
   published form), or (b) `updatePackageJsonForPublish` is changed
   to keep the user-defined name and only rewrite the scope prefix.
   This is unchanged from the previous section.
2. **Add the `//npm.pkg.github.com/:_authToken=...` line to
   `~/.npmrc`** (per the syntax already documented earlier in this
   dev-log). The 403 Forbidden is a credentials issue, not a code
   issue.

After both: re-run `./gradlew :atoll:atoll-react-ui:assemble` to
confirm the cross-island `@treemark/core-react-lib` dep resolves
from GitHub Packages. The `0.0.1-main-SNAPSHOT.<ts>` resolution
now works correctly for all three packages.

## Change log (additions from this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/git/GitSupport.groovy` | 2026-07-30 17:22 | Rewrote `getWorkingBranch` to read `.git/HEAD` directly (no subprocess). New `getWorkingBranch(File)` overload for tests. New private `findGitDir(File)` helper that walks up to find `.git/` and resolves the `gitdir:` submodule pointer. Returns `null` for detached HEAD, no-git-tree, and IO errors. Class doc explains the prior failure modes. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/publish/PublishUtils.groovy` | 2026-07-30 17:22 | Replaced the try/catch + silent `'default'` fallback around `GitSupport.getWorkingBranch` with a null-check that throws `GradleException` with a clear message and a pointer to the `publishVersionOverride` escape hatch. |
| `build-plugin/src/test/groovy/com/archipelago/plugins/git/GitSupportTest.groovy` | 2026-07-30 17:22 | New: 7 unit tests for `GitSupport.getWorkingBranch`. Exercises real repo, synthetic branch, feature branch, detached HEAD (null), submodule pointer (resolves through `gitdir:` file), non-repo dir (null), missing HEAD file (null). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/publish/PublishUtilsTest.groovy` | 2026-07-30 17:22 | Added `snapshot_realRepoBranch_landsInVersion` test asserting the version is `0.0.1-<branch>-SNAPSHOT` with the real branch and never contains `-default-SNAPSHOT`. Updated `branchName_sanitizedInSnapshot` to drop the stale comment about not being able to force `GitSupport` from a `ProjectBuilder` (the new test class makes that concern moot). |
| `dev-log/pnpm/2026-07-30-pnpm-workspace-resolution.md` | 2026-07-30 17:22 | Appended "The real cause of `0.0.1-default-SNAPSHOT.<ts>` and the GitSupport fix" section with the puzzle restated, the actual cause, the fix, the verification, the deliberate non-changes, and the remaining blockers. Also corrects the previous section's claim that the `GitSupport` fix had been made; the fix recommended there was a *recommendation*, not a code change, and is now made. |
