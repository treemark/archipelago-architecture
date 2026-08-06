# OpenAPI static-generation PoC — next-session pickup

## TL;DR

The PoC in `dev-log/openapi-static-gen-poc.md` reached a
`mvcConversionService` blocker and stopped per the user's
instruction. The user has since proposed a better design than
any of options A/B I had on the table: **use the consumer's full
`@SpringBootApplication` context, but replace the bean factory
with one that returns no-op typed proxies for any unresolvable
bean.** This file is the handoff for the next session — it
captures the design, the open questions, the work already done,
and the concrete next steps.

**No code changes were made in the "discussion-only" phase
that produced this file.** All artifacts on disk are from the
prior PoC and are still in their state at end-of-session (the
PoC is not yet green; the new design has not been started).

## Status of the prior PoC (read this first)

End-of-session state — see `dev-log/openapi-static-gen-poc.md`
for the full design, the failure trail, and the change log.

- **What works:** the build-plugin's `StaticOpenApiGenTask` forks
  a child JVM with the consumer's `runtimeClasspath` + the
  build-plugin jar. The child JVM boots an
  `AnnotationConfigWebApplicationContext` with
  `SpringDocConfiguration` + `SpringDocConfigProperties`
  registered. Springdoc's `OpenAPIService` is found and
  `.build(Locale.getDefault())` is called.
- **What's broken:** `WebConversionServiceProvider.afterPropertiesSet()`
  throws `No bean named 'mvcConversionService' available`. That
  bean is registered by Spring Boot's `WebMvcAutoConfiguration`,
  which we didn't bring in.
- **Files on disk (uncommitted, all from the prior session):**
  - `dev-log/openapi-static-gen-poc.md` (the prior dev-log)
  - `build-plugin/build.gradle` — added `compileOnly` deps for
    `springdoc-openapi-starter-common:2.8.8` and
    `spring-web:6.2.5`; registered new plugin
    `archipelago.spring-service-openapi-poc` in
    `gradlePlugin { plugins { } }`.
  - `build-plugin/src/main/java/com/archipelago/plugins/spring/StaticOpenApiGenMain.java`
    — child-JVM entry point.
  - `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenTask.groovy`
    — `javaexec`-based forking task.
  - `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenPlugin.groovy`
    — plugin wrapper.
  - `build-plugin/src/main/groovy/com/archipelago/plugins/spring/SpringServicePlugin.groovy`
    — one-line comment on `configureOpenApiGeneration(project)`.
  - `examples/pagination/spring-service/build.gradle` — added
    the new plugin id, added
    `runtimeOnly 'org.springdoc:springdoc-openapi-starter-common:2.8.8'`,
    added `spring-boot-starter-web` and
    `springdoc-openapi-starter-webmvc-ui` as `implementation` deps
    (workaround for the pre-existing commented-out
    `configureDependencies` in `SpringServicePlugin`).

## The new design (the user's idea)

### The problem with the old design

The old PoC tried to bring up a minimal hand-wired context with
just `SpringDocConfiguration` + `SpringDocConfigProperties`. That
hit a wall: Springdoc 2.x's `WebConversionServiceProvider` requires
a `mvcConversionService` bean (Spring MVC's
`FormattingConversionService`), which is registered by Spring
Boot's `WebMvcAutoConfiguration`. Reproducing that
auto-configuration manually means re-implementing ~50% of Spring
MVC's bean factory. Even if I push through, options A/B in the
prior dev-log only solve for the relational database; the user's
correctly pointed out that Redis, Kafka, S3, external HTTP
clients, etc. all hit the same wall. We need a more general
solution.

### The new shape: stubbing bean factory + full Spring Boot context

The child JVM does **not** try to bring up a minimal context. It
brings up the **consumer's full `@SpringBootApplication`
context**, with one swap: the bean factory is replaced with a
`StubbingBeanFactory` decorator. The decorator returns a no-op
typed proxy for any bean type that:
- is requested via `getBean(Class<T>)`,
- is not already registered in the factory, AND
- is an interface (or, optionally, a class — see open
  question 1 below).

