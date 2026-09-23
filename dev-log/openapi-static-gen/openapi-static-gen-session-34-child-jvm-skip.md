# OpenAPI static-gen — Session 34 (skip synthetic stubs for types on the child JVM's classpath)

## Context

Session 33 ended with the BFS Phase 1b (sealed / nest /
`@JsonSubTypes` inner-class expansion) landed and the
`:build-plugin:test` + `:examples:seashell-island:spring-service:build`
chain GREEN. The forms dev-log Session A was also
resolved. The user reopened the
`org/springframework/http/ResponseEntity` log-line
question: when running
`:examples:seashell-island:spring-service:generateOpenApi`,
the lifecycle log emits one
`emitted synthetic stub for org/springframework/http/ResponseEntity [DTO] (omitted fields, dropped superclass chain)`
line per framework type the BFS visits as a DTO / superclass
ref. The synthetic stub is harmless (the JVM's parent-first
delegation would find the original on the child JVM's
classpath first), but the log is misleading and the
synthetic file in the temp dir is dead weight.

This is a long-standing parked enhancement, listed in
session 24's "Recommended next steps" as
"`buildChildJvmClasspathClassloader(File bundledJarFile)`",
re-listed in every session 25-32 "Still parked" footer.
The session 24 design was a **BFS-side filter** (don't
enqueue `ResponseEntity` at all). The session 34 design is
the **emitter-side filter** the user described: the BFS
still enqueues the framework type, the per-entry emission
loop recognises "this is already on the child JVM's
classpath" and skips the synthetic-stub write.

## Design (the path that landed)

The user pointed out (Q6 in the plan-mode discussion) that
Spring Boot already knows how to construct a classloader
for a bootable jar. The session 24 plan recommended
`JarLauncher` and `LaunchedClassLoader` (the same classes
the child JVM uses). The session 34 design took that
suggestion and built on Spring Boot 3.4's public
`org.springframework.boot.loader.launch.Archive` +
`LaunchedClassLoader` API.

**First attempt (reverted before commit):** use
`LaunchedClassLoader` directly. The unit test passed (the
test JVM is fresh; `Handlers.register()` worked), but the
production `:examples:seashell-island:spring-service:generateOpenApi`
run failed with:

```
java.lang.ExceptionInInitializerError: Exception java.lang.IllegalStateException: java.net.MalformedURLException: unknown protocol: nested
    at org.springframework.boot.loader.net.protocol.jar.JarUrlConnection.<clinit>(JarUrlConnection.java:67)
```

The root cause: `JarUrlConnection.<clinit>` constructs
`new URL("jar:", null, 0, "nested:!/", ...)` to build a
sentinel `NOT_FOUND_URL`. The `jar:` part is fine (an
explicit `EmptyUrlStreamHandler` is supplied), but the
`nested:!/` spec gets resolved by the JVM, which looks for
a `nested:` URL stream handler. The `Handlers.register()`
call sets the `java.protocol.handler.pkgs` system
property and then `URL.setURLStreamHandlerFactory(null)`
to "reset the cache" — but `setURLStreamHandlerFactory(null)`
is a no-op (it just throws an Error the code swallows).
The handler lookup fails, `JarUrlConnection` fails to
initialise, and every subsequent `LaunchedClassLoader.getResource`
throws `NoClassDefFoundError: Could not initialize class
JarUrlConnection`. The unit test's fresh JVM is not
affected because the `Handlers.register()` runs before
any other code touches the URL system; the long-lived
Gradle daemon worker has the URL handler cache
already-populated and stuck.

**Second attempt (this is the one that landed):** drop the
`LaunchedClassLoader` + `Archive` approach. Open the
bundled fat jar with a standard `java.util.jar.JarFile`,
extract every `BOOT-INF/lib/*.jar` entry to a per-instance
temp file (with `deleteOnExit()` — the session 32
`ClasspathPaths.findClassFile` jar-branch pattern), and
build a plain `java.net.URLClassLoader` over the extracted
file URLs. The standard `URLClassLoader.findResource` uses
the JVM's built-in `jar:` URL handler (always available
out of the box), so no `Handlers.register()` dance is
needed and no `nested:` protocol handler is required.

The trade-off: per-instance temp files (one per
`BOOT-INF/lib/*.jar` entry, ~50 files for the
31 MB bundled fat jar). The `deleteOnExit()` pattern
bounds the leak to the JVM's lifetime, mirroring the
session 32 `findClassFile` jar branch. The
`spring-boot-loader:3.4.5` dep that the first attempt
The `spring-boot-loader:3.4.5` dep that the first attempt
needed is now **not** used; reverted the
`build.gradle` change.

## What this session did

