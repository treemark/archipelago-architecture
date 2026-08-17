# OpenAPI generation — hello-base + null-injection approach (Session 11)

## Summary

The Sessions 1-10 approach to generating the OpenAPI spec statically
(see `dev-log/openapi-static-gen-poc-pickup.md`) built up an
increasingly complex bean-factory decorator to handle the
`@SpringBootApplication` context of a real consumer service (the
pagination example). The decorator evolved through eviction, positive
whitelists, and a `createBean(...)` chokepoint — ~650 LOC, plus
system-property belt, `MockServletContext` binding, autoconfig
exclude lists, and Mockito as a runtime dep. The reason: the
consumer's full Spring Boot context brings in the JPA / Flyway /
Hikari / Redis / Kafka autoconfig layer, which the static spec
generator can't satisfy without real external services.

This session proposes a simpler design, asked about in the prior
turn: **use the `examples/hello/spring-service` project's
`@SpringBootApplication` as the static-spec child's base context,
add the target project's `@RestController` classes to the
classpath, and have the bean factory inject `null` for any field
whose bean can't be resolved.** The premise is that for OpenAPI
generation we don't need the proxy / mock machinery — Springdoc
never invokes the controller's methods, so the controller's field
values are irrelevant. The only thing Springdoc needs is for the
controller to be a **real bean** so `RequestMappingHandlerMapping.afterPropertiesSet()`
picks up its `@RequestMapping` annotations.

This is a **design document, not an implementation**. No code
changes ship from this session. The next session can either
adopt the design, push back on it, or wait for a clearer
trigger (e.g. a second consumer wanting static specs).

## The new approach, end-to-end

### Step 1 — child JVM uses the hello example as its base context

The child JVM no longer boots the **consumer's**
`@SpringBootApplication`. It boots the **hello example's**
`@SpringBootApplication` (`com.archpelago.example.hello.HelloApplication`).
The hello example has zero external-service dependencies — just
`spring-boot-starter-web` + `springdoc-openapi-starter-webmvc-ui`
+ the `HelloController`. There is no JPA, no Flyway, no Hikari,
no Redis, no Kafka in the hello example's autoconfig surface.

Concretely, the child JVM's classpath is:

- The **hello example's `runtimeClasspath`** (its own classes +
  its transitive jars). The hello example already brings in
  Spring web, Springdoc, Jackson, the servlet API, and a
  minimal set of Spring Boot's own autoconfig.
- The **target project's compiled classes** (just the
  `.class` files from `build/classes/java/main` of the target
  project, NOT its full `runtimeClasspath`). The target
  project's `runtimeClasspath` would pull in the JPA
  autoconfig + Postgres driver + the target project's own
  `@ComponentScan`-discovered beans, which is exactly what
  we're trying to avoid.
- The **target project's full `runtimeClasspath` minus the
  autoconfig layer's external-service deps** (the alternative
  design — see "open question" below).

The child JVM's class loader hierarchy:

- The hello example's classes are loaded by the hello example's
  classloader.
- The target project's classes are added to the classpath
  (via the existing `StaticOpenApiGenTask` mechanism from
  Session 2 — `project.sourceSets.named('main').get().runtimeClasspath`
  plus the hello example's classpath).

### Step 2 — register the target project's controller(s) as beans

The hello example's `@SpringBootApplication` does a
`@ComponentScan` over its own package
(`com.archpelago.example.hello.*`). The target project's
controller classes are in a different package
(`com.foo.controller.FooController`), so the hello example's
component scan won't find them.

Two options for getting the target controller registered:

- **(a) Add the target project's package to the hello
  example's `@ComponentScan` basePackages.** Spring picks up
  the controller naturally. Risk: the target project's
  `@ComponentScan` may pull in things we don't want.
- **(b) Explicitly register the controller FQCNs as beans
  via `ctx.register(Class.forName("com.foo.FooController"))`
  in the child JVM's `SpringOpenApiMain`.** Lighter touch:
  only the controllers named, no `@ComponentScan` fan-out.

**Recommendation: (b).** It's explicit; the child JVM's
`SpringOpenApiMain` takes a `--controllers com.foo.FooController,com.foo.BarController`
CLI arg (or `staticOpenApi { controllers = [...] }` DSL
field) and calls `ctx.register(...)` for each. This avoids
unintended classpath-driven bean discovery.

### Step 3 — bean factory injects `null` for unresolvable lookups

The current `StubbingListableBeanFactory` (in
`build-plugin/src/main/java/com/archipelago/plugins/spring/`,
in `examples/pagination/spring-service/.../stubbing/`, and
in the new `examples/openAPI-service/.../StubbingListableBeanFactory.java`)
is **overkill for the new approach**. Its chokepoint, eviction
pass, positive-list whitelist, JDK proxy / Mockito mock
machinery, and `defaultFor(Class)` handler all exist to
intercept the autoconfig layer's external-service beans. The
hello example has none of those.

The new factory is ~15 LOC:

```java
public class NullInjectingBeanFactory
        extends DefaultListableBeanFactory {

    @Override
    public <T> T getBean(Class<T> requiredType)
            throws BeansException {
        try {
            return super.getBean(requiredType);
        } catch (NoSuchBeanDefinitionException e) {
            // For OpenAPI generation we don't need the
            // bean to actually exist; the controller's
            // methods are never invoked. Return null so
            // the field is populated with a null reference.
            return null;
        }
    }
}
```

The single rule: **if the bean isn't registered, inject null.**

That covers:

- The target controller's `@Autowired` fields whose service /
  repository types aren't real beans (because the target
  project's `runtimeClasspath` isn't on the child JVM, only
  the hello example's is).
- Any `getBean(...)` lookup the autoconfig layer makes for a
  bean that doesn't exist (defensive: the hello example's
  autoconfig is small but not zero).

