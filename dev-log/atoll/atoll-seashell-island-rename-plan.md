# Seashell-island rename (concrete example rename) — Session 2 plan

## Status

**Stub.** This file was created by Session 0
(`atoll-terminology-and-restructure-plan.md`) so the
follow-up session chain is documented. The full plan lands in
Session 2's act-mode execution.

## Summary

Session 2 renames `examples/pagination/` to
`examples/seashell-island/`. The rename touches directories,
Java package declarations, Maven coordinates, the
`build-plugin/` test path, and the dev-log folders that
reference the example by its old name.

## Why this session exists

The example's unifying concept is the seashells-and-beaches
domain (`SeaShell`, `Beach`, the seashell form, the seashell
pagination panel). The directory's feature-y name "pagination"
described one of the things it demonstrates; "seashell-island"
describes the domain. The rename was agreed in Session 0's
terminology pass.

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
