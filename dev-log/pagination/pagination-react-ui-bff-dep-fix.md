# Fix `examples:seashell-island:react-ui:generateTsClient` BFF `dependsOn`

## Summary

User ran `./gradlew clean assemble` and got:

> Property \'$1\' specifies file \'.../examples/seashell-island/spring-service/build/openapi/openapi.json\' which doesn\'t exist.

The `archipelago.react-typescript-client` plugin (in
`build-plugin/.../typescript/TypescriptClientPlugin.groovy`) registered
`generateTsClient` with `inputs.file(specEntry.specFile)` but never
declared a `dependsOn` on the BFF\'s `generateOpenApi` task. Gradle was
free to schedule `generateTsClient` before the BFF produced the spec
(under `--rerun-tasks`) or to fail the up-to-date check when the file
was missing (under a true `clean`). The BFF-side analogue
(`bootJar.dependsOn \'generateOpenApi\'` in
`build-plugin/.../spring/SpringOpenApiPlugin.groovy:58`) is wired, but
nothing analogous existed on the consumer side.

Fix: inside the `afterEvaluate { taskProvider.configure { ... } }`
block in `TypescriptClientPlugin`, add a per-spec `dependsOn` on the
BFF\'s `generateOpenApi` task. Only auto-wired when the spec is the
convention-derived `\'default\'` entry (i.e.
`ApiClientSupport.deriveBffSpecFile(project) == specEntry.specFile`),
so explicitly-supplied `specs { spec(\'...\') }` entries stay free for
the consumer to order. Tolerant of a BFF that did not apply
`archipelago.spring-service-openapi` (no `generateOpenApi` task) —
logs at `info` and skips; the input file is then the consumer\'s
responsibility.

Validated by:
- `./gradlew :build-plugin:compileGroovy` (plugin compiles)
- `./gradlew :build-plugin:test --tests \'com.archipelago.plugins.react.typescript.*\'`
  (existing `TypescriptClientSupportTest` passes)
- `./gradlew :examples:seashell-island:spring-service:clean :examples:seashell-island:react-ui:generateTsClient --rerun-tasks`
  (forces the exact failure scenario the user hit; now `BUILD
  SUCCESSFUL` — `generateOpenApi` is pulled in as a transitive
  dependency, produces the spec, then `generateTsClient` consumes it).
  Generated `src/api/generated/default/{default.d.ts,sdk.gen.ts,index.ts}`
  are all timestamped the same second as the BFF\'s `openapi.json`
  (13:55:35), confirming freshness.
- `./gradlew clean assemble` from scratch (replicated via root
  `clean` + backgrounded `assemble`) also succeeds end-to-end.

## Recommended next steps

- Consider mirroring the same `dependsOn` wiring in any other
  consumer-side plugin that reads the BFF\'s `build/openapi/openapi.json`
  directly (none today, but worth a quick scan if a new one is added).
- The `examples:seashell-island:assemble` task reports `UP-TO-DATE` on
  a no-op rebuild even when child subprojects\' `assemble`s have work
  to do. That\'s a Gradle quirk for aggregator tasks with no actions,
  not a correctness bug — but if it ever becomes confusing in CI,
  swap the aggregator for a real `assemble` that depends on each
  child\'s `assemble` (or just call `./gradlew :examples:seashell-island:*:assemble`).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `build-plugin/src/main/groovy/com/archipelago/plugins/react/typescript/TypescriptClientPlugin.groovy` | 2026-08-22 13:55 | Added `import com.archipelago.plugins.react.ApiClientSupport` and a per-spec `dependsOn bff.tasks.findByName(\'generateOpenApi\')` inside the `afterEvaluate` `taskProvider.configure` block. Convention-derived `\'default\'` spec only; tolerant of BFFs without `generateOpenApi`. |