### Step 4 — Springdoc walks the context, generates the spec

The hello example's `RequestMappingHandlerMapping` is a real
bean (registered by `WebMvcAutoConfiguration`). Its
`afterPropertiesSet()` runs during the context refresh and
walks the registered beans looking for `@Controller` /
`@RestController` annotations. The hello example's
`HelloController` is found (it's a real bean from the hello
example's `@ComponentScan`). The target project's
`FooController` is found (it's been registered explicitly
via `ctx.register(...)` in step 2).

Springdoc's `OpenAPIService.build(Locale.getDefault())` then
walks the handler methods. For each, it reads the
`@GetMapping` / `@PostMapping` / `@Operation` annotations
and the method's parameter and return types. The controller
class is on the classpath, so the bytecode is loadable. The
parameter / return DTOs referenced by the controller's
methods are also on the classpath (they were part of the
target project's compiled classes that we added in step 1).

The result: a populated `openapi.json` with the target
project's endpoints (and the hello example's `HelloController`,
which can be excluded by not registering it — see "open
question" below).

## Why this is simpler

| Concern | Old (Sessions 1-10) | New (Session 11) |
|---|---|---|
| Bean-factory LOC | ~650 | ~15 |
| Chokepoint `createBean(...)` override | yes (Session 9) | no |
| Eviction pass | yes (Session 7, removed Session 8) | no |
| Positive-list whitelist | 25 prefixes | none |
| JDK proxy / Mockito mock machinery | yes | no |
| `defaultFor(Class)` handler | yes | no |
| `StubbingDataSource` / `StubbingConnection` | yes | no |
| `MockServletContext` binding | yes (Session 2) | no |
| System-property belt | 12+ keys | none |
| `spring.autoconfigure.exclude` list | 5+ entries | none |
| Mockito runtime dep | required (Session 9) | not required |
| Hello example as base context | no | yes |

The new factory is a single file, ~15 LOC, with no special
cases for `DataSource` / `Connection` / reactive types. It
just returns `null` for unresolvable lookups.

## The two refinements the user's question surfaced

### Refinement 1 — `getBean(Class<T>)` must return `null` for classes, not re-throw

The current `StubbingListableBeanFactory.stubOrRethrow(...)`
(in all three existing copies: the build-plugin's, the
pagination example's local copy, and the new
`examples/openAPI-service/.../StubbingListableBeanFactory.java`
at lines 439-465) re-throws `NoSuchBeanDefinitionException`
for **class-typed** unresolvable lookups:

```java
if (!requiredType.isInterface()) {
    throw original;   // <-- this is the wrong default for the new approach
}
return (T) stubProxy(requiredType);  // for interfaces
```

For "inject null for any field outside the classpath," this
needs to flip: class-typed unresolvable lookups should also
return `null`. The fix is a one-liner — replace the
interface-vs-class branching with a single `return null;`.

The trade-off: silently-injecting `null` for class-typed
dependencies is a foot-gun in the autoconfig layer
(Hibernate / Hikari internals expect non-null). But for the
new approach, the autoconfig layer is the hello example's,
which doesn't have those dependencies. The foot-gun is gone.

### Refinement 2 — classloader failures vs bean-factory failures

If the controller has an `@Autowired BarService` field and
`BarService.class` is not on the child JVM's classpath,
Spring's autowire will fail with `ClassNotFoundException`
(or `NoClassDefFoundError`) **before** the bean factory's
`getBean(BarService.class)` override ever runs. The
exception happens at
`BeanFactory.resolveDependency(...)` →
`DependencyDescriptor.getDependencyType()` → `Class.forName(...)`,
which is upstream of the factory's `getBean` chokepoint.

The factory can intercept the `NoSuchBeanDefinitionException`
that bubbles up from `getBean(...)` for types whose class IS
on the classpath but not registered. It cannot intercept a
`ClassNotFoundException` thrown earlier in the resolution
path.

**Two ways to handle this:**

- **(a) Add the target project's full `runtimeClasspath`**
  (minus the autoconfig-layer external-service deps) to the
  child JVM. The controller's field types are at least
  loadable, even if their implementations aren't real
  beans. The factory's `null`-injection handles the
  unresolvable lookups; the `Class.forName` failures
  don't happen because the classes are present.
- **(b) Add only the controller's `.class` files** (and
  any DTOs the controller's methods reference) to the
  classpath. The factory's annotation-based whitelist
  registers the controller as a bean. Any field whose
  type isn't on the classpath will fail at autowire time,
  and you'll get a clear
  `NoClassDefFoundError` / `ClassNotFoundException` stack
  trace. This is louder, but it tells you exactly which
  classes you forgot to add.

**Recommendation: (a).** Adding the target project's
`runtimeClasspath` is one Gradle configuration line
(`runtimeClasspath` in the existing `StaticOpenApiGenTask`),
and it gives you automatic "all field types are at least
loadable" semantics. The factory's `null`-injection
handles the rest. (b) is the fallback if (a) brings in too
many transitive dependencies that pollute the child JVM
with autoconfig beans we don't want.)

## Open question — exclude the hello example's `HelloController` from the spec

The new approach's `RequestMappingHandlerMapping` will see
**both** the hello example's `HelloController` AND the
target project's controllers. The generated `openapi.json`
will have `paths./api/hello.get` from the hello example AND
`paths./api/foo.get` from the target project. Is that OK?

Options:

- **(i) Accept it.** The spec is "everything in the child
  JVM context" — the hello controller IS in the context,
  so its endpoints ARE in the spec. The downstream
  consumer (a React UI's `openapi-typescript` codegen) can
  filter out `/api/hello` if it doesn't want it.
- **(ii) Exclude via a context customizer.** The child
  JVM registers a `BeanFactoryPostProcessor` that removes
  the hello example's `HelloController` bean definition
  before `RequestMappingHandlerMapping.afterPropertiesSet()`
  runs. One line of code; the spec contains only the
  target project's endpoints.
- **(iii) Exclude via a basePackages filter.** The child
  JVM uses a fresh `@SpringBootApplication` class that
  doesn't include the hello example's `web` package in
  its `@ComponentScan` basePackages. Heavier touch (a new
  throwaway class per consumer).

**Recommendation: (ii).** It's the cleanest separation —
the child JVM's classpath still has the hello example
classes (so `HelloApplication` and its config are
loadable), but the controller bean is removed from the
context before Springdoc scans it.

## What this session does NOT change

Per the user's instruction ("without executing on it"), this
session is documentation-only:

- No code change to `build-plugin/src/main/java/com/archipelago/plugins/spring/StubbingListableBeanFactory.java`.
- No code change to `examples/pagination/spring-service/src/main/java/com/archipelago/pagination/example/stubbing/StubbingListableBeanFactory.java`.
- No code change to `examples/hello/spring-service/src/main/java/com/archpelago/example/hello/beanfactory/StubbingListableBeanFactory.java`.
- No code change to `examples/openAPI-service/src/main/java/com/archielago/openAPI/StubbingListableBeanFactory.java`.
- No code change to `build-plugin/.../SpringOpenApiMain.java`,
  `StubbingWebApplicationContext.java`, or any of the
  `SpringOpenApi*.groovy` Gradle files.
- No `build.gradle` change to the hello example, the
  pagination example, or the build-plugin.
- No new module, no new dependency, no new file other than
  this dev-log.

## What "execute on it" would look like (next session, if approved)

A future session that wants to implement this design would:

1. **Add a `controllers` DSL field to the build-plugin's
   `staticOpenApi { }` extension.** Type
   `ListProperty<String>` (FQCNs), default empty. Pass through
   `SpringOpenApiTask` → child JVM as `--controllers
   a,b,c` (comma-separated).
2. **Add a `--controllers` CLI arg to `SpringOpenApiMain`.**
   The new arg is parsed alongside `--main-class` and
   `--bean-factory`. Each FQCN is registered via
   `ctx.register(Class.forName(fqcn))` before `ctx.refresh()`.
3. **Replace the build-plugin's `StubbingListableBeanFactory`
   with the ~15-LOC `NullInjectingBeanFactory`.** Keep the
   `StubbingWebApplicationContext.createBeanFactory()` API
   stable so the child JVM boot path is unchanged. Drop the
   `StubbingDataSource` / `StubbingConnection` /
   `EvictingPostProcessor` inner class. Drop the
   `realBeanPrefixes` constructor argument.
4. **Drop the system-property belt and
   `spring.autoconfigure.exclude` list from
   `SpringOpenApiMain.applyStartupSideEffectSuppressions()`.**
   The hello example's autoconfig is small enough that none
   of those are needed. Keep the `MockServletContext`
   binding (still needed — see Session 2's "No ServletContext
   set" blocker for the `resourceHandlerMapping` bean).
5. **Test the new path end-to-end.** Run
   `:examples:pagination:spring-service:generateOpenApiDocsStatic`
   (or whatever the task name becomes) and verify the
   produced `openapi.json` contains the pagination example's
   controllers (and the hello example's `HelloController`,
   unless open question resolution #ii is implemented).
6. **Update the `staticOpenApi` DSL docs** in
   `build-plugin/README.md` (the "Static OpenAPI spec
   generation" section that's already been deferred from
   Sessions 3-5).

## Risks and unknowns

- **The hello example's `HelloController` is a real bean**
  in the new context. If the open question is resolved as
  "(i) accept it," the produced spec will include
  `paths./api/hello.get` from the hello example alongside
  the target project's endpoints. Downstream consumers may
  or may not care.
- **The hello example's `build.gradle` currently has the
  `archipelago.spring-service-openapi` plugin commented
  out** (line 10, visible in
  `examples/hello/spring-service/build.gradle`). It also
  has a typo on line 22 (`com.archipelago.hello.example.HelloApplication`
  should be `com.archpelago.example.hello.HelloApplication`),
  flagged in Session 10 as out-of-scope. The new approach
  needs the hello example's `springdoc-openapi-starter-webmvc-ui`
  dep to be active (uncommented) for Springdoc's
  `OpenAPIService` bean to be registered in the child JVM.
  Re-enabling the plugin is a prerequisite.
- **The hello example's `application.yml` (or equivalent)
  may not exist** — I didn't see it in the file listing
  for `examples/hello/spring-service/src/main/resources/`
  in the latest environment scan. If the hello example has
  no `application.yml`, the child JVM's context refresh
  may fail at the `PropertySourcesPlaceholderConfigurer`
  `@PostConstruct` step (or it may not, depending on
  Spring Boot 3.4's defaults). Need to verify before
  implementation.
- **The target project's `@ComponentScan` may pull in
  unintended beans** if option (a) from step 2 is chosen.
  The recommendation is option (b) — explicit
  `ctx.register(...)` for each controller FQCN — which
  avoids this risk. But option (b) requires the consumer
  to enumerate the controllers in the `staticOpenApi { }`
  DSL, which is a small but real boilerplate cost.
- **The `examples/openAPI-service/` module the user has
  already created** is named with a typo (`archielago` not
  `archipelago`). I haven't read it beyond confirming it
  has a copy of the current `StubbingListableBeanFactory`
  (under package `com.archielago.openAPI`). If the new
  approach is adopted, this module is the natural place
  to land the implementation, but the package name and
  module name should probably be fixed first
  (`openapi-service` and `com.archipelago.openapi`).
  That fix is out of scope for this session.

## Recommended next steps (deferred until the user picks this up)

1. **Confirm the design** — the user should sanity-check
   the "Springdoc never invokes the controller's methods"
   premise against their own reading of the
   `OpenAPIService.build(Locale)` code path. If Springdoc
   DOES invoke controller methods (e.g. to evaluate
   `@PreAuthorize` expressions or to read
   `@ResponseStatus` codes), the design needs revision.
2. **Resolve the "exclude the hello controller" open
   question** — pick (i), (ii), or (iii). The
   recommendation is (ii).
3. **Resolve the "classpath scope" open question** (refinement
   2 above) — pick (a) target project's full
   `runtimeClasspath` or (b) only the controller's `.class`
   files. The recommendation is (a).
4. **Verify the hello example's runtime readiness** — does
   it have a working `application.yml`? Are the
   `springdoc-openapi-starter-webmvc-ui` and
   `spring-boot-starter-web` deps active?
5. **Fix the `examples/openAPI-service/` module's typo**
   (out of scope for this session; in scope for the
   implementation session if it lands there).
6. **Implement the design** as a single coherent PR: new
   factory + DSL field + CLI arg + drop the
   system-property belt + verify the existing
   `:examples:pagination:spring-service:generateOpenApiDocsStatic`
   task still works (it may not, if the design breaks
   backward compatibility with the existing
   `StubbingListableBeanFactory` chokepoint behavior).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-hello-base-approach.md` | 2026-08-10 15:18 | New. Documents the "use hello example as the static-spec child's base context, add target project's @RestController classes to the classpath, inject null for unresolvable field lookups" approach. Design document only — no code changes ship from this session. |
