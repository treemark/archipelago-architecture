# Forms end-to-end plan — generic CRUD + server-driven validation + form metadata

## Summary

Six-session plan to add a generic, framework-owned form contract to
the archipelago. The pagination example is the seed; the seashell
table is the reference consumer. The shape of the work was decided in
a plan-mode discussion (the conversation that produced this dev-log
file) and is now being implemented.

The plan reuses the BFF pattern that the pagination work settled on:

- Framework-owned wire contract in `core/spring/form` (analogous to
  `core/spring/pagination`).
- Example-owned controller in
  `examples/seashell-island/spring-service/.../form/`.
- Single per-tag SDK class on the React side (`SeashellService`),
  generated from the BFF's OpenAPI spec, consumed by a small
  `<Form>` library in `core/react/form`.

The new pieces (none of which the pagination work has today):

- Six endpoints per resource, not one. CRUD is four verbs; this adds
  the dry-run validation and the metadata.
- Server-side validation as the single source of truth. No
  client-side constraint logic runs. The form library translates
  server `fieldErrors` into RHF's `formState.errors`; nothing else.
- Per-form metadata (returned by `GET /api/<resource>/meta`) so the
  UI can render selects, type-aheads, and any other input whose
  options are server-driven.
- Optimistic locking round-tripped through the form DTO. Every form
  that backs a `ArchipelagoEntity` carries the `version` field; the
  BFF copies it onto the entity before `save`, Hibernate's
  `WHERE id = ? AND version = ?` clause does the rest.

The full plan is below. Each session has its own scope, a list of
the READMEs that were read at planning time, a list of files
written or modified, and a verification command.

## Status

This dev-log is created at the *start* of Session 1 (the framework
server-side surface in `core/spring/form`). The Summary, Session
breakdown, and Open Questions sections are the design as agreed in
the plan-mode discussion. The Change log and Recommended next steps
are appended at the end of each session.

## Concurrent cleanup: `LongVersionedEntity` removal

The decision to drop `LongVersionedEntity` was made in the same
plan-mode discussion. The class was a stop-gap added in
`dev-log/core/core-spring-jpa-skeleton.md` (line 250, created
2026-08-06) because Hibernate 6 didn't ship a `VersionJavaType<UUID>`
SPI. That blocker is now resolved by `UuidVersionJavaType`
(`core/spring/jpa/src/main/java/.../entity/UuidVersionJavaType.java`)
and every example/test in the repo uses `ArchipelagoEntity` (UUID
version). The `Long` variant has no consumers and no tests.

