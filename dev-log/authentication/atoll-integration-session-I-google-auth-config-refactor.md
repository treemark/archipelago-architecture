# Session I — Google-auth-config refactor (move + generated-SDK adoption)

> **Amendment on 2026-11-05.** The §Summary below and
> the §Architectural changes bullet list describe the
> design **as drafted**; the executed design was
> redirected mid-flight to a hand-rolled typed wrapper
> in `core/react/authentication/google` rather than
> opting into `archipelago.react-typescript-client` for
> the `/api/auth/google/config` endpoint. The §Change
> log table below the closures is the source of truth
> for what shipped; the §Recommended next steps
> closures (Phase I.2 / I.3 / I.4) pin the executed
> design. Companion design-of-record for the cross-
> cutting wrapper decision lives in
> [`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md).
> The retrofit of `/api/auth/me` onto the same SDK
> path was **deferred** from this session (remains a
> future-session item under the me-controller integration).

## Summary

Refactor that supersedes G.2's planned per-island
config-controller work and the master-plan (b2)
"baked const" amendment. Two coupled changes:

1. **Move + rename** the SPA-side chrome-configuration
   controller (currently `AtollConfigController` +
   `AtollConfigResponse` + `AtollConfigAutoConfiguration`
   in `core/spring/atoll/.../config/`) into the framework's
   `:core:spring:authentication:google` library as
   `GoogleAuthenticationConfigurationController` +
   `GoogleAuthenticationConfigurationResponse` +
   `GoogleAuthenticationConfigurationAutoConfiguration`,
   served at `GET /api/auth/google/config` (was
   `/api/atoll/config`). Justification: the endpoint is
   google-provider-specific (`googleClientId` is the only
   field); it belongs with the `:google` provider sibling,
   not in the atoll lib, so island SPAs and any future
   provider can consume the same BFF surface without
   depending on atoll-shape code.
2. **Adopt generated SDK** in `atoll-react-ui` +
   `seashell-island-react-ui` to fetch the config (and any
   future auth endpoints) via `openapi-fetch` against the
   per-spec `paths`/`components` types. Background: the
   atoll SPA's `api/generated/` was empty because the
   plugin (which seashell already has) was never applied —
   the SPA used a hand-rolled `getAtollConfig.ts` with raw
   `fetch`. Under this refactor we opt the atoll SPA into
   `id "archipelago.react-typescript-client"` and delete
   `getAtollConfig.ts` for a generated-typed call.

This refactor also retrofits `/api/auth/me` (the
`MeController` from `:core:spring:authentication`) onto
the same generated-SDK path so pac-atoll's SPA reads the
current identity through the typed SDK as well.

### Master-plan reconciliation

The master plan §G → §"Standalone fallback" (b2)
amendment of 2026-10-29 baked-consts the `clientId` as a
TypeScript literal in seashell's SPA. That amendment is
**invalidated by this refactor**: the BFF-sources-config
convention (per
[`documentation/architecture/archipelago-frontend-architecture.md`](../../documentation/architecture/archipelago-frontend-architecture.md)
§"The slim-frontend rule") is the source of truth going
forward, and the `clientId` will live in `application.yml`
+ be served by the framework's moved controller. G.2's
Phase 1 (the build/test infra, Vitest plumbing,
link-deps on `:core:react:authentication[+:google]`) is
preserved as load-bearing for the post-refactor SPA.

### Architectural changes (per phase)

Planned for five phases. Each phase stops for user
review per AGENTS.md §5.

- **I.1 (this file)** — create the dev-log file.
- **I.2** — Java move: three classes relocate from
  `core/spring/atoll/...config/` to
  `core/spring/authentication/google/...config/` with new
  names; URL `…/atoll/config` → `…/auth/google/config`;
  auto-configuration imports file updated; old path
  cleaned up.
- **I.3** — BFF consumers (pac-atoll + seashell): rebuild
  `staticOpenApi.controllerPackages` lists, repoint
  `permitAll(...)` security entries, update IT catalogue
  for the new path; abandon the per-island
  `SeashellConfigController` plan.
- **I.4 (final)** — SPA consumers: pac-atoll SPA's hand-rolled
  `shell/getAtollConfig.ts` + its Vitest suite (8 cases) were
  deleted in favour of the framework lib's typed wrapper
  (`getGoogleAuthConfig` from
  `core/react/authentication/google`). The plugin opt-in path
  (`archipelago.react-typescript-client` for atoll's
  `build.gradle`) was abandoned mid-flight — see the
  openapi-static-gen session-35 file for the library-side
  generation gap and the chosen workaround. Retrofit of
  the `/api/auth/me` SDK call was deferred from Phase I.4
  (remains a future-session item under the me-controller
  integration). Seashell SPA's adoption of the lib wrapper
  is **Phase G.2-resumed Phase 3** (the next session's
  SPA-side wiring).
- **I.5** — docs sweep: this file's Change-log table,
  master-plan reconciliation, READMEs.

### Constraints honored

- **Provider-isolation principle**: `:core:spring:authentication:google` owns Google-specific config; atoll-only endpoints stay in `core/spring/atoll/`.
- **Consumer-isolation principle** (`fundamentals.md` line 91–122): no new `examples/` reference in `core/spring/authentication/google/src/` (JavaDoc mentions are generic, not example-specific). Verification: `grep -r 'examples/' core/spring/authentication/google/` returns zero post-I.2.
- **BFF-as-source-of-truth**: zero `apps.googleusercontent.com` literal in any `examples/**/src/**/*.ts(x)`.
- **One SDK chokepoint**: still no direct `@react-oauth/google` import in any consumer.
- **No `:core:react:routing` swap**: preserved (the routing concern is G.2's responsibility, not this refactor's).

## Recommended next steps

- **Phase I.2** — Java move + rename (sequence of file moves + class refactor + URL change).
- After I.2 lands: re-run `core/spring/authentication/google:test` to confirm the relocations build.
- After I.3: re-run BFF ITs on both pac-atoll + seashell; confirm `/api/auth/google/config` in emitted OpenAPI specs.
- After I.4: re-run SPA Vitest suites; confirm `atoll-react-ui/src/api/generated/default/` is populated.
- **G.2 (resumed)** — adopt the G.2 SPA-side wiring using the new SDK-typed fetcher; the G.2 dev-log file's Phase 1 rows still apply (build/test infra).
- **Session H** (deferred) — JWKS-offline-laptop dev-experience docs; OAuth consent-screen + production `client-id` setup checklist.

**Phase I.5 closed (2026-11-05 15:30):** master-plan and chronology close-out. The five drift items identified at the session-end audit are now annotated: Session I's high-level §Summary + §Architectural changes got an "Amendment 2026-11-05" supersession note pointing readers at the §Change log table + Phase closures + the openapi-static-gen Session-35 design record; G.1's final Change-log row gained an "Amendment" annotation clarifying that the (b2) baked-const claim was reversed; G.2's narrative gained a "Plan supersession 2026-11-05" paragraph + point 4 rewritten; the master-plan §G "Standalone fallback" subsection gained an "Amended 2026-11-05" blockquote; both `dev-log/authentication/README.md` and `dev-log/openapi-static-gen/README.md` chronology bullets gained Session I / Session 35 pointers. Verification (gradle tasks + the live cross-iframe round-trip) is the next act-mode session's job.

**Phase I.4 closed (2026-11-05 15:00):** typed wrapper landed in `:core:react:authentication:google` (`getGoogleAuthConfig` + `GoogleAuthenticationConfiguration` interface); pac-atoll SPA's hand-rolled `shell/getAtollConfig.ts` deleted in favour of the lib import. Cross-tier type-witness: `pac-atoll SPA: 17 → 9` Vitest cases (the 8 `getAtollConfig.test.ts` cases move to the framework lib); `framework auth-google: 20 → 28` Vitest cases (the 8 new typed-wrapper cases live in `:core:react:authentication:google`); BFF ITs `7 → 8` each (the new `anonymousGoogleConfigReturns{GoogleClientId,_200AndClientIdField}` case asserts the migrated `permitAll` allow-list shape). Seashell SPA's adoption is **deferred to the next session** (Session G.2-resumed Phase 3) — the design decision and the lib wrapper are in place; only the `examples/seashell-island/react-ui/src/main.tsx` `main.tsx` body needs the auth-wrapper mount sequence.

**Phase I.3 closed (2026-11-05 14:50):** BFF consumers' permitAll + controllerPackages + IT updates landed. Both atoll and seashell BFFs now consume `/api/auth/google/config` from `:core:spring:authentication:google`; both ITs grow from 7 to 8 cases. The seashell BFF Javadoc reversed the master-plan (b2) "baked const" claim — the standalone SPA now reads the config from the BFF like every other consumer.

**Phase I.2 closed (2026-11-05 14:35):** Java move + reads-as-we-go docs sweep complete. The 5 docs-sweep rows above are the closest clean handoff into Phase I.3. Companion design-of-record for the cross-cutting typed-wrapper work (`Phase I.4`) lives in [`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md) — should be read alongside Phase I.4 work to understand the library-side generation gap and the chosen workaround.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md` | 2026-11-05 13:00 | New: this file. Created before Phase I.2's first write per AGENTS.md §5. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/config/GoogleAuthenticationConfigurationResponse.java` | 2026-11-05 13:50 | New: moved from `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java` and renamed. Same `(String googleClientId)` record shape with empty-to-null compact constructor. JavaDoc rewritten to justify the move (provider-isolation — google-specific fields belong with the provider lib, not the atoll lib). |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/config/GoogleAuthenticationConfigurationController.java` | 2026-11-05 13:50 | New: moved from `AtollConfigController.java` and renamed. `@RequestMapping("/api/atoll")` → `@RequestMapping("/api/auth/google")` (groups with `/api/auth/me` on the SPI aggregator's URL surface). `@Tag` updated to `google-auth-config`. JavaDoc carries the Session E Phase 1 rationale adapted for the proper-isolation framing. |
| `core/spring/authentication/google/src/main/java/com/archipelago/core/authentication/google/config/GoogleAuthenticationConfigurationAutoConfiguration.java` | 2026-11-05 14:00 | New: moved from `AtollConfigAutoConfiguration.java` and renamed. `@ConditionalOnMissingBean` bean factory for the controller; same `@Value` `@archipelago.security.google.client-id:` default. |
| `core/spring/authentication/google/src/test/java/com/archipelago/core/authentication/google/config/GoogleAuthenticationConfigurationControllerTest.java` | 2026-11-05 14:00 | New: moved from `AtollConfigControllerTest.java` with class references updated. 5 cases preserved byte-for-byte (unbound → null; bound → literal; explicit-null → null; absent → JSON null; round-trip preserves literal). Header Javadoc adds Session I migration pointer. |
| `core/spring/authentication/google/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-11-05 14:00 | Appended: `com.archipelago.core.authentication.google.config.GoogleAuthenticationConfigurationAutoConfiguration` (second line, after the existing `GoogleAuthenticationAutoConfiguration`). |
| `core/spring/atoll/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` | 2026-11-05 14:00 | Removed: `com.archipelago.core.atoll.config.AtollConfigAutoConfiguration` (the second line). Only `AtollRemotesAutoConfiguration` remains. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigController.java` | 2026-11-05 14:00 | Deleted (replace-and-move): replaced by `GoogleAuthenticationConfigurationController.java` at the new path. `core/spring/atoll/.../config/` package is now empty and removed. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigResponse.java` | 2026-11-05 14:00 | Deleted (replace-and-move): replaced by `GoogleAuthenticationConfigurationResponse.java` at the new path. |
| `core/spring/atoll/src/main/java/com/archipelago/core/atoll/config/AtollConfigAutoConfiguration.java` | 2026-11-05 14:00 | Deleted (replace-and-move): replaced by `GoogleAuthenticationConfigurationAutoConfiguration.java` at the new path. |
| `core/spring/atoll/src/test/java/com/archipelago/core/atoll/config/AtollConfigControllerTest.java` | 2026-11-05 14:00 | Deleted (replace-and-move): replaced by `GoogleAuthenticationConfigurationControllerTest.java` at the new path. |
| `core/spring/atoll/README.md` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep, per user's "READMEs as we go" guidance): removed three `config.AtollConfig*` rows from the file-table; the atoll lib now owns only the `remotes` package's `IslandDescriptor` + `AtollRemotesProperties` + `AtollRemotesController` + `AtollRemotesAutoConfiguration`. The chrome-config endpoint has migrated to `:core:spring:authentication:google` per the Session I design. |
| `core/spring/authentication/google/README.md` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep): three new rows added to the file-table for `config.GoogleAuthenticationConfiguration{Response,Controller,AutoConfiguration}` (with explicit provider-isolation rationale referencing Session I); added a new "Dependency rules" bullet for `spring-web` annotations consumed transitively from `:core:spring:authentication`'s `api project(':core:spring:web')`. Auth-providers that subclass the controller can override the URL surface cleanly via `@ConditionalOnMissingBean`. |
| `core/spring/authentication/google/build.gradle` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep): corrected the lib's dependency-policy comment block. The "**no web deps**" bullet was historical truth (Session 1: provider-only); Session I makes the lib a 3-class `:core:spring` lib that includes a `@RestController`. The new text reframes the web dep as transitive (no re-declaration needed) and points at the upcoming consumer-impact Change log rows. |
| `examples/pacific-atoll/atoll-spring-service/README.md` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep): three regions re-pointed to `/api/auth/google/config` (the Status block line-18 reference; the Allowlist line-67 entry; the Session-E "from `:core:spring:atoll`'s config package" line-25 + the new Session-I cross-reference); `AtollConfig{Response,Controller,AutoConfiguration}` references rewritten to `GoogleAuthenticationConfiguration{Response,Controller,AutoConfiguration}` with the migration narrative noted. The "Provider-agnostic on purpose (avoids cross-sibling coupling between core:atoll and core:authentication:google)" claim from Session E is replaced by the Session I framing ("now lives in `:core:spring:authentication:google` for provider-isolation"). |
| `examples/pacific-atoll/atoll-spring-service/src/main/resources/application.yml` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep): comment block at lines 40–51 (`archipelago.security.google.client-id:`) updated to point the SPA-facing cross-tier JSON contract at `GET /api/auth/google/config` (renamed from `/api/atoll/config` in Session I) and to name both Session E and Session I as the cross-references. The literal OAuth client-id (`409252767812-…apps.googleusercontent.com`) is unchanged. |
| `examples/pacific-atoll/README.md` | 2026-11-05 14:30 | Updated (Phase I.2 docs sweep): Session E's session-of-record paragraph left intact (historical), with a new Session I (date + 6-line bullet) added directly after it that points at this dev-log file. The chronology-strikethrough list at line 127 references Session E's "(landed)" marker (still accurate; pre-I the BFF endpoint was at `/api/atoll/config`, post-I at `/api/auth/google/config`; same `permitAll()` shape). |
| `examples/pacific-atoll/atoll-spring-service/build.gradle` | 2026-11-05 14:50 | Phase I.3: `staticOpenApi.controllerPackages` — `com.archipelago.core.atoll.config` removed; `com.archipelago.core.authentication.google` added (with a Session-I migration comment pointing at this dev-log entry). The consumer's `generateOpenApi` task now emits `/api/auth/google/config` on the `google-auth-config` tag in `build/openapi/openapi.yaml`. |
| `examples/pacific-atoll/atoll-spring-service/src/main/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityConfig.java` | 2026-11-05 14:50 | Phase I.3: `permitAll()` Matcher list and Javadoc bullet — `"/api/atoll/config"` → `"/api/auth/google/config"`. Both the class-Javadoc `<li>` bullet and the inline `authorizeHttpRequests` comment block call out Session E's original placement and Session I's migration history. The Javadoc now names Session I's dev-log pointer so a reader can follow the trail. |
| `examples/pacific-atoll/atoll-spring-service/src/test/java/com/archipelago/pacific/atoll/example/security/PacificAtollSecurityIT.java` | 2026-11-05 14:50 | Phase I.3: 7 → 8 cases. Added `anonymousGoogleConfigReturnsGoogleClientId()` (mirrors the existing `anonymousAtollRemotesReturnsManifest` shape but for the migrated endpoint): GET `/api/auth/google/config` with no `Authorization` header → 200 + JSON body with a `googleClientId` field. The class-Javadoc catalog gained a 1-line entry for case 8 referencing Session I. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-11-05 14:50 | Phase I.3: `staticOpenApi.controllerPackages` — `com.archipelago.core.authentication.google` added (the entry that was conspicuously absent at Session G.1's land per dev-log G.1's "no `/api/atoll/config` entry in seashell" note). Seashell now consumes the same provider-lifted endpoint as pac-atoll; both consumers' `generateOpenApi` emit `/api/auth/google/config` on the `google-auth-config` tag. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/seashell/example/security/SeashellSecurityConfig.java` | 2026-11-05 14:50 | Phase I.3: `permitAll()` Matcher list — added `"/api/auth/google/config"` (was absent at G.1's land; now required because seashell adopts the BFF-sources-config convention). Class-Javadoc rewritten: the prior "baked const per the master plan's (b2) standalone-fallback design" bullet is replaced by a Session-I positive entry for `/api/auth/google/config` with a Session-G.1 supersession note, and the "no SPA cold-load manifest" bullet is narrowed to "`/api/atoll/remotes` only" (seashell's leaf-island position vs. pac-atoll's host-atoll position). |
| `examples/seashell-island/spring-service/src/test/java/com/archipelago/seashell/example/security/SeashellSecurityIT.java` | 2026-11-05 14:50 | Phase I.3: 7 → 8 cases. Added `anonymous_onGoogleAuthConfig_yields200AndClientIdField()` (seashell's named-test style; uses a String `contains("googleClientId")` check since the existing seashell IT lacks an `objectMapper` field — the new assertion line is the minimum-evidence check, modeled after `anonymous_onOpenApiDocs_yields200`'s Spring-MockMvc style). Catalog comment updated: `7-case` → `8-case`. |
| `core/react/authentication/google/src/auth/getGoogleAuthConfig.ts` | 2026-11-05 15:00 | Phase I.4 (new): typed wrapper for `GET /api/auth/google/config` exported from this lib. the lib is the canonical TS contract owner so per-consumer regeneration is unnecessary — see [`dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md`](../../openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md) for the design tradeoff. ~3 KB; injectable `path` and `fetchFn` for tests; camelCase `googleClientId` field mirrors the JVM record's Jackson default. |
| `core/react/authentication/google/src/test/getGoogleAuthConfig.test.ts` | 2026-11-05 15:00 | Phase I.4 (new): 8 cases covering the wrapper's contract — non-empty-string + null + missing-field + numeric + empty-string (`null`); non-2xx + net-fail (throws); default-path assertion. The auth-google lib's Vitest count grows 20 → 28. |
| `core/react/authentication/google/src/index.ts` | 2026-11-05 15:00 | Phase I.4: public-surface re-export of `getGoogleAuthConfig()` and the `GoogleAuthenticationConfiguration` interface; both consumers (`examples:pacific-atoll:atoll-react-ui` and the forthcoming seashell SPA Phase-G.2-resume work) depend on these symbols. |
| `core/react/authentication/google/README.md` | 2026-11-05 15:00 | Phase I.4: file-table gained two rows (`src/auth/getGoogleAuthConfig.ts` + the existing `src/index.ts` row gained the wrapper call-out) and the test-count note grew 20 → 28. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts` | 2026-11-05 15:00 | Phase I.4: deleted — replaced by the lib's typed wrapper (this file is no longer required at the consumer). |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.test.ts` | 2026-11-05 15:00 | Phase I.4: deleted (paired with the typed-wrapper migration). Pac-atoll SPA's local Vitest count drops 17 → 9 (the 8 deleted cases + the 9 surviving `usePostMessageSender` cases). |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-11-05 15:00 | Phase I.4: replaced local `import { getAtollConfig } from './shell/getAtollConfig'` with the lib's `getGoogleAuthConfig` import from `archipelago-architecture-core-react-authentication-google`. Boot-sequence Javadoc rewritten to reference the lib wrapper (with a cross-point to the openapi-static-gen session-35 design-of-record); no behavioural change beyond the import swap. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-11-05 15:00 | Phase I.4: removed `src/shell/getAtollConfig.ts` row from the file-table; added a new `src/main.tsx` block pointing at the lib wrapper; updated Vitest counts (consumer 17 → 9; lib 20 → 28; IT 7 → 8); cross-tier JSON contract row renamed `AtollConfigResponse/googleClientId` → `GoogleAuthenticationConfigurationResponse/googleClientId` (matches both sides — JVM record + TS wrapper interface share the camelCase field). |
| `examples/pacific-atoll/README.md` | 2026-11-05 15:00 | Phase I.4: Vitest count line updated `17 cases: 8 getAtollConfig + 9 usePostMessageSender` → `9 cases: 9 usePostMessageSender` (consumer-side cases moved to the framework lib). |
| `examples/pacific-atoll/atoll-react-ui/vitest.config.ts` | 2026-11-05 15:00 | Phase I.4 final cleanup: the comment about `getAtollConfig.test.ts` running under Node is stale (the file was deleted in Phase I.4). Rewritten to note that the framework auth-google lib's `getGoogleAuthConfig.test.ts` rides on the same jsdom env for config simplicity even though it doesn't strictly need it. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/ShellFrame.tsx` | 2026-11-05 15:00 | Phase I.4 final cleanup: the class-Javadoc previously referenced `/api/atoll/config` and a now-stale `main.tsx:11` line. Rewritten to point at `/api/auth/google/config` via the framework lib's `getGoogleAuthConfig()` typed wrapper (the Session I import swap). The old URL is mentioned in a parenthetical to document the Session E → Session I migration history for any reader tracing back through the auth series. |
| `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md` (Phase I.5 close-out) | 2026-11-05 15:30 | **Drift close-out #1** — top-of-file **Amendment 2026-11-05** blockquote added above the §Summary pane: the high-level Summary + Architectural changes bullets describe the design as drafted, not as executed; the §Change-log table + Phase closures are the source of truth; the openapi-static-gen-session-35 record is the design record for the chosen hand-rolled typed wrapper; the `/api/auth/me` SDK retrofit remains a future-session item. |
| `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md` (Phase I.5 close-out) | 2026-11-05 15:30 | **Drift close-out #2** — §Architectural changes bulleted as **I.4 (final)** (previously just "I.4") to spell out: lib-typed-wrapper adoption vs. abandoned plugin opt-in path; `/api/auth/me` SDK retrofit deferred to a future session; seashell Phase G.2-resumed Phase 3 is the deferred-resumption target. |
| `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md` (Phase I.5 close-out) | 2026-11-05 15:30 | **Drift close-out #3** — the **Phase I.5 closed** marker added above the existing Phase I.4 / I.3 / I.2 closures: enumerates the 5 drift items resolved this turn (Session I amendment, G.1 amendment row, G.2 narrative-and-point-4, master-plan §G amendment blockquote, both README chronology bullets). |
| `dev-log/authentication/atoll-integration-session-g-act1-seashell-bff-authentication-wiring.md` (Phase I.5 supersession annex) | 2026-11-05 15:30 | **Drift close-out #4** — single appended table row whose Date/Time column reads **Amendment on 2026-11-05 — supersession note** (this paragraph, not a file edit). Note explicitly states that the 11:46 / 11:51 rows above are factually accurate at their written timestamps but were SUPERSEDED by Session I (Phase I.3 closed 2026-11-05 14:50): seashell's `permitAll` gained `/api/auth/google/config`; the (b2) baked-const claim was reversed; the static-OpenAPI spec emitter gained `com.archipelago.core.authentication.google`; seashell IT grew 7 → 8 cases. *Documentation-only correction — no source files in the archived Act's scope were touched retroactively.* |
| `dev-log/authentication/atoll-integration-session-g-act2-seashell-spa-authentication-wiring.md` (Phase I.5 supersession) | 2026-11-05 15:30 | **Drift close-out #5** — top-of-file **Plan supersession 2026-11-05** blockquote added above §Summary: the narrative describes the (b2) baked-const design drafted before Session I; the (b2) `src/auth/clientId.ts` file referenced in point 4 was never created; Phase 1 build/test infra is preserved; resumption reads Session I first. Point 4 rewritten from "Baked `GOOGLE_CLIENT_ID` constant" to "**Typed wrapper adoption**" (`getGoogleAuthConfig()` from `:core:react:authentication:google`; BFF-as-source-of-truth per the master-plan rewrite of (b2)). |
| `dev-log/authentication/authentication-atoll-integration-plan.md` (Phase I.5 plan reconcil­iation) | 2026-11-05 15:30 | **Drift close-out #6** — `#### Standalone fallback (when not iframe-mounted in pac-atoll)` subsection header followed by a **Amended 2026-11-05** blockquote: the (b2) baked-const design in this subsection was superseded by Session I; BFF-as-source-of-truth is now authoritative; the OAuth `clientId` is consumed via the framework lib's typed wrapper. Cross-refs to Session I, the typed wrapper file, and the openapi-static-gen-35 record. The (b1)/(b2)/(b3) analysis below the blockquote is preserved verbatim as the historical decision record; the (b3) "router-engine swap" framing is no longer the live design space. |
| `dev-log/authentication/README.md` (Phase I.5 chronology refresh) | 2026-11-05 15:30 | **Drift close-out #7** — chronology bullet for Sessions A–F updated: E's bullet reference to "the BFF's `GET /api/atoll/config`" → "the BFF's `GET /api/auth/google/config` (was `/api/atoll/config` before Session I)". Two new bullets added: one for Sessions G.1 + G.2 (with explicit supersession annotations per file) and one for Session I (3-class move + lib-typed-wrapper adoption summary). |
| `dev-log/openapi-static-gen/README.md` (Phase I.5 chronology refresh) | 2026-11-05 15:30 | **Drift close-out #8** — single multi-line chronology bullet appended for `openapi-static-gen-session-35-library-typed-wrapper-pickup.md`: documents the library-owned typed wrapper as the workaround for the library-side generation gap, the consumer-isolation-principle blocker (lib cannot reference a consumer in `examples/`), and the future `*:openapi-emitter` plugin hand-off. Cross-refs Session I. |