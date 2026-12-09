# Archipelago Architecture

**A framework for modular, operationally independent full-stack
applications — consumed as libraries and Gradle plugins, not run as an
application.**

Archipelago plays the role Spring plays for Java services and React
plays for the browser: it is a set of conventions, contracts, and
reusable libraries that downstream repositories build *on*. This
repository holds the shared libraries (`core/`), the Gradle plugin system
that governs how every island is built (`build-plugin/`), and reference
instantiations (`examples/`) that prove the conventions compose. Product
and business logic does not live here — it lives in consumer repositories
that depend on the published artifacts.

## Core concepts

| Term | Meaning |
|------|---------|
| **Island** | A single domain application: its UI, its BFF, its data, and its IaC. Independently developed, deployed, and scaled. |
| **Atoll** | A deployment unit that hosts a collection of islands behind one master SPA and one atoll BFF. |
| **Horizontal concern** | A cross-cutting capability shared across islands — pagination, forms, authentication, routing, atoll-shape coupling chrome. Lives under `core/<tier>/<horizontal>/`. |
| **Vertical feature** | A business function delivered end-to-end across the layers. Belongs in a consumer repository, not in `core/`. |

Full definitions: [`fundamentals.md` §Glossary](documentation/architecture/fundamentals.md#glossary).

## How it fits together

```
     atoll  ── master SPA + atoll BFF
       │
       ├── mounts each hosted island in an <iframe src={baseUrl}>
       │     └── manifest: GET /api/atoll/remotes → <AtollIslandsRouter>
       │
       └── island ── its own BFF ── its own data ── its own IaC
              └── consumes horizontals from core/ as libraries
```

- **Isolation by construction.** An atoll mounts each hosted island in an
  `<iframe>` with a sandbox allow-list. There is no shared React tree and
  no federation runtime, so every island pins its own React, router, and
  UI-library versions.
- **Data-driven discovery.** The atoll BFF serves the manifest of hosted
  islands and the SPA reads it at runtime. Adding an island is an
  artifact rebuild, not a route-table edit.
- **Generated contracts.** Each BFF owns its OpenAPI spec; the frontend
  consumes generated TypeScript client stubs. The backend is the source
  of truth for wire shapes.
- **Auth across the iframe boundary.** The atoll forwards its Bearer to
  trusted island iframes over `window.postMessage`, under an explicit
  origin allow-list.

Details: [frontend architecture](documentation/architecture/archipelago-frontend-architecture.md) ·
[Bearer-across-iframe protocol](documentation/architecture/auth-bearer-across-iframe.md)

## Repository layout

```
archipelago-architecture/
├── core/                       # Foundational library island (no containers)
│   ├── react/                  # Shared React libraries      (archipelago.react-lib)
│   │   ├── atoll/              #   iframe-mount chrome + BFF-manifest island registry
│   │   ├── authentication/     #   provider-agnostic SPA auth (+ google/ provider sibling)
│   │   ├── form/               #   form field renderers + renderer registry
│   │   ├── pagination/         #   MUI X DataGrid server-pagination wrapper
│   │   └── routing/            #   router-integration contracts (types only)
│   ├── spring/                 # Shared Spring libraries     (archipelago.spring-lib)
│   │   ├── atoll/              #   hosted-island descriptor + GET /api/atoll/remotes
│   │   ├── authentication/     #   auth SPI + filter chain (+ google/ provider sibling)
│   │   ├── form/               #   form wire shape, validation, exception envelopes
│   │   ├── jpa/                #   entity base class, UUID versioning, Testcontainers
│   │   ├── logger/             #   reserved: shared logging conventions
│   │   ├── mockdata/           #   test data generators
│   │   ├── monitor/            #   reserved: health, metrics, observability
│   │   ├── pagination/         #   JPA-agnostic pagination contract
│   │   └── web/                #   common web layer (OpenAPI configuration)
│   └── pulumi/                 # Shared Pulumi patterns       (archipelago.pulumi)
├── examples/                   # Concrete instantiations (reference islands)
│   ├── seashell-island/        # Paginated-table island; pagination + forms + auth
│   ├── pacific-atoll/          # Reference atoll hosting seashell-island
│   │   ├── atoll-react-ui/     #   master SPA (iframe-mount chrome + island registry)
│   │   ├── atoll-spring-service/ #  atoll BFF
│   │   └── dev-proxy/          #   local nginx dev proxy
│   ├── hello/                  # Hello-world reference island
│   └── openAPI-service/        # OpenAPI generation demo
├── build-plugin/               # Gradle plugins governing every island
│   └── src/main/groovy/com/archipelago/plugins/
│       ├── island/             #   archipelago.island, scaffoldIsland
│       ├── react/              #   archipelago.react-{lib,container}, client generators
│       ├── spring/             #   archipelago.spring-{lib,service}
│       ├── pulumi/             #   archipelago.pulumi
│       ├── publish/            #   PublishUtils + GitHub Packages publish plugins
│       ├── dockerimage/        #   archipelago.docker-image
│       ├── git/                #   GitSupport
│       └── shell/              #   ShellUtils
├── documentation/              # Architecture, development, module docs
├── dev-log/                    # Session progress files, grouped by feature
├── scripts/                    # AWS/Pulumi operator bootstrap (create-only)
├── build.gradle                # Root build file
├── settings.gradle             # Multi-module configuration
└── gradle.properties           # Version properties
```

## What the framework provides

### Shared libraries (`core/`)

| Module | Purpose |
|--------|---------|
| [`core/react/atoll/`](core/react/atoll/README.md) | Atoll-shape coupling chrome: `<IslandMount>` iframe mount, `useIslands()`, `<AtollIslandsRouter>` island registry. |
| [`core/react/authentication/`](core/react/authentication/README.md) | Provider-agnostic SPA auth: `AuthTokenProvider` SPI, Bearer cache, `<AuthProvider>`, `<Slot>`, `<MePanel>`. |
| [`core/react/authentication/google/`](core/react/authentication/google/README.md) | Google Identity Services implementation of the `AuthTokenProvider` SPI. |
| [`core/react/form/`](core/react/form/README.md) | Form field renderers driven by `FormDefinition` metadata, dispatched through a renderer registry. |
| [`core/react/pagination/`](core/react/pagination/README.md) | MUI X DataGrid wrapper for server-side pagination, sort, and filter. |
| [`core/react/routing/`](core/react/routing/README.md) | Framework-level router-integration type contracts (types only — no router mount). |
| [`core/spring/atoll/`](core/spring/atoll/README.md) | Hosted-island descriptor, `atoll.islands` config binding, and the auto-configured `GET /api/atoll/remotes` endpoint. |
| [`core/spring/authentication/`](core/spring/authentication/README.md) | Provider-agnostic auth aggregator: provider contracts, filter-chain integration, typed exception hierarchy. |
| [`core/spring/authentication/google/`](core/spring/authentication/google/README.md) | Google ID-token validator implementing the auth aggregator's provider SPI. |
| [`core/spring/form/`](core/spring/form/README.md) | Form wire shape, server-driven validation, form metadata, optimistic-locking round-trip. |
| [`core/spring/jpa/`](core/spring/jpa/README.md) | `ArchipelagoEntity` base class, UUID `@Version` support, `JpaPaginationMapper`, Testcontainers support. |
| [`core/spring/pagination/`](core/spring/pagination/README.md) | JPA-agnostic `PaginationRequest` / `PaginationResponse` contract. |
| `core/spring/mockdata/` | Test data generators. |
| `core/spring/web/` | Common web layer: OpenAPI configuration. |
| `core/spring/logger/` | Reserved for shared logging conventions. |
| `core/spring/monitor/` | Reserved for health, metrics, and observability. |
| `core/pulumi/` | Shared Pulumi patterns (Java API). |

### Gradle plugins (`build-plugin/`)

| Plugin ID | Purpose |
|-----------|---------|
| `archipelago.island` | Island aggregator — coordinates builds across tier submodules. |
| `archipelago.react-lib` | Shared React component library conventions. |
| `archipelago.react-container` | React Docker container build and packaging. |
| `archipelago.spring-lib` | Shared Spring library conventions. |
| `archipelago.spring-service` | Deployable Spring Boot BFF/service. |
| `archipelago.spring-service-openapi` | Registers `generateOpenApi` for web-enabled services. |
| `archipelago.react-typescript-client` | JVM-side TypeScript client generator (OpenAPI → typed SDK). |
| `archipelago.react-openapi-client` | Opt-in Node-side OpenAPI client generator. |
| `archipelago.pulumi` | Pulumi IaC stack lifecycle. |
| `archipelago.scaffold` | `scaffoldIsland` task for generating a new island. |
| `archipelago.docker-image` | Generic `docker build` wrapper wired into `assemble`. |
| `archipelago.publish-github-packages-maven` | Java library publishing to GitHub Packages. |
| `archipelago.publish-github-packages-npm` | Node library publishing to GitHub Packages. |

Full reference: [`build-plugin/README.md`](build-plugin/README.md).

## Framework values

The framework states a default position for each opposed pair of
approaches, together with the trade-off that would justify deviating
from it. These are the source of truth for the framework's *opinions*:

- **Modularity over monolithic** — the archipelago pattern; avoid the distributed monolith.
- **Functional organization over taxonomic** — type at high levels, feature at low levels.
- **Consumer isolation** — a `core/` library never references a concrete `examples/` consumer.
- **Library version drift over central pinning** — each island pins its own library versions.
- **Generator-mediated cross-tier coupling** — one language per tier module; the backend owns the wire shape.
- **Integration tests within an island over mocked unit tests** — mock only external dependencies.
- **Strong typing over weak typing.**
- **Single responsibility over class overloading.**
- **Consumer-driven APIs over resource-driven APIs** — the BFF pattern.
- **Local development over cloud development.**
- **Decoupled code over coupled code** — with a documented exception.

One value is a distinction rather than a contest: **vertical features**
(a business function delivered end-to-end) and **horizontal features**
(cross-cutting concerns such as pagination, forms, and authentication)
serve different purposes and are not mixed in the same code.

Each value is stated in full, with its opposing position, in
[`fundamentals.md` §Framework values](documentation/architecture/fundamentals.md#framework-values).

## Documentation

The [`documentation/`](documentation/README.md) tree is the source of truth.
Each folder's `README.md` summarises its children, so start there and
drill down.

| Document | Description |
|----------|-------------|
| [`documentation/README.md`](documentation/README.md) | Documentation overview and navigation. |
| [`documentation/architecture/fundamentals.md`](documentation/architecture/fundamentals.md) | The archipelago metaphor, framework values, module types, glossary. |
| [`documentation/architecture/deployment-levels.md`](documentation/architecture/deployment-levels.md) | Account → environment → stack: what each level owns, which tool owns it, naming, DNS, identity, accepted role-sharing risk. |
| [`documentation/architecture/overview.md`](documentation/architecture/overview.md) | High-level system architecture and technology stack. |
| [`documentation/architecture/patterns.md`](documentation/architecture/patterns.md) | Gradle plugin architecture, multi-module layout, naming, publishing. |
| [`documentation/architecture/archipelago-frontend-architecture.md`](documentation/architecture/archipelago-frontend-architecture.md) | Frontend decisions: iframe-mount seam, BFF-manifest registry, slim-frontend rule, version independence. |
| [`documentation/architecture/auth-bearer-across-iframe.md`](documentation/architecture/auth-bearer-across-iframe.md) | Bearer-across-iframe protocol: wire format, sender/receiver algorithms, threat model. |
| [`documentation/development/setup.md`](documentation/development/setup.md) | Local development environment setup. |
| [`documentation/development/workflow.md`](documentation/development/workflow.md) | Branching, coding standards, testing guidelines, commit format. |
| [`documentation/modules/README.md`](documentation/modules/README.md) | Module inventory and the island structure pattern. |
| [`documentation/modules/core/README.md`](documentation/modules/core/README.md) | Core module documentation. |
| [`examples/README.md`](examples/README.md) | What examples are for, and how to add one. |
| [`build-plugin/README.md`](build-plugin/README.md) | Module-type plugin reference and publishing configuration. |

## Getting started

```bash
./gradlew build          # build everything
./gradlew test           # run the test suites
```

`build-plugin` is resolved **from source** through a Gradle composite
build declared in `settings.gradle` (`pluginManagement { includeBuild
'build-plugin' }`), so plugin changes are picked up on the next build —
no publish step and no `--refresh-dependencies` needed while working
inside this repository. External consumer repositories reference a
published release instead.

Scaffold a new island:

```bash
./gradlew scaffoldIsland -PislandName=<name> \
  -PsubModules=spring-service,react-lib,react-ui,pulumi
```

Run a reference island (the seashell example needs its local Postgres):

```bash
docker compose up -d     # in examples/seashell-island/
./gradlew :examples:seashell-island:spring-service:bootRun
```

Publish the plugins to the local Maven repository (for use outside the
composite build):

```bash
./gradlew :build-plugin:publishToLocalMaven
```

Bootstrap the AWS account elements Pulumi cannot own (create-only, idempotent):

```bash
./scripts/dev-setup.sh --dry-run         # toolchain, SSO profile, gradle.properties seed
./scripts/aws-bootstrap.sh --dry-run     # state backend, apex hosted zone, MP10 checks
```

See [`scripts/README.md`](scripts/README.md) and
[`dev-log/iac/aws-manual-prerequisites.md`](dev-log/iac/aws-manual-prerequisites.md).

### Toolchain

| Tool | Version |
|------|---------|
| Gradle | 8.14 (via the wrapper) |
| Java | 21 |
| Spring Boot | 3.4.5 |
| Kotlin | 2.1.0 |
| Groovy | 4.0.23 |
| Node / pnpm | 22.13.0 / 9.5.0 |
| React / Vite | 18 / 5 |
| Pulumi | Java API |

## Contributing

Read [`documentation/development/workflow.md`](documentation/development/workflow.md)
for the branching, coding, and commit conventions, and
[`AGENTS.md`](AGENTS.md) for the rules that govern changes in this
repository. Session progress is recorded in
[`dev-log/`](dev-log/README.md), grouped by feature.

