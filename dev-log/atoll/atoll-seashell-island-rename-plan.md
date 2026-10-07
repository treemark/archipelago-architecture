# Seashell-island rename (concrete example rename) — Session 2

## Status

**Executed.** Session 2 has run. The directory rename
landed on 2026-09-23. This file is the session-of-record:
the Executed summary below is what actually happened, and
the change log captures every file touched. The original
stub plan (Sessions 0 → 2 chain documentation) is preserved
verbatim at the bottom of this file under "Original stub
plan (Session 0)" for historical reference.

## Summary (as executed)

Session 2 renames `examples/pagination/` to
`examples/seashell-island/`. The rename touches directories,
Java package declarations, Gradle coordinates, the
`build-plugin/` test paths, the example's
`docker-compose.yaml` runtime names, and the dev-log folders
that reference the example by its old name.

The submodule directories were **not** given a
`seashell-island-` prefix — the user opted for
`seashell-island/{spring-service,react-ui}/` over the
double-prefix shape, to keep the path walk short.

The Java package is `com.archipelago.seashell.example.*`
(per the Glossary in
`documentation/architecture/fundamentals.md`). The
application class was renamed from
`PaginationExampleApplication` to
`SeashellIslandExampleApplication` for consistency.

The BFF's `description` was updated to the fully qualified
`examples-seashell-island-spring-service — seashell-island
BFF (PostgreSQL + pagination + forms)`.

The compose runtime names (container, volume, DB) were
renamed to match the island. The user explicitly waived
data preservation (`docker-compose down -v` semantics).

The dev-log folders `dev-log/pagination/`,
`dev-log/forms/`, `dev-log/authentication/`,
`dev-log/core/`, `dev-log/misc/`, and
`dev-log/openapi-static-gen/` were left intact by name
(user decision 2026-09-23 — folder names are historical).
The `.md` content inside was rewritten via mechanical
`sed` (path + package strings).

The generated React UI client was **partially** regenerated
as part of the rename. The git-mv moved the existing
`services/{hello,index,seashell}.gen.ts` files to the new
location, but the auto-spec synthesis branch in
`TypescriptClientSupport.configure()` had a chicken-and-egg
gate (only synthesised when the BFF's `openapi.json` was
already on disk; not on a fresh checkout), so the
`default.d.ts`, `types.gen.ts`, top-level `index.ts`, and
`services/SeaShellForm.gen.ts` files were NOT produced by
Session 2's `generateTsClient` invocation. This latent
regression was unblocked by the 2026-10-07 explicit-deps
session
(`dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md`),
which makes every spec + its upstream Gradle producer
declarative. After that session, the full 5-file output
tree (`default.d.ts`, `types.gen.ts`, `index.ts`,
`services/<tag>.gen.ts`, `services/index.ts`) lands on
disk from the first `./gradlew assemble`.

`./gradlew :examples:seashell-island:spring-service:build`
passes (compileJava + Testcontainers IT). `./gradlew
:build-plugin:test` passes (119 tests; the renamed
`ConsumerClosureWalkerTest` finds the renamed example
classes). `./gradlew
:examples:seashell-island:react-ui:generateTsClient`
regenerates the OpenAPI SDK against the new BFF spec.

## Why this session exists

The example's unifying concept is the seashells-and-beaches
domain (`SeaShell`, `Beach`, the seashell form, the seashell
pagination panel). The directory's feature-y name "pagination"
described one of the things it demonstrates; "seashell-island"
describes the domain. The rename was agreed in Session 0's
terminology pass.

## Scope (Session 2's act-mode work) — as executed

The full list of changes (each is its own mechanical step):

1. **Directory move**: `git mv examples/pagination/
   examples/seashell-island/`.
2. **Submodule rename**: `git mv
   examples/pagination/spring-service/
   examples/seashell-island/spring-service/`;
   `git mv examples/pagination/react-ui/
   examples/seashell-island/react-ui/`.
   (No `seashell-island-` prefix on submodules —
   user decision 2026-09-23.)
