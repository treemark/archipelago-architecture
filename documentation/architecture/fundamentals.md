# Architecture Fundamentals

## The Archipelago Metaphor

The architecture takes its name from the **archipelago pattern** - a collection of islands (deployable containers) that are operationally independent yet part of a coherent whole.

## Framework values

Software is shaped by the shared values of its designers. To guide
the work, the team needs to agree on the terminology and evaluate
the trade-offs between opposed approaches. There is no absolute
right answer; the framework does not assert that any of these
opinions is universally correct. Each opinion names a default
position the framework takes, plus the trade-off that would
justify deviating from it. A change that violates an opinion
should either be rejected or accompanied by a written
justification of the trade-off it accepts (see AGENTS.md
§"Architectural values"). The values are the source of truth
for the framework's *opinions*; the in-depth sections in
`Key Principles` below are the source of truth for the
*mechanisms* that put the opinions into practice.

### Modularity over monolithic (the archipelago pattern)

**Framework opinion.** The framework favors small, modular,
layered monoliths with minimal external dependencies — the
**islands**. Avoiding the *distributed monolith* is of paramount
importance. This is achieved by avoiding synchronous calls
between islands wherever possible, and by relying on
asynchronous data replication powered by change data capture.

- **Modularity position.** Monolithic architecture is the
  natural outcome of a lack of modularity in software design.
  If a group of business functions cannot be developed,
  branched, tested, deployed, and operated independently from
  the larger body of work, then it is not a modular design.
  Modules should keep their internal complexity hidden behind
  well-defined abstraction layers. Independent, decoupled
  solutions are favored over dependencies on existing
  components. All components (UI, service, backend, cloud
  services) of a module should be contained in an individual
  source code repository and be deployable to the cloud in an
  automated way. This is arguably our most important value.
- **Monolithic position.** A monolithic architecture reduces
  operational complexity by consolidating all functionality
  into a single deployable unit. There is no network latency
  between components, no distributed transaction coordination,
  and no versioning mismatches between services. Debugging is
  simpler because the entire call stack is visible in one
  process. For smaller teams or early-stage products, the
  overhead of maintaining multiple repositories, CI/CD
  pipelines, and service meshes often outweighs the
  theoretical benefits of modularity. A well-structured
  monolith with clear internal boundaries can be modularized
  later when the need arises.

### Functional organization over taxonomic organization