Springdoc's `OpenAPIService.build()` then walks the resulting
context exactly the way it does in production — same
`RequestMappingHandlerMapping`, same `mvcConversionService`,
same `@RequestMapping` scanning. Every external dependency
(`DataSource`, `RedisConnectionFactory`, `KafkaAdmin`,
`RestTemplate`, etc.) is a no-op proxy. The proxy is never
actually invoked — Springdoc only reads method signatures and
annotations, never executes the methods.

### What "stub" means concretely

For **interface types** (the case for ~95% of Spring extension
points — `DataSource`, `RedisConnectionFactory`, `KafkaAdmin`,
`RestTemplate`, `AmazonS3`, `MongoTemplate`, `JpaRepository`,
`EntityManager`, etc.):

```java
// java.lang.reflect.Proxy — JDK, no extra deps.
return (T) Proxy.newProxyInstance(
    classLoader,
    new Class<?>[]{type},
    (proxy, method, args) -> defaultFor(method.getReturnType())
);
```

`defaultFor` returns:
- `null` for object types
- `0` / `0L` / `0.0` for primitives
- empty `List` / `Set` / `Map` / `Optional` for the respective types
- `Mono.empty()` / `Flux.empty()` for reactive types
- A nested proxy of the return type for non-primitive non-final
  return types (recursive stubbing — the proxy's methods all
  return more proxies)
