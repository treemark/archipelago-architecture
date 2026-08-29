# Architectural Values
Software is shaped by the shared values of its designers. To guide our process, it is important to understand agree on the terminology and evaluate the trade offs between opposed approaches. There is no absolute right answer, but this framework is opinionated across many categories.
# Modularity vs Monoliths
## Modularity position
Monolithic architecture is the natural outcome of a lack of modularity in software design. If a group of business functions cannot be developed, branched, tested, deployed, and operated independently from the larger body of work, then it is not a modular design. Modules should keep their internal complexity hidden behind well-defined abstraction layers. Independent, decoupled solutions are favored over dependencies on existing components. All components (UI, service, backend, cloud services) of a module should be contained in an individual source code repository and be deployable to the cloud in an automated way. This is arguably our most important value.
## Monolithic position
A monolithic architecture reduces operational complexity by consolidating all functionality into a single deployable unit. There is no network latency between components, no distributed transaction coordination, and no versioning mismatches between services. Debugging is simpler because the entire call stack is visible in one process. For smaller teams or early-stage products, the overhead of maintaining multiple repositories, CI/CD pipelines, and service meshes often outweighs the theoretical benefits of modularity. A well-structured monolith with clear internal boundaries can be modularized later when the need arises.
## Framework opinion
Archipelago architecture favors small modular layered monoliths that have minimal external dependencies called Islands. Avoiding the 'distributed monolith' is of paramount importance. This is achieved by avoiding synchronous calls between islands whenever possible and relying on asynchronous data replication powered by change data capture techniques.

# Functional Organization vs taxonomy organization
## Functional organization position
Code should be organized by its function rather than its type. Package structures should group together code based on what business function it provides, not what kind it is. This keeps the classes that deliver a feature near each other, aiding in readability. If you find all your controllers going in one folder, and all your services in another, then you have violated this principle.
## Taxonomy organization position
Organizing code by type (controllers, services, repositories, models) provides consistency and predictability across the codebase. New developers immediately know where to find any component—all controllers are in one place, all services in another. This approach promotes reuse of patterns and makes it easier to enforce architectural layers. Cross-cutting concerns like logging, validation, or caching can be applied uniformly to all components of a given type. When a feature spans multiple layers, developers are forced to understand the full architectural stack rather than remaining siloed in a feature folder.
## Framework opinion
Keeping code organized by function has many benefits, such as: 
- avoiding merge contention on files that serve multiple business functions
- Improving readability for humans and AI agents as they don't have to scan many files and sort out the relevant details to the feature being developed.
- Maps files to Jira stories much better than taxonomic organization. Jira stories are almost always functional in scope.

# TDD: Pure Unit Tests via Mocks vs Integration Tests
## Integration tests within a island, use mocks only for external dependencies
To leverage the benefits of TDD, we should write tests that exercise a business function 'full stack' from the API to the database.  
If we mock all interactions within a code base, we lose the ability to test unexpected regressions between components.
External dependencies should be mocked out in our unit tests, but tests that mock components within the same island are only as good as our assumptions of the mocked calls, and by definition cannot reveal an unexpected regression.
## Pure unit tests position
Pure unit tests with mocks provide fast, deterministic, and isolated test execution. When each unit is tested in complete isolation, failures pinpoint the exact component at fault rather than requiring investigation across an entire call stack. Mocked dependencies allow testing of edge cases and error conditions that are difficult to reproduce with real integrations. Tests run in milliseconds rather than seconds, enabling rapid feedback during development. Database state management, test data setup, and cleanup become non-issues. Teams can parallelize test execution without worrying about shared state or resource contention. The discipline of mocking also forces developers to design loosely coupled interfaces.
## Framework opinion
Coupled with archipelago principals, integration tests provide more return on investment than writing many unit tests that mock internal dependencies. They also detect regressions from unexpected changes outside the specific class being tested.  When a function needs to access a databases, we should create mock data and exercise the database calls against containers representative of production. 

# Strong Typing vs Weak Typing
## Strong typing position
Code that clearly defines its input and output data is self-documenting. Even using a statically typed language, it is possible to write APIs that are weakly typed in nature. Code whose operations are only visible at runtime is challenging to debug, extend, and maintain. Stong typing also enables the compiler to catch type errors at compile time, and greatly aids in static code analysis, a vital tool for maintaining large codebases.
## Weak typing position
Weak or dynamic typing enables rapid prototyping and flexibility in evolving systems. APIs that accept generic structures (maps, dictionaries, JSON objects) can adapt to new requirements without breaking changes or version bumps. Duck typing allows polymorphism without the overhead of defining interface hierarchies. In data-heavy applications, forcing rigid type definitions on every payload creates boilerplate and slows development. Runtime validation can catch type errors while preserving flexibility. Many successful systems (Python, JavaScript ecosystems) demonstrate that weak typing does not preclude building reliable, maintainable software when paired with good testing practices.
## Framework opinion
The upfront cost of developing strongly typed code is worth the improvements in the long term viability of the system. 

