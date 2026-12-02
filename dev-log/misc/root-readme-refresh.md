# root-readme-refresh

Rewrite the repository-root `README.md` so it summarizes the
framework's purpose and links into the `documentation/` tree for
detail.

## Summary

The root README had drifted badly from the repository's actual shape.
It described the project as "A multi-module Gradle project using Groovy
and Spring Boot" and presented `core/` as a "Core Module — Spring Boot
application supporting both Kotlin and Java". That is stale: `core/` is
a **library-only island**. Its only Java sources are
`core/spring/src/main/java/com/archipelago/core/spring/` —
`Versioned.java` and `SpringLib.java`, the shared base contracts. The
"Modules" section also omitted five `core/` submodules that exist today
(`core/react/atoll`, `core/react/routing`, `core/react/authentication`,
`core/spring/atoll`, `core/spring/authentication`).

Three concrete defects were fixed:

- **A dead build command.** The README told readers to run
  `./gradlew :core:bootRun`. No such task exists — `core/` has no
  Spring Boot application. Verified: `bootRun` appears only in the
  `archipelago.spring-service` plugin, which is applied by consumer
  services such as `examples/seashell-island/spring-service/`.
- **A stray tool artifact.** The file ended with
  `<!-- Test line added by Perplexity AI assistant -->`.
- **No link to the documentation tree.** The `documentation/` folder is
  the actual source of truth (it holds the framework values, the
  glossary, the frontend architecture decision, and the
  Bearer-across-iframe protocol), and the README linked to none of it.

### What the new README contains

1. **Purpose statement** — a framework, not an application; consumed as
   libraries and Gradle plugins by downstream repositories. This follows
   `fundamentals.md` §"Framework, Not an Application", which requires
   that this repository's islands stay minimal reference examples.
2. **Core concepts** — island, atoll, horizontal concern, vertical
   feature, each linking to `fundamentals.md` §Glossary.
3. **How it fits together** — the iframe-mount + BFF-manifest coupling,
   the version-independence consequence, generated contracts, and the
   Bearer-forwarding protocol, with links to
   `archipelago-frontend-architecture.md` and
   `auth-bearer-across-iframe.md`.
4. **Repository layout** — the corrected tree.
5. **What the framework provides** — a table of the `core/` libraries
   and the `build-plugin/` plugin IDs.
6. **Framework values** — the eleven contest-style opinions plus the
   vertical/horizontal distinction, each summarized in one line, with a
   single link to the full statements.
7. **Documentation index** — the table the request asked for: one row
   per document under `documentation/`, plus `examples/README.md` and
   `build-plugin/README.md`.
8. **Getting started** — only commands verified to exist.
9. **Toolchain** and **Contributing** sections.

### Decisions, this session

- **Left `documentation/` untouched.** `documentation/README.md`'s tree
  lists a `documentation/modules/build-plugin/` directory that does not
  exist; the real content is `build-plugin/README.md` at the repo
  root. That is a real staleness, but fixing it is a separate edit to
  the documentation tree, not part of a root-README refresh. Flagged
  below as an open item rather than silently changing another
  directory's docs.
- **Did not link module directories that have no README.** `core/spring/logger/`,
  `core/spring/monitor/`, `core/spring/web/`, `core/spring/mockdata/`,
  and `core/pulumi/` have no `README.md`. Those rows name the module in
  plain code font instead of carrying a dead link. The alternative —
  authoring five new module READMEs — is real work and belongs in its
  own session.
- **Dropped the `com.archipelago.sample` tutorial.** It documented a
  demo plugin end-to-end, which read as though the sample plugin were a
  framework feature. The plugin IDs are now listed in the
  `build-plugin/` table instead, with a pointer to
  `build-plugin/README.md` for the full reference.
- **Described `logger/` and `monitor/` as reserved.** Both contain only
  a `build.gradle` with an empty `dependencies` block and a
  "Shared Spring logic dependencies" comment — no source files. The
  old README described them as "Structured logging conventions" and
  "Health, metrics, observability", which overstated what exists.
  `web/` is described by its actual content (a single
  `OpenApiConfiguration` class), not as "filters, exception handlers".

### Verification

Every relative link and anchor in the new README was checked
programmatically: all 33 links resolve to files that exist on disk, and
the two fragment anchors (`#glossary`, `#framework-values`) match
headings in `fundamentals.md`. Plugin IDs were checked against the
`gradlePlugin { plugins { … } }` block in `build-plugin/build.gradle`;
toolchain versions against `gradle.properties`, the Gradle wrapper
properties, and the consumer `package.json` files.

## Recommended next steps

- **`documentation/README.md` tree is stale.** It lists
  `documentation/modules/build-plugin/`, which does not exist, and
  omits `documentation/architecture/archipelago-frontend-architecture.md`
  and `documentation/architecture/auth-bearer-across-iframe.md`. Worth
  a short follow-up edit.
- **Five `core/` modules lack READMEs** — `core/spring/logger/`,
  `core/spring/monitor/`, `core/spring/web/`, `core/spring/mockdata/`,
  `core/pulumi/`. The root README names them but cannot link them.
  Authoring them would let the root README link every module uniformly.
- **`core/react/lib/` is an empty directory.** It appears in the old
  README's tree and has no `build.gradle`, no `package.json`, and no
  sources. It may be a leftover from the retired Module Federation
  approach — worth confirming and removing.
- **`documentation/development/setup.md` still describes the old
  shape.** It documents `core/src/main/kotlin/` and `core/src/main/java/`
  and "Java 17+", but `core/` now has neither source directory and the
  service plugin compiles for Java 21.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `README.md` | 2026-11-28 12:21 | Rewritten: framework purpose, core concepts, corrected repository layout, `core/` library and `build-plugin/` plugin inventories, framework values, documentation index, verified getting-started commands, toolchain, contributing. |
| `dev-log/misc/root-readme-refresh.md` | 2026-11-28 12:21 | New dev-log entry for this session. |
| `dev-log/misc/README.md` | 2026-11-28 12:21 | Added chronology entry for `root-readme-refresh.md`. |