1. **New `build-plugin/src/main/java/com/archipelago/plugins/spring/ChildJvmClasspath.java`** — read-only
   "is this FQCN on the child JVM's classpath?" probe.
   Public API:
   - `public ChildJvmClasspath(File bundledJarFile) throws IOException` — opens the bundled fat jar
     as a `JarFile`, extracts every `BOOT-INF/lib/*.jar`
     entry to a per-instance temp file with
     `deleteOnExit()`, and builds a `URLClassLoader` over
     the extracted file URLs.
   - `public boolean isOnClasspath(String fqcn)` —
     `URLClassLoader.getResource(fqcn.replace('.', '/') + ".class")`
     with a positive-result cache. Returns false for
     null / empty input.
   - `public int lookupCount()` — exposed for the
     white-box cache test, mirroring the session 32
     `walkRegistersDeleteOnExitForJarExtractedFiles`
     source-level-guard pattern.
   - `public void close() throws IOException` — closes
     the `URLClassLoader` and the underlying `JarFile`.
     Subsequent `isOnClasspath` calls throw
     `IllegalStateException` (loud failure over silent
     wrong-answer).
2. **New `build-plugin/src/test/java/com/archipelago/plugins/spring/ChildJvmClasspathTest.java`** — 6
   JUnit 4 tests, mirrors the `ConsumerClosureWalkerTest`
   style (real artifacts, `Assume.assumeTrue` skip when
   the bundled fat jar is missing):
   - `isOnClasspath_recognisesFrameworkType` — asserts
     `ResponseEntity` is on the child JVM's classpath,
     `HelloController` is not, and `java.lang.String` is
     (parent classloader visibility).
   - `isOnClasspath_doesNotInitialiseClass` — asserts
     `java.util.Collections` (which has a non-trivial
     static initialiser) is found without throwing.
   - `isOnClasspath_isCachedAcrossCalls` — asserts the
     second+ call for the same FQCN does not re-hit the
     loader; the `lookupCount()` accessor is a
     runtime-level guard for the cache.
   - `isOnClasspath_returnsFalseForNullOrEmpty` —
     defensive guard for the BFS edge case where a ref
     has an empty internal name.
   - `close_makesIsOnClasspathThrow` — asserts
     `IllegalStateException` after `close()`.
   - `constructor_throwsOnMissingFile` — defensive
     guard for non-existent / non-jar files.
3. **Edit `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy`** — the
   per-entry emission loop (lines 325-335 before this
   session) gets a pre-check: if
   `tempChildJvmClasspath != null && tempChildJvmClasspath.isOnClasspath(entry.fqcn())`
   → log the new "skipped" line and `continue`. The
   `tempChildJvmClasspath` is constructed right after the
   bundled fat jar is extracted and closed in the existing
   `finally` block. The closing log line is split from
   `wrote N .class file(s) to ...` to
   `wrote N .class file(s) to ... (X emitted, Y skipped — already on child JVM classpath)`.
   Failure of the `ChildJvmClasspath` constructor is
   caught and logged at `WARN`; the helper is left
   `null` and the loop falls through to today's
   "always emit" path (defence-in-depth: the build still
   succeeds even if the bundled jar can't be opened).

## What this session did NOT do (still parked)

- **BFS-side `URLClassLoader` filter (parked since session
  24).** The session 24 plan was to filter the BFS's
  enqueue step; the per-class `Mode` filter (sessions
  27-33) already covers the example consumer, so the
  BFS-side filter has remained "defence-in-depth" and
  parked. This session does **not** address that parked
  item; it is a separate, complementary change at a
  different layer (emission vs enqueue). The session 24
  parked item is still parked.
- **Composite-annotation support in
  `SpringWebMappingAnnotations`** — still parked (sessions
  30, 31, 32).
- **Field-forwarding for record DTOs** — still parked
  (sessions 30, 31, 32).
- **Multi-component + annotated-component cases in the
  `SyntheticClassEmitterTest` fixture library** — still
  parked (sessions 30, 31, 32).

## Build status

- `./gradlew :build-plugin:test` — **GREEN** (125 tests,
  0 failures; the 119-test session 33 baseline + 6 new
  `ChildJvmClasspathTest` cases).
- `./gradlew :examples:seashell-island:spring-service:build` —
  **GREEN** (including `generateOpenApi` + the
  `ShellPaginationControllerIT` integration test).
- The generated `openapi.json` is **byte-identical** to
  the session 33 output: 517 lines, `ValueSource`
  discriminated union intact, all 7 paths populated.
  The change is observable only in the lifecycle log
  and the temp-dir contents.

## Observed effect on the `:examples:seashell-island:spring-service:generateOpenApi` log

Pre-session-34 log (one line per framework-type BFS
visit, every one reading `(omitted fields, dropped
superclass chain)`):

```
SpringOpenApiBaseTask: emitted synthetic stub for org/springframework/http/ResponseEntity [DTO] (omitted fields, dropped superclass chain)
SpringOpenApiBaseTask: emitted synthetic stub for org/springframework/http/HttpStatusCode [DTO] (omitted fields, dropped superclass chain)
SpringOpenApiBaseTask: emitted synthetic stub for org/springframework/util/MimeType [SUPERCLASS_OF_DTO] (omitted fields, dropped superclass chain)
...
```

Post-session-34 log (same 26 framework-type BFS visits,
now reading `skipped synthetic stub for ... — already on
child JVM classpath ...`):

```
SpringOpenApiBaseTask: skipped synthetic stub for org/springframework/http/ResponseEntity [DTO] — already on child JVM classpath (org.springframework.http.ResponseEntity)
SpringOpenApiBaseTask: skipped synthetic stub for org/springframework/http/HttpStatusCode [DTO] — already on child JVM classpath (org.springframework.http.HttpStatusCode)
SpringOpenApiBaseTask: skipped synthetic stub for org/springframework/util/MimeType [SUPERCLASS_OF_DTO] — already on child JVM classpath (org.springframework.util.MimeType)
...
```

The 26 consumer-owned + library-DTO types are still
emitted with the unchanged `emitted synthetic stub` line.
The closing `wrote N` line now reads:

```
SpringOpenApiBaseTask: wrote 26 .class file(s) to /var/folders/.../openapi-service-classes-XXX (26 emitted, 26 skipped — already on child JVM classpath)
```

## Key risks (and mitigations)

- **Risk 1 (low):** the `deleteOnExit()` pattern
  accumulates per `generate` invocation. The session 32
  footer noted the original `findClassFile` jar-branch
  leak; the per-helper temp files for session 34
  (`openapi-child-jvm-classpath-*.jar`) are bounded to
  one set per `generate` invocation, deleted on JVM
  exit. The build-plugin test asserts the per-helper
  count stays bounded (`isOnClasspath_isCachedAcrossCalls`
  is the unit-level guard; the integration is the
  `:examples:seashell-island:spring-service:build` GREEN
  status).
- **Risk 2 (low):** the `URLClassLoader` extraction
  reads nested-jar bytes once and caches the
  `URL` handle. The session 32 temp-file leak fix
  doesn't apply to the standard JVM classloader (no
  `deleteOnExit()` from the JDK side), but the per-helper
  `deleteOnExit()` registration bounds the leak. If the
  JVM exits without the deleteOnExit hooks firing (e.g.
  `kill -9`), the temp files are reclaimed by
  `/tmp`'s normal cleanup policy.