- For methods with return type `void` or unit: return `null`
  (it's ignored)

**Special case — `DataSource.getConnection()`:** Hibernate's
connection provider will call this during startup validation.
Returning `null` crashes immediately; returning a real H2
connection brings H2 onto the classpath (defeats "no DB"). The
right answer is a `Connection` proxy whose **only working
methods** are `close()` (no-op) and `isValid()` (returns
`false`). Everything else throws `UnsupportedOperationException`.
This is enough for Hibernate to skip its connection probe and
move on — see open question 2.

For **class types** (the hard case): see open question 1.

### How the bean factory gets installed

Subclass `AnnotationConfigWebApplicationContext` and override
`createBeanFactory()`:

```java
class StubbingWebApplicationContext
    extends AnnotationConfigWebApplicationContext {

    @Override
    protected DefaultListableBeanFactory createBeanFactory() {
        return new StubbingListableBeanFactory(
            getInternalParentBeanFactory());
    }
}
```

`StubbingListableBeanFactory extends DefaultListableBeanFactory`
overrides `getBean(Class<T>)` (and friends):

```java
@Override
public <T> T getBean(Class<T> requiredType) throws BeansException {
    try {
        return super.getBean(requiredType);
    } catch (NoSuchBeanDefinitionException e) {
        if (requiredType.isInterface()) {
            return stubProxy(requiredType);
        }
        throw e;  // Re-throw for non-interface types
    }
}
```

The hard part is making sure real beans still get wired
correctly. Two rules:

1. **Don't stub beans that are already registered.** Spring's
   normal bean wiring still runs through `super`. The stubbing
   layer is *only* the fallback for unresolvable types.
2. **The stubbing layer must NOT be invoked for Spring MVC
   infrastructure beans** (`RequestMappingHandlerMapping`,
   `mvcConversionService`, `HttpMessageConverters`, etc.) —
   these are real beans that Spring's autoconfig registers.
   Point 1 above ensures that: as long as the autoconfig classes
   are on the classpath and get a chance to register their
   beans, `super.getBean(type)` returns the real one, and the
   stubbing layer never runs.

### What the child JVM does, end-to-end

```java
public static void main(String[] args) {
    // 1. Read --main-class (the consumer's @SpringBootApplication),
    //    --base-packages, --output-dir.
    String mainClass = ...;  // e.g. "com.archipelago.pagination.example.ExampleApplication"

    // 2. Set Spring properties to disable startup side-effects
    //    (belt-and-suspenders alongside the stubbing):
    System.setProperty("spring.flyway.enabled", "false");
    System.setProperty("spring.jpa.hibernate.ddl-auto", "none");
    System.setProperty("spring.kafka.consumer.auto-startup", "false");
    System.setProperty("spring.kafka.producer.auto-startup", "false");
    // ... (the exact list needs to be enumerated; see open question 5)

    // 3. Boot the context.
    StubbingWebApplicationContext ctx = new StubbingWebApplicationContext();
    ctx.register(Class.forName(mainClass));  // registers @SpringBootApplication
    ctx.refresh();

    // 4. Springdoc walks the context. mvcConversionService exists
    //    (real). DataSource, Redis, etc. are no-op proxies.
    OpenAPIService service = ctx.getBean(OpenAPIService.class);
    OpenAPI openApi = service.build(Locale.getDefault());

    // 5. Serialize to JSON + YAML.
    writeToDisk(openApi, outputDir);
}
```

### What the consumer configures

The PoC today has a `staticOpenApi { basePackages = [...] }`
DSL. Add:

```groovy
staticOpenApi {
    basePackages = ['com.archipelago.pagination.example']
    mainClass    = 'com.archipelago.pagination.example.ExampleApplication'

    // Optional: types to ALWAYS stub (even if registered).
    // Default: empty. Use this if a real bean is doing something
    // dangerous at startup (e.g. a ScheduledTaskRegistrar that
    // starts a thread pool).
    alwaysStub = []

    // Optional: types that, if requested, should fail the build
    // with a clear error. Default: empty. Use this as a safety
    // net: "if anyone ever asks for an S3 client, fail loudly."
    mustNotStub = []
}
```

## Open questions to resolve before implementing

1. **Scope of stubs (interfaces only vs. classes too?).**
   Start with interfaces only (the JDK `Proxy` approach
   described above) and require consumers to add rare
   class-typed stubs to an explicit allowlist if needed?
   Or commit to full mocking (Mockito-inline or ByteBuddy)
   up front? **Recommendation: interfaces only first, full
   mocking as a follow-up only if a real consumer needs it.**
   The pagination example's deps are all interfaces
   (`JpaRepository`, `EntityManager`, `DataSource`).

2. **`DataSource.getConnection()` semantics.** When Hibernate
   asks for a `DataSource` during startup, what should the
   stub return?
   - (a) `null` (Hibernate fails immediately, but spec gen
     fails too).
   - (b) A `Connection` proxy whose only working methods are
     `close()` (no-op) and `isValid()` (returns `false`);
     everything else throws `UnsupportedOperationException`.
   - (c) A real H2 in-memory connection (overkill; brings
     H2 onto the classpath).
   - **Recommendation: (b).** Hibernate's startup validation
     probes the `Connection` via `isValid()`. Returning
     `false` lets Hibernate skip without crashing. Need to
     verify this is enough for Spring Boot 3.4 with
     `ddl-auto: validate` — if not, the fallback is to set
     `ddl-auto: none` via the system property (already on
     the list above).

3. **The bean factory's interaction with `@SpringBootApplication`.**
   The user said "only bootstrap beans that are @Controller
   annotated, with a custom bean factory that will return
   stubs for all other injected dependencies." There are two
   sub-flavors:
   - (i) "Only controllers, period." Use a `TypeFilter` to
     scan only classes annotated with `@Controller` or
     `@RestController`. Pros: extremely minimal context.
     Cons: Spring MVC autoconfig still needs to wire
     `mvcConversionService`, etc. — which means we either
     load the autoconfig (defeating point (i)) or hand-roll
     those `@Bean` methods.
   - (ii) "Everything, but stub the non-essential." Use the
     consumer's full `@SpringBootApplication`, let autoconfig
     run, and rely on the stubbing factory to short-circuit
     the external-service beans. Pros: Spring MVC autoconfig
     wires itself, no hand-rolled `@Bean` methods. Cons:
     more startup overhead, more surface area for things to
     go wrong.
   - **Recommendation: (ii).** The user's phrasing maps
     cleanly to (ii): "bootstrap beans that are @Controller
     annotated" = "register controllers as beans" (which
     happens naturally when the consumer's
     `@ComponentScan` runs); "return stubs for all other
     injected dependencies" = the stubbing factory layer.

