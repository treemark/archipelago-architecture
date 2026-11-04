# Step 2 of `google-oauth-test-plan.md` → 401 on `/api/atoll/remotes` — root cause + fix

## Summary

Running the Session-F-locked Google OAuth test plan
[`dev-log/authentication/google-oauth-test-plan.md`](google-oauth-test-plan.md)
at §Step 2 yielded `401 unauthenticated` on the anonymous
`curl -sS http://localhost:8090/api/atoll/remotes` probe.
Test plan rows 124-127 expect `200` + the manifest array.
The wiring disagreed.

### Root cause

`PacificAtollSecurityConfig.java` listed `/api/atoll/remotes`
under `.authenticated()`. The Session-D caption "gated by
the principal" preserved Session 4's posture (manifest
fetched by chrome post-auth). But Session F Phase 2 made
the manifest the SPA's **pre-auth** source of truth for
`BearerForwarder`'s `allowedOrigins`, and that hook is
called from `<AtollMenu>` + `<AtollIslandsRouter>` at app
boot — long before any token exists. An auth-gated manifest
means the chrome cannot paint before sign-in. The test
plan reflects the SPA design, not the Session-D wiring.

This is an unintentional regression introduced by the
inflight Session-F wiring on 2026-10-30 ~14:30 (same day
as Session D's landing 2026-10-29). Both edits passed
their IT in isolation because no anonymous-200 case on
`/api/atoll/remotes` existed until this fix — only the
default-deny case (which the rebalance invalidates).

### The fix

- Move `/api/atoll/remotes` from the
  `.requestMatchers(...).authenticated()` block into the
  `permitAll()` matcher list, alongside `/api/atoll/config`
  (Session E had the same logic for `googleClientId`). The
  manifest payload (`{id, baseUrl, label, pathPrefix}`) is
  routing chrome, not caller data — no privacy cost. The
  framework's `AuthenticationFilter` still runs ahead of
  `authorizeHttpRequests`, so a malformed / expired /
  forged bearer on the manifest is still rejected with the
  framework's `401` envelope; `permitAll()` only covers the
  no-credential path.
- Default-deny invariant preserved: `anyRequest().authenticated()`
  + `/api/auth/**` unchanged. All four negative-test rows
  in the test plan's catalogue still 401.
- IT updated in two places:
  - Test #1 (`missingAuthorizationHeaderOnProtectedRouteReturns401`)
    repointed at `/api/auth/me` so the default-deny
    assertion exercises the still-protected route.
  - Test #7 (`anonymousAtollRemotesReturnsManifest`)
    added to lock the SPA cold-load contract: anonymous
    `GET /api/atoll/remotes` → `200` + single-row
    `seashellIsland` with every field asserted.

### Constraints honored

- "Consumer-isolation principle" (AGENTS.md,
  `fundamentals.md`): no SPI file touched.
- "Slim-frontend rule": manifest stays pure routing chrome.
- No `client_secret` is bound to the public path
  (`:google` does not bind a secret; README re-emphasised).
- Static-OAI walkers unaffected.
- AGENTS.md §5 (dev-log layout / naming / append-only
  Summary): filename derived from the trigger.

## Recommended next steps

- **Re-run the test plan's §Step 2 verbatim.** Expect
  `200` + `[{"id":"seashellIsland","baseUrl":"http://localhost:5173/",…}]`
  on `curl -sS http://localhost:8090/api/atoll/remotes`.
  The `/api/atoll/config` and `/api/auth/me` curl cases
  should be unchanged.
- **Re-run the test plan's §Step 5 (`curl -H "Authorization:
  Bearer $TOK" /api/auth/me`)** once sign-in succeeds. The
  IT #5 covers the same shape.
- **Walk the test-plan "Blank-page diagnostic tree" §B4**
  once §Step 3 lands. The `getAtollConfig returned 401`
  row no longer matches a regression on `/api/atoll/config`
  (still permitAll) — but a future regression on either
  `/api/atoll/config` OR `/api/atoll/remotes` would surface
  there. Wider test-plan enrichment is a future task.
- **Watch for the same posture decision in seashell-island's
  auth wiring (Session A of
  `authentication-pagination-integration-plan.md`,
  plan-only).** When that lands, seashell's
  `SecurityFilterChain` will need the same two-line rule
  (`/api/atoll/config` + `/api/atoll/remotes` → permitAll)
  unless seashell never mounts the atoll SPA chrome.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-10-30 18:50 | Moved `/api/atoll/remotes` from `.authenticated()` to the `permitAll()` matcher list. Javadoc `<li>` rewritten; matching inline comment added to the chain config so the Javadoc and the rule stay aligned. |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-10-30 18:50 | (a) Repointed `missingAuthorizationHeaderOnProtectedRouteReturns401` at `/api/auth/me`. (b) Class-Javadoc rewritten: catalog enumerated as 7 cases. (c) New `anonymousAtollRemotesReturnsManifest` locks the cold-load contract (anonymous → 200 + single-row manifest, every field asserted). |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-10-30 18:50 | Top-of-file status block + §Auth wiring bullet updated to match the new split (`/api/atoll/config` + `/api/atoll/remotes` permitAll; everything else authenticated). Stale "Every `/api/**` route is gated by `authenticated()`" sentence removed. |
| `dev-log/authentication/atoll-integration-step2-401-fix.md` | 2026-10-30 18:51 | New: this file. |
| `dev-log/authentication/authentication-atoll-integration-plan.md` | 2026-10-30 18:51 | Appended: change-log rows for this rebalance (see the plan file's table). |