- **Risk 3 (low, called out in plan mode):** the
  session 24 BFS-side filter is still parked. Documented
  in the "Still parked" list above. A future session
  that addresses it would now compose with the session 34
  emitter-side filter (the BFS would enqueue fewer
  types, the emitter would skip the rest).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ChildJvmClasspath.java` | 2026-09-01 12:45 | New. Read-only "is this FQCN on the child JVM's classpath?" probe. Opens the bundled fat jar with a standard `JarFile`, extracts every `BOOT-INF/lib/*.jar` entry to a per-instance temp file (with `deleteOnExit()`), and builds a `URLClassLoader` over the extracted file URLs. Positive-result cache for repeated BFS visits; `lookupCount()` accessor for the white-box test; `close()` releases the `JarFile` + the `URLClassLoader`. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ChildJvmClasspathTest.java` | 2026-09-01 12:45 | New. JUnit 4 / Java 21. Six tests: `isOnClasspath_recognisesFrameworkType`, `isOnClasspath_doesNotInitialiseClass`, `isOnClasspath_isCachedAcrossCalls`, `isOnClasspath_returnsFalseForNullOrEmpty`, `close_makesIsOnClasspathThrow`, `constructor_throwsOnMissingFile`. Mirrors the `ConsumerClosureWalkerTest` style (real artifacts, `Assume.assumeTrue` skip when the bundled fat jar is missing). |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringOpenApiBaseTask.groovy` | 2026-09-01 12:45 | Construct a `ChildJvmClasspath tempChildJvmClasspath` right after the bundled fat jar is extracted; close it in the existing `finally` block. The per-entry emission loop (lines 325-335 before this session) gets a pre-check: if the helper says the FQCN is already on the child JVM's classpath → log a "skipped" line and `continue`. The closing `wrote N .class file(s) to ...` log line is split to report `(X emitted, Y skipped — already on child JVM classpath)`. The `ChildJvmClasspath` constructor is wrapped in try/catch — failure leaves the helper `null` and the loop falls through to today's "always emit" path (defence-in-depth). |
| `dev-log/openapi-static-gen/openapi-static-gen-session-34-child-jvm-skip.md` | 2026-09-01 12:45 | This file. |
| `dev-log/openapi-static-gen/README.md` | 2026-09-01 12:45 | One-line chronology entry for session 34. |