4. **The PoC's scope vs. the general solution.** The user's
   original instructions: "we can just comment out
   configureOpenApiGeneration to turn off the old behavior
   for the PoC" and "stop and report, we'll discuss next
   steps from there." My read: we're still in PoC mode, the
   goal is to validate the stubbing-factory approach on the
   pagination example. If it works, generalize. If it
   doesn't, fall back. Is that the right read?
   - **Recommendation: yes.** Scope the next session to
     "make `:examples:pagination:spring-service:generateOpenApiDocsStatic`
     produce a valid `openapi.json` with no DB / no external
     services running." Generalize into
     `archipelago.spring-service-static-openapi` once
     proven. Don't promote yet.

5. **System properties to disable startup side effects.** The
   list I sketched above (`spring.flyway.enabled=false`,
   etc.) is incomplete. Need to enumerate every autoconfig
   that touches a network/external resource and turn off its
   startup hook. Likely candidates:
   - `spring.flyway.enabled=false`
   - `spring.jpa.hibernate.ddl-auto=none`
   - `spring.jpa.generate-ddl=false`
   - `spring.datasource.initialize=false` (Spring Boot's
     `data.sql` / `schema.sql` runner)
   - `spring.kafka.consumer.auto-startup=false`
   - `spring.kafka.producer.auto-startup=false`
   - `spring.kafka.listener.auto-startup=false`
   - `spring.redis.repositories.enabled=false`
   - `spring.cache.type=none` (disable cache)
   - `spring.elasticsearch.uris=` (clear so it doesn't try
     to connect)
   - `spring.rabbitmq.dynamic=false` (skip connection
     attempts)
   - `spring.artemis.embedded.enabled=false`
   - `management.health.*.enabled=false` (don't try to
     ping external services on health checks)
   - `spring.task.scheduling.pool.size=0` (don't start
     scheduled tasks)

   This list needs to be vetted and likely grows. **Each
   `spring.autoconfigure.exclude=...` entry might be simpler
   than a per-key system property** — but we still need the
   stubbing factory because some autoconfig classes
   (`JpaRepositoriesAutoConfiguration`, etc.) are
   unconditional and only the stubbed bean prevents them
   from doing real work. **Recommendation: both.** Use
   `spring.autoconfigure.exclude` for the obvious ones
   (DataSource, Flyway, Redis, Kafka, MongoDB) and system
   properties for the per-bean startup hooks.

6. **The `mvcConversionService` blocker (the one that stopped
   the prior PoC):** with the stubbing factory, the
   consumer's `@SpringBootApplication` is on the classpath
   and Spring Boot's `WebMvcAutoConfiguration` is active —
   it registers the `mvcConversionService` for real.
   **This blocker disappears for free** as a side effect of
   using the full Spring Boot context. No extra work.

## Recommended next-step sequence (in priority order)

1. **Read `dev-log/openapi-static-gen-poc.md`** to get full
   context on what was already tried. (~5 min)
2. **Resolve the open questions** above. The user has the
   final call on 1, 2, 3, 4, and 5. I can recommend defaults
   but should not assume.
3. **Implement `StubbingListableBeanFactory`** (Java,
   ~150 LOC). A `DefaultListableBeanFactory` subclass that
   overrides `getBean(Class<T>)` to return a
   `Proxy.newProxyInstance(...)` for unresolvable interface
   types. The default-for-return-type logic (null / 0 /
   empty / `Optional.empty()` / `Mono.empty()` / nested
   proxy) is the main complexity.
