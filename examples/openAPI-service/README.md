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
**and** re-copy it into the build-plugin. The convenient
one-shot task:

```bash
./gradlew :examples:openAPI-service:copyBundledJarToBuildPlugin
./gradlew :build-plugin:jar
```

…collapses the older three-step procedure (run `bootJar`, copy
the jar, rebuild the build-plugin) into a single command. The
task is `group = 'build'` and is **not** wired into `assemble`
or `build` — running it on every CI build would churn the
build-plugin's source tree (re-copying an up-to-date jar) and
break incremental compilation, so it's an explicit developer
action invoked only when the bundled fat jar needs to change.
After the copy, the build-plugin must be rebuilt
(`./gradlew :build-plugin:jar`) so the build-plugin's jar
artifact contains the new bundled base; downstream consumers
that resolve the build-plugin via `compileOnly`/published-artifact
classpaths don't see the new bundled jar until that step runs.

The older manual three-step procedure still works if you need
fine-grained control (e.g. the new task's `ant.copy` semantics
aren't what you want):

```bash
./gradlew :examples:openAPI-service:bootJar
cp examples/openAPI-service/build/libs/openAPI-service-0.0.1-main-SNAPSHOT.jar \
   build-plugin/src/main/resources/
./gradlew :build-plugin:jar
```

Skipping the re-copy step means the next `./gradlew
:examples:seashell-island:spring-service:generateOpenApi` will run the
stale jar (the consumer sees the old spec).

## Auto-config exclusion (Session 22 + 23)

This example's `src/main/resources/application.properties` is
**load-bearing for the bundled fat jar's child JVM**: it sets
`spring.autoconfigure.exclude` to disable
`JpaRepositoriesAutoConfiguration` and
`HibernateJpaAutoConfiguration`. Without this exclusion, Spring
Boot's `AutoConfigurationImportSelector` would try to load
`JpaRepositoriesAutoConfiguration` (which is in
`spring-boot-autoconfigure-3.4.5.jar`, on the bundled classpath)
and its `@Import(JpaRepositoriesRegistrar.class)` would return
`JpaRepositoriesRegistrar` — a class whose supertype
(`AnnotationRepositoryConfigurationSource`, in Spring Data
Commons) is NOT on the bundled classpath, producing a
`NoClassDefFoundError: org/springframework/data/repository/config/AnnotationRepositoryConfigurationSource`
inside `ConfigurationClassParser.processImports` before any
`@ConditionalOnClass` on the outer auto-config could short-
circuit. See
`dev-log/openapi-static-gen/openapi-static-gen-session-22-pickup.md`
for the original diagnosis.

Session 23 investigated whether the synthetic-stub generator
(in `build-plugin/.../SpringOpenApiBaseTask.groovy`) could
replace this exclusion. The answer: **no, the two fixes
address different leaves of the same problem surface.** The
Session 23 synthetic generator now drops the controller's
constructor signature (not just its fields), so a
constructor-injected dependency like
`ShellFormController(ShellFormService)` no longer triggers
Spring's `AutowiredAnnotationBeanPostProcessor` to autowire
the missing bean. But the JPA autoconfig leaf
(`JpaRepositoriesAutoConfiguration` on the bundled fat jar
loading `JpaRepositoriesRegistrar` via `@Import`) is
independent of the synthetic — the bundled fat jar's classpath
contains `spring-boot-autoconfigure-3.4.5.jar` regardless of
what the synthetic looks like, and Spring Boot processes the
auto-config imports unconditionally. The
`application.properties` exclusion remains the correct fix for
this leaf; the synthetic-stub generator is the correct fix for
the constructor-injection leaf. Both are needed; neither
replaces the other.

`StubbingOpenApiApplication.main(...)` runs an
`assertJpaAutoConfigExcluded()` regression guard at startup
that opens the bundled jar's
`BOOT-INF/classes/application.properties` from the runtime
classpath and verifies the JPA FQCN is in the exclude list. If
the resource is missing or the exclude is incomplete, the
guard logs a clear error pointing to the rebuild procedure and
exits with code 2. This catches the failure mode where
someone deletes the `application.properties` and rebuilds the
bundled jar without realising the exclusion is gone.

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
