# OpenAPI static-generation PoC (no DB / no app fork)

## Summary

This session is a **proof of concept** for generating the OpenAPI spec
without booting the Spring Boot application — a workaround for the
`examples/seashell-island:spring-service:assemble` failure where the
Springdoc Gradle plugin's `forkedSpringBootRun` task tries to connect
to a Postgres that isn't running.

### Headline result: PoC reached a Spring MVC conversion-service blocker; stopped per user instruction

The PoC is not yet green. The child JVM does fork successfully and
the Spring context does boot, but Springdoc 2.x's
`WebConversionServiceProvider.afterPropertiesSet()` requires a
`mvcConversionService` bean (Spring MVC's `FormattingConversionService`),
which is registered by `WebMvcAutoConfiguration` — not by anything
we can wire up in a minimal `AnnotationConfigWebApplicationContext`.
This is the fundamental design boundary: **Springdoc 2.x's
`OpenAPIService.build()` path requires Spring MVC's web
infrastructure to be live**, even when no actual web server is
running. The PoC's premise of "no app fork, no DB, no web" is
partially achievable (no app fork, no DB, no servlet container) but
NOT fully achievable (we need Spring MVC's conversion service,
request mapping handler, etc., to be present in the context).

Per the user's instruction in the kickoff ("if it fails, stop and
report, we'll discuss next steps from there"), I'm stopping here and
reporting. See "Recommended next steps" for the open questions.

### What landed in this session

1. **Three new files in `build-plugin/`:**
   - `src/main/java/com/archipelago/plugins/spring/StaticOpenApiGenMain.java` —
     the child-JVM entry point. ~120 LOC. Uses an
     `AnnotationConfigWebApplicationContext` with only
     `SpringDocConfiguration` + `SpringDocConfigProperties` registered,
     calls `OpenAPIService.build(Locale.getDefault())`, Jackson-serializes
     the resulting `OpenAPI` to JSON and YAML.
   - `src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenTask.groovy` —
     the Gradle task that forks the child JVM via `javaexec { ... }`.
     Passes the consumer's `runtimeClasspath` plus the build-plugin's
     own jar (so `StaticOpenApiGenMain` is loadable) as the system
     classpath.
   - `src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenPlugin.groovy` —
     a new plugin wrapper, registered as
     `archipelago.spring-service-openapi-poc`. Wires the task with
     default base packages and the consumer's `runtimeClasspath`.

2. **`build-plugin/build.gradle` changes:**
   - Added `compileOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'`
     (matches the consumer's `springdoc-openapi-starter-webmvc-ui`
     version). Provides `OpenAPIService` and `SpringDocConfiguration`
     on the build-plugin's compile classpath.
   - Added `compileOnly 'org.springframework:spring-web:6.2.5'` for
     `AnnotationConfigWebApplicationContext`.
   - Registered the new PoC plugin in the `gradlePlugin { plugins { } }`
     block.

3. **`build-plugin/.../SpringServicePlugin.groovy` change:**
   - Commented out the `configureOpenApiGeneration(project)` call in
     `apply()` (one line, marked with a `// PoC:` comment). This turns
     off the old `org.springdoc.openapi-gradle-plugin` behaviour
     (which depends on forking the app and trying to connect to
     Postgres) so we can test the new PoC without the old behaviour
     interfering.

4. **`examples/seashell-island/spring-service/build.gradle` changes:**
   - Added the new plugin line: `id "archipelago.spring-service-openapi-poc"`.
   - Added `runtimeOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'`
     (the `springdoc-openapi-starter-webmvc-ui` dep pulls in
     `springdoc-openapi-common` but NOT `springdoc-openapi-starter-common`;
     the PoC needs the latter at runtime in the child JVM).
   - Added `spring-boot-starter-web` and `springdoc-openapi-starter-webmvc-ui`
     as `implementation` deps. **These are not PoC-related:**
     the `archipelago.spring-service` plugin's `configureDependencies`
     body that should add them is fully commented out (see
     `SpringServicePlugin.groovy` lines 105-126 — the active code
     delegates to `SpringLibPlugin.configureDependencies` which only
     adds `spring-boot-starter`, no web). The example was missing
     the web starter entirely. This is a pre-existing latent bug
     in the plugin.

### Key research findings

- **`org.springdoc.openapi-gradle-plugin` (1.9.0) has no static mode.**
  Read the source: `OpenApiGeneratorTask` only does
  `URL.openConnection().inputStream.readBytes()` against
  `apiDocsUrl`. There's no compile-time annotation processor or
  classpath-scan mode. The plugin forces the app fork.

- **Springdoc 2.x's `OpenAPIService` API is `build(Locale)` (not
  `getOpenApi()`).** `getOpenApi()` doesn't exist; `getCachedOpenAPI(Locale)`
  is the public lookup but it returns null if `build()` hasn't been
  called. Fixed in this PoC.

