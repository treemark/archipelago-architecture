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
- `authentication-pagination-integration-plan.md` —
  session 2 (plan-only). Wires the foundation-session modules
  into the `examples:seashell-island` BFF + SPA across five
  follow-up act-mode sessions (A–E): (A) BFF dep +
  `SecurityFilterChain` + first IT, (B) `MeController` +
  `MeResponse` DTO, (C) Google Identity Services in the SPA
  via `@react-oauth/google`, (D) React `AuthProvider` +
  Bearer-injection middleware + `MePanel`, (E) dev-experience
  docs + production hardening checklist. The example's
  Java/TypeScript imports only from `:core:spring:authentication`
  (the SPI module); `:google` is on the classpath but never
  imported directly — a future `:microsoft` / `:auth0`
  sibling replaces `:google` in `build.gradle` + `package.json`
  with no consumer-code change.
