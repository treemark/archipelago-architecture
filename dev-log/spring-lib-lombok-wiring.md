# Spring lib Lombok wiring

## Summary

The `core/spring/build.gradle` build was failing on line 16 (`annotationProcessor "org.projectlombok:lombok:${lombokVersion}"`) with "Configuration with name 'annotationProcessor' not found". The root cause was a triple-nested `allprojects { dependencies { dependencies { ... } } }` block: `allprojects` evaluates on the root project, but the root `build.gradle` does not apply `java-library`, so the `annotationProcessor` / `testAnnotationProcessor` configurations only existed on the child subprojects — not where the inner `dependencies { }` was being applied.

Fixed at the layer it actually belongs to. The first attempt moved Lombok into `SpringLibPlugin` and replaced `allprojects` with `subprojects`, but the build then failed with "Could not find method api()" — same family of bug: `subprojects { dependencies { ... } }` also targets the aggregator (`core:spring`) which doesn't have `java-library` applied either, and `subprojects { }` only configures children, it doesn't apply plugins to them. So the right shape is for the plugin to wire the shared deps directly on every `archipelago.spring-lib` consumer (where `java-library` has already been applied by the plugin itself), and for `core/spring/build.gradle` to be a bare aggregator with no `dependencies` block.

The two Gradle-plugin-shaped deps that were in the original file (`spring-boot-gradle-plugin`, `dependency-management-plugin`) were dropped: they were never being applied as plugins (declared in `dependencies { }` instead of `plugins { }`) and putting them on the `api` configuration of every Spring library would have forced them onto the classpath of every consumer. If `core:spring` ever needs to be a Spring Boot service, apply `archipelago.spring-service` (which already wires the two Gradle plugins) — do not re-add them to `dependencies { }`.

## Recommended next steps

- None outstanding for this fix.
- If a future Spring tier submodule needs deps that *aren't* shared with the rest of the island, declare them in that submodule's own `build.gradle` rather than in `core/spring/build.gradle`.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringLibPlugin.groovy` | 2026-08-05 12:45 | Added `configureDependencies(project)` that wires Lombok (compileOnly / annotationProcessor + test equivalents, with `lombok.version` Gradle property and `1.18.34` fallback) AND the shared `api`-scope deps (commons-lang3, snakeyaml, jackson-dataformat-xml, symplegit) and `testImplementation` junit. Lombok + shared deps now apply to every `archipelago.spring-lib` consumer where `java-library` is in scope. |
| `core/spring/build.gradle` | 2026-08-05 12:45 | Replaced the broken `allprojects { dependencies { dependencies { ... } } }` block with a bare comment-only aggregator file. The Lombok + shared deps are wired by the plugin, so nothing needs to live here. |
| `dev-log/spring-lib-lombok-wiring.md` | 2026-08-05 12:45 | Created this dev-log entry per AGENTS.md §5. |
