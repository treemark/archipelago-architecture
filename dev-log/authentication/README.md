# authentication

Framework's authentication island: provider-agnostic SPI, Spring
Security filter chain integration, and the first provider
sibling (`google`). Authentication-only — role-based access
control, multi-tenancy, and other authorization concerns are
explicitly **not** part of this work; they live in a separate
future module (likely `:core:spring:authentication:rbac`).

## Chronology (abbreviated)

- `authentication-foundation-plan.md` — session 1. Created
  `:core:spring:authentication` (the framework's auth aggregator:
  `AuthenticationProvider` SPI, `AuthenticatedUser` record,
  `AuthenticationFilter`, `AuthenticationEntryPoint`, typed
  exceptions) and `:core:spring:authentication:google` (the
  first provider sibling: `GoogleAuthenticationProvider`,
  `GoogleAuthenticationProperties`,
  `GoogleAuthenticationAutoConfiguration`). The session
  explicitly draws the boundary between authentication (who is
  the caller) and authorization (what they can do); the early
  draft of this session shipped `RoleResolver` / `RequiresRole`
  plumbing from `:google` and was rewritten to delete those
  classes entirely when the user flagged the conflation.