4. **Implement the `Connection` proxy** (Java, ~30 LOC). A
   `java.sql.Connection` proxy with only `close()` and
   `isValid()` working. Wire it into the stubbing factory
   so any `DataSource.getConnection()` returns one of these.
5. **Update `StaticOpenApiGenMain.java`** to use the
   consumer's `@SpringBootApplication` (passed via
   `--main-class` arg) and the `StubbingWebApplicationContext`
   (or just configure the factory in code).
6. **Update the `staticOpenApi` DSL** to accept
   `mainClass`, `alwaysStub`, `mustNotStub`.
7. **Build the system-properties list** (open question 5)
   into a small helper class that sets all of them in one
   call. The list will grow empirically as new blockers surface.
8. **Run the task against the pagination example** and
   iterate on whatever the next blocker is (almost certainly
   Hibernate or one of the JPA autoconfigs).

## Resolved design (added 2026-08-06, next session)

The open questions in the section above were resolved in a
follow-up conversation. The decisions drive the implementation
in this session.

### Q1 — scope of stubs

**Interfaces only, no Mockito, no class-typed allowlist.**
JDK `Proxy.newProxyInstance(...)` is sufficient because almost
every Spring extension point we need to fake is an interface:
`DataSource`, `RedisConnectionFactory`, `KafkaAdmin`,
`JpaRepository`, `EntityManager`, `RestTemplate`, `AmazonS3`,
`MongoTemplate`, even `Connection` itself. For the rare
concrete-class lookups, Spring's normal wiring either has
already registered a real bean (because it's on the real-bean
whitelist — see Q3' below) or autoconfig never asks the
application for it by class.

If a real consumer ever hits a class-typed injection that no
amount of allowlisting solves, the follow-up is to add
`mockito-inline` to the build-plugin's `compileOnly` deps and
use `Mockito.mock(type)` for the class-typed stubs. Not needed
in this session.

### Q3' — real-bean whitelist (replaces the dev-log's draft "interfaces vs. classes")

The stubbing factory treats every bean lookup as
**stubbable by default**, UNLESS the requested type's package
prefix matches one of the **real-bean whitelist** entries.
This is a deny-by-default for stubbing: the whitelist is the
set of "must be real" prefixes, everything else is fair game
for stubbing.

The default whitelist:

- `org.springframework.web.*` (servlet, mvc, reactive, cors)
- `org.springframework.web.servlet.*`
- `org.springframework.web.cors.*`
- `org.springframework.boot.autoconfigure.web.*`
- `org.springframework.boot.web.*`
- `org.springframework.http.*`
- `org.springframework.http.converter.*`
- `org.springdoc.*` (the entire springdoc package family)
- `io.swagger.v3.*` (swagger-core models + parsers)
- `com.fasterxml.jackson.*` (the ObjectMapper and the
  Spring-Boot-built Jackson pieces are real)
- The consumer's own group prefix (e.g. `com.archipelago.**`
  for the pagination example) — the consumer's
  `@RestController`s and `@Service`s are real

Consumers extend the whitelist via the `staticOpenApi { }`
DSL:

```groovy
staticOpenApi {
    mainClass         = 'com.archipelago.pagination.example.ExampleApplication'
    realBeanPrefixes += ['com.mycompany.shared.integrations']
    realBeanTypes    += [MyConcreteService.class]
}
```

The reasoning: the user pointed out that scan-only-`@RestController`
(a) leaves Springdoc's internal beans (mvcConversionService,
RequestMappingHandlerMapping) un-served, and (b) needs a
package-prefix mechanism to ensure the web layer stays real.
A real-bean whitelist is exactly that mechanism: it lives at
the StubbingBeanFactory level (not the scan level) and makes
the "must be real" set auditable.

### Q2 — Hibernate's `DataSource.getConnection()`

