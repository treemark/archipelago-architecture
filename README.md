# Archipelago Architecture

A multi-module Gradle project using Groovy and Spring Boot.

## Project Structure

```
archipelago-architecture/
├── core/                        # Foundational library island (no containers)
│   ├── build.gradle
│   ├── react/                   # Shared React libraries  (archipelago.react-lib)
│   │   ├── atoll/               # Atoll-shape iframe-mount chrome + BFF-manifest-driven registry
│   │   ├── form/                # Reusable form components
│   │   ├── pagination/          # Reusable pagination components
│   │   └── routing/             # Cross-cutting router-integration contracts
│   ├── spring/                  # Shared Spring libraries  (archipelago.spring-lib)
│   │   ├── authentication/      # Auth SPI + filter + provider composition
│   │   ├── form/                # Server-side form persistence
│   │   ├── jpa/                 # JPA + Testcontainers support
│   │   ├── logger/              # Structured logging conventions
│   │   ├── mockdata/            # Test data generators
│   │   ├── monitor/             # Health, metrics, observability
│   │   ├── pagination/          # Server-side pagination support
│   │   └── web/                 # Common web layer (filters, exception handlers)
│   └── pulumi/                  # Shared Pulumi patterns, VPC  (archipelago.pulumi)
├── examples/                    # Concrete instantiations of the framework (reference islands)
│   ├── seashell-island/         # Seashell+beach domain; uses core/spring/{pagination,form} + core/react/{pagination,form} + auth
│   ├── pacific-atoll/           # Concrete atoll hosting seashell-island
│   │   ├── atoll-react-ui/      # Atoll host SPA (iframe-mount chrome + BFF-manifest-driven registry)
│   │   └── atoll-spring-service/  # Atoll BFF
│   ├── hello/                   # Hello-world reference island
│   └── openAPI-service/         # OpenAPI demo island
├── build-plugin/                # Gradle plugins governing all islands
│   ├── build.gradle
│   └── src/main/groovy/com/archipelago/plugins/
│       ├── island/              # archipelago.island, scaffoldIsland
│       ├── react/               # archipelago.react-container, react-lib
│       ├── spring/              # archipelago.spring-service, spring-lib
│       ├── pulumi/              # archipelago.pulumi
│       ├── publish/             # PublishUtils (versioning, naming)
│       ├── git/                 # GitSupport
│       └── shell/               # ShellUtils
├── documentation/               # Architecture, development, module docs
├── dev-log/                     # Session progress files, grouped by feature (per AGENTS.md §5)
├── build.gradle                 # Root build file
├── settings.gradle              # Multi-module configuration
├── gradle.properties            # Version properties
└── gradlew                      # Gradle wrapper script
```

## Modules

### Core Module
Spring Boot application supporting both Kotlin and Java:
- Spring Boot 3.4.5
- Kotlin 2.1.0
- Java 21
- REST endpoints for both Kotlin and Java

### Build Plugin Module
Gradle plugin development with:
- Groovy 4.0.23
- Maven publishing to local repository
- Sample plugin (`com.archipelago.sample`)

## Build Commands

### Build All Modules
```bash
./gradlew build
```

### Build Specific Module
```bash
./gradlew :core:build
./gradlew :build-plugin:build
```

### Run Core Application
```bash
./gradlew :core:bootRun
```

### Publish Plugin to Local Maven Repository
```bash
./gradlew :build-plugin:publishToLocalMaven
```

## Using the Sample Plugin

After publishing to local Maven, you can use the plugin in another project:

```groovy
// In build.gradle.kts
plugins {
    id("com.archipelago.sample") version "0.0.1-SNAPSHOT"
}

// Configure the plugin
sampleConfig {
    message = "Custom message"
    version = "1.0.0"
    buildType = "production"
}

// Run the sample task
./gradlew sampleTask
```

## Gradle Version

This project uses Gradle 8.14 via the Gradle Wrapper.

<!-- Test line added by Perplexity AI assistant -->
