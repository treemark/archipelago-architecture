# Archipelago Architecture Documentation

This documentation is structured for efficient AI agent consumption while remaining human readable.

## Documentation Structure

```
documentation/
├── README.md              # This file - documentation overview and navigation
├── architecture/          # System architecture and design decisions
│   ├── README.md          # Architecture summary
│   ├── overview.md        # High-level architecture description
│   └── patterns.md        # Architectural patterns used
├── development/           # Development setup and guidelines
│   ├── README.md          # Development guide summary
│   ├── setup.md           # Local development setup
│   └── workflow.md        # Development workflow
└── modules/               # Module-specific documentation
    ├── README.md          # Modules overview
    ├── core/              # Core module documentation
    └── build-plugin/      # Build plugin documentation
```

## AI Optimization Strategy

This documentation follows a hierarchical summarization pattern:

1. **Parent readme.md files** contain summaries of their child directories
2. **Leaf documentation files** contain detailed content
3. **Context conservation**: AI agents can read just parent readmes for overview or drill down for specifics
4. **Bidirectional navigation**: Each readme links to its children and parent

## Quick Navigation

| Area | Description |
|------|-------------|
| [Architecture](architecture/) | System architecture, design decisions, patterns |
| [Development](development/) | Setup guides, workflows, coding standards |
| [Modules](modules/) | Module-specific documentation |

## Reading This Documentation

- **For quick overview**: Read only this file and top-level category readmes
- **For detailed information**: Navigate into specific directories
- **For AI context efficiency**: Each readme summarizes its children to minimize token usage

## Documentation conventions

These conventions apply to all files under `documentation/` and
to the framework-tier READMEs in `core/`, `examples/`, and
`build-plugin/`. Dev-log files in `dev-log/` are session
journals and follow the AGENTS.md §5 format (which has its own
conventions, including line numbers in change-log tables).

### No line numbers in docs

Documentation in this folder **must not** reference line
numbers in source files or in other documentation. Line numbers
shift on every edit, and references based on them become stale
immediately.

Use **stable identifiers** instead:

- **Method names**: `MeController.me()`, `AuthenticationFilter.doFilterInternal(...)`
- **Class / type names**: `IslandMountProps`, `RouteRegistry`, `PacificAtollExampleApplication`
- **File paths**: `core/react/atoll/src/AtollIslandsRouter.tsx`
- **Section headings**: `fundamentals.md §"Functional Organization"`, `atoll-open-questions.md §3 (Nx workspace location)`
- **Named anchors** where they exist (most Markdown renderers generate them from headings)

References like "see `MeController.me()` in `atoll-spring-service/.../MeController.java`" remain correct across edits; "see line 47 of `MeController.java`" does not.

The only sanctioned use of line numbers is the per-session
**change-log table** at the bottom of a `dev-log/` file (per
AGENTS.md §5). Those line numbers refer to the file's state
*at the time the entry was written* and are part of the
audit trail.