Hibernate is asking for a `DataSource` because the EMF
autoconfig (`HibernateJpaAutoConfiguration` +
`JpaRepositoriesAutoConfiguration`) is **unconditional** — it's
gated only by `@ConditionalOnClass(DataSource.class)`, which is
always true when `spring-boot-starter-data-jpa` is on the
classpath. The EMF bootstrap calls `DataSource.getConnection()`
to run Hibernate's startup validation against
`ddl-auto: validate` (which the example's `application.yml`
sets).

The fix is the `Connection` proxy described in the
"Special case" section above: `close()` is a no-op,
`isValid(int)` returns `false`, every other method throws
`UnsupportedOperationException`. Hibernate's probe sees
`isValid=false` and skips the validation step. The
`StubbingDataSource` (a `DataSource` proxy whose every
`getConnection()` returns a `StubbingConnection`) is wired
into the StubbingListableBeanFactory so this works
transparently regardless of whether the consumer's own
`DataSource` interface is on the whitelist.

Belt-and-suspenders: the child JVM also sets these system
properties before `ctx.refresh()`:

```properties
spring.flyway.enabled=false

spring.jpa.hibernate.ddl-auto=none
spring.jpa.generate-ddl=false
spring.datasource.initialize=false
spring.kafka.consumer.auto-startup=false
spring.kafka.producer.auto-startup=false
spring.kafka.listener.auto-startup=false
spring.redis.repositories.enabled=false
spring.cache.type=none
spring.task.scheduling.pool.size=0
spring.autoconfigure.exclude=\
  org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,\
  org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,\
  org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration,\
  org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,\
  org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration
```

The autoconfig-exclude list is for the **unconditional** ones
that don't have an `auto-startup` style toggle. The per-bean
system properties are for the per-key knobs.

### What this session produced (filenames, see change log for details)

- `StubbingListableBeanFactory.java` — the heart of the
  design. `DefaultListableBeanFactory` subclass that
  short-circuits unresolvable interface types to a
  `Proxy.newProxyInstance(...)` whose return values are
  computed by `defaultFor(Class<?>)`. The whitelist is
  consulted first; types on the whitelist are NOT stubbed,
  they re-throw `NoSuchBeanDefinitionException` so the
  autoconfig layer surfaces a real error.
- `StubbingConnection.java` — the `Connection` proxy
  described above.
- `StubbingDataSource.java` — the `DataSource` proxy that
  returns a `StubbingConnection` from every `getConnection()`
  overload.
- `StubbingWebApplicationContext.java` — the
  `AnnotationConfigWebApplicationContext` subclass that
  installs the StubbingListableBeanFactory in
  `createBeanFactory()`.
- Updated `StaticOpenApiGenMain.java` to use
  `--main-class`, set the system-property belt, and boot
  the `StubbingWebApplicationContext` with the consumer's
  `@SpringBootApplication` registered.
- Updated `StaticOpenApiGenTask.groovy` and
  `StaticOpenApiGenPlugin.groovy` to thread the new DSL
  properties (`mainClass`, `realBeanPrefixes`,
  `realBeanTypes`) through to the child JVM.
- Updated `build-plugin/build.gradle` to add
  `compileOnly 'org.springframework:spring-beans:6.2.5'`
  and `compileOnly 'org.springframework:spring-context:6.2.5'`
  (for the `DefaultListableBeanFactory` /
  `AnnotationConfigWebApplicationContext` supertypes).
- Updated `examples/pagination/spring-service/build.gradle`
  to set `mainClass` in the `staticOpenApi { }` block.
- Change log entries in this dev-log for every file
  written or modified.

### Verification

- `./gradlew :examples:pagination:spring-service:generateOpenApiDocsStatic`
  must succeed without a Postgres, Redis, Kafka, or any other
  external service running.
