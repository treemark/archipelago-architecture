# Library isolation (consumer-isolation cleanup) — Session 1 plan

## Status

**Stub.** This file was created by Session 0
(`atoll-terminology-and-restructure-plan.md`) so the
follow-up session chain is documented. The full plan lands in
Session 1's act-mode execution.

## Summary

Session 1 strips every reference to `examples/` from
`core/` source — code comments, Javadoc/TSDoc, test fixtures,
READMEs — and replaces each with a self-sufficient,
concept-only description. No directory moves. No Java
package renames. No `git rm`. The work is purely textual:
find the references, rewrite them, verify the grep returns
nothing.

## Why this session exists

The consumer-isolation principle (documented in
`documentation/architecture/fundamentals.md` §"Functional
Organization" by Session 0) states that a library under `core/`
must not reference any concrete instantiation in `examples/`
from its shipped artifacts. A consumer of `core/spring/form`
pulling the library into their own archipelago-based
monorepo doesn't have `examples/seashell-island/` on their
classpath. References from `core/` to that directory are
broken cross-references from the consumer's perspective.

This session is the cleanup that implements the principle.

## Scope (Session 1's act-mode work)

The full list of files Session 1 needs to touch, identified
by `grep -r 'examples/' core/` at the start of the session:

- `core/react/pagination/README.md`
- `core/react/pagination/src/adapter.ts`
- `core/react/form/README.md`
- `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormErrorResponse.java`
- `core/spring/form/src/main/java/com/archipelago/core/form/web/FormExceptionHandler.java`
- `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java`
- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/mapper/JpaPaginationMapper.java`

Plus any others surfaced by the grep. Each reference is
replaced with a description that names the *concept* (e.g.
"the seashell form consumer," "a binomial-nomenclature
renderer," "a paginated REST consumer") without naming a
specific file path.

## Acceptance criterion

`grep -r 'examples/' core/` returns zero hits. A downstream
consumer can read `core/` source without seeing any reference
to a specific consumer's filesystem layout.

## Ordering

Session 1 lands **first** in the Session 0 → 1 → 2 → 3
chain. Rationale: with `core/` cleaned, Sessions 2 and 3 can
move directories and rename packages without the
intermediate state of "core/ source has stale references to a
directory that no longer exists."

## What this session does NOT do

- `git mv` any directory.
- Touch `examples/` source.
- Touch `build-plugin/` tests.
- Update Java package declarations. (Session 2's job.)
- Update Maven coordinates. (Session 2's job.)

## See also

- `dev-log/atoll/atoll-terminology-and-restructure-plan.md` —
  Session 0 plan; documents the chain Session 1 is part of.
- `documentation/architecture/fundamentals.md` §"Functional
  Organization" → "Consumer-isolation principle" — the
  load-bearing rule this session implements.