# Single Responsibility vs Overloading
## Single responsibility position
There should not be more than one reason for a file to change. In other words, every class should only have one responsibility. This is closely related to interface segregation and functional organization.  Overloading a class with more than one function leads to unnecessary dependencies, wasted database access,  inflexible designs, and bloated all-in-one 'utility' classes. Classes and files that fulfill multiple responsibilities cause more merge conflicts between developers and increase the risk of introducing bugs.
## Overloading position
Pragmatic overloading of responsibilities reduces the proliferation of classes and simplifies navigation through the codebase. A class that handles closely related operations provides cohesion and reduces the cognitive load of understanding many small, single-purpose classes. Over-application of single responsibility leads to "class explosion" where trivial operations each get their own abstraction, requiring developers to trace through more files to understand a simple workflow. Transaction boundaries, caching, and error handling are often cleaner when managed by a single coordinating class rather than spread across many narrowly-scoped components.
## Framework opinion
The benefits of single responsibility win out over the convenience of avoiding the creation of a separate file. 

# Interface Segregation vs APIs that serve more than one client
## Client-specific interfaces position
Many client-specific interfaces are better than one general-purpose interface. 
APIs should be defined by that consumer as much as possible. 
For example, each UI component should define its own facade layer interface, the backend developers should then implement that interface. 
Ignoring this value leads to overly complicated APIs that fail to satisfy the needs of a diverse set of consumers and leak implementation details violating the principle of abstraction. 
Without this principle, the backend typically just exposes the underlying data model causing inflexibility.
Complexity is pushed to the client rather than the backend, which leads to inefficient chatty communication and wasted fetching of data.
## General-purpose interface position
A single, well-designed general-purpose API reduces duplication and maintenance burden. When multiple clients define their own interfaces, the backend must implement and maintain N different contracts, leading to code divergence and inconsistency. A canonical API serves as a single source of truth that all clients adapt to, ensuring uniform behavior and simplifying versioning. Backend teams can optimize and evolve one interface rather than coordinating changes across many. GraphQL and flexible REST APIs demonstrate that general-purpose interfaces can serve diverse client needs through query parameters, field selection, and expansion rather than bespoke endpoints.
## Framework opinion
Many client-specific interfaces are better than one general-purpose interface. It's worth creating more targeted endpoints, than trying to reuse an existing generalized one.

# Development in  Local Environments vs Reliance on Cloud Environments
## Local development position
A module should be able to launch in local environments easily and directly from a source code repository. A product that can be deployed, developed, tested, and debugged in a local environment is far more efficient to build than one that requires costly cloud-based, integration environments. It also ensures we are building modules that are efficient enough to run on a developer's limited CPU and memory resources8.
## Cloud development position
Cloud-based development environments ensure parity with production and eliminate "works on my machine" issues. Modern cloud services (managed databases, message queues, serverless functions, ML inference) cannot be fully replicated locally. Developing against cloud environments exposes integration issues early and prevents surprises during deployment. Ephemeral cloud dev environments can be spun up with production-like data volumes and service configurations that would overwhelm local machines. Remote development tools (Codespaces, Cloud9, remote containers) provide consistent, powerful environments without requiring developers to maintain complex local setups or expensive hardware.
## Framework opinion
Being able to develop in a local environment greatly improves efficiency and debugging. When a feature cannot be delivered on local hardware, developer dedicated ephemeral cloud resources deployed via infrastructure as code are acceptable.

# Consumer Driven APIs vs Resource Driven
## Resource Driven
Front end elements are not coupled to the backend. Microservices should expose reusable, fine-grained end points for the front end to combine to assemble the data needed for a user interface component. 
## Consumer Driven APIs
The Consumer driven API often referred to as the Backend-for-Frontend (BFF) pattern advocates that each front-end/consuming component should have its own dedicated backend service. Mobile apps, web SPAs, and third-party integrations have fundamentally different data needs, latency tolerances, and authentication models. A BFF aggregates multiple downstream services, transforms data into client-optimal formats, and handles client-specific concerns like pagination, caching headers, and response shaping. This prevents the backend API from becoming bloated trying to satisfy many different consumers. It also provides a strongly typed signature for automated testing and keeps the number of calls needed to render a component low. 
## Framework opinion
Much like single responsibility and functional organization, the framework favors consumer driven APIs.

# Vertical vs Horizontal features.
## Vertical features
These are features that cut a slice across the layers of an application to deliver a business function.
## Horizontal features
These are features that cut across vertical features, such as authorization, logging, monitoring, transactional control, pagination, and validation.
## Framework opinion
These two choices are not in contention like most the values in this document, rather it's important to keep these two types of features separated. Horizontal features should be kept as generic as possible and applicable to a wide range of verticals. Horizontals are good candidates for inclusion as core libraries in the framework.