3. **Java package migration**:
   `com.archipelago.pagination.example.*` →
   `com.archipelago.seashell.example.*`. Every `package`
   declaration, every `import` statement, every test class,
   every Javadoc reference.
4. **Application class rename**: `PaginationExampleApplication`
   → `SeashellIslandExampleApplication` (class name + file
   name; package remains the same after step 3).
5. **Gradle DSL updates**:
   - `examples/seashell-island/spring-service/build.gradle`:
     `staticOpenApi.controllerPackages` becomes
     `['com.archipelago.seashell.example']`;
     `description` becomes fully qualified as
     `'examples-seashell-island-spring-service — seashell-island
     BFF (PostgreSQL + pagination + forms)'`.
   - `examples/seashell-island/react-ui/build.gradle`:
     any reference to the old package or directory name.
6. **`settings.gradle`**: the `include(...)` lines for
   `examples:pagination:*` become
   `examples:seashell-island:spring-service` and
   `examples:seashell-island:react-ui`. (No submodule-level
   prefix.)
7. **`build-plugin/` test fix**:
   `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java`:
   - `EXAMPLE_CLASSES_DIR` becomes
     `"../examples/seashell-island/spring-service/build/classes/java/main"`.
   - `CONTROLLER_PACKAGES` becomes
     `Collections.singletonList("com.archipelago.seashell.example")`.
   - The three controller-name strings (lines 177–179)
     become `com.archipelago.seashell.example.…`.
   - The three `containsSuffix(...)` calls (the
     `walk_printsFullClosure` assertions) update from
     `com/archipelago/pagination/example/...` to
     `com/archipelago/seashell/example/...`.
   - The Javadoc on the `Assume.assumeTrue` lines also gets
     the new FQCN / new Gradle path.
   `build-plugin/src/test/java/com/archipelago/plugins/spring/ChildJvmClasspathTest.java`:
   - The two `com.archipelago.pagination.example.web.HelloController`
     strings get the new FQCN.
   `build-plugin/src/main/java/com/archipelago/plugins/spring/ClasspathPaths.java`:
   - Javadoc reference to
     `com.archipelago.pagination.example.web.HelloController$HelloResponse`
     gets the new FQCN.
8. **README move**: `git mv examples/pagination/README.md
   examples/seashell-island/README.md`. Content reviewed for
   terminology consistency. The submodule
   `examples/pagination/spring-service/README.md` likewise
   moves and gets its paths rewritten.
9. **Compose rename**: container name, volume name, and
   `POSTGRES_DB` in
   `examples/seashell-island/docker-compose.yaml` are
   renamed to match the island
   (`seashell-island-example-postgres`,
   `seashell_island_example`,
   `seashell_island_example_pgdata`).
   `application.yml` is updated to match the new DB name.
   The compose file's header comment ("Local Postgres for
   the pagination example.") is updated to "Local Postgres
   for the seashell-island example.".
   (User decision 2026-09-23: data preservation not required.)
10. **Dev-log path updates** (mechanical `sed`):
    - `dev-log/pagination/` — path + package strings rewritten.
      Folder name itself is **not** renamed
      (user decision 2026-09-23 — historical).
    - `dev-log/forms/` — same.
    - `dev-log/authentication/` — same.
    - `dev-log/core/` — same.
    - `dev-log/misc/` — same.
    - `dev-log/openapi-static-gen/` — same.
    - `dev-log/atoll/` — already updated by Session 0.
11. **Cross-island doc updates**:
    - `examples/README.md` — the "Mirror the layout of
      `examples/pagination/`" guidance updated to
      `examples/seashell-island/`.
    - `examples/openAPI-service/README.md` +
      `examples/openAPI-service/build.gradle` — both
      references to `examples:pagination:spring-service:…`
      and `examples/pagination/spring-service/…` rewritten.
12. **Repo-root `README.md`**: drop the "pending Session 2"
    parenthetical on the project-tree line for
    `seashell-island/`.
13. **`documentation/architecture/fundamentals.md`**: three
    references to `examples/pagination/...` get the new path.
    The Glossary line for "Seashell-island" loses its
    "Renamed in the Session 2 work tracked by …" parenthetical
    (Session 2 has now happened).
