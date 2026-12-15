# Modules Documentation

**Parent:** [documentation/](../README.md)

## Summary

This directory contains documentation for the project's modules.

## Contents

| Directory | Description |
|-----------|-------------|
| [core/](core/) | Shared library tiers (`react`, `spring`, `pulumi`) — the foundational island |
| [build-plugin/](../../build-plugin/README.md) | Build plugin module |
| [examples/pacific-atoll/](../../examples/pacific-atoll/) | Concrete atoll (master SPA + BFF). Hosts seashell-island via the iframe-mount seam against the BFF's `GET /api/atoll/remotes` manifest (see [`dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`](../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md) for the historical move from the `atoll/` root). |

## Module Overview

The project is organized as a multi-module Gradle project:

| Module | Type | Purpose |
|--------|------|---------|
| `core/` | Island | Foundational island - shared infrastructure |
| `examples/pacific-atoll/` | Concrete atoll | The reference atoll. Hosts seashell-island via the iframe-mount seam against the BFF's `/api/atoll/remotes` manifest; the master SPA lives at `examples/pacific-atoll/atoll-react-ui/` and the BFF at `examples/pacific-atoll/atoll-spring-service/`. See [`dev-log/atoll/atoll-data-driven-shell-extraction-plan.md`](../../dev-log/atoll/atoll-data-driven-shell-extraction-plan.md) for the pivot history (the atoll previously lived at the repo root, then moved to `examples/pacific-atoll/` in the 2026-10-07 pacific-atoll sessions). |
| `examples/` | Concrete instantiations | Reference islands. Today: `seashell-island/`, `pacific-atoll/`, `hello/`, `openAPI-service/`. |
| `build-plugin/` | Library | Build and deployment plugin system |

## Island Structure Pattern

Each island module follows a consistent tier-based structure:

```
island/
├── react-lib/           # Shared React components
├── spring-lib/          # Shared Spring logic
└── pulumi/              # Shared Pulumi patterns, VPC, messaging
```

## Module Type Plugins

Module types are defined by Gradle plugins in `build-plugin`:

| Plugin | Purpose |
|--------|---------|
| `archipelago.react-lib` | Shared React components |
| `archipelago.spring-lib` | Shared Spring logic |
| `archipelago.pulumi` | Shared Pulumi patterns, VPC, messaging |

These plugins standardize:
- Naming conventions
- Build configuration
- Directory structure
- Deployment behavior

## Cloud Providers

| Provider | Status |
|----------|--------|
| AWS | Primary target |
| GCP | Planned |
| Azure | Planned |
