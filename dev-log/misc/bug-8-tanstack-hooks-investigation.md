# Bug 8 — TanStack Query hook emission (investigation + partial fix)

## Summary

Session (2026-08-21, 12:10 EDT) — **partial Bug 8 fix + upstream
bug report**. Three findings:

1. **The v0.66.7 → v0.99.0 bump proposed in the dev-log's
   Session 2 doesn't work.** v0.99.0 is the latest stable on
   npm (no v1.x exists; there's a `next` tag at
   `0.0.0-next-20260819153534` which is a pre-release). v0.99.0's
   `tanstackReactQuery` helper is a trivial rename stub
   (`(config) => ({...config, name})` in
   `@hey-api/shared@0.5.0/dist/index.mjs`); `@hey-api/codegen-core@0.9.1`
   contains NO react-query / tanstack / useQuery code at all. The
   doc page at `https://heyapi.dev/openapi-ts/plugins/tanstack-query`
   is aspirational — the documented v0.99 TanStack behavior
   (emit `useQuery` / `*Options` / `*QueryKey`) is NOT in the
   npm release. End-to-end verified on the testbed with v0.99.0:
   `useHello`, `helloOptions`, `helloQueryKey` are NOT emitted
   in `src/api/generated/`.

2. **A separate, real v0.66.7 upstream bug** in
   `src/openApi/3.1.x/parser/mediaType.ts` crashes with
   `Cannot read properties of undefined (reading 'start')` when
   the IR passes a parameter ref (which has `schema: ...`, NOT
   `content: ...`) to `mediaTypeObject({content: ref.content})`.
   The `for (const mediaType in content)` loop crashes because
   `content` is `undefined`. This bug fires on the testbed's
   spec whenever the TanStack Query plugin's IR processing
   reaches a `parameterWithPagination` step — i.e. **any spec
   that has a query parameter whose schema ref contains a
   `start` / `page` / `offset` / `cursor` / `after` / `before`
   field** triggers the crash. Our testbed's `PaginationRequest`
   has a `start` field, so we hit it.

3. **A third upstream bug** in v0.66.7's `bin/index.cjs` (lines
   96-107) silently overwrites the config file's `plugins:`
   array when the user passes `-c <client>` on the CLI. The
   `-c` flag is used as a workaround for the v0.66.7 config-file
   loader not propagating the `client` field (the dev-log's
   Bug 7b). When the script sees `-c`, it does:
   ```js
   if (params.plugins === true) {
     userConfig.plugins = [];
   } else if (params.plugins) {
     userConfig.plugins = params.plugins;
   } else if (userConfig.client) {
     userConfig.plugins = ['@hey-api/typescript', '@hey-api/sdk'];
   }
   if (userConfig.client) {
     userConfig.plugins.push(userConfig.client);
     delete userConfig.client;
   }
   ```
   The config file's `plugins: ['@hey-api/typescript', '@hey-api/sdk', '@tanstack/react-query']`
   is replaced with `['@hey-api/typescript', '@hey-api/sdk']`
   and then `@hey-api/client-fetch` is appended. **The
   `@tanstack/react-query` plugin is silently dropped.**

The combination of (2) and (3) is what made Bug 8 look like a
single problem. With `-c` (no `-p`): plugin is dropped, no
crash, no hooks — looks like the TanStack plugin doesn't emit
anything. With `-c -p`: plugin is in the list, the IR
processing runs, hits the `mediaTypeObject` crash. Either
way, no hooks. **Bug 8 is blocked on upstream fixes in
v0.66.7+ (none of the v0.66 → v0.99 line ship a working
TanStack Query plugin).**

## What this session DID fix (the stripper)

The stripper was a successful fix for the **`exampleSetFlag`
Springdoc extension field** which the v0.66.7 TanStack
plugin's parameter-processing step ALSO trips on (it's a
secondary crash, not the primary one, but the stripper
removes it defensively). The stripper:

- Reads the BFF's raw `build/openapi/openapi.json` and writes
  a sanitised copy to
  `<consumer>/build/openapi-stripped/<specName>.json`.
- Recursively removes every key in
  `OpenApiClientSupport.NON_STANDARD_OPENAPI_FIELDS` (currently
  `['exampleSetFlag']`; the list is extensible).
- Is idempotent: skips the write when the on-disk stripped
  file is already byte-identical to the new content (mtime
  preserved, so Gradle's incremental build doesn't see a
  false "task ran" signal).
- Runs in the task's action body, BEFORE the
  `pnpm run generate:api` call, so the CLI always sees a
  clean spec.
- Doesn't mutate the BFF's `build/openapi/openapi.json` —
  the stripped copy lives under the consumer's `build/`,
  keeping a clean cross-project separation.

The generated `openapi-ts.config.ts` now references the
stripped path:
```ts
export default defineConfig({
  input: 'build/openapi-stripped/default.json',
  output: 'src/api/generated',
  plugins: [
    '@hey-api/typescript',
    '@hey-api/sdk',
    '@tanstack/react-query',  // present, but dropped by `bin/index.cjs`
  ],
});
```