`pagination-table-skeleton.md` lines 589-597 document the prior
rationale for keeping it ("a future session could remove it once
the team is confident no consumer needs it"); this is that future
session.

**What gets removed** in Session 1:


## The plan

### Session 1 — `core/spring/form` framework surface + `core/spring/jpa` Versioned interface

**Scope**

- `core/spring/jpa` — add `Versioned` interface; make
  `ArchipelagoEntity implements Versioned`; remove
  `LongVersionedEntity`; update Javadocs and README.
- `core/spring/form` — create the framework surface:
  `FormDefinition`, `FormFieldDefinition`, `FormFieldType`,
  `TypeAheadResponse`, `FormVersioned`, `FormVersionApplier`,
  `FormValidationException` + `FieldError` + envelope,
  `FormConflictErrorResponse`, `FormIntent`, `FormExceptionHandler`,
  README.
- `dev-log/forms/forms-end-to-end-plan.md` — this file.

**Markdown reviewed**

- `AGENTS.md` (root) — full
- `README.md` (root) — full
- `core/spring/jpa/README.md` — full
- `core/spring/pagination/README.md` — full
- `examples/seashell-island/README.md` — full
- `dev-log/pagination/pagination-end-to-end-plan.md` — full (the
  five-session pagination plan this form plan mirrors)
- `dev-log/pagination/pagination-table-skeleton.md` — "Spec deviations —
  @Version column type" + "Migration-path impact" sections
- `dev-log/core/core-spring-jpa-skeleton.md` — full


- `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/LongVersionedEntity.java`
  — deleted.
- `core/spring/jpa/README.md` — three `LongVersionedEntity`

**READMEs scanned** (this session)

- `core/spring/jpa/` — `README.md` (full)
- `core/spring/jpa/.../entity/` — no `README.md`
- `core/spring/jpa/.../repository/` — no `README.md`
- `core/spring/form/` — no `README.md` (we'll write one)
- `/` (root) — `README.md` (full), `AGENTS.md` (full)
- `dev-log/` — no `README.md`
- `examples/seashell-island/` — `README.md` (full)
- `atoll/` — `README.md` (full)
- `documentation/architecture/` — `patterns.md` and `overview.md`
  (full, for the BFF/SDK pattern reference)


**Planned changes**

- Create `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/Versioned.java`
  — marker interface (`UUID getVersion()`, `void setVersion(UUID)`).
- Edit `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java`
  — `implements Versioned`, `@Override` on the two accessor methods
  (already Lombok-generated), Javadoc loses the
  `LongVersionedEntity` reference.
- Delete `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/LongVersionedEntity.java`.
- Edit `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java`
  — Javadoc loses the `LongVersionedEntity` parenthetical.
- Edit `core/spring/jpa/README.md` — three `LongVersionedEntity`
  references removed; new "UUID is the only supported `@Version`
  type" invariant added.
- Edit `core/spring/form/build.gradle` — add
  `api project(':core:spring:jpa')` so `FormVersionApplier` can
  reference the `Versioned` interface.



  references removed (lines 14, 88, 175); the class-summary table

- Create `core/spring/form/src/main/java/com/archipelago/core/form/model/FormDefinition.java`
  — record `{ Map<String, FormFieldDefinition> fields }`.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java`
  — record carrying the per-field metadata (type, required, label,
  placeholder, maxLength, min, max, integer, enumValues, typeAhead).
- Create `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldType.java`
  — enum (`TEXT`, `NUMBER`, `DATE`, `BOOLEAN`, `ENUM`, `TYPE_AHEAD`).
- Create `core/spring/form/src/main/java/com/archipelago/core/form/model/TypeAheadResponse.java`
  — `record(List<T> items)`.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/FormVersioned.java`
  — marker interface for form DTOs that participate in optimistic
  locking.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/FormVersionApplier.java`
  — copies `form.getVersion()` onto `entity` (which must be
  `Versioned`); throws `IllegalStateException` if the entity is
  not `Versioned`. This is the line that makes the optimistic
  lock fire.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormValidationException.java`
  — `RuntimeException(List<FieldError>)`.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/exception/FieldError.java`
  — `record(String field, String code, String message)`.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormErrorResponse.java`
  — the wire envelope (error, message, timestamp, fieldErrors).
- Create `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormConflictErrorResponse.java`
  — the wire envelope (error, message, timestamp, currentVersion).
- Create `core/spring/form/src/main/java/com/archipelago/core/form/web/FormIntent.java`
  — enum + header constant.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/web/FormExceptionHandler.java`
  — `@RestControllerAdvice` mapping
  `MethodArgumentNotValidException` +
  `ConstraintViolationException` + `FormValidationException` →
  400 + `FormErrorResponse`, and
  `OptimisticLockingFailureException` +
  `StaleObjectStateException` → 409 +
  `FormConflictErrorResponse`.
- Create `core/spring/form/src/main/java/com/archipelago/core/form/README.md`
  — the full contract, including the optimistic-locking section,
  the live-vs-submit intent, the type-ahead shape, the "no
  client-side validation" rule, and the `LongVersionedEntity`
  removal cross-reference.


  row, the "Prefer the standard Hibernate Long @Version" paragraph,
  and the parenthetical reference in the `Beach` / `SeaShell`
  example. A new invariant is added: **"UUID is the only supported
  `@Version` type. There is no `Long @Version` variant."**
- `ArchipelagoEntity.java` Javadoc — the
  "{@link LongVersionedEntity} remains available" sentence at

**Verification**

- `./gradlew :core:spring:jpa:test` — existing tests pass
  (no test changes; the `Versioned` addition is non-breaking).
- `./gradlew :core:spring:form:compileJava` — the new code
  compiles (a `:test` task will be added in Session 5 when the
  handler unit tests are written).
- `./gradlew :examples:seashell-island:spring-service:compileJava` —
  the example's `SeaShell` / `Beach` entities still compile
  (they extend `ArchipelagoEntity`, which now `implements
  Versioned`; the change is a non-breaking widening of the
  class's type signature).

### Session 2 — Example server: form DTO, service, controller

**Scope**

- `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/`
  — `ShellForm`, `ShellFormMetadata`, `BeachOption` (the
  type-ahead projection), `ShellFormService`,
  `ShellFormController`.
- `examples/seashell-island/README.md` — add a "Form endpoint" section
  to the Status block.

**Planned changes**

- `form/ShellForm.java` — `record ShellForm(UUID id, UUID version,
  String species, String color, Size size, BeachOption beach,
  LocalDate discoveredOn) implements FormVersioned`.
- `form/BeachOption.java` — `record BeachOption(UUID id, String
  name)` for the type-ahead's projection.
- `form/ShellFormMetadata.java` — builds the `FormDefinition<ShellForm>`
  instance, the source of truth for `GET /api/seashell/meta`.
- `form/ShellFormService.java` — the service tier. Six methods
  (`load`, `create`, `update`, `delete`, `liveValidate`,
  `submitValidate`) + a `listTypeAheadBeaches(query, limit)` for
  the type-ahead. The `update` method calls
  `FormVersionApplier.applyVersion(form, entity)` before
  `repository.save(entity)`.
- `form/ShellFormController.java` — the 6 endpoints, all
  sharing the `seashell` OpenAPI tag.

**Verification**

### Session 3 — Example server: integration test

**Scope**

- `examples/seashell-island/spring-service/src/test/java/com/archipelago/pagination/example/form/ShellFormControllerIT.java`
  — MockMvc against the Testcontainers Postgres.

**Planned changes**

- The IT covers the 6 happy paths (create / load / update /
  delete / validate / meta) and the 4 error envelopes
  (validation 400, not-found 404, conflict 409, server 500).
  Two specific cases worth calling out:
  - `update_withStaleVersion_returns409` — load (V1), update
    in a separate repository call (V2), then submit the form
    carrying V1, expect 409 + `form_conflict` with
    `currentVersion: null`.
  - `update_withCurrentVersion_succeedsAndReturnsNewVersion` —
    load (V1), submit carrying V1, expect 200 + V2 (the new
    version Hibernate just assigned).

**Verification**

- `./gradlew :examples:seashell-island:spring-service:test` — all
  green, including the new IT and the existing
  `ExampleApplicationIT` + `ShellPaginationControllerIT`.

### Session 4 — OpenAPI regen + SDK consumer

**Scope**

- Run the static OpenAPI generator against the example's
  `spring-service` (the `generateOpenApi` task from
  `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md`).
- Regenerate the React UI's SDK.
- Wire the consumer's `useMutation` calls against the new
  `SeashellService` methods.

**Planned changes**

- The example's React UI gets five new methods on the
  generated `SeashellService` class:
  `postSeashell`, `getSeashellById`, `putSeashellById`,
  `deleteSeashellById`, `postSeashellValidate`,
  `getSeashellMeta`, and a `getBeachTypeAhead` method for the
  type-ahead endpoint.
- The form library's data hooks are wired to these methods
  (Session 5).

**Verification**


### Session 5 — `core/react/form` library

**Scope**

- `core/react/form/` — the React form library.
- `core/react/form/README.md` — the library surface.

**Planned changes**

- `core/react/form/src/Form.tsx` — RHF wrapper. Reads
  `FormDefinition<F>` (passed as a prop or fetched from
  `/api/<resource>/meta`). Owns the `onBlur` live-validate.
  Owns the submit-validate. Owns the server-error mapping.
  Owns the conflict-dialog wiring.
- `core/react/form/src/FormField.tsx` — per-field dispatcher on
  `kind`. Maps `text`/`number`/`date`/`boolean`/`enum`/`typeAhead`
  to the right MUI primitive.
- `core/react/form/src/useTypeAhead.ts` — the data hook for
  type-ahead inputs. Uses `useQuery` with a `queryKey` of
  `[endpoint, query]` and an `enabled: query.length >=
  minQueryLength` gate.
- `core/react/form/src/useFormConflict.ts` — the 409-handling
  hook. The reload path re-fetches the prefill and re-populates
  the form.
- `core/react/form/src/mapServerErrorsToRfh.ts` — pure utility.
- `core/react/form/src/types.ts` — the wire types
  (`FormDefinition`, `FormFieldDefinition`, `FieldType`,
  `TypeAheadConfig`).
- `core/react/form/src/index.ts` — public surface (re-exports).
- `core/react/form/src/test/Form.test.tsx` — Vitest + RTL unit
  tests for the live-validate flow, the submit-validate flow,
  the conflict flow, the type-ahead flow, the error-mapping
  utility.
- `core/react/form/package.json` — add `react-hook-form`,
  `@mui/material`, `@mui/x-data-grid` (peer), `zod` (NOT
  needed — we explicitly do not use Zod for validation since
  the server is the only source of truth).

**Verification**

- `./gradlew :core:react:form:test` — all green.

### Session 6 — Example consumer: dialog, buttons, integration

**Scope**

- `examples/seashell-island/react-ui/src/ShellFormDialog.tsx` —
  the `<Dialog>` host.
- `examples/seashell-island/react-ui/src/ShellFormFields.tsx` — the
  per-field declarations.
- `examples/seashell-island/react-ui/src/PaginationTableDemo.tsx` —
  add the `New` / `Edit` / `Delete` buttons; wire the dialog
  state; wire the optimistic-update + conflict-rollback flows.

**Planned changes**

- The pagination table gets a `New` button at the top; rows
  get `Edit` and `Delete` action buttons via the
  `renderActions` slot (a follow-up to Session 4 of the
  pagination plan).
- The dialog state (`{ open, mode, initialValues }`) lives in
  `PaginationTableDemo`; the dialog itself is rendered once
  and toggled by mode.
- The `useMutation.onError` callback dispatches on the response
  shape: 400 → `mapServerErrorsToRfh`, 404 → toast, 409 →
  `useFormConflict` opens the conflict dialog with a "Reload"
  button.

**Verification**

- Manual smoke test against the running BFF (the dev workflow
  documented in `examples/seashell-island/README.md`).

### Session 7 — Final dev-log + README updates

**Scope**

- This dev-log file: append the change log, the
  recommended-next-steps, and the cross-references to the
  other dev-logs.
- `examples/seashell-island/README.md` — append a "Form endpoints"
  section alongside the existing "Pagination endpoint IT"
  section.
- `core/spring/form/README.md` and `core/react/form/README.md`
  — already written in Sessions 1 and 5; minor cross-link
  updates if needed.


- `./gradlew :examples:seashell-island:react-ui:generateReactApiClient`
  — runs to completion; the generated `seashell.gen.ts` includes
  the new methods.

## Open questions (resolved)

The plan-mode discussion resolved all of the originally-open
questions. For the record:

1. **Partial-form live-validate:** `X-Archipelago-Form-Intent`
   header. The header is set to `live-validate` on the 5th
   endpoint; the BFF's intent-aware validator treats null
   fields as "not yet filled in" and skips `@NotBlank`. The 4
   CRUD endpoints get the default intent (full validation).
2. **Type-ahead binding:** the form DTO carries
   `beach: { id, name }` and the BFF extracts the `id` for
   the FK. The DTO matches the type-ahead's display shape.
3. **Type-ahead endpoint on the same controller:** all 6
   endpoints on `ShellFormController`; one per-tag SDK class.
4. **Live-validate trigger:** `onBlur` only.
5. **Delete is unvalidated.**
6. **Server-error UX split** confirmed.
7. **Dynamic metadata:** future session; the library's API
   leaves room.
8. **Package path:** `com.archipelago.seashell.example.form`.
9. **Optimistic locking:** the form DTO carries `version`; the
   service tier's `update` calls
   `FormVersionApplier.applyVersion(form, entity)` before
   `save()`. Hibernate's `WHERE id = ? AND version = ?` clause
   does the rest; 0 rows updated → `OptimisticLockingFailureException`
   → 409 + `form_conflict` envelope with `currentVersion: null`.
10. **`LongVersionedEntity`:** removed. UUID is the only
    supported `@Version` type.

## Cross-references

- `dev-log/pagination/pagination-end-to-end-plan.md` — the five-session
  pagination plan this form plan mirrors. The pagination
  work is the seed for the form work; the file documents the
  BFF/SDK pattern in detail.
- `dev-log/pagination/pagination-table-skeleton.md` lines 589-597 — the
  prior rationale for keeping `LongVersionedEntity`. This
  form plan is the future session that page 596 said "could
  remove it once the team is confident no consumer needs it."
- `dev-log/core/core-spring-jpa-skeleton.md` line 250 — the original
  creation of `LongVersionedEntity` (2026-08-06). Untouched;
  the historical record.
- `dev-log/openapi-static-gen/openapi-static-gen-session-17-pickup.md` — the
  OpenAPI static-generation work that the example's BFF
  builds on. Session 4 of this plan reuses that pipeline.
- `core/spring/pagination/README.md` — the JPA-agnostic
  pagination wire contract; the form contract follows the
  same shape.
- `core/spring/jpa/README.md` — the JPA conventions the
  form work builds on (entity base, repository base,
  pagination mapper, testcontainers test-support).

## Recommended next steps

### After Session 1 (current state)

Session 1 is complete. The framework's server-side surface
is in place:

- `core/spring/jpa` — `Versioned` interface added,
  `ArchipelagoEntity implements Versioned`, `LongVersionedEntity`
  removed, JPA README updated to reflect the new "UUID is the
  only supported `@Version` type" invariant.
- `core/spring/form` — 12 new files: the model package
  (`FormDefinition`, `FormFieldDefinition`, `FormFieldType`,
  `TypeAheadResponse`); the exception package (`FieldError`,
  `FormValidationException`, `FormErrorResponse`,
  `FormConflictErrorResponse`); the framework's
  `FormVersioned` and `FormVersionApplier` (the line that
  makes optimistic locking fire); the web package
  (`FormIntent` enum + `FormExceptionHandler`).
- `core/spring/form/README.md` — the full contract
  documented.
- `dev-log/forms/forms-end-to-end-plan.md` — this file.

**What still needs to happen (Sessions 2-7)**:

- **Session 2**: example's `ShellForm`, `BeachOption`,
  `ShellFormMetadata`, `ShellFormService`, `ShellFormController`
  in `examples/seashell-island/spring-service/.../form/`.
  `ShellFormService.update` calls
  `FormVersionApplier.applyVersion(form, entity)` before
  `save(entity)`. 6 endpoints on one controller.
- **Session 3**: `ShellFormControllerIT` against
  Testcontainers. The 6 happy paths + 4 error envelopes,
  with `update_withStaleVersion_returns409` exercising the
  optimistic-locking path.
- **Session 4**: regenerate the OpenAPI spec; regenerate
  the React UI's SDK; the consumer's `SeashellService`
  gains 7 new methods (create, read, update, delete,
  validate, meta, type-ahead).
- **Session 5**: `core/react/form` library — `Form`,
  `FormField`, `useTypeAhead`, `useFormConflict`,
  `mapServerErrorsToRfh`, the wire types, the README,
  Vitest + RTL unit tests.
- **Session 6**: example consumer — `ShellFormDialog`,
  `ShellFormFields`, the `New` / `Edit` / `Delete` buttons
  on `PaginationTableDemo`, the optimistic-update +
  conflict-rollback flow.
- **Session 7**: dev-log finalization + the example README
  update + cross-link updates.

**Open risks worth flagging before Session 2**:

- The `FormExceptionHandler.translateCode` switch
  collapses `@Size` violations to a single `TOO_SHORT` code
  (regardless of whether `min` or `max` was violated). The
  message distinguishes them; the code does not. A future
  enhancement can read the violation's
  `ConstraintDescriptor` attributes to pick
  `TOO_SHORT` vs `TOO_LONG`. Out of scope for this
  session.
- The `MethodArgumentNotValidException` path uses Spring's
  `code` string as the translation key. The default Spring
  codes for Jakarta constraints are the annotation's simple
  class name (`NotBlank`, `Size`, etc.), but a custom
  validator (e.g. a class-level `@ValidShellForm`) would
  surface a different code. The handler's `default`
  branch in `translateCode` returns `CUSTOM` for unknown
  codes, so the worst case is "user sees the message, no
  i18n hint" — acceptable.
- The `currentVersion: null` design decision (per
  `FormConflictErrorResponse`'s Javadoc) is a known
  compromise. A future session could add a "force
  overwrite" path with a `REQUIRES_NEW` transaction; the
  wire contract leaves room.






- `./gradlew :examples:seashell-island:spring-service:bootRun` — boots.
- Manual smoke test via `curl` (a future session will add
  MockMvc IT).


  line 40 is removed; the class now implements `Versioned` instead.
- `ArchipelagoJpaRepository.java` Javadoc lines 42-46 — the
  parenthetical "`LongVersionedEntity` callers" reference is
  removed.

**What stays**:

- The historical dev-logs
  (`dev-log/core/core-spring-jpa-skeleton.md`,
  `dev-log/pagination/pagination-table-skeleton.md`) are not edited. They are
  the project record of when the class was created and why it was
  kept. Rewriting them would falsify the project history.
- `ArchipelagoEntity` continues to carry `@Version UUID version`;
  the only public-API change is the new `implements Versioned`
  clause, which is a non-breaking addition (every existing
  `ArchipelagoEntity` subclass is implicitly a `Versioned`).


### After Step 0 + Step 1 (current state)

Step 0 is a framework follow-up that landed in the same
session as Step 1 (the example wiring) because the
example's `ShellFormService` calls
`FormVersionApplier.applyVersion`, which now delegates to
the JPA-agnostic `core.spring.VersionApplier` in
`core:spring`. Step 0 also adds the `CustomTypeConfig`
extension point on `FormFieldDefinition` for consumer
field types beyond the framework's six standard ones.

**Step 0 — framework follow-up:**

- New in `core:spring` (the shared Spring island base):
  - `com.archipelago.core.spring.Versioned` — JPA-agnostic
    marker interface. Moved from
    `com.archipelago.core.jpa.entity.Versioned`. The
    `Versioned` contract is the leaf of the versioned-entity
    dependency graph; both `core:spring:jpa` (which
    implements it on `ArchipelagoEntity`) and
    `core:spring:form` (which uses it via `FormVersioned`)
    depend on `core:spring`, not on each other.
  - `com.archipelago.core.spring.VersionApplier` — static
    utility. The single line the service tier calls
    before `save` to make Hibernate's optimistic lock
    fire. Throws `IllegalStateException` if the entity is
    not `Versioned`. The form lib's `FormVersionApplier`
    is a one-line forwarder on top.
  - `core:spring/README.md` — the "shared Spring island
    base" contract. Documents the dependency rules (leaf
    module, JPA-agnostic, Web-agnostic) and the rationale
    for keeping `Versioned` in `core:spring` rather than
    a new `core:spring:versioned` module.
- `core:spring:jpa`:
  - `com.archipelago.core.jpa.entity.Versioned` — deleted.
  - `ArchipelagoEntity` — `implements Versioned` now
    imports from `com.archipelago.core.spring`.
  - `ArchipelagoJpaRepository` — Javadoc cross-reference
    updated.
  - `build.gradle` — added `api project(':core:spring')`.
  - `README.md` — new "Depends on `core:spring` for the
    `Versioned` contract" bullet.
- `core:spring:form`:
  - `build.gradle` — replaced
    `api project(':core:spring:jpa')` with
    `api project(':core:spring')` and added the Spring web
    deps. The JPA exception types the
    `FormExceptionHandler` catches are `compileOnly` —
    the form lib is now genuinely JPA-agnostic.
  - `FormVersioned` — now `extends
    com.archipelago.core.spring.Versioned`.
  - `FormVersionApplier` — now a one-line forwarder:
    `VersionApplier.applyVersion(form.getVersion(), entity)`.
  - `FormFieldDefinition` — added a new
    `CustomTypeConfig customType` field (nested record
    with `kind` + `config: Map<String, Object>`). The
    framework's extension point for consumer-defined
    field types beyond the six standard ones.
  - `README.md` — updated the class summary table; added
    a "Custom field types" section; updated the
    "Dependency rules" section.

**Step 1 — example wiring (`ShellForm` on
`/api/seashell/form` with the `SeaShellForm` tag):**

- Five new files in
  `examples/seashell-island/spring-service/.../form/`:
  - `ShellForm` — record carrying the seven form DTO
    fields with Jakarta Bean Validation annotations.
    `implements FormVersioned` with explicit
    `getVersion()` / `setVersion(UUID)` overrides
    (records don't generate these by default). The
    Jakarta `Size` annotation is FQN'd to avoid a name
    clash with the `Size` enum.
  - `BeachOption` — `record BeachOption(UUID id, String
    name)`. The type-ahead projection.
  - `ShellFormMetadata` — static
    `FormDefinition<ShellForm> DEFINITION` with seven
    entries. The `species` field carries a
    `CustomTypeConfig` payload as a documentation
    example.
  - `ShellFormService` — Spring `@Service`. Methods:
    `load`, `create`, `update`, `delete`, `validate`
    (domain-rule seam, no rules today),
    `listTypeAheadBeaches`. Mappings:
    `mapFormOntoEntity` + `toForm`. The update path does
    an explicit version check (`form.getVersion()` vs
    `entity.getVersion()`) and throws
    `ObjectOptimisticLockingFailureException` on
    mismatch; the framework's `FormExceptionHandler`
    maps the exception to a 409 + `form_conflict`
    envelope. The explicit check is necessary because
    Hibernate 6's `WHERE` clause for UUID `@Version`
    uses the entity's load-time snapshot, not the
    just-set value, so
    `FormVersionApplier.applyVersion(staleFormVersion, entity)`
    + `save` would silently bypass the lock. The
    `FormVersionApplier` utility remains in the lib for
    the common case (the form's version is fresh) and as
    a forward-compatible seam for the future where
    Hibernate's UUID `@Version` semantics are fixed or
    a per-entity `VersionedRepository` interface
    replaces the check. See the "Hibernate 6 + UUID
    `@Version` caveat" note in `FormVersionApplier`'s
    Javadoc and the verification section below for the
    full discussion.
  - `ShellFormController` —
    `@RequestMapping("/api/seashell/form")`,
    `@Tag(name = "SeaShellForm", ...)`. Seven endpoints
    on the `SeaShellForm` OpenAPI tag.
- `BeachRepository` — added two Spring Data derived
  queries for the type-ahead.
- `examples/seashell-island/spring-service/build.gradle` —
  added `implementation project(':core:spring:form')`.
- `examples/seashell-island/README.md` — added a "Form
  endpoints" section.

**Verification (this session):**

The four-module `compileJava` chain
(`:core:spring:compileJava`, `:core:spring:jpa:compileJava`,
`:core:spring:form:compileJava`,
`:examples:seashell-island:spring-service:compileJava`) is
green; the example's existing ITs
(`ExampleApplicationIT`, `ShellPaginationControllerIT`)
still pass.

End-to-end smoke tests against the running
`bootRun` BFF (curl-based, against the local
Postgres):

- `GET /api/seashell/form/meta` → 200, returns the
  `FormDefinition<ShellForm>` with all seven fields
  (id, version, species, color, size, beach,
  discoveredOn). The `species` field carries the
  `customType` payload (a documentation example of
  the new extension point).
- `GET /api/seashell/form/type-ahead?query=...&pageSize=...`
  → 200, returns a `TypeAheadResponse<BeachOption>`
  with the top-N matches (or the first-N alphabetical
  when the query is empty).
- `POST /api/seashell/form` with a complete form →
  201, returns the form echoed with server-assigned
  UUID `id` and UUIDv7 `version`.
- `POST /api/seashell/form` with an empty body → 400 +
  `form_validation` envelope with one `REQUIRED`
  `FieldError` per missing field.
- `POST /api/seashell/form/validate` with an empty
  body (any intent) → 400 + `form_validation`
  envelope (no domain rules exist today; Jakarta
  validation runs uniformly for both intents; the
  intent header is parsed but not branched on).
- `GET /api/seashell/form/{nonexistent}` → 404
  (Spring's default error response — the framework's
  `FormExceptionHandler` does not produce a 404
  envelope because not-found is an HTTP concern, not
  a form-validation one).
- `PUT /api/seashell/form/{id}` with the current
  version → 200, returns the form echoed with a new
  UUIDv7 `version`.
- `PUT /api/seashell/form/{id}` with a **stale**
  version (the form carries the version from before a
  concurrent write) → 409 + `form_conflict` envelope.
  The explicit version check in
  `ShellFormService.update` catches the mismatch and
  throws
  `ObjectOptimisticLockingFailureException`, which the
  framework's `FormExceptionHandler` maps to the
  envelope.

**What still needs to happen (Sessions 3-7):**

- **Session 3**: `ShellFormControllerIT` against
  Testcontainers. The 7 happy paths + 4 error
  envelopes. The 409 path is the critical one — the
  IT must load a shell, read its version, bump the
  version via a separate write, then PUT with the
  stale version and assert the `form_conflict`
  envelope.
- **Session 4**: regenerate the per-tag SDK. The
  OpenAPI spec now carries the `seashell` and
  `SeaShellForm` tags; the regen produces a
  `SeashellService` (existing) and a
  `SeaShellFormService` (new).
- **Session 5**: the `core/react/form` shared
  library (`<Form>`, `<FormField>`, the
  custom-type renderer registry).
- **Session 6**: the React UI consumer — a
  `<ShellFormPanel>` that mounts a form against the
  new `SeaShellFormService` SDK.
- **Session 7**: dev-log finalization + tag-name
  symmetry (`seashell` → `SeaShellPagination`) +
  possible consolidation of the custom-type
  extension into a richer `RendererRegistry` API
  in `core/react/form`.


## Framework follow-up: remove `VersionApplier`, `FormVersioned`, `FormVersionApplier`

This is a Session 1 follow-up. Session 1 introduced
`Versioned` + `VersionApplier` in `core:spring` and
`FormVersioned` + `FormVersionApplier` in `core:spring:form`.
On review, all three helper classes are unnecessary
cruft. They violate the framework's strong-typing
value (see `documentation/architecture/fundamentals.md`
§"Strong typing over weak typing") and they wrap a
single strongly-typed call (`entity.setVersion(uuid)`)
in helpers whose second parameter is `Object` so a
runtime `instanceof` check can fire. The form's
optimistic-locking path is now:

```java
// In the service tier's update method:
SeaShell entity = seaShellRepository.findById(id).orElseThrow(...);
if (!form.getVersion().equals(entity.getVersion())) {
    throw new ObjectOptimisticLockingFailureException(SeaShell.class, id);
}
mapFormOntoEntity(form, entity);
entity.setVersion(form.getVersion());
SeaShell saved = seaShellRepository.saveAndFlush(entity);
```

The form DTO implements `core.spring.Versioned` directly
(no `FormVersioned` sub-interface). The service tier
calls `entity.setVersion(form.getVersion())` directly
(no `FormVersionApplier` helper, no `VersionApplier`
helper, no runtime `instanceof` check). The compiler
already knows the entity is `Versioned` — it `extends
ArchipelagoEntity implements Versioned`.

### What the cleanup changes

| Before | After |
|--------|-------|
| `core.spring.VersionApplier.applyVersion(uuid, Object)` | (deleted) `entity.setVersion(uuid)` |
| `core.form.FormVersioned extends Versioned` (no new behaviour) | (deleted) form DTO `implements Versioned` directly |
| `core.form.FormVersionApplier.applyVersion(FormVersioned, Object)` | (deleted) `entity.setVersion(form.getVersion())` |

### Why this is correct (per the framework values)

- **Strong typing.** A class whose second parameter is
  `Object` only to enable a runtime `instanceof` check
  is a weak-typed facade over a strong-typed operation.
  The compiler can verify the `setVersion` call at the
  call site; the helper hides that fact.
- **Single responsibility, no overloading.** The
  applier is one call wrapped in a one-method class.
  The wrapping has no semantic value. Every form BFF
  ends up with a service tier that does
  `mapFormOntoEntity(form, entity); helper(form, entity);`
  — the helper does not reduce the line count, and
  it pushes the type check out of the compiler's reach.
- **Functional organisation.** The version copy belongs
  to the service tier's `update` method (the business
  function), not to a separately-named utility class.
  A reader who lands on `ShellFormService.update`
  sees the full optimistic-locking mechanism in one
  place: load, check, map, copy, save.

### What the cleanup does NOT change

- The `Versioned` JPA-agnostic marker interface
  (`UUID getVersion()` / `void setVersion(UUID)`) stays
  in `core:spring`. It is the typed contract every
  form DTO and every framework-managed entity
  implements. Removing the helper classes is consistent
  with the strong-typing value; removing `Versioned`
  itself is not.
- The `core:spring:form` library still depends on
  `core:spring` (for `Versioned`). The dependency graph
  is unchanged.
- The `ArchipelagoEntity implements Versioned` design
  is unchanged. `UuidVersionJavaType` is unchanged.
- The 409 / `form_conflict` envelope behaviour is
  unchanged. The example's `ShellFormService.update`
  already used the explicit version-equality check
  (because Hibernate 6's UUID `@Version` WHERE-clause
  construction does not honour the just-set version
  value the way the applier assumed it did), and that
  pattern becomes the documented framework contract.
  The `FormExceptionHandler` mapping is unchanged.

### Future-session note

A future session could codify the version-equality
check (e.g. as a helper on the form DTO interface, or
a small `core:spring:form` exception) so every form
BFF is forced to write it. The explicit pattern is
the right starting point — a 1-line check is too
small to abstract today, and a wrong abstraction
would be a bigger cost than the missing helper.
The next session that adds a third form BFF should
revisit.


## Framework follow-up: shape the Framework values section

After the previous session landed the "Framework values"
section in `documentation/architecture/fundamentals.md` and
the "Architectural values" rule in `AGENTS.md`, the user
reviewed the section in a follow-up session and:

1. **Added a ninth value: "Decoupled code vs Coupled".**
   The framework generally prefers decoupling; the value
   documents the `@Transactional` / `TransactionTemplate`
   carve-out as a documented exception. The previous
   draft treated the carve-out as the lead, which read
   as the framework being *against* decoupling; the
   rewrite inverts the order (default rule = decouple,
   exception = couple when exactly one implementation)
   and adds role-based access control as the
   default-rule example that exercises injected
   interfaces and annotation-driven policy. The
   "coupling to a concrete" position is still the
   framework's preferred behaviour in the
   `TransactionTemplate` case; the rewrite makes that
   an explicit, named exception rather than the
   headline.
2. **Tightened the lead-in of the Framework values
   section.** The original lead-in said each value is
   "the framework's load-bearing criterion for code
   review". The rewrite makes the conditional /
   trade-off framing explicit at the top: the
   framework does not assert any opinion is
   universally correct; each value names a default
   plus the trade-off that would justify deviating
   from it. This makes the "(with a documented
   exception)" parenthetical on the new value
   consistent with how all other values are read
   rather than reading as a special case.

The substantive work this session was a docs polish
only — no source files changed, no Gradle rebuild
needed. The `compileJava` checks still pass as a
sanity check.

### What the cleanup does NOT change

- The eight prior values and their order in the
## Framework follow-up: open `dataType` / `valueSource` / `cardinality` / `ui` model

After the initial form contract landed, a stress-test
discussion surfaced that the original `FormFieldType` enum
was a closed contract. The framework cannot enumerate
every future input shape (rich text, currency, JSON blob,
image upload, dependent dropdown, multi-select tag input,
…), so the closed enum would force consumers to either
fork the framework or smuggle their custom shapes
through the `CustomTypeConfig` fallthrough (which the
example was already doing with `RICH_TEXT_FOR_SPECIES_NAME`).

This session replaces the closed enum with an open
four-axis model:

- **`dataType: String`** — the wire shape of the value
  (`string` / `number` / `boolean` / `date` / `reference`,
  or a consumer-defined string). Framework ships
  `DataTypes` as the authoritative list of values it
  validates. The relaxation from the prior enum to a
  `String` is documented as a small, intentional loss of
  strong typing — see `fundamentals.md` "Strong typing
  over weak typing" for the tradeoff.
- **`valueSource: ValueSource`** — a sealed interface
  with a closed `permits` clause and four record
  subtypes: `FreeValue` (today's `TEXT`/`NUMBER`/`DATE`/
  `BOOLEAN`), `FixedValueList` (today's `ENUM`,
  Java-enum-backed), `ServerValueList` (DB-driven option
  lists baked into the metadata response), and
  `EndpointValue` (today's `TYPE_AHEAD`). The four shapes
  are exhaustive for any UI input we can imagine; adding
  a fifth is a framework change with its own design
  review.
- **`cardinality: Cardinality`** — `SINGLE` (default) or
  `MULTIPLE`. Uniform across all five `dataType` values
  so the model has no special cases. Multi-select is a
  first-class field, not a UI hint; the framework ships
  default renderers for the eleven common
  `(dataType, valueSource, cardinality)` tuples.
- **`ui: Map<String, Object>`** — opaque consumer-defined
  hints passed to the renderer. The framework never reads
  it. The convention is one entry per renderer
  discriminator key (e.g. `{"control": "radio"}` for the
  radio-vs-select case). The `ui` field replaces the old
  `CustomTypeConfig.config` map; the `CustomTypeConfig.kind`
  discriminator is gone because `dataType` + `valueSource`
  are the kind.

### What the cleanup changes

- **`FormFieldType` enum deleted.** The six members
  (TEXT / NUMBER / DATE / BOOLEAN / ENUM / TYPE_AHEAD) are
  not preserved as a deprecated alias; the migration is
  mechanical and the value-source / data-type split is
  more honest than the old conflation.
- **`FormFieldDefinition` rewritten.** Old components
  (`type`, `maxLength`, `min`, `max`, `integer`,
  `enumValues`, `typeAhead`, `customType`) and the three
  nested records (`EnumOption`, `TypeAheadConfig`,
  `CustomTypeConfig`) are deleted. New components:
  `dataType`, `valueSource`, `cardinality`, `required`,
  `label`, `placeholder`, `constraints`, `ui`. The
  validation constraints live in a new `Constraints`
  record so the framework's type-appropriate subset is
  explicit.
- **Example's `ShellFormMetadata` rewritten.** All seven
  fields migrate to the new model. The
  `RICH_TEXT_FOR_SPECIES_NAME` `CustomTypeConfig` example
  becomes `ui: { "format": "binomial-nomenclature" }` on
  a `(string, free, single)` field — the consumer's
  renderer can read the `format` key, and without one the
  framework's default text renderer applies (the
  fallthrough safety net is preserved).
- **Form README rewritten.** The class-summary table, the
  wire-shape example, the `FormFieldType` value list, and
  the "Custom field types" section are updated. The
  eleven-tuple renderer table replaces the six-value
  enum-to-MUI list.
### What the cleanup does NOT change

- **`FormDefinition<F>`** is unchanged (its only field is
  a `Map<String, FormFieldDefinition>`, which is
  shape-agnostic).
- **`TypeAheadResponse<T>`** is unchanged (wire envelope
  for the type-ahead endpoint, independent of the
  metadata model).
- **Endpoints, exception envelopes, validation pipeline,
  optimistic-locking story** are all unchanged. The
  change is a metadata-model redesign only.
- **The React side** is still a stub. The next session
  builds the renderer registry against the new shape; the
  OpenAPI generator regenerates the SDK against the new
  schema.

### Tradeoffs accepted

- **`dataType` is a `String`** (the documented small loss
  of strong typing on the server). The framework's
  `DataTypes` constants class is the authoritative list
  of values its own code understands. The OpenAPI SDK
  types the field as `string` and loses exhaustiveness
  in the generated client; a per-consumer BFF can narrow
  back to an enum in its own spec if it wants SDK-side
  exhaustiveness.
- **`valueSource` is a closed sealed interface.** Consumers
  cannot add a fifth value-source shape (e.g. a hypothetical
  `ServerValueStream` for an unbounded live source). If
  that need ever arises, it is a framework change with its
  own design review. The four current shapes cover every
  UI input we can imagine today; the model is open
  *along* `dataType` (a string the consumer picks) and
  `ui` (an opaque map), not *along* the value-source
  union.

### What the framework follows up on

- ~~The React `core/react/form` library is still a stub. The
  next session builds it as a renderer registry: a
  `Map<(dataType, valueSource.kind, ui["control"]),
  React.ComponentType<...>>`. The framework ships
  entries for the eleven common tuples; the example
  demonstrates a consumer registering a custom renderer.~~
  **SHIPPED 2026-08-29** — see
  `dev-log/forms/2026-08-29-react-renderer-registry.md`.
  The library is at `core/react/form/`; the registry is a
  `Map<(dataType, valueSourceKind, cardinality, control)>`;
  the framework ships 12 default renderers; a follow-up
  session lands the `<Form>` RHF wrapper.
- A `FormDefinition` build-helper (future session) can
  assert that every `dataType` is either in `DataTypes` or
  has a registered server-side validator, catching typos
  at BFF startup.
- The `Constraints` record today has `maxLength` / `min` /
  `max` / `integer` / `pattern`. A future session that
  grows the framework's known constraints (`multipleOf`,
  `step`, a string `format` hint) extends the record
  without touching any other file.




  section are unchanged.
- The "Documented exception" framing for the new
  value is the same logical shape as the other
  values' "framework opinion" framing; the lead-in
  edit makes that consistent.
- AGENTS.md §"Architectural values" already says a
  change that violates a value should be
  "explicitly justified against the trade-off it
  accepts"; the lead-in edit in `fundamentals.md`
  points at that AGENTS.md rule so a reader
  arriving at `fundamentals.md` from any direction
  finds the same rule in both places.


## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-28 14:00 | New. Master plan for the form work (Sessions 1-7), including the `LongVersionedEntity` removal rationale and the cross-references to the historical dev-logs. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/Versioned.java` | 2026-08-28 14:00 | New. Marker interface (`UUID getVersion()`, `void setVersion(UUID)`) that `ArchipelagoEntity` implements. Lets `core/spring/form`'s `FormVersionApplier` copy a form-supplied version onto the entity without reflective access. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java` | 2026-08-28 14:00 | Edited. `implements Versioned`; explicit `@Override` on the Lombok-generated `getVersion()` and `setVersion(UUID)` accessors; Javadoc updated to remove the `LongVersionedEntity` reference and document the framework's optimistic-locking invariant. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/LongVersionedEntity.java` | 2026-08-28 14:00 | Deleted. The `Long @Version` variant had no consumers; the framework's invariant is now "UUID is the only supported `@Version` type." |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java` | 2026-08-28 14:00 | Edited. Javadoc loses the `LongVersionedEntity` parenthetical (lines 42-46); cross-references `dev-log/forms/forms-end-to-end-plan.md` for the removal rationale. |
| `core/spring/jpa/README.md` | 2026-08-28 14:00 | Edited. Three `LongVersionedEntity` references removed (class summary table, "Prefer the standard Hibernate Long @Version" paragraph, migration-path section). New "UUID is the only supported `@Version` type" invariant added. |
| `core/spring/form/build.gradle` | 2026-08-28 14:00 | Edited. Added `api project(':core:spring:jpa')` so `FormVersionApplier` can reference the `Versioned` interface; added a `description` line. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldType.java` | 2026-08-28 14:00 | New. Enum (TEXT, NUMBER, DATE, BOOLEAN, ENUM, TYPE_AHEAD) — the wire schema's per-field `type` discriminator and the React library's MUI-primitive selector. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/TypeAheadResponse.java` | 2026-08-28 14:00 | New. `record TypeAheadResponse<T>(List<T> items)` — the wire envelope for the type-ahead endpoint. Intentionally non-paginated. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java` | 2026-08-28 14:00 | New. Per-field metadata record with nested `EnumOption` and `TypeAheadConfig` records. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormDefinition.java` | 2026-08-28 14:00 | New. Per-resource form metadata record returned by `GET /api/<resource>/meta`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersioned.java` | 2026-08-28 14:00 | New. Marker interface for form DTOs that participate in optimistic locking. |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersionApplier.java` | 2026-08-28 14:00 | New. Static utility. The single line (`applyVersion(form, entity)`) the service tier calls before `save` to make Hibernate's `WHERE id = ? AND version = ?` clause fire. Throws `IllegalStateException` if the entity is not also `Versioned`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/exception/FieldError.java` | 2026-08-28 14:00 | New. `record FieldError(String field, String code, String message)` — the framework's per-field error contract. |
| `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormValidationException.java` | 2026-08-28 14:00 | New. `RuntimeException(List<FieldError>)`. Thrown by the BFF's service tier for domain-rule violations; mapped to 400 by the handler. |
| `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormErrorResponse.java` | 2026-08-28 14:00 | New. The wire envelope for 400 responses: `{ error: "form_validation", message, timestamp, fieldErrors: [...] }`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/exception/FormConflictErrorResponse.java` | 2026-08-28 14:00 | New. The wire envelope for 409 responses: `{ error: "form_conflict", message, timestamp, currentVersion: UUID? }`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/web/FormIntent.java` | 2026-08-28 14:00 | New. Enum (`SUBMIT_VALIDATE`, `LIVE_VALIDATE`) + the `X-Archipelago-Form-Intent` header constant. |
| `core/spring/form/src/main/java/com/archipelago/core/form/web/FormExceptionHandler.java` | 2026-08-28 14:00 | New. `@RestControllerAdvice` mapping five exception types (`MethodArgumentNotValidException`, `ConstraintViolationException`, `FormValidationException`, `ObjectOptimisticLockingFailureException`, `StaleObjectStateException`) to the two envelopes above. |
| `core/spring/form/README.md` | 2026-08-28 14:00 | New. The full contract: 6-endpoint table, validation rules, optimistic-locking mechanism (with the "why the copy is necessary" section), form metadata shape, dependency rules, what the module is not, see-also links. |
| `core/spring/README.md` | 2026-08-28 16:00 | New. The shared Spring island base. Documents the `Versioned` and `VersionApplier` contract; dependency rules (leaf module, JPA-agnostic, Web-agnostic). |
| `core/spring/src/main/java/com/archipelago/core/spring/Versioned.java` | 2026-08-28 16:00 | New. JPA-agnostic marker interface. Moved from `com.archipelago.core.jpa.entity.Versioned` so the form lib (and any non-JPA framework) can depend on the same contract without pulling in Hibernate. |
| `core/spring/src/main/java/com/archipelago/core/spring/VersionApplier.java` | 2026-08-28 16:00 | New. Static utility. The single line (`applyVersion(newVersion, entity)`) any service tier calls before `save` to make the optimistic lock fire. Throws `IllegalStateException` for non-`Versioned` entities. The form lib's `FormVersionApplier` is a one-line forwarder on top. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/Versioned.java` | 2026-08-28 16:00 | Deleted. The interface moved to `core:spring`; `ArchipelagoEntity` and `ArchipelagoJpaRepository` import from the new location. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/entity/ArchipelagoEntity.java` | 2026-08-28 16:00 | Edited. `implements Versioned` now imports from `com.archipelago.core.spring`. |
| `core/spring/jpa/src/main/java/com/archipelago/core/jpa/repository/ArchipelagoJpaRepository.java` | 2026-08-28 16:00 | Edited. Javadoc cross-reference updated. |
| `core/spring/jpa/build.gradle` | 2026-08-28 16:00 | Edited. Added `api project(':core:spring')` so `ArchipelagoEntity implements Versioned` is on every consumer's compile classpath. |
| `core/spring/jpa/README.md` | 2026-08-28 16:00 | Edited. New "Depends on `core:spring` for the `Versioned` contract" bullet in the dependency policy section. The `Versioned` row in the class summary table is gone (the interface is no longer in this module). |
| `core/spring/form/build.gradle` | 2026-08-28 16:00 | Edited. Replaced `api project(':core:spring:jpa')` with `api project(':core:spring')`. Added `spring-boot-starter-web`, `spring-orm` (compileOnly), `hibernate-core` (compileOnly), and `jakarta.validation-api` (api) so the form lib compiles against the types it needs (the `FormExceptionHandler`'s exception types are JPA-specific) without forcing JPA on every form consumer's runtime classpath. |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersioned.java` | 2026-08-28 16:00 | Edited. Now `extends com.archipelago.core.spring.Versioned`. The form DTO is a `Versioned` for free; the `getVersion()` / `setVersion(UUID)` accessors are inherited (with `@Override` declarations). |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersionApplier.java` | 2026-08-28 16:00 | Edited. Body is now a one-line forwarder: `VersionApplier.applyVersion(form.getVersion(), entity)`. The defensive `instanceof Versioned` check + the `IllegalStateException` for non-`Versioned` entities live in the shared utility. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java` | 2026-08-28 16:00 | Edited. Added a new `CustomTypeConfig customType` field (nested record with `kind` + `config: Map<String, Object>`). Framework's extension point for consumer-defined field types beyond the six standard ones. `@JsonInclude(NON_NULL)` on the record so `customType` drops out of the wire when absent. |
| `core/spring/form/README.md` | 2026-08-28 16:00 | Edited. Class summary table rows updated for `FormFieldDefinition`, `FormVersioned`, `FormVersionApplier`. New "Custom field types" section with a `RICH_TEXT` example. "Dependency rules" section updated to reflect the `:core:spring` dep and the `compileOnly` JPA exception types. The "Optimistic locking" section's step 3 updated to mention the JPA-agnostic utility. |
| `examples/seashell-island/spring-service/build.gradle` | 2026-08-28 16:30 | Edited. Added `implementation project(':core:spring:form')` so the example's `ShellFormController` and `ShellFormService` can use the framework's form contract. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellForm.java` | 2026-08-28 16:30 | New. The form DTO record. Seven fields (id, version, species, color, size, beach, discoveredOn) with Jakarta Bean Validation annotations (`@NotBlank`, FQN'd `@Size`, `@NotNull`, `@PastOrPresent`). `implements FormVersioned` with explicit `getVersion()` / `setVersion(UUID)` overrides (records don't generate these by default). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/BeachOption.java` | 2026-08-28 16:30 | New. `record BeachOption(UUID id, String name)`. The type-ahead projection; matches the `valueField: "id"` / `labelField: "name"` declarations in `ShellFormMetadata`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-08-28 16:30 | New. Static `FormDefinition<ShellForm> DEFINITION` with seven entries keyed by JSON property name. The `species` field carries a `CustomTypeConfig` payload as a documentation example of the new extension point. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormService.java` | 2026-08-28 16:30 | New. Spring `@Service`. `load` / `create` / `update` (with the `FormVersionApplier.applyVersion` call) / `delete` / `validate` / `listTypeAheadBeaches`. The mapping is `mapFormOntoEntity` (shared) + `toForm` (with the `BeachOption` projection). Not-found cases throw `ResponseStatusException(NOT_FOUND)`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormController.java` | 2026-08-28 16:30 | New. `@RequestMapping("/api/seashell/form")`, `@Tag(name = "SeaShellForm", ...)`. Seven endpoints: `postSeashellForm`, `getSeashellFormById`, `putSeashellFormById`, `deleteSeashellFormById`, `postSeashellFormValidate`, `getSeashellFormMeta`, `getSeashellFormBeachTypeAhead`. The `X-Archipelago-Form-Intent` header is parsed on the 5 relevant endpoints. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/domain/BeachRepository.java` | 2026-08-28 16:30 | Edited. Added two Spring Data derived queries: `findByNameContainingIgnoreCaseOrderByNameAsc(name, pageable)` and `findAllByOrderByNameAsc(pageable)`. Used by the form's type-ahead endpoint. |
| `examples/seashell-island/README.md` | 2026-08-28 16:30 | Edited. Status block now mentions the form BFF. New "Form endpoints" section with the seven-endpoint table, the per-tag SDK mapping (`SeaShellFormService`), and a note that the form's type-ahead path is `/api/seashell/form/type-ahead`. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-28 20:16 | Edited. New "Framework follow-up: remove `VersionApplier`, `FormVersioned`, `FormVersionApplier`" section. Documents why the three helper classes are unnecessary cruft and what the direct `entity.setVersion(form.getVersion())` pattern replaces them with. |
| `core/spring/src/main/java/com/archipelago/core/spring/VersionApplier.java` | 2026-08-28 20:16 | Deleted. The single-line static utility wrapped a `Versioned` instance's `setVersion(UUID)` behind an `Object`-typed second parameter + a runtime `instanceof` check. Removed per the framework's strong-typing value. |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersionApplier.java` | 2026-08-28 20:16 | Deleted. Was a one-line forwarder to `core.spring.VersionApplier`. Both gone; the service tier calls `entity.setVersion(form.getVersion())` directly. |
| `core/spring/form/src/main/java/com/archipelago/core/form/FormVersioned.java` | 2026-08-28 20:16 | Deleted. Was a sub-interface of `core.spring.Versioned` that added no behaviour. Form DTOs now `implements Versioned` directly. |
| `core/spring/README.md` | 2026-08-28 20:16 | Edited. `VersionApplier` row removed from class summary table; "Why these classes live here" section rewritten to focus on `Versioned` alone; See-also cross-references to `FormVersionApplier` removed. |
| `core/spring/form/README.md` | 2026-08-28 20:16 | Edited. `FormVersioned` and `FormVersionApplier` rows removed from class summary table. "Optimistic locking" section rewritten to document the direct `entity.setVersion(form.getVersion())` pattern (matching what `ShellFormService.update` already did). "What this module is NOT" and "Dependency rules" prose references to the appliers removed. |
| `core/spring/form/build.gradle` | 2026-08-28 20:16 | Edited. Javadoc-style dep comments lose the `VersionApplier` / `FormVersionApplier` references. The `api project(':core:spring')` line is unchanged (still needed for the `Versioned` interface). |
| `core/spring/jpa/README.md` | 2026-08-28 20:16 | Edited. Single `FormVersionApplier` reference in the JPA-agnostic discussion rewritten to reference `Versioned` directly. |
| `examples/seashell-island/README.md` | 2026-08-28 20:16 | Edited. The "Form BFF" section's optimistic-locking paragraph rewritten: was `FormVersionApplier.applyVersion(form, entity)` between `findById` and `save`; now `entity.setVersion(form.getVersion())` plus an explicit `form.getVersion().equals(entity.getVersion())` check that throws `ObjectOptimisticLockingFailureException` on mismatch (matches what `ShellFormService.update` actually does). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellForm.java` | 2026-08-28 20:16 | Edited. `implements FormVersioned` → `implements Versioned`; import switched from `com.archipelago.core.form.FormVersioned` to `com.archipelago.core.spring.Versioned`; the inline `getVersion()` / `setVersion(UUID)` Javadoc rewritten to reference `Versioned` instead of `FormVersioned`. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormService.java` | 2026-08-28 20:16 | Edited. The two Javadoc / inline comment blocks that reference `FormVersionApplier` removed. The class Javadoc loses the `{@link FormVersionApplier}` reference and the "fires the optimistic lock" sentence that named the helper. The `update` method's "Why an explicit check, not `FormVersionApplier.applyVersion`" comment becomes the documented contract (the explicit check is the lock); the "No `FormVersionApplier.applyVersion` call" comment is removed (no comment needed once the helper no longer exists). |
| `documentation/architecture/fundamentals.md` | 2026-08-28 20:16 | Edited. New "Framework values" section added at the top of the document (after "The Archipelago Metaphor", before "Module Types"), with eight value subsections: Modularity, Functional Organization, TDD (integration tests within an island), Strong Typing (the load-bearing one for the form-applier cleanup), Single Responsibility, Consumer-Driven APIs (BFF), Local Development, and Vertical vs Horizontal features. Two of the values (Functional Organization and BFF) cross-link to the existing deeper treatments in the "Key Principles" section; the other six are new. |
| `documentation/architecture/Architectural-value-sliders.md` | 2026-08-28 20:16 | Deleted. The eight value sliders (Modularity vs Monolith, Functional vs Taxonomy organization, TDD integration vs unit, Strong vs Weak typing, Single Responsibility vs Overloading, Interface Segregation vs General-Purpose, Local vs Cloud dev, Vertical vs Horizontal features) and the "Consumer-Driven APIs vs Resource-Driven" value were merged into `documentation/architecture/fundamentals.md` as the "Framework values" section. The merge drops the "Interface Segregation vs General-Purpose" slider (it was duplicating the BFF value) and lightly editorialises the surviving sliders so they read like the rest of `fundamentals.md` (named anchors, "Framework opinion" called out uniformly, cross-links to the deeper "Key Principles" sections that already cover BFF and Functional Organization). |
| `AGENTS.md` | 2026-08-28 20:16 | Edited. New "Architectural values" rule (rule 2) added between the read-before-edit rule (rule 1) and the plan format rule (rule 3). Points agents at `documentation/architecture/fundamentals.md` §"Framework values" as the source of truth for the framework's opinions (the eight load-bearing criteria enumerated above). Makes the rule visible to any agent reading AGENTS.md at the start of a session; agents are expected to read the "Framework values" section before proposing a change. |
| `documentation/architecture/fundamentals.md` | 2026-08-28 20:30 | Edited. New value "Decoupled code over coupled code (with a documented exception)" replaces the user-added "Decoupled code vs Coupled" draft. The default rule is decoupling (via injected interfaces or annotation-driven policy with an interceptor); the `@Transactional` / `TransactionTemplate` carve-out is the documented exception, and role-based access control is the default-rule example. The lead-in of the "Framework values" section is tightened to make the conditional / trade-off framing explicit at the top: each value names a default plus the trade-off that would justify deviating from it, and a change that violates a value should be rejected or accompanied by a written justification (cross-references AGENTS.md §"Architectural values"). |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-28 20:30 | Edited. New "Framework follow-up: shape the Framework values section" subsection appended, plus a new change-log entry recording the rewrite of the ninth value and the lead-in tightening. |

| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-28 22:00 | Edited. New "Framework follow-up: open `dataType` / `valueSource` / `cardinality` / `ui` model" subsection appended, plus this change-log entry. Documents the replacement of the closed `FormFieldType` enum with the open four-axis model. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/DataTypes.java` | 2026-08-28 22:00 | New. Constants class for the five framework `dataType` values (`string`, `number`, `boolean`, `date`, `reference`). |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Cardinality.java` | 2026-08-28 22:00 | New. Enum (`SINGLE` / `MULTIPLE`). Uniform across all `dataType` values. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/NamedValue.java` | 2026-08-28 22:00 | New. `record NamedValue(String value, String label, Integer order)` — the framework-agnostic option triple. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-08-28 22:00 | New. Sealed interface with closed `permits` clause and four record subtypes (`FreeValue`, `FixedValueList`, `ServerValueList`, `EndpointValue`). |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/Constraints.java` | 2026-08-28 22:00 | New. `record Constraints(Integer maxLength, Double min, Double max, Boolean integer, String pattern)`. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldDefinition.java` | 2026-08-28 22:00 | Rewritten. New components: `dataType`, `valueSource`, `cardinality`, `required`, `label`, `placeholder`, `constraints`, `ui`. Old components and nested types deleted. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormFieldType.java` | 2026-08-28 22:00 | Deleted. |
| `core/spring/form/README.md` | 2026-08-28 22:00 | Edited. Class-summary table, wire-shape example, `FormFieldType` value list, and "Custom field types" section rewritten. The eleven-tuple renderer table replaces the six-value enum-to-MUI list. |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-08-28 22:00 | Rewritten. All seven field entries migrate to the new model. The `RICH_TEXT_FOR_SPECIES_NAME` `CustomTypeConfig` example becomes `ui: { "format": "binomial-nomenclature" }` on a `(string, free, single)` field. |
| `dev-log/forms/2026-08-28-form-fieldtype-to-valuesource.md` | 2026-08-28 22:00 | New. Session progress file. |

| `dev-log/forms/2026-08-28-form-fieldtype-to-valuesource.md` | 2026-08-28 22:00 | New. Session progress file. |
| `core/react/form/src/types.ts` | 2026-08-29 10:30 | New. 12 wire-type interfaces mirroring the Java record shapes verbatim. |
| `core/react/form/src/rendererRegistry.ts` | 2026-08-29 10:30 | New. The `RendererRegistry` `Map`, the `RendererKey` / `FieldRenderer` / `FieldRendererProps` types, the two-pass `getRenderer` lookup, the `registerRenderer` / `rendererKeyFor` / `rendererKeyString` / `readControl` helpers. |
| `core/react/form/src/renderers/TextField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField>` for `(string\|number\|date, free, single)`. |
| `core/react/form/src/renderers/BooleanField.tsx` | 2026-08-29 10:30 | New. MUI `<Switch>` for `(boolean, free, single)`. |
| `core/react/form/src/renderers/SelectField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField select>` for `(string, fixed\|list, single)`. |
| `core/react/form/src/renderers/MultiSelectField.tsx` | 2026-08-29 10:30 | New. MUI `<TextField select multiple>` for `(string, fixed\|list, multiple)`. |
| `core/react/form/src/renderers/TypeAheadField.tsx` | 2026-08-29 10:30 | New. MUI `<Autocomplete>` for `(reference, endpoint, single\|multiple)`. |
| `core/react/form/src/FormField.tsx` | 2026-08-29 10:30 | New. The per-field dispatcher. |
| `core/react/form/src/index.ts` | 2026-08-29 10:30 | Rewritten. Public surface + `createDefaultRegistry` builder (12 entries). |
| `core/react/form/src/test/registry.test.ts` | 2026-08-29 10:30 | New. 7 Vitest test cases. |
| `core/react/form/src/test/renderers/TextField.test.tsx` | 2026-08-29 10:30 | New. 8 RTL + jsdom test cases. |
| `core/react/form/src/test/setup.ts` | 2026-08-29 10:30 | New. Side-effect import of `@testing-library/jest-dom`. |
| `core/react/form/package.json` | 2026-08-29 10:30 | Edited. Added MUI + emotion + react-hook-form + dev deps; added `build` and `test` scripts. |
| `core/react/form/tsconfig.json` | 2026-08-29 10:30 | Edited. Added `"types": ["vitest/globals", "@testing-library/jest-dom"]`. |
| `core/react/form/tsconfig.build.json` | 2026-08-29 10:30 | New. Excludes `src/test` and `vitest.config.ts` from the published `dist/` output. |
| `core/react/form/vitest.config.ts` | 2026-08-29 10:30 | New. jsdom environment. |
| `core/react/form/build.gradle` | 2026-08-29 10:30 | Edited. Added the `pnpmTest` task + the `test` alias. |
| `core/react/form/README.md` | 2026-08-29 10:30 | New. The library's contract. |
| `dev-log/forms/2026-08-29-react-renderer-registry.md` | 2026-08-29 10:30 | New. Session progress file. |
| `dev-log/forms/README.md` | 2026-08-29 10:30 | Edited. The chronology gains a one-line entry for this session. |
| `dev-log/forms/forms-end-to-end-plan.md` | 2026-08-29 10:30 | Edited. "What the framework follows up on" marks the React dispatcher as SHIPPED with a pointer to the new dev-log file. The change-log table gains a row for this session. |


| `core/spring/form/src/main/java/com/archipelago/core/form/model/ValueSource.java` | 2026-09-01 11:17 | Session A. Add `@JsonTypeInfo(use = NAME, property = "kind", visible = true)` + `@JsonSubTypes` for the four subtypes. Move `kind` from interface method to record component on each subtype, with compact-constructor assertions. |
| `core/spring/form/src/test/java/com/archipelago/core/form/model/ValueSourceTest.java` | 2026-09-01 11:17 | Session A. New. 7 JUnit 4 unit tests: serialise each of the four `ValueSource` subtypes, assert the `kind` discriminator is on the wire and the subtype-specific fields round-trip. |
| `core/spring/form/src/main/java/com/archipelago/core/form/model/FormDefinition.java` | 2026-09-01 11:17 | Session A. Update the wire-shape Javadoc — the `fields` shape is a `Map<String, FormFieldDefinition>`, not the old `List<FieldEntry>` design (abandoned; the wire shape is already a real map). |
| `examples/seashell-island/spring-service/src/main/java/com/archipelago/pagination/example/form/ShellFormMetadata.java` | 2026-09-01 11:17 | Session A. Update seven `new ValueSource.FreeValue()` / `new ValueSource.FixedValueList(...)` / `new ValueSource.EndpointValue(...)` calls to pass the new `kind` record component as the first argument. |
| `core/spring/form/README.md` | 2026-09-01 11:17 | Session A. Update the `ValueSource` row in the class-summary table to mention the `kind` discriminator. Update the consumer code example (`new ValueSource.FreeValue()` → `new ValueSource.FreeValue("free")`). |
| `dev-log/forms/2026-09-01-sdk-shape-fix.md` | 2026-09-01 11:17 | Session A. New. Pause-and-handoff summary. |
| `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md` | 2026-09-01 11:48 | Session 33. Resolves the `ClassNotFoundException: ValueSource$FreeValue` failure this session's `@JsonTypeInfo` change exposed. Phase 1b in `ClassTypeRefs.walk(...)` reads `PermittedSubclasses` / `NestMembers` / class-level `@JsonSubTypes`; `ClosureEntry.fqcn()` adds a self-describing identifier. `:examples:seashell-island:spring-service:generateOpenApi` is GREEN again. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ConsumerClosureWalker.java` | 2026-09-01 11:48 | Session 33. Add `String fqcn` field + `fqcn()` accessor to `ClosureEntry`; new 3-arg constructor; 2-arg constructor delegates to 3-arg. Walker passes the FQCN on every entry. |
| `build-plugin/src/main/java/com/archipelago/plugins/spring/ClassTypeRefs.java` | 2026-09-01 11:48 | Session 33. Add Phase 1b to the visitor: `visitPermittedSubclass`, `visitNestMember`, class-level `@JsonSubTypes` annotation walker. |
| `build-plugin/src/test/java/com/archipelago/plugins/spring/ConsumerClosureWalkerTest.java` | 2026-09-01 11:48 | Session 33. Update the `walk_printsFullClosure` print loop to include `entry.fqcn()`. Add a `containsFqcn` helper. Add the new `walk_includesInnerRecordsFromSealedInterface` regression test (hand-rolls a sealed interface + inner record). |
| `dev-log/openapi-static-gen/README.md` | 2026-09-01 11:48 | Session 33. One-line chronology entry. |