- **Springdoc 2.x auto-configs gate on a web application context
  type.** `OpenAPIService` and friends are `@ConditionalOnWebApplication`.
  Using `AnnotationConfigWebApplicationContext` (not the non-web
  `AnnotationConfigApplicationContext`) was necessary to satisfy
  the condition. Fixed in this PoC.

- **Springdoc 2.x's `WebConversionServiceProvider` needs an
  `mvcConversionService` bean** (Spring MVC's
  `FormattingConversionService`). That bean is registered by
  `WebMvcAutoConfiguration`, which itself needs `ServletWebServerFactoryAutoConfiguration`
  to be conditionally satisfied, which in turn needs the
  `spring-boot-autoconfigure` machinery. **This is where the PoC
  is stuck:** the chain of conditional bean registrations Springdoc
  relies on cannot be reproduced in a hand-wired minimal
  `AnnotationConfigWebApplicationContext` without bringing back
  most of the auto-config stack we were trying to avoid.

### Failure trail (in chronological order)

The PoC failed six distinct times before reaching the current
blocker. Each failure surfaced a real dependency / API detail
that's worth documenting:

1. **Initial compile:** `WebMvcConfigurer` symbol not found. Cause:
   `WebMvcConfigurer` lives in `spring-webmvc` (not in the
   `springdoc-openapi-starter-common` we declared). Fix: removed
   the no-op `WebMvcConfigurer` (was redundant; Springdoc
   doesn't actually need it).

2. **First run:** `OpenAPIService.getOpenApi()` symbol not found
   at compile time. Cause: the method doesn't exist — it's
   `build(Locale)`. Fix: changed the call.

3. **Second run:** `NoClassDefFoundError: org/springdoc/core/configuration/SpringDocConfiguration`
   in the child JVM. Cause: the example's `runtimeClasspath` doesn't
   include `springdoc-openapi-starter-common` (only the webmvc
   starter, which transitively brings `springdoc-openapi-common` —
   the parent, not `-starter-common` with the autoconfig). Fix:
   added `runtimeOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'`
   to the example.

4. **Third run:** `NoClassDefFoundError: org/springframework/web/servlet/mvc/method/annotation/RequestMappingHandlerMapping`.
   Cause: the example's `runtimeClasspath` was missing
   `spring-boot-starter-web` (because the plugin's
   `configureDependencies` body is commented out). Fix: added
   `spring-boot-starter-web` and `springdoc-openapi-starter-webmvc-ui`
   to the example's `build.gradle`.

5. **Fourth run:** `NoSuchBeanDefinitionException: No qualifying bean of type 'OpenAPIService'`.
   Cause: `OpenAPIService` is `@ConditionalOnWebApplication`; we
   were using `AnnotationConfigApplicationContext` (non-web).
   Fix: switched to `AnnotationConfigWebApplicationContext`.

6. **Fifth run:** `NoClassDefFoundError: org/springframework/hateoas/server/LinkRelationProvider`.
   Cause: I tried to register all 13 Springdoc auto-configs from
   the `META-INF/.../AutoConfiguration.imports` list. Some of them
   are conditional on Spring HATEOAS being on the classpath.
   Fix: trimmed the registered list to just
   `SpringDocConfiguration` + `SpringDocConfigProperties`.

7. **Sixth run (current blocker):** `No bean named 'mvcConversionService' available`,
   thrown from `WebConversionServiceProvider.afterPropertiesSet()`.
   Cause: Springdoc's `WebConversionServiceProvider` needs Spring
   MVC's `FormattingConversionService` bean, which is registered
   by `WebMvcAutoConfiguration` (a Spring Boot autoconfig that
   itself needs `ServletWebServerFactoryAutoConfiguration` and
   the rest of the Spring Boot auto-config stack). We can't
   easily mock this in a hand-wired minimal context.

### Why this is the real boundary

The Springdoc 2.x scan path has a deep coupling to Spring MVC's web
infrastructure — not just for the actual scan, but for the
`ConversionService` (used to format `@RequestParam` defaults,
parse path variables, etc.), the `RequestMappingHandlerMapping`
(used to discover `@RequestMapping` methods), and several
`@PostConstruct` initializers that wire Springdoc's providers
into Spring's lifecycle. Reproducing this in a hand-wired
context means re-implementing ~50% of `WebMvcAutoConfiguration`
manually.

This is the architectural boundary I called out as "likely
failure mode #1" in the plan: "Springdoc 2.x needing specific
Spring beans we don't register."

### Recommended next steps

Per the user's instruction ("if it fails, stop and report, we'll
discuss next steps from there"):

1. **Decide whether to push through.** The path to a green PoC
   likely means manually registering an `mvcConversionService` bean
   (a `FormattingConversionService` with a `DateTimeFormatter` and
   `DefaultFormattingConversionService` wired in) and a
   `RequestMappingHandlerMapping` (programmatically constructed).
   That's ~50-100 LOC of Spring-MVC-emulation code in the child
   JVM. Possible but ugly.

2. **Pivot to a different approach.** Two options the original plan
   listed but we haven't tried:
   - **Option A revisited** — a minimized Spring Boot context with
     `spring.autoconfigure.exclude=...DataSourceAutoConfiguration,...HibernateJpaAutoConfiguration,...FlywayAutoConfiguration`
     plus a no-op `DataSource` bean. Still requires Spring Boot
     autoconfig to run (so Springdoc can wire up), but the JPA
     autoconfig is excluded. **Does not eliminate the dependency
     on Spring MVC, but it does eliminate the JPA / DB dependency.**
   - **Option B** — use H2 in-memory database. The
     `springdoc-openapi-starter-webmvc-ui` was already
     designed to work in tests with H2; the JPA starter can
     use H2 with `ddl-auto=create-drop`; Flyway is disabled.
     This is the most boring, most reliable approach. Tradeoff:
     it does spin up a database (H2, in-process), so it's not
     "no DB" in the strict sense.

3. **Accept the existing plugin and only run it where DB is
   available.** Wire `generateOpenApiDocs` as a separate task
   that the CI runs only in environments with a Postgres
   service container (GitHub Actions `services: postgres:`).
   The local developer doesn't need to run the spec task
   unless they explicitly want to.

4. **Defer.** Accept that the example's `assemble` task doesn't
   work locally without a DB; document the workaround (run
   `:test` with Testcontainers if you have Docker, or run
   `bootJar` only); ship the controller and the spec generation
   in a follow-up session that also adds a Postgres
   `services:` block to CI.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-static-gen/openapi-static-gen-poc.md` | 2026-08-06 13:00 | New. This file. |
| `build-plugin/build.gradle` | 2026-08-06 13:00 | Added `compileOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'` + `compileOnly 'org.springframework:spring-web:6.2.5'`. Registered new plugin `archipelago.spring-service-openapi-poc`. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StaticOpenApiGenMain.java` | 2026-08-06 13:00 | New. Child-JVM entry point. Uses `AnnotationConfigWebApplicationContext` + `OpenAPIService.build(Locale)`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenTask.groovy` | 2026-08-06 13:00 | New. Gradle task that forks the child JVM via `javaexec`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenPlugin.groovy` | 2026-08-06 13:00 | New. Plugin wrapper, registered as `archipelago.spring-service-openapi-poc`. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy` | 2026-08-06 13:04 | Commented out `configureOpenApiGeneration(project)` in `apply()`. Turns off the old fork-based behaviour so the PoC can run. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-08-06 13:00 | Added `id "archipelago.spring-service-openapi-poc"`. Added `runtimeOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'`. Added `spring-boot-starter-web` and `springdoc-openapi-starter-webmvc-ui` as `implementation` (workaround for the commented-out plugin `configureDependencies`). |
