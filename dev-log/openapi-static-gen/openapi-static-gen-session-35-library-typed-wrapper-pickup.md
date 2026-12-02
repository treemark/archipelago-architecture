# Session 35 — Library-owned typed wrapper (library-side generation workaround)

## Summary

Captures the framework's design **decision** (Session I / Phase I.4 will land
the code) to ship a hand-rolled typed wrapper for
`GET /api/auth/google/config` directly from
`:core:react:authentication:google`, rather than generating the SDK function
in each consumer's `src/api/generated/`. This entry is the design-of-record
for the architectural move; the code change that executes it is the
substantive Phase I.4 work that follows.

The entry lives under `dev-log/openapi-static-gen/` (not
`dev-log/authentication/`) because the architectural concern is
**how the openapi-static-gen pattern maps onto library-side
consumers**, not authentication. The Java-side movement is
captured in
[`dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md`](../../authentication/atoll-integration-session-I-google-auth-config-refactor.md).

## Decision

The framework's openapi-static-gen tooling
(`build-plugin/.../ApiClientSupport.groovy`) emits TS SDK
artefacts into a **consumer-side** `src/api/generated/default/`
— works today for every consumer that hooks it up
(`examples/seashell-island/react-ui/build.gradle` line 21).

For a **library-side** consumer, the spec-consumption direction
is incompatible with the consumer-isolation principle
(`fundamentals.md` §"Consumer-isolation principle"): the library
cannot declare `producerProject = ':examples/...'` (would create
a `core` → `examples` dep), nor `producerProject =
':core:spring:...'` (the JVM lib has no Spring Boot fat jar to
fork). Library-side spec emission from a non-service producer is
a real plugin extension, **out of scope** for Session I.

The decision: ship a **hand-rolled typed wrapper** from the
library. For single-endpoint, single-field shapes (this case),
this is materially simpler than re-generating per consumer and
honours the **Library version drift over central pinning**
value in `fundamentals.md` by making the lib the canonical TS
contract owner.

## Trade-offs

| Aspect | Hand-rolled wrapper (chosen) | Library-side generation (not yet possible) |
|---|---|---|
| Single source of truth for the TS shape | Library's TS interface (hand-rolled, cross-references JVM record per code review) | Library's generated `sdk.gen.ts` (auto-derived) |
| Compile-time TS ↔ JVM shape verification | None — drift caught at PR review | Compile-time via codegen |
| Per-field sync cost | Low (one field today) | Trivial (zero) |
| Plugin extension required | None | `*:openapi-emitter` plugin work |
| Future-friendly | When JVM-side emission lands, replace the hand-rolled interface with a re-export of the generated one — no consumer-side changes | Same |
| Hand-off / scope | Phase I.4 + Vitest cases added; no plugin work | Future plugin-extension effort; out of scope here |

## Plan / scope

The typed-wrapper work lands in **Phase I.4**. Concrete files:

- **NEW** `core/react/authentication/google/src/auth/getGoogleAuthConfig.ts` — typed wrapper function + `GoogleAuthenticationConfiguration` TS interface mirroring the JVM record's JSON shape.
- **NEW** `…/test/getGoogleAuthConfig.test.ts` — 6 cases (200 + string-id, 200 + null, 200 + empty, 200 + missing field, non-2xx, net-fail).
- **DELETE** `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts` + its test (8 cases). Pac-atoll SPA's `main.tsx` imports the library wrapper instead.
- **DELETE** `examples/seashell-island/react-ui/src/config/getSeashellConfig.ts` (the abandoned per-island design). Seashell SPA's `main.tsx` adopts the library wrapper.
- **NEW** `core/react/authentication/google/src/index.ts` export lines + README updates.

`api/generated/` stays empty for the auth-config endpoint on
both consumer SPAs (the wrapper is hand-rolled; other consumer
endpoints continue to use `archipelago.react-typescript-client`).

## Constraints honored

- **Provider-isolation**: wrapper lives in `:core:react:authentication:google` (Google-specific), not `:core:react:authentication` (provider-agnostic SPI).
- **Consumer-isolation**: zero `examples/` references in the new wrapper file; the wrapper is purely provider-side + a generic HTTP fetch.
- **No new vendor SDK at the wrapper layer**: continues the single-chokepoint rule. No direct `@react-oauth/google` import in the wrapper.

## Recommended next steps

- Phase I.4 wrapper lands; consumer shells swap to it; SPA-side Vitest counts (8 → 0 for `getAtollConfig.ts` on pac-atoll; +6 new wrapper tests on `:google`).
- Future plugin work (out of scope): a `*:openapi-emitter` task on the JVM lib side that snapshots the controller's spec without booting a service. When that lands, this entry's `## Trade-offs` column 2 becomes feasible.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/openapi-static-gen/openapi-static-gen-session-35-library-typed-wrapper-pickup.md` | 2026-11-05 14:35 | New: this file. Created now (slightly ahead of Phase I.4's first write) to lock the design-of-record for the typed-wrapper work. Decision: library ships a hand-rolled typed wrapper rather than library-side generated SDK; the JVM-side `*:openapi-emitter` plugin extension is a future, out-of-scope hand-off. Companion to `dev-log/authentication/atoll-integration-session-I-google-auth-config-refactor.md` (the Java-side move). |
| `core/react/authentication/google/src/auth/getGoogleAuthConfig.ts` | 2026-11-05 15:00 | Phase I.4 design-ship (companion to the Session I work above): typed wrapper landed in this lib's `src/auth/` package with the JVM record's camelCase JSON shape (`GoogleAuthenticationConfiguration.googleClientId`). Trade-off chosen: hand-rolled rather than `*:openapi-emitter` — see the ## Trade-offs section of this dev-log for the canonical comparison. |
| `core/react/authentication/google/src/test/getGoogleAuthConfig.test.ts` | 2026-11-05 15:00 | Phase I.4 design-ship (companion): 8 Vitest cases — 5 happy-path normalization cases + 2 failure-mode (non-2xx; net-fail) cases + 1 default-path assertion. Picked the smallest reasonable evidence set so PR review hooks on any shape drift. |
| `core/react/authentication/google/src/index.ts` | 2026-11-05 15:00 | Phase I.4 design-ship (companion): public-surface re-exports added for `getGoogleAuthConfig()` and the `GoogleAuthenticationConfiguration` interface. Reverse direction (the lib's compiled output, post-tsc) was already on the consumer's classpath via Session A's link-dep wiring; the new exports ride on top. |
| `examples/pacific-atoll/atoll-react-ui/src/shell/getAtollConfig.ts` | 2026-11-05 15:00 | Phase I.4 design-ship (companion): deleted. The example SPA's hand-rolled fetcher is replaced by the lib's typed wrapper — this is the row that demonstrates the "library as canonical TS contract owner" decision in action. |
| `examples/pacific-atoll/atoll-react-ui/src/main.tsx` | 2026-11-05 15:00 | Phase I.4 design-ship (companion): `import { getGoogleAuthConfig } from "archipelago-architecture-core-react-authentication-google"` + the function call site. Single-line consumer change; no boot-sequence behavioural difference. |
| `examples/pacific-atoll/atoll-react-ui/README.md` | 2026-11-05 15:00 | Phase I.4 design-ship (companion): `src/main.tsx` block rewritten to point at the lib wrapper (was: `src/shell/getAtollConfig.ts` block). Vitest count row reformatted to reflect the consumer 17 → 9 / lib 20 → 28 / IT 7 → 8 split. |