**Framework opinion.** Code is organized by type at high levels
(framework tier names like `react-lib`, `spring-lib`, `pulumi`)
and by feature/function at low levels (per-business-domain
folders like `billing/`, `auth/`). The combination is more
navigable than either extreme; pure taxonomic organization
scatters feature-related code across many directories, and
pure feature organization hides the framework's tier structure
from new readers. See
[Functional Organization: Type at High Levels, Feature at Low Levels](#functional-organization-type-at-high-levels-feature-at-low-levels)
below for the in-depth treatment and the implementation rules.

- **Functional organization position.** Code should be organized
  by its function rather than its type. Package structures
  should group together code based on what business function
  it provides, not what kind it is. This keeps the classes
  that deliver a feature near each other, aiding in
  readability. If you find all your controllers going in one
  folder, and all your services in another, then you have
  violated this principle.
- **Taxonomic organization position.** Organizing code by type
  (controllers, services, repositories, models) provides
  consistency and predictability across the codebase. New
  developers immediately know where to find any component —
  all controllers are in one place, all services in another.
  This approach promotes reuse of patterns and makes it easier
  to enforce architectural layers. Cross-cutting concerns like
  logging, validation, or caching can be applied uniformly to
  all components of a given type. When a feature spans
  multiple layers, developers are forced to understand the
  full architectural stack rather than remaining siloed in a
  feature folder.

### Consumer-isolation principle (libraries must not reference concrete consumers)

**Framework opinion.** A library under `core/` must not
reference any concrete instantiation in `examples/` from its
shipped artifacts — code comments, Javadoc/TSDoc, test
fixtures, or READMEs. The dependency direction between
`core/` and `examples/` is one-way (examples depend on core;
core never depends on examples), and the reference surface
must respect that direction. A consumer of `core/spring/form`
pulling the library into their own archipelago-based monorepo
does not have `examples/seashell-island/` on their classpath;
a Javadoc reference from `FormExceptionHandler` to
`examples/seashell-island/.../PaginationExceptionHandler.java`
points to code that doesn't exist for them.

What "shipped artifact" means: anything that ends up in the
published library. Source files, source comments, Javadoc,
TSDoc, test fixtures, README files in the library's
directory, and generated artifacts. What "reference an
example" means: any text in a shipped artifact that names a
path under `examples/`, an entity or file inside an
`examples/` directory, or any other example-specific
identifier. The replacement text describes the concept
without naming a specific consumer's file path. Example:

- ❌ Javadoc: `@see examples/seashell-island/.../ShellFormMetadata`
- ✅ Javadoc: `@see the seashell form consumer for an example of a binomial-nomenclature renderer`

References from `core/` to a specific consumer's filesystem
layout are reviewed and removed at every code review.
`grep -r 'examples/' core/` returning zero hits is the
acceptance criterion for the principle.

### Library version drift over central pinning (limits cross-island blast radius)

**Framework opinion.** At both the SPA tier and the BFF
tier, islands should be free to consume shared horizontal-
feature libraries at the version each island pins. Centralized
version-sync mechanisms (a monorepo whose `package-lock.yaml`
pins every workspace's React, a shared `singleton: true`
map in a federation runtime, a single shared-config object
applied at build time) force every consumer into
one version pair and turn a library update into a multi-island
coordinated migration. The framework prefers mechanisms that
let each island pin its own versions and distribute *types*,
not *runtime resources*.

The motivating principle: a change to a horizontal feature
(e.g. `core/react/notifications`) should have a blast radius
roughly equal to the number of islands currently consuming it,
plus any cross-island contract test — not a globally
synchronized bump of a shared load-bearing object.

Both tiers apply:
- **SPA tier.** Each island's `package.json` resolves its
  own React, MUI, and `core/react/<horizontal>` pins. The
  atoll host's chrome and the islands consume horizontal
  libraries as independently-versioned npm packages, not
  as shared runtime modules.
- **BFF tier.** Each island's Spring service resolves its
  own `core/spring/...` Maven coordinates. The atoll BFF
  and each island BFF consume the artifact as independently-
  versioned libraries. A change in `core/spring/authentication`
  does not require a synchronized bump of every consumer's
  BFF.

- **Drift-tolerant position.** Each consumer's library
  version is its own concern. Two islands can run on
  `core/react/notifications@1.x` and `@2.x` simultaneously;
  the cross-island contract is enforced through distributed
  *types* (or `GET` payloads with a pinned compatibility
  shape), not through version pinning.
- **Central-pin position.** Monorepo tooling, dependency
  managers, and federation runtimes enforce global version
  sync. One upgrade touches the whole system coherently and
  contract variance cannot lurk between versions. The cost:
  a library change becomes a coordinated multi-island
  migration, and one slow consumer can block every other.

The framework's anti-distributed-monolith principle
("Modularity over monolithic" above) names operational
independence. This value extends the same independence to
*library* independence: an island owns its deploy *and* its
library pins. The same logic justifies atoll/island
separation via iframe- or web-component-mount rather than a
runtime-federation boundary that would force a shared React
tree (see "Vertical features and horizontal features" above
for the related rule on horizontal-feature scope).

**API surfaces this value permits:**
- A contract-only seam library whose role is to publish
  type shapes (a `postMessage` envelope, the auth SPI
  payload shape) without inviting shared-runtime import.
- A test seam that exercises every island's pinned version
  of a horizontal library against the same canonical
  contract.

### Generator-mediated cross-tier coupling (single language per tier module)

**Framework opinion.** A `core/<tier>/<horizontal>` module
contains code in **one language only** — the language its
tier name implies (TypeScript for `core/react/...`, Java
for `core/spring/...`). Cross-tier type sharing goes
through a **generator**. The **backend is the source of
truth**; the **frontend consumes the generated native-
language objects**. A `core/react/` module never `import`s
a Java class; a `core/spring/` module never `import`s a
TypeScript type.

- **Generator-mediated position.** The BFF defines the
  wire shape once (a Java POJO, an OpenAPI schema
  fragment, a `build-plugin` entry) and the
  typescript-client-plugin produces the matching TS type
  into a TS-only module under `core/react/`. The TS
  object is native to its module (its own JSDoc, its own
  tests, its own review surface), but the shape itself
  is owned by the backend. A change to the Java shape
  is one PR; the regenerated TS is a follow-up. The
  framework's existing
  [`dev-log/openapi-static-gen/`](../../dev-log/openapi-static-gen/)
  records the codegen workflow; this value states the
  workflow as an **architectural rule**, not an
  implementation choice.
- **Polygot-module position.** A module that `import`s
  across tier boundaries — a `core/react/` module that
  reaches into a Java classpath jar — couples two
  languages into one module's type-check, build graph,
  and review surface. Direct cross-tier imports are
  sometimes the path of least resistance (one statement;
  no codegen pipeline). The framework's tier-name
  convention (this file §"Key Technologies" note:
  "Module and submodule names explicitly reflect the
  technology they use … technology-specific names prevent
  naming conflicts and make the tech stack of each
  module unambiguous") no longer holds for the mixed-
  language module, which sits awkwardly alongside
  single-language ones and forces every build-tooling
  decision to special-case it.

The generator direction is **backend → frontend**. The
canonical case is the SPA's `/api/atoll/me`-related
types and any cross-island postMessage envelope whose
shape originates on the BFF. The reverse direction
(SPA-defined shape imported by the BFF) does not occur
in the framework: the BFF is the source of truth for wire
shapes; the SPA is the consumer.

**API surfaces this rule permits.**

- A TS type in `core/react/<horizontal>/` whose source
  of truth lives in `core/spring/<horizontal>/` via
  OpenAPI codegen. Hand-written SPA code imports the TS
  type as if locally written.
- A Java POJO annotated for OpenAPI exposure that
  fronts the wire shape; the matching TS type lands in
  the SPA's `core/react/<horizontal>/` module.
- A `build-plugin` task that runs the codegen step
  inside the consumer's `pnpmBuild` /
  `./gradlew assemble` so the generated TS is
  reproducible from source.

**Cross-references.** The new value "Library version
drift over central pinning" immediately above endorses
a *contract-only seam library* — the pattern this rule
describes. The "Consumer-isolation principle" restricts
what `core/` may import from `examples/`; this rule
extends the same restrictiveness to cross-tier imports
within `core/`. The "Functional organization over
taxonomic organization" value places tier names at high
levels; this rule states the consequence — the module's
tier name implies its language.

### TDD: integration tests within an island over pure unit tests with mocks

**Framework opinion.** Tests inside an island should exercise
the business function "full stack" from the API boundary to
the database. Mocks are reserved for *external* dependencies
(third-party APIs, message brokers, the framework's own
side-effects); mocks of classes *inside the same island* are
a regression risk because they validate the call sites but
not the actual behavior of the mocked code. When a function
needs a database, the test should use a containerized database
representative of production — see the framework's
`TestcontainersSupport` (the `:core:spring:jpa` JPA lib ships
a `TestcontainersSupport` composed annotation; a non-JPA
island wires its own equivalent).

- **Integration-tests-within-an-island position.** To leverage
  the benefits of TDD, we should write tests that exercise a
  business function end-to-end. If we mock all interactions
  within a code base, we lose the ability to test unexpected
  regressions between components. External dependencies
  should be mocked out in unit tests, but tests that mock
  components within the same island are only as good as our
  assumptions of the mocked calls, and by definition cannot
  reveal an unexpected regression.
- **Pure-unit-tests-with-mocks position.** Pure unit tests with
  mocks provide fast, deterministic, and isolated test
  execution. When each unit is tested in complete isolation,
  failures pinpoint the exact component at fault rather than
  requiring investigation across an entire call stack. Mocked
  dependencies allow testing of edge cases and error
  conditions that are difficult to reproduce with real
  integrations. Tests run in milliseconds rather than seconds,
  enabling rapid feedback during development. Database state
  management, test data setup, and cleanup become non-issues.
  Teams can parallelize test execution without worrying about
  shared state or resource contention. The discipline of
  mocking also forces developers to design loosely coupled
  interfaces.

### Strong typing over weak typing

**Framework opinion.** The upfront cost of developing
strongly typed code is worth the long-term improvement in the
system's viability. Even a statically typed language can host
weakly-typed APIs (e.g. methods that take `Object` or
`Map<String, Object>` to defer a type decision to runtime) —
the framework rejects this pattern. Every public method
should declare its input and output types so the compiler
catches type errors at compile time, and so static analysis
can verify the call graph without a running JVM.

A weakly-typed API is a code smell because:

- It pushes type decisions from compile time to runtime, where
  the only safety net is a unit test.
- It hides the operation's real signature from readers
  (the IDE cannot show "this method takes a `SeaShell`" if the
  method is declared as `Object`).
- It forces every call site to know the runtime contract by
  heart, which makes refactoring a high-risk operation.
- It is the gateway to "weakly-typed facades over
  strongly-typed operations" — see the historical
  `core.spring.VersionApplier` / `core.form.FormVersionApplier`
  helper classes that wrapped `entity.setVersion(uuid)` in a
  static method whose second parameter was `Object` so a
  runtime `instanceof` check could fire. Those classes were
  removed in the `forms-end-to-end-plan.md` "Framework
  follow-up" cleanup because they violated this value. The
  call site `entity.setVersion(form.getVersion())` is
  strongly typed and the compiler verifies both sides.

- **Strong-typing position.** Code that clearly defines its
  input and output data is self-documenting. Even using a
  statically typed language, it is possible to write APIs
  that are weakly typed in nature. Code whose operations are
  only visible at runtime is challenging to debug, extend, and
  maintain. Strong typing also enables the compiler to catch
  type errors at compile time, and greatly aids in static code
  analysis, a vital tool for maintaining large codebases.
- **Weak-typing position.** Weak or dynamic typing enables
  rapid prototyping and flexibility in evolving systems. APIs
  that accept generic structures (maps, dictionaries, JSON
  objects) can adapt to new requirements without breaking
  changes or version bumps. Duck typing allows polymorphism
  without the overhead of defining interface hierarchies. In
  data-heavy applications, forcing rigid type definitions on
  every payload creates boilerplate and slows development.
  Runtime validation can catch type errors while preserving
  flexibility. Many successful systems (Python, JavaScript
  ecosystems) demonstrate that weak typing does not preclude
  building reliable, maintainable software when paired with
  good testing practices.

### Single responsibility over class overloading

**Framework opinion.** The benefits of single responsibility
win out over the convenience of avoiding a separate file.
Every class should have only one reason to change. A class
that wraps a single strongly-typed call (e.g. an applier
helper) is overloading the class concept with what is really
an inline operation; the wrapping has no semantic value, the
line count is the same as the inlined call, and the type
information gets pushed out of the compiler's reach.

- **Single-responsibility position.** There should not be more
  than one reason for a file to change. In other words, every
  class should only have one responsibility. This is closely
  related to interface segregation and functional
  organization. Overloading a class with more than one
  function leads to unnecessary dependencies, wasted database
  access, inflexible designs, and bloated all-in-one "utility"
  classes. Classes and files that fulfil multiple
  responsibilities cause more merge conflicts between
  developers and increase the risk of introducing bugs.
- **Overloading position.** Pragmatic overloading of
  responsibilities reduces the proliferation of classes and
  simplifies navigation through the codebase. A class that
  handles closely related operations provides cohesion and
  reduces the cognitive load of understanding many small,
  single-purpose classes. Over-application of single
  responsibility leads to "class explosion" where trivial
  operations each get their own abstraction, requiring
  developers to trace through more files to understand a
  simple workflow. Transaction boundaries, caching, and error
  handling are often cleaner when managed by a single
  coordinating class rather than spread across many
  narrowly-scoped components.

### Consumer-driven APIs over resource-driven APIs (BFF)

**Framework opinion.** Many client-specific interfaces are
better than one general-purpose interface. It is worth
creating more targeted endpoints, rather than trying to reuse
an existing generalized one. The Backend-for-Frontend
pattern is the operational expression of this value: each
front-end component gets a dedicated BFF that aggregates
downstream services, transforms the data into a
client-optimal format, and handles client-specific concerns
like pagination, caching headers, and response shaping. See
[Backend for Frontend (BFF) / Interface Segregation](#backend-for-frontend-bff--interface-segregation)
below for the in-depth treatment, the per-tag SDK generation
flow, and the RPC-style-over-REST position.

- **Resource-driven position.** Front-end elements are not
  coupled to the backend. Microservices should expose
  reusable, fine-grained endpoints for the front end to
  combine to assemble the data needed for a user interface
  component.
- **Consumer-driven position.** The consumer-driven API, often
  referred to as the Backend-for-Frontend (BFF) pattern,
  advocates that each front-end / consuming component should
  have its own dedicated backend service. Mobile apps, web
  SPAs, and third-party integrations have fundamentally
  different data needs, latency tolerances, and authentication
  models. A BFF aggregates multiple downstream services,
  transforms data into client-optimal formats, and handles
  client-specific concerns like pagination, caching headers,
  and response shaping. This prevents the backend API from
  becoming bloated trying to satisfy many different consumers.
  It also provides a strongly typed signature for automated
  testing and keeps the number of calls needed to render a
  component low.

### Local development over cloud development

**Framework opinion.** A module should be runnable in a local
environment directly from source code. A product that can
be developed, tested, and debugged locally is far more
efficient to build than one that requires cloud-based
integration environments — local iteration is faster, the
debugger is closer to the code, and the engineer does not
have to share a finite set of cloud resources with the rest
of the team. When a feature genuinely cannot be developed on
local hardware (e.g. it needs real cloud-managed message
queues or production-scale data volumes), the framework
allows per-developer ephemeral cloud resources deployed via
the island's own IaC; the bar is "the engineer can run the
test loop on their laptop", and only when that bar cannot be
met do we provision cloud resources.

- **Local-development position.** A module should be able to
  launch in local environments easily and directly from a
  source code repository. A product that can be deployed,
  developed, tested, and debugged in a local environment is
  far more efficient to build than one that requires costly
  cloud-based integration environments. It also ensures we
  are building modules that are efficient enough to run on a
  developer's limited CPU and memory resources.
- **Cloud-development position.** Cloud-based development
  environments ensure parity with production and eliminate
  "works on my machine" issues. Modern cloud services
  (managed databases, message queues, serverless functions,
  ML inference) cannot be fully replicated locally.
  Developing against cloud environments exposes integration
  issues early and prevents surprises during deployment.
  Ephemeral cloud dev environments can be spun up with
  production-like data volumes and service configurations
  that would overwhelm local machines. Remote development
  tools (Codespaces, Cloud9, remote containers) provide
  consistent, powerful environments without requiring
  developers to maintain complex local setups or expensive
  hardware.

### Vertical features and horizontal features

**Framework opinion.** Vertical features are a business
functions delivered end-to-end across the layers. 
Horizontal features are cross-cutting concerns like authentication
authorization, logging, monitoring, transactional control,
pagination, validation. These are *not* in contention — they serve
different purposes and should not be mixed in the same code. The opinion
the framework takes is on the *organization* of horizontals:
a horizontal feature should be kept as generic as possible
and applicable to a wide range of verticals. Horizontals are
strong candidates for inclusion as core libraries in the
framework (the form contract, the pagination contract, and
the openapi static generation are all horizontals that live
in `core/`).

- **Vertical features.** Features that cut a slice across the
  layers of an application to deliver a business function
  (e.g. "submit an order", "approve an expense",
  "view a seashell").
- **Horizontal features.** Features that cut across vertical
  features, such as authorisation, logging, monitoring,
  transactional control, pagination, and validation.

### Decoupled code over coupled code (with a documented exception)

This is the YAGNI counterweight to the *Modularity* and
*Consumer-driven APIs (BFF)* values above: those say decoupling
is good; this one says decoupling is only good when the
alternative implementation actually exists (or is credible
enough that planning for it now is cheaper than paying for it
later).

**Default rule: decouple when an alternate implementation
exists or is on the roadmap.** The framework prefers to depend
on the abstraction rather than the concrete in two ways:

- *Injected interfaces.* A constructor- or setter-injected
  field typed as an interface, not a concrete class. A test
  or alternate runtime substitutes the implementation without
  touching the call site.
- *Annotation-driven policy with an interceptor or AOP
  advice.* The call site names the *what* (the role required,
  the event to publish, the cache key) and the interceptor
  applies the *how*.

A canonical example of the second form is role-based access
control. An `@RequiresRole("admin")` annotation, evaluated by a
Spring Security filter chain or a custom AOP advice, lets the
business code declare *what role is required* without naming
the mechanism (the LDAP backend, the in-memory map, the
OAuth-claims adapter, the test fake). When the auth backend is
swapped — or a test substitutes a `StaticRoleResolver` for the
production `LdapRoleResolver` — the business code is unchanged.
AOP is the right tool here because the cross-cutting concern
genuinely cuts across many call sites, the alternative
implementation is real, and the annotation is short and local
enough that the magic at the interceptor boundary is
acceptable.

**Documented exception: couple when there is exactly one
implementation and the decoupling mechanism obscures the call
site.** A canonical example is transaction management via
`@Transactional` versus an explicit `TransactionTemplate`. The
Spring team ships both. The framework prefers
`TransactionTemplate` here because:

- there is exactly one transaction manager in the system, so
  the decoupling is speculative;
- AOP cannot intercept self-invocations within a bean, so
  `@Transactional` silently no-ops in some patterns and the
  failure mode is data loss;
- pointcut evaluation has a measurable cost on the hot path;
- class-level or superclass-level `@Transactional` annotations
  move the transaction boundary away from the code that owns
  the boundary, which makes the call site harder to read.

The same logic applies to any horizontal where there is one
implementation, the cross-cutting concern is best read in line
with the call, and a future alternate implementation is not on
the roadmap. Logging and metrics emission are usually in this
category — the framework's `core:spring:monitor` and
`core:spring:logger` libs prefer explicit calls over annotation
magic for this reason.

- **Decoupled-code position.** Favors injected interfaces
  (constructor- or setter-injected fields typed as an
  interface, not a concrete class) and annotation-driven policy
  enforced by an interceptor or AOP advice, so the call site
  names the contract rather than the implementation. The
  decoupling earns its keep when an alternative implementation
  exists or is on the roadmap.
- **Coupled-code position.** Favors depending on the concrete
  implementation directly when no alternate implementation is
  expected. Enforcing decoupling for every injected service
  bloats the code base with interface definitions and
  indirection layers that exist only to satisfy a hypothetical
  future need.



## Module Types

| Type | Description                                                                                                                                    |
|------|------------------------------------------------------------------------------------------------------------------------------------------------|
| **Islands** | A collection of deployable containers containing React frontend, Spring backend, and infrastructure components (databases, caches, etc)            |
| **Libraries** | Shared code that runs inside islands, providing business logic that needs to be shared between islands. These can be React, Spring or Pulumi IaC. |
| **Containers** | Deployable Docker containers - can be frontend (React) or backend (Spring) applications.                                                        |
| **Infrastructure as Code** | Pulumi IaC code that defines cloud infrastructure (VPC, clusters, services) for other containers.                                              |

Each module type has a corresponding **Gradle plugin** (defined in build-plugin) that handles:
- **Build**: Compilation, testing, packaging conventions
- **CI/CD**: Release workflows, version management, Docker image publishing
- **Deployment**: Infrastructure provisioning, container deployment, health checks

### Container Structure

Each container is a deployable Docker image. The architecture supports two types of containers:

- **React Container**: Frontend application (React) - built with the `archipelago.react-container` plugin
- **Spring Container**: Backend application (Spring/Java) - built with a corresponding Spring container plugin

**Gradle plugins for containers** (defined in build-plugin):
- `archipelago.react-container` - Builds and packages React applications for Docker deployment
- Spring container plugins follow the same pattern

These plugins handle Node/npm builds, Docker image naming, and packaging for deployment.

### Library Structure

Libraries contain shared code that runs inside containers. They can be:
- **React Libraries**: Shared React components and hooks
- **Spring Libraries**: Shared Java business logic
- **Pulumi Libraries**: Shared Pulumi patterns

**Gradle plugins for libraries** (defined in build-plugin):
- `archipelago.react-lib` - Standardizes React library structure and publication
- `archipelago.spring-lib` - Standardizes Spring library structure and publication
- `archipelago.pulumi-lib` - Standardizes Pulumi library structure and publication (shared Pulumi patterns, reusable components)

These plugins handle versioning, publication, and consumption conventions.

### Infrastructure as Code Structure

Infrastructure as Code (IaC) modules contain Pulumi code that defines cloud infrastructure for other containers. This includes:

- **VPC and networking**: Virtual networks, subnets, security groups
- **Container orchestration**: ECS/Fargate clusters, Kubernetes clusters
- **Managed services**: Databases (RDS, DynamoDB), caches (ElastiCache), queues (SQS)
- **Public endpoints**: ALB, API Gateway, CloudFront distributions

**Gradle plugin for IaC** (defined in build-plugin):
- `archipelago.pulumi` - Handles Pulumi stack lifecycle: stack management, deployments, and infrastructure definitions

This plugin enables each island to define its own infrastructure alongside its containers, providing self-contained deployment.

### Island Structure

Each island module contains one or more submodules.

```
island/
├── react-lib/            # Shared React components (archipelago.react-lib)
├── react-container/      # React Container (archipelago.react-container)
├── spring-lib/           # Shared Spring logic (archipelago.spring-lib)
├── spring-container/     # Spring Container (archipelago.spring-container)
├── pulumi-lib/           # Shared Pulumi patterns and reusable components (archipelago.pulumi-lib)
└── pulumi/               # IaC stack: VPC, messaging, deploys containers (archipelago.pulumi)
```

**Gradle plugins for Islands** (defined in build-plugin):
- `archipelago.island` - Organizes island structure with all component types, coordinates builds across all submodules

This plugin orchestrates builds across all submodule types (react-lib, spring-lib, react-container, spring-container, pulumi-lib, pulumi) to create a complete island package.

These plugins standardize naming, build, structure, and deployment conventions.

## Key Principles

### Framework, Not an Application

This repository is a **framework** — analogous to Spring or React — intended to be consumed as a set of libraries and plugins by downstream implementation repositories. It is not an application.

- **Islands in this repository are for demonstration only.** Any island defined here must be a minimal "hello world" or reference example that illustrates framework usage, not a real feature implementation.
- **No implementation-specific logic belongs here.** Business domains, product features, RBAC rules, authentication strategies, and other application concerns must live in consumer repositories that depend on this framework.
- **All libraries and plugins must remain generic.** Future framework capabilities (e.g., authentication, RBAC, multi-tenancy) should be designed as modular, configurable libraries — not opinionated implementations. Consumer repositories provide the implementation specifics.
- **The shell island (TBD) and any other shared-infrastructure islands in this repo follow the same rule** — they exist only to demonstrate the framework pattern, not to serve as production shared infrastructure.

This boundary ensures the framework remains reusable across diverse implementations without accumulating application-specific coupling.

### Operational Independence
Each island is a complete, independently deployable sub-application. Islands do not depend on other islands being available to function.

### Async Communication Over Sync Coupling
This rule applies at the **island-to-island boundary**. Synchronous communication within an island (e.g., a React container calling its own Spring container via the BFF pattern) is permitted and expected.

For cross-island communication, avoids the "distributed monolith" anti-pattern by:
- **Change Data Capture (CDC)** for data replication
- **Async messaging** for inter-island communication
- No synchronous REST/RPC calls between islands

### Shared Logic = Libraries
When business logic must be shared across islands, it lives in **libraries** that are bundled into the island containers - not as shared services.

### Backend for Frontend (BFF) / Interface Segregation
The architecture embraces the **Backend for Frontend** pattern ([also known as interface segregation](https://en.wikipedia.org/wiki/Interface_segregation_principle)), which states that it is better to have many consumer-specific APIs than one general-purpose API. Each island exposes its own curated API surface tailored to its specific consumers rather than aggregating everything into monolithic backends.

Within an island, the React container communicates synchronously with its own Spring container via the BFF API. This is a standard tiered architecture (Controller → Service → Repository) scoped to the island boundary.

#### RPC-Style APIs over REST/CRUD

BFF APIs in Archipelago favor **RPC-style operations** over generic REST/CRUD endpoints. This is a deliberate design choice:

- **REST/CRUD endpoints leak backend structure.** A `GET /users/{id}` or `PUT /orders/{id}` exposes the shape of backend data models directly to the frontend, creating tight coupling between the UI and the persistence layer.
- **RPC-style endpoints express intent.** Operations like `submitOrder`, `approveExpense`, or `getUserDashboard` describe *what the consumer needs to do*, not *how the backend stores data*. This decouples the UI from backend implementation details and makes APIs easier to evolve independently.
- **Generated stubs reinforce this.** OpenAPI specs describe operations and their contracts; generated TypeScript RPC stubs on the frontend consume these as typed function calls, not raw HTTP verbs.

This pattern is facilitated in Archipelago through:
- **[OpenAPI Specifications](https://learn.microsoft.com/en-us/azure/architecture/patterns/backends-for-frontends)**: Each service container generates and publishes its OpenAPI spec, documenting the exact API contract
- **Client-side RPC Stubs**: React containers consume these OpenAPI specs to generate type-safe RPC-style stubs, enabling seamless communication without manual API integration

By treating each island as its own BFF, the architecture prevents:
- Bloated APIs with endpoints that don't belong to any consumer
- Coordination overhead between teams owning different UI experiences
- Tight coupling through shared general-purpose endpoints
- Backend data model leakage through CRUD-style endpoints

See also:
- [Backends for Frontends Pattern - Azure Architecture Center](https://learn.microsoft.com/en-us/azure/architecture/patterns/backends-for-frontends)
- [Backend for Frontend in Monorepos: Best Practices](https://www.paulserban.eu/blog/post/backend-for-frontend-in-monorepos-best-practices-and-strategies/)
- [Interface Segregation for Microservices APIs](https://www.nilus.be/blog/interface_segregation_for_microservices_apis/)

### Functional Organization: Type at High Levels, Feature at Low Levels
Code should be organized by **type** at high levels (to provide orientation and context) but by **feature/function** at deeper levels (to keep related code together).[^1]

This hybrid approach combines the best of both worlds:
- **High-level structure by type**: At the top level, directories like `react-lib/`, `spring-lib/`, `pulumi/` quickly convey what categories of components exist
- **Deep-level structure by feature**: Within each library or container, code groups by feature (e.g., `auth/`, `billing/`, `users/`) rather than technical layer

Research supports this pattern — feature-based organization "scales better in larger codebases" and "tells a story" about the application.[^1] [^2]

**Implementation in Archipelago**:
- Each island contains multiple submodule types (`react-lib`, `spring-lib`, `pulumi`, etc.) — the type-based high level
- Within each submodule, code is organized by feature/domain (e.g., `spring-lib/src/main/java/com/archipelago/spring/billing/`, `spring-lib/src/main/java/com/archipelago/spring/auth/`)
- This keeps all code for a feature — models, services, validators — bundled together, while still providing type-based conventions at the appropriate level

The alternative (organizing exclusively by type like `controllers/`, `models/`, `validators/`) scatters feature-related code across many directories, making navigation harder as the codebase grows.[^1] [^3]

> **Note**: Some advocate for flat directory structures, relying on editor search and symbol navigation over folder hierarchy. This works well in small codebases but doesn't scale to the module complexity of an archipelago implementation, where clear type-and-feature organization is essential for navigating across many islands and submodules.

See also:
- [Structure by Type vs Feature](https://dev.to/jesterxl/code-organization-in-functional-programming-vs-object-oriented-programming-79i)
- [The Life-changing Magic of Feature-Focused Code Organization](https://dev.to/jamesmh/the-life-changing-and-time-saving-magic-of-feature-focused-code-organization-1708)
- [Package-by-Feature, Not Layer](http://www.javapractices.com/topic/TopicAction.do?Id=205)
- [A Front-End Application Folder Structure that Makes Sense](https://fadamakis.com/a-front-end-application-folder-structure-that-makes-sense-ecc0b690968b)

### Core as the Foundational Library Island

The `core` project is the **foundational library island** — it contains only library modules (`react-lib`, `spring-lib`, `pulumi-lib`) and does not define any containers or IaC stacks. It publishes shared libraries consumed by all other islands, establishing:

- Base framework versions (Spring, React, Pulumi)
- Shared domain models and cross-cutting concerns
- Common messaging contracts and event definitions

Shared runtime concerns that require containers (e.g., the master shell SPA that island UIs plug into) will be defined in a separate island, name to be determined.

Other islands consume `core` libraries as dependencies but do not depend on `core` being deployed or running.

## Why This Architecture?

| Problem | Solution                                                          |
|---------|-------------------------------------------------------------------|
| Distributed monolith | Operationally independent islands of related functions            |
| Tight coupling via REST | Change data capture, async messaging and locally replicated data. |
| Shared services become bottlenecks | Libraries embedded in containers                                  |
| Deployment dependencies | Independent island deployment                                     |
| Manual infrastructure | Pulumi IaC in each island                                         |
| Version drift across teams | Core island defines base versions                                 |

## Key Technologies

| Category | Technology |
|----------|------------|
| **Cloud** | AWS (initial), GCP, Azure (planned) |
| **IaC** | Pulumi (Java API) |
| **React (Frontend)** | React with OpenAPI specs + RPC stubs |
| **Spring (Backend)** | Spring Framework, Java |
| **Messaging** | Async, event-driven |

> **Note on naming**: Module and submodule names explicitly reflect the technology they use (e.g., `react-container`, `spring-lib`, `pulumi`). This is intentional — as the framework is designed to support additional technologies (e.g., Node.js backends, Angular frontends), technology-specific names prevent naming conflicts and make the tech stack of each module unambiguous.

## Glossary

Canonical definitions for the framework's deployment-unit
terminology. These terms are used in framework docs, dev-log
files, READMEs, and source comments throughout the
repository. Earlier uses of these terms in older dev-log
files may not match these definitions; the file
`dev-log/atoll/atoll-terminology-and-restructure-plan.md`
documents the terminology shift that landed on 2026-09-23.

| Term | Definition |
|------|------------|
| **Island** | A single domain application: a UI, a BFF, its data, and its IaC. Today's `core/` and `examples/` directories contain islands. The seashell-island is an island. |
| **Atoll** | A deployment unit that hosts a collection of islands. One atoll = one master SPA (the host) + the islands it hosts behind an iframe-mount seam + the horizontal concerns (auth, routes, chrome) that any deployment with multiple hosted islands needs. The metaphor is the literal one — a coral atoll is a ring of islands with shared lagoon. An atoll is not an island. |
| **Horizontal concern** | A pattern that crosses island boundaries inside one atoll: the iframe-mount coupling chrome in `core/react/atoll/`, the BFF-manifest-driven island registry, the `AuthProvider`-wraps-the-mount-boundary contract. Lives under `core/<tier>/<horizontal-name>/`. Generic across all atolls; not atoll-specific in the sense of "only one atoll uses this." |
| **Concrete instantiation** | A real, runnable example that exercises the framework's conventions. Lives under `examples/<name>/`. Concrete instantiations are reference implementations, not production targets. |
| **Seashell-island** | The concrete instantiation at `examples/seashell-island/`. The seashells-and-beaches domain, demonstrating `core/spring/pagination` + `core/spring/form` + `core/react/pagination` + `core/react/form` + the auth lib. |
| **Pacific-atoll** | The concrete atoll at `examples/pacific-atoll/`. The reference atoll that demonstrates how an atoll hosts islands (initially: seashell-island). Created in the 2026-10-07 pacific-atoll sessions; see `dev-log/atoll/pacific-atoll-example.md` for the master plan. |
