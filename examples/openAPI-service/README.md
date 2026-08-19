# examples/openAPI-service

Bundled base for the framework's **static OpenAPI spec generator**
(`archipelago.spring-service-openapi` Gradle task). A minimal Spring
Boot 3.4 + springdoc-openapi application that:

1. Provides a `@SpringBootApplication` with a tiny `@RestController`
   (`HelloController`) so the child JVM the Gradle task forks has a
   real Spring web context to refresh (no JPA, no Flyway, no Hikari,
   no external services — see
   `dev-log/openapi-hello-base-approach.md` Session 11-14 for the
   design rationale).
2. After the context refresh, walks Springdoc's `OpenAPIService`
   bean, calls `service.build(Locale.getDefault())`, and serialises
   the resulting `OpenAPI` model to `openapi.json` and
   `openapi.yaml` in a caller-supplied output directory.

The entry point is `StubbingOpenApiApplication.main(...)`. It can
be run from the IDE for local debugging (no Gradle wrapper, no
forked JVM, no classpath surgery); the build-plugin's Gradle task
does the same work in a forked child JVM.

## How the build-plugin uses it

`build-plugin/.../SpringOpenApiPlugin.groovy` registers the
`generateOpenApi` task, which:

1. Forks a child JVM with the **bundled fat jar** of this example
   on its classpath. The fat jar lives at
   `build-plugin/src/main/resources/openAPI-service-0.0.1-main-SNAPSHOT.jar`
   — copied here from `examples/openAPI-service/build/libs/`
   after each `bootJar` build.
2. Passes the consumer's `@RestController` FQCNs (discovered via
   the Gradle task's ASM-based classpath scan) and the consumer's
   own classpath as command-line args.
3. Captures `openapi.json` and `openapi.yaml` written into the
   consumer's `build/openapi/` dir.

The consumer-classpath variant (`SpringOpenApiMain`, the
bean-factory decorator, the `--controllers` CLI plumbing) was
deleted in Session 19 of
`dev-log/openapi-static-gen-session-17-pickup.md`. The bundled
base is the **sole** static-spec path.

## Rebuilding the bundled fat jar

After editing anything in this example's `src/`, rebuild the jar
**and** re-copy it into the build-plugin:

```bash
./gradlew :examples:openAPI-service:bootJar
cp examples/openAPI-service/build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar \
   build-plugin/src/main/resources/
./gradlew :build-plugin:jar
```

Skipping the re-copy step means the next `./gradlew
:examples:pagination:spring-service:generateOpenApi` will run the
stale jar (the consumer sees the old spec).

## Writing the JSON spec

`StubbingOpenApiApplication` writes the JSON output with Jackson
`ObjectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL)`.
This matches the YAML writer's null-skipping behaviour (see
`io.swagger.v3.core.util.Yaml`). Without it the JSON spec emits
every optional field on the swagger-core model as `"foo": null`,
producing thousands of null entries that don't appear in the YAML
form. The rule is **always on**; there is no scenario where
emitting nulls is the desired behaviour for a spec writer. See
`dev-log/openapi-json-null-stripping.md` for the rationale.
