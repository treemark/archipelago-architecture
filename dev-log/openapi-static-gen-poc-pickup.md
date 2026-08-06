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
   into a small helper class that