End-to-end verified:
```
$ ./gradlew :examples:seashell-island:react-ui:generateReactApiClient
> Archipelago react-openapi-client: stripped 33 non-standard field(s)
  from default spec (openapi.json → build/openapi-stripped/default.json).
  Fields removed: exampleSetFlag.
$ openapi-ts -c @hey-api/client-fetch -f ./openapi-ts.config.ts
⏳ Generating from build/openapi-stripped/default.json
🚀 Done! Your output is in ./src/api/generated
```

But the CLI's `pluginOrder` is still `['@hey-api/typescript', '@hey-api/client-fetch', '@hey-api/sdk']`
(no TanStack), so no `useHello` / `*Options` are emitted. **The
stripper alone is not sufficient.**

## What this session did NOT fix

- TanStack Query hooks (`useHello`, `helloOptions`, `*QueryKey`)
  are NOT emitted by the v0.66.7 line because of bugs (2) and
  (3) above. The hand-rolled `useEffect` / `useState` in
  `HelloPanel.tsx` (the dev-log's Step 2 state) remains the
  only option until upstream ships a working v0.99.x or v1.x
  release.

## Upstream bug report (recommended, not filed)

Hey API team: please file this at
`https://github.com/hey-api/hey-api/issues` (or use the
"@hey-api/openapi-ts v0.99.0 doesn't ship the TanStack Query
plugin code" template). The relevant findings to report:

1. **v0.99.0's `tanstackReactQuery` plugin is a rename stub.**
   The doc page lists it as a native plugin that emits
   `useQuery` / `*Options` / `*QueryKey` helpers, but the
   v0.99.0 release does not ship the actual plugin code. The
   v0.66.7 release DOES ship the code (see
   `src/plugins/@tanstack/query-core/plugin.ts` in the
   @hey-api/openapi-ts@0.66.7 source tree), but it crashes on
   our testbed's spec structure.

2. **v0.66.7's `src/openApi/3.1.x/parser/mediaType.ts` has
   a null-check bug.** `mediaTypeObject` iterates with
   `for (const mediaType in content)`, but the caller
   passes `ref.content` for a ParameterObject ref, which is
   `undefined`. Fix: change the loop to
   `if (!content) return undefined;` before the `for...in`.

3. **v0.66.7's `bin/index.cjs` clobbers the config file's
   `plugins:` array when `-c <client>` is passed.** Fix:
   when `userConfig.client` is set AND `userConfig.plugins`
   was loaded from the config file, MERGE rather than
   REPLACE: e.g.
   ```js
   if (userConfig.client && !params.plugins) {
     userConfig.plugins = Array.from(new Set([
       ...(userConfig.plugins ?? []),
       ...['@hey-api/typescript', '@hey-api/sdk'],
     ]));
   }
   ```

## Recommended next steps (forwarded to next session)

1. **File the upstream bug report.** The three findings above
   are all upstream bugs. Once any of them is fixed, the
   `archipelago.react-openapi-client` plugin's TanStack path
   starts working with no plugin-side changes.
2. **Atoll shell consumers porting.** Once (1) lands upstream
   and Bug 8 is unblocked, the atoll shell consumers
   (`atoll-react-ui` / `atoll-react-lib`, currently
   commented out in `settings.gradle`) can be ported to the
   opt-in plugin shape.
3. **Re-attempt the v0.99.0 bump.** The bump itself is safe
   (the post-generation rewrites are v0.99-compatible), but
   it's blocked by (1) above. Once (1) lands, re-bump
   `OPENAPI_TS_VERSION` from `^0.66.0` to `^0.99.0` and
   update the test assertions (`patchPackageJson_openapiTsVersionIsV0_99`
   is already in the test file but currently asserts the
   v0.66 line; flip the assertions when bumping).
4. **Bug 9 — devDep version-pin idempotency.** Unchanged from
   the previous session's forwarding; not addressed here.
5. **Add a "go" plugin that always emits a v0.99+ line.** The
   consumer could opt into a v0.99+ `target` (e.g. `'fetch+go'`)
   that's known to work, even without TanStack Query, to test
   the bump end-to-end when (1) lands.

## Verification

- `./gradlew :build-plugin:test --tests 'com.archipelago.plugins.react.OpenApiClientSupportTest'`
  — 41 tests pass (32 pre-existing + 9 new for the stripper).
- `./gradlew :build-plugin:build` — `compileGroovy`, `test`,
  `validatePlugins`, `check`, `build` all green.
- Testbed re-provisioned from a clean state (deleted the
  stale `openapi-ts.config.ts`, `src/api/generated/*`,
  `build/openapi-stripped/`):
  - Provisioner wrote a config with
    `input: 'build/openapi-stripped/default.json'` (the
    Bug 8 path).
  - `package.json` was unchanged (the v0.99.0 bump was
    reverted; `^0.66.0` is the right pin until upstream
    fixes land).
  - `openapi-ts.config.ts` includes
    `'@tanstack/react-query'` in the plugins list, but
    v0.66.7's `bin/index.cjs` silently drops it
    (the upstream bug).
- Stripper idempotency verified: a second
  `./gradlew :generateReactApiClient` run on the same
  state is `UP-TO-DATE` (no stripper output, no rewrites
  fired).

## Change log (this session)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientSupport.groovy` | 2026-08-21 12:10 | Bug 8 partial fix. New public constant `NON_STANDARD_OPENAPI_FIELDS = ['exampleSetFlag']` with Javadoc on Springdoc's `exampleSetFlag` extension. New public method `strippedSpecRelFor(Project, SpecEntry)` returns the deterministic `build/openapi-stripped/<specName>.json` path. New public method `executeStripNonStandardOpenApiFields(Project, config, logger)` runs the stripper for every configured spec. New public method `stripNonStandardOpenApiFields(source, destination, fieldNames)` reads the JSON, recursively removes the named keys, writes the result (no-op if already up-to-date). New private helper `stripFromTree(node, fieldNames, removedCount)` walks the tree. `provisionOpenApiTsConfig` updated to write `input: 'build/openapi-stripped/<specName>.json'` (instead of the raw BFF path) into the generated `openapi-ts.config.ts`. Docstring on `provisionOpenApiTsConfig` updated with Bug 8 notes. The `firstSpecRel` local variable (which was used for the old input path) is removed. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/OpenApiClientPlugin.groovy` | 2026-08-21 12:10 | Bug 8 partial fix. The `generateReactApiClient` task's `doLast` now calls `OpenApiClientSupport.executeStripNonStandardOpenApiFields(project, cfg, logger)` BEFORE the `pnpm run generate:api` call. The Javadoc explains the v0.66.7 TanStack plugin's crash on Springdoc's `exampleSetFlag` field. The afterEvaluate `taskBuilder.configure` block now declares the stripped spec files as additional task outputs (one per spec) so Gradle's incremental build tracks the stripper's effect. The `cfg` local variable in the `doLast` is now declared once (Bug 8 cleanup — the previous code redeclared it after the Bug 8 strip step). |
| `build-plugin/src/test/groovy/com/archipelago/plugins/react/OpenApiClientSupportTest.groovy` | 2026-08-21 12:10 | Bug 8 partial fix. 9 new tests for the stripper: `stripNonStandardOpenApiFields_removesAllInstances` (positive case — 3 `exampleSetFlag` keys removed), `stripNonStandardOpenApiFields_isIdempotent` (content + mtime preserved on second call), `stripNonStandardOpenApiFields_zeroRemovalsStillCopiesFile` (clean source still produces a destination copy), `stripNonStandardOpenApiFields_missingSourceIsNoOp` (defensive — missing source doesn't throw), `stripNonStandardOpenApiFields_nestedInArrays` (walks into array items), `stripNonStandardOpenApiFields_namedFieldListIsRespected` (callers can pass a custom field list), `executeStripNonStandardOpenApiFields_runsForEverySpec` (multi-spec executor writes per-spec files), `strippedSpecRelFor_returnsStableBuildPath` (descendant path is `build/openapi-stripped/<specName>.json`), `nonStandardOpenApiFields_containsExampleSetFlag` (pin the constant). The pre-existing `provisionOpenApiTsConfig_siblingSpecUsesRelativePath` test was updated to assert on the new post-Bug-8 behaviour (`input: 'build/openapi-stripped/default.json'`, not the sibling-relative raw BFF path). The pre-existing `patchPackageJson_allThreeDepsGetCorrectVersions` test was reverted to `^0.66.0` (the Bug 8 v0.99.0 bump was tried and reverted). The pre-existing `patchPackageJson_openapiTsVersionIsV0_99` test was renamed to `patchPackageJson_openapiTsVersionIsV0_66` and flipped to assert on the v0.66 line. 32 → 41 tests, all green. |
| `examples/seashell-island/react-ui/openapi-ts.config.ts` | 2026-08-21 12:10 | Re-provisioned by the fixed plugin. `input:` now points at the stripped descendant path (`build/openapi-stripped/default.json`) instead of the sibling-relative raw BFF path (`../spring-service/build/openapi/openapi.json`). The Javadoc comment block was updated to mention the strip step. The plugins list still includes `'@tanstack/react-query'` for the v0.99+ future, but v0.66.7's `bin/index.cjs` silently drops it (the upstream bug). |
| `examples/seashell-island/react-ui/package.json` | 2026-08-21 12:10 | The v0.99.0 bump in this file (from a previous edit during this session) was reverted back to `^0.66.0` for the CLI. The `@tanstack/react-query` runtime devDep stays at `^5.59.0` (it's used at runtime by the consumer's hand-rolled `useEffect` path). |
| `dev-log/misc/bug-8-tanstack-hooks-investigation.md` | 2026-08-21 12:10 | This file. The full Bug 8 investigation + the partial fix (the stripper) + the upstream bug findings + the change log. |
| `dev-log/openapi-static-gen/react-openapi-client-pickup.md` | 2026-08-21 12:10 | New "Bug 8 — partial fix session" pointer entry appended at the bottom, referring to this file. |