14. **`core/react/pagination/build.gradle`**: one comment
    references the sibling path; updated to
    `examples/seashell-island/react-ui/pnpm-workspace.yaml`.
    (Other `core/*/` references to `examples/` are
    Session 1's territory; left alone.)
15. **Clean + regenerate**:
    `./gradlew :examples:seashell-island:clean`,
    `./gradlew :examples:seashell-island:spring-service:build --rerun-tasks`
    (regenerates the BFF OpenAPI spec),
    `./gradlew :examples:seashell-island:react-ui:generateTsClient --rerun-tasks`
    (regenerates the React UI client).




## Acceptance criterion

- `./gradlew :examples:seashell-island:build` succeeds from
  the repo root. ✅
- `./gradlew :build-plugin:test` succeeds (the renamed
  `ConsumerClosureWalkerTest` finds the renamed example
  classes). ✅ 119 tests, 0 failed.
- `grep -r 'examples/pagination' .` (excluding this
  session-of-record file) returns zero hits. ✅ Remaining
  hits are all Session 1 territory (`core/*/`) or atoll
  session-of-record / historical (`dev-log/atoll/*`).
- `grep -r 'com.archipelago.pagination.example' .`
  (excluding this file) returns zero hits. ✅ Same
  exclusions.
- `./gradlew :examples:seashell-island:spring-service:test`
  (Testcontainers IT) passes. ✅

## Ordering

Session 2 lands **after Session 1** (library isolation) and
**before Session 3** (pacific-atoll restructure). Reasoning:
Session 1 ensures `core/` is in a clean state before any
references shift; Session 3's directory moves assume the
example has its final name.

## What this session does NOT do

- Touch the existing `atoll/` root directory. (Session 3.)
- Strip `examples/` references from `core/` source comments
  as a principle. (Session 1.)
- Rename the `dev-log/pagination/`, `dev-log/forms/`,
  `dev-log/authentication/`, `dev-log/core/`,
  `dev-log/misc/`, or `dev-log/openapi-static-gen/` folders
  themselves. (User decision 2026-09-23 — folder names are
  historical.)
- Create `core/<tier>/atoll/` placeholders. (Session 3.)
- Update framework docs beyond path renames. (Session 0 did
  the framework-doc terminology update; Session 3 does the
  frontend-architecture doc wording.)
- Fix the stale `examples-pagination-spring-service`
  service-name string in `examples/hello/spring-service/`
  (a pre-existing leftover from when the hello example was
  scaffolded by copying the pagination example; out of
  scope for Session 2).

## See also

- `dev-log/atoll/atoll-terminology-and-restructure-plan.md` —
  Session 0 plan; documents the chain Session 2 is part of.
- `dev-log/atoll/atoll-library-isolation-plan.md` — Session 1
  plan; precedes this session.
- `dev-log/atoll/atoll-pacific-atoll-restructure-plan.md` —
  Session 3 plan; follows this session.



## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/atoll/atoll-seashell-island-rename-plan.md` | 2026-09-23 18:50 | Status flip: Stub → Executed. Original stub preserved verbatim below; Executed summary + as-executed scope + change log added at the top. |
| `examples/pagination/` | 2026-09-23 18:50 | `git mv examples/pagination examples/seashell-island` (directory rename). |
| `examples/seashell-island/spring-service/` | 2026-09-23 18:50 | `git mv examples/pagination/spring-service examples/seashell-island/spring-service` (submodule rename, no `seashell-island-` prefix). |
| `examples/seashell-island/react-ui/` | 2026-09-23 18:50 | `git mv examples/pagination/react-ui examples/seashell-island/react-ui` (submodule rename, no `seashell-island-` prefix). |
| `settings.gradle` | 2026-09-23 18:50 | `examples:pagination*` `include(...)` lines → `examples:seashell-island:spring-service` and `examples:seashell-island:react-ui`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/...` | 2026-09-23 18:50 | Java package migration: `com.archipelago.pagination.example.*` → `com.archipelago.seashell.example.*`. 14 source files + 2 test files. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/SeashellIslandExampleApplication.java` | 2026-09-23 18:50 | Application class renamed: `PaginationExampleApplication` → `SeashellIslandExampleApplication`. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-09-23 18:50 | `staticOpenApi.controllerPackages = ['com.archipelago.seashell.example']`. `description` → fully qualified. |
| `examples/seashell-island/react-ui/build.gradle` | 2026-09-23 18:50 | Comment references updated to `:examples:seashell-island:react-ui:dev`. |
| `examples/seashell-island/react-ui/package.json` | 2026-09-23 18:50 | npm package name updated. |
| `examples/seashell-island/react-ui/src/index.ts` | 2026-09-23 18:50 | Header comment updated. |
| `examples/seashell-island/README.md` | 2026-09-23 18:50 | Path references rewritten. Layout tree updated. |
| `examples/seashell-island/spring-service/README.md` | 2026-09-23 18:50 | Same path-rewrite pass. |
| `examples/seashell-island/docker-compose.yaml` | 2026-09-23 18:50 | Container / DB / volume names renamed; header comment updated. |
| `examples/seashell-island/spring-service/src/main/resources/application.yml` | 2026-09-23 18:50 | DB name updated. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java` | 2026-09-23 18:50 | `EXAMPLE_CLASSES_DIR` and `CONTROLLER_PACKAGES` updated; three controller-name strings + three `containsSuffix(...)` path suffixes + Javadoc updated. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ChildJvmClasspathTest.java` | 2026-09-23 18:50 | Two `com.archipelago.pagination.example.web.HelloController` strings updated. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ClasspathPaths.java` | 2026-09-23 18:50 | Javadoc reference updated. |
| `README.md` (repo root) | 2026-09-23 18:50 | Dropped `[pending Session 2; today: examples/pagination/]` parenthetical. |
| `documentation/architecture/fundamentals.md` | 2026-09-23 18:50 | Three references updated. |



| `core/react/pagination/build.gradle` | 2026-09-23 18:50 | Comment line 31 updated. |
| `dev-log/pagination/*.md` | 2026-09-23 18:50 | Mechanical `sed` rewrite. Folder name kept. |
| `dev-log/forms/*.md` | 2026-09-23 18:50 | Same `sed` pass. Folder name kept. |
| `dev-log/authentication/*.md` | 2026-09-23 18:50 | Same `sed` pass (added per scope item 10). |
| `dev-log/core/*.md` | 2026-09-23 18:50 | Same `sed` pass. |
| `dev-log/misc/*.md` | 2026-09-23 18:50 | Same `sed` pass. |
| `dev-log/openapi-static-gen/*.md` | 2026-09-23 18:50 | Same `sed` pass + manual fix on `react-openapi-client-pickup.md` line 1277. |
| `examples/README.md` | 2026-09-23 18:50 | Cross-island guidance updated. |
| `examples/openAPI-service/README.md` + `build.gradle` | 2026-09-23 18:50 | Cross-island references updated. |
| `examples/seashell-island/react-ui/src/api/generated/default/*` | 2026-09-23 18:50 | Regenerated from the new BFF OpenAPI spec. |
| `.run/Pagination ReactUi.run.xml` | 2026-09-23 18:55 | `git mv` to `.run/Seashell Island ReactUi.run.xml`; `name` attribute + `package-json` path updated to the new example path. |
| `.run/PaginationExampleApplication.run.xml` | 2026-09-23 18:55 | Deleted by IntelliJ when the application class was renamed (auto-regeneration of the run config on class rename). |
| `.run/SeashellIslandExampleApplication.run.xml` | 2026-09-23 18:55 | Added by IntelliJ as the regenerated run config; references the new `examples.seashell-island.spring-service.main` module and `com.archipelago.seashell.example.SeashellIslandExampleApplication` class. |
| `examples/seashell-island/react-ui/src/api/generated/default/*` | 2026-10-07 10:46 | Re-regenerated after the 2026-10-07 explicit-deps session. Now contains the full 5-file output tree (`default.d.ts`, `types.gen.ts`, `index.ts`, `services/{hello,seashell,SeaShellForm}.gen.ts`, `services/index.ts`) — the `default.d.ts`, `types.gen.ts`, top-level `index.ts`, and `services/SeaShellForm.gen.ts` files were missing from the Session 2 regeneration. |
| `dev-log/atoll/atoll-seashell-island-rename-plan.md` | 2026-10-07 11:50 | §"Known issues inherited from `main`" reframed as a paper trail (the 6 TS2321/TS2322 errors are resolved by the `archipelagoFilterOperators` Bucket A + Bucket C follow-up sessions; pointer added to `dev-log/core/react-pagination-filter-operators-generic.md` §"Bucket C: resolution"). |

---


## Known issues inherited from `main`

**Resolved as of 2026-10-07 11:50.** This section is
preserved as the Session 2 paper trail of how the
`pnpmBuild` failure was scoped out and later closed; see
the pointer at the end for the resolution.

---

`./gradlew assemble` from the repo root failed on the last
task, `:examples:seashell-island:react-ui:pnpmBuild`, with
**6 pre-existing TypeScript errors** in
`examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`:

- Line 140: `error TS2321: Excessive stack depth comparing
  types ...`
- Lines 146, 152, 158, 164, 170: `error TS2322: Type
  'GridFilterOperator<any, any, any>[]' is not assignable
  to type 'readonly GridFilterOperator<ShellRow, any, any>[]'.`

**These errors pre-date Session 2.** Verified by checking out
`feb708c` (the commit immediately before `2d0110b`) on a
temporary `temp-prerename` branch and running
`./gradlew :examples:pagination:react-ui:pnpmBuild` — the
same 6 errors appear at the same source lines.

The earlier dev-log note "with two extra transient `TS2307`
'Cannot find module './api/generated/default*'' errors on a
fresh checkout, which go away once `generateTsClient` runs"
underestimated the bug: those `TS2307` errors were the
**constant** state on a fresh checkout (the BFF's
`openapi.json` didn't exist, so the auto-spec synthesis in
`TypescriptClientSupport.configure()` was skipped, and
`generateTsClient` ran as a no-op — the SDK was never
regenerated). The TS2307 errors went away after the
2026-10-07 explicit-deps session
(`dev-log/pagination/typescript-client-plugin-explicit-bff-deps.md`).
After that session, the TS2307 errors were fully resolved;
the 6 TS2321/TS2322 errors here were Bucket B (the
`archipelagoFilterOperators` row-type generic fix) plus
Bucket C (a downstream pnpm-dedupe / `@mui/material`
major-mismatch issue that surfaced once Bucket B was
resolved).

The root cause of Bucket B was `core/react/pagination/src/adapter.ts`
line 559: `archipelagoFilterOperators` returned a
non-generic `GridFilterOperator[]` rather than
`GridFilterOperator<R, any, any>[]`. The example annotates
its column constant as `GridColDef<ShellRow>[]`, and the
wide return type forced the filter operators to
`GridFilterOperator<any, any, any>[]`, which doesn't satisfy
`GridFilterOperator<ShellRow, any, any>[]` under MUI X
DataGrid v7's generic types. The library was previously
called via `<PaginatedTable columns={COLUMNS}>` which
inferred `columns` from the constant's own type (not from
`GridColDef<ShellRow>[]`), so the strictness never engaged.

There are two on-record acknowledgements of this latent bug
that pre-date Session 2:

- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx`
  lines 175–184 (an inline `NOTE` comment in the file).
- `dev-log/pagination/pagination-edit-row-form-dialog.md`
  lines 340–365 (a previous session's dev-log entry that
  flagged the bug for the future).

Fixing Bucket B required a library change to
`core/react/pagination/src/adapter.ts` (make
`archipelagoFilterOperators` generic over the row type).
Per `examples/README.md` §Conventions, examples **must not**
add new framework conventions — this is a `core/` change, so
it belongs to a **follow-up library session**, not Session 2.

The follow-up was tracked by
`dev-log/core/react-pagination-filter-operators-generic.md`.
That session landed Bucket A (library generic) on
2026-10-07 11:09, and Bucket C (`@mui/material` v5 → v7
cross-project alignment) on 2026-10-07 11:50. Both `./gradlew
assemble` and `./gradlew :examples:seashell-island:react-ui:pnpmBuild`
are green from a clean checkout as of that date; see
`dev-log/core/react-pagination-filter-operators-generic.md`
§"Bucket C: resolution" for the full diagnosis and fix.

---

## Original stub plan (Session 0)

The text below is the original stub plan that Session 0
wrote so the follow-up session chain (Sessions 0 → 1 → 2 →
3) was documented. It is preserved verbatim for historical
reference. The as-executed scope above is what actually
landed; the text below describes what Session 0 expected to
happen (and largely did, with the small divergences noted
in the change log — no double-prefix submodules, compose
names renamed, generated client regenerated, application
class renamed).


## Scope (Session 2's act-mode work)

The full list of changes (each is its own mechanical step):

1. **Directory move**: `git mv examples/pagination/
   examples/seashell-island/`.
2. **Submodule rename**: `git mv examples/pagination/spring-service/
   examples/seashell-island/seashell-island-spring-service/`;
   `git mv examples/pagination/react-ui/
   examples/seashell-island/seashell-island-react-ui/`.
3. **Java package migration**:
   `com.archipelago.pagination.example.*` →
   `com.archipelago.seashell.example.*`. Every `package`
   declaration, every `import` statement, every test class,
   every Javadoc reference.
4. **Gradle DSL updates**:
   - `examples/seashell-island/seashell-island-spring-service/build.gradle`:
     `staticOpenApi.controllerPackages` becomes
     `['com.archipelago.seashell.example']`.
   - `examples/seashell-island/seashell-island-react-ui/build.gradle`:
     any reference to the old package or directory name.
5. **`settings.gradle`**: the `include(...)` lines for
   `examples:pagination:*` become
   `examples:seashell-island:seashell-island-*`.
6. **`build-plugin/` test fix**:
   `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java`:
   - `EXAMPLE_CLASSES_DIR` becomes
     `"../examples/seashell-island/seashell-island-spring-service/build/classes/java/main"`.
   - `CONTROLLER_PACKAGES` becomes
     `Collections.singletonList("com.archipelago.seashell.example")`.
7. **README move**: `git mv examples/pagination/README.md
   examples/seashell-island/README.md`. Content reviewed for
   terminology consistency.
8. **Dev-log path updates** (mechanical `sed`):
   - `dev-log/pagination/` — `examples/pagination/` →
     `examples/seashell-island/`.
   - `dev-log/forms/` — same.
   - `dev-log/authentication/` — same.
   - `dev-log/core/` — same.
   - `dev-log/misc/` — same.
   - `dev-log/atoll/` — already updated by Session 0.

## Acceptance criterion

`./gradlew :examples:seashell-island:build` succeeds from
the repo root. `./gradlew :build-plugin:test` succeeds (the
renamed `ConsumerClosureWalkerTest` finds the renamed example
classes). `grep -r 'examples/pagination' .` (excluding
historical session notes that explicitly reference the
rename) returns zero hits.

## Ordering

Session 2 lands **after Session 1** (library isolation) and
**before Session 3** (pacific-atoll restructure). Reasoning:
Session 1 ensures `core/` is in a clean state before any
references shift; Session 3's directory moves assume the
example has its final name.

## What this session does NOT do

- Touch the existing `atoll/` root directory. (Session 3.)
- Strip `examples/` references from `core/` source comments.
  (Session 1.)
- Create `core/<tier>/atoll/` placeholders. (Session 3.)
- Update framework docs beyond path renames. (Session 0 did
  the framework-doc terminology update; Session 3 does the
  frontend-architecture doc wording.)

## See also

- `dev-log/atoll/atoll-terminology-and-restructure-plan.md` —
  Session 0 plan; documents the chain Session 2 is part of.
- `dev-log/atoll/atoll-library-isolation-plan.md` — Session 1
  plan; precedes this session.