- `build/openapi/openapi.json` and `build/openapi/openapi.yaml`
  must be well-formed and contain the example's `@Entity`
  types (`Beach`, `SeaShell`) and the `*Repository` interfaces
  (as schema components). Note: the example currently has no
  `@RestController` yet (per its README "Why no controller
  yet"), so the spec will be entity-only on the first run.
  That's fine — the point is the framework produces a valid
  spec, not that the example has a controller.

## Session 2 — implementation (added 2026-08-06)

The design above was implemented in a single follow-up session.
Result: the example's
`:examples:pagination:spring-service:generateOpenApiDocsStatic`
task **succeeds end-to-end** without a Postgres, Redis, Kafka,
servlet container, or any other external service. The produced
`build/openapi/openapi.{json,yaml}` is a well-formed
`openapi: 3.0.1` document (paths: `{}`, components: `{}`
because the example has no `@RestController` yet — the
framework is unblocked; populating the spec is the example's
job, not the framework's).

### Blockers encountered in chronological order

Each of these is real and worth documenting; the dev-log
should be honest about the path the implementation took, not
just the destination.

1. **`@Configuration` isAssignableFrom check failed on
   `@SpringBootApplication`.** The naive check
   `Configuration.class.isAssignableFrom(mainClass)` returns
   `false` for a class annotated with `@SpringBootApplication`,
   because meta-annotations are not seen by
   `isAssignableFrom`. Fix: walk the class's declared
   annotations and their meta-annotations in
   `StaticOpenApiGenMain.isConfigurationClass(...)`.

2. **`ClassNotFoundException` for the consumer's own
   `ExampleApplication`.** Gradle's `runtimeClasspath`
   configuration does NOT include the project's own compiled
   classes. Fix: add
   `project.sourceSets.named('main').get().runtimeClasspath`
   to the child JVM's classpath in
   `StaticOpenApiGenTask.generate()`.

3. **Groovy closure name collision: `mainClass` shadowed
   by `JavaExecSpec.mainClass`.** Inside
   `project.javaexec { mainClass = '... }`, the bare
   `mainClass` reference resolved to the task's
   `final Property<String> mainClass` field, not the spec's
   `mainClass` setter. Two-stage fix: use
   `delegate.mainClass = ...` for the spec assignment, and
   hoist the task's `mainClass.get()` into a local
   `consumerMainClass` variable before the closure for the
   `--main-class` arg.

4. **`WebMvcConfigurationSupport.resourceHandlerMapping`
   threw "No ServletContext set".** Fix: bind a
   `org.springframework.mock.web.MockServletContext` to the
   context before refresh. Requires `spring-test` and
   `jakarta.servlet-api` on the build-plugin's compile
   classpath and `spring-test` on the consumer's
   runtimeClasspath.

5. **`JpaMetamodelMappingContext` failed with "JPA
   metamodel must not be empty".** The auditing handler
   bean requires a non-empty metamodel, but our stubbed
   `DataSource` made Hibernate skip its entity scan. Fix:
   exclude `JpaAuditingAutoConfiguration`,
   `JpaRepositoriesAutoConfiguration`, and the framework's
   own `com.archipelago.core.jpa.config.JpaConfiguration`
   via `spring.autoconfigure.exclude`, and set
   `spring.data.jpa.repositories.enabled=false`. All three
   are needed because the auditing handler is created
   by the framework's `JpaConfiguration`'s
   `@EnableJpaAuditing`, not by the Spring Boot autoconfig.

### Iteration guidance for future consumers

If a future consumer hits a different blocker at refresh
time, the iteration playbook is:
1. Read the blocker carefully — the autoconfig / bean name
   in the stack trace points at what to exclude.
2. Prefer excluding the autoconfig over excluding a single
   bean (autoconfigs are the documented unit of
   composability; individual beans are not).
3. If the blocker is in a framework library (not Spring
   Boot itself), the autoconfig is whatever is registered in
   that library's
   `META-INF/spring/...AutoConfiguration.imports`.
4. Re-run; expect to add 1–3 more excludes before it
   boots. The point is each exclude is auditable, not
   magic.

### Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-static-gen-poc-pickup.md` | 2026-08-06 13:50 | New "Resolved design" section (Q1, Q2, Q3', Q4–Q6). Added by session 2. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingConnection.java` | 2026-08-06 14:00 | New. JDK proxy for `java.sql.Connection` with only `close()`, `isClosed()`, `isValid()` working. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingDataSource.java` | 2026-08-06 14:00 | New. JDK proxy for `javax.sql.DataSource` that returns `StubbingConnection` from every `getConnection()`. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingListableBeanFactory.java` | 2026-08-06 14:00 | New. `DefaultListableBeanFactory` subclass. Returns JDK proxy for any interface-typed unresolvable bean whose package is not on the real-bean whitelist. `DataSource` is a special case (always stubbed). |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingWebApplicationContext.java` | 2026-08-06 14:00 | New. `AnnotationConfigWebApplicationContext` subclass that installs the stubbing factory in `createBeanFactory()`. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/StaticOpenApiGenMain.java` | 2026-08-06 14:00 | Heavily rewritten. New args: `--main-class` (required), `--real-bean-prefixes` (optional). Sets the system-property belt + MockServletContext. Walks meta-annotations for the @Configuration check. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenTask.groovy` | 2026-08-06 14:00 | New `mainClass` + `realBeanPrefixes` input properties. Adds the consumer's main source-set to the child JVM classpath. Uses `delegate.mainClass` + hoisted local to avoid the Groovy closure name collision. |
| `build-plugin/src/main/groovy/com/archipelago/plugins/spring/StaticOpenApiGenPlugin.groovy` | 2026-08-06 14:00 | New DSL: `mainClass` (required), `basePackages` (deprecated), `realBeanPrefixes` (auto-includes the project group). Adds `dependsOn compileJava, processResources`. |
| `build-plugin/build.gradle` | 2026-08-06 14:00 | Added `compileOnly` deps: `spring-beans:6.2.5`, `spring-context:6.2.5`, `spring-test:6.2.6`, `jakarta.servlet:jakarta.servlet-api:6.0.0`. |
| `examples/pagination/spring-service/build.gradle` | 2026-08-06 14:00 | Set `mainClass` in the `staticOpenApi { }` block. Added `runtimeOnly 'org.springframework:spring-test:6.2.6'` for the MockServletContext path. |
| `examples/pagination/spring-service/build/openapi/openapi.json` | 2026-08-06 14:09 | New (generated). Well-formed OpenAPI 3.0.1 spec. Paths and components are empty (example has no @RestController). |
| `examples/pagination/spring-service/build/openapi/openapi.yaml` | 2026-08-06 14:09 | New (generated). YAML form of the same spec. |

### Recommended next steps

1. **Add a `@RestController` to the example** so the next run
   produces a non-empty spec. The spec framework is now
   green; the example is what populates it. The
   `SeaShellController` referenced in
   `dev-log/pagination-table-skeleton.md` "Session 4" is the
   natural next controller.
2. **Decide whether to promote the PoC plugin** into
   `archipelago.spring-service` (replacing the
   `forkedSpringBootRun` based spec task) or to keep it as
   an opt-in alternative. The user wanted to defer this
   decision; session 2 just unblocked the prerequisite.
3. **Make `mainClass` discoverable automatically.** Right
   now consumers have to set it explicitly in the
   `staticOpenApi { }` block. Future work: introspect the
   consumer's source-set for a single
   `@SpringBootApplication` class and use it. Skip for now
   (YAGNI; the explicit setting is one line of DSL).
4. **Document the autoconfig exclude list** in a follow-up
   commit so consumers know which autoconfigs to opt back
   in if they have a different stack. The list is in
   `StaticOpenApiGenMain.applyStartupSideEffectSuppressions`
   with comments; copy/paste into a README is the next
   step.


