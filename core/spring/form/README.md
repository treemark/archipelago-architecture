# core/spring/form

The framework's generic form contract: a wire shape, six
endpoints per resource, server-driven validation as the single
source of truth, form metadata for UI rendering, and optimistic
locking round-tripped through the form DTO.

## What this module owns

The module is deliberately narrow: it owns the wire shape, the
exception envelopes, and the framework's `FormExceptionHandler`
that maps JPA / Jakarta exceptions to those envelopes. It does
**not** own the controller, the service tier, the form DTO
record, or the entity mapping — those are the consumer's
responsibility, exactly as `core/spring/pagination` keeps the
controller and entity mapping out of the lib and in the
example.

| Class / interface | Role |
|-------------------|------|
| `FormDefinition<F>` | Per-resource metadata record. Wire shape: `{ fields: { fieldName: FormFieldDefinition } }`. Returned by `GET /api/<resource>/meta`. |
| `FormFieldDefinition` | Per-field metadata. Carries the `type` discriminator (TEXT / NUMBER / DATE / BOOLEAN / ENUM / TYPE_AHEAD), the per-type constraints, the optional label / placeholder, and the `customType` extension point for consumer-defined field types. |
| `FormFieldType` | Enum of the six input kinds the framework supports. The wire shape's `type` discriminator and the React library's MUI-primitive selector. |
| `TypeAheadResponse<T>` | Wire envelope for the type-ahead endpoint. Generic on the option type; intentionally non-paginated (the type-ahead is open-ended). |
| `FormVersioned` | Marker interface for form DTOs that participate in optimistic locking. A sub-interface of `core.spring.Versioned` (the JPA-agnostic contract in `core:spring`). |
| `FormVersionApplier` | Static utility. A one-line forwarder on `core.spring.VersionApplier`; the service tier calls `applyVersion(form, entity)` before `save` to make Hibernate's `WHERE id = ? AND version = ?` clause fire. |
| `FormValidationException` | Thrown by the service tier for domain-rule violations. Carries a `List<FieldError>`. |
| `FieldError` | One per-field error: `{ field, code, message }`. The framework's contract for routing an error to the right input. |
| `FormErrorResponse` | The wire envelope for 400 responses: `{ error: "form_validation", message, timestamp, fieldErrors: [...] }`. |
| `FormConflictErrorResponse` | The wire envelope for 409 responses: `{ error: "form_conflict", message, timestamp, currentVersion: UUID? }`. |
| `FormIntent` | Enum + the `X-Archipelago-Form-Intent` header constant. Drives the live-validate vs. submit-validate dispatch. |
| `FormExceptionHandler` | `@RestControllerAdvice` mapping five exception types to the two envelopes above. |


## The six endpoints

Every form BFF in the archipelago exposes the same six endpoints
on the same tag. The verb list is fixed; the resource path
(`<resource>`) and the JSON shape (`<ResourceForm>`) are
per-consumer.

| Verb | HTTP | Path | Body in | Body out |
|------|------|------|---------|----------|
| Create | `POST` | `/api/<resource>` | `<ResourceForm>` | `<ResourceForm>` (echoed with server-assigned `id` and `version`) |
| Read-for-edit | `GET` | `/api/<resource>/{id}` | — | `<ResourceForm>` |
| Update | `PUT` | `/api/<resource>/{id}` | `<ResourceForm>` (carries `id` + `version`) | `<ResourceForm>` (echoed with the new `version`) |
| Delete | `DELETE` | `/api/<resource>/{id}` | — | `204 No Content` |
| Validate (dry-run) | `POST` | `/api/<resource>/validate` | `<ResourceForm>` (partial OK) | `204 No Content` or `400 + FormErrorResponse` |
| Metadata | `GET` | `/api/<resource>/meta` | — | `FormDefinition<ResourceForm>` |
| Type-ahead | `GET` | `/api/<resource>/type-ahead?query=...&pageSize=...` | — | `TypeAheadResponse<OptionType>` |

The type-ahead lives on the same controller under the same tag
so the per-tag generated SDK class is the only client stub a
form ever touches — the BFF principle that the framework's
"every form is one controller" rule codifies.

## Validation

**Server-side validation is the single source of truth.** No
client-side constraint logic runs. The React form library
(`core/react/form`) translates the server's
`FormErrorResponse.fieldErrors` array into RHF's

### Two validation triggers

The form's two-way contract is the `X-Archipelago-Form-Intent`
header (see `FormIntent.HEADER`):

- **`SUBMIT_VALIDATE`** (the default). The 4 CRUD endpoints
  send this implicitly (the header is `required = false` on
  the controller method). Full validation: every Jakarta
  `@NotBlank` / `@NotNull` / `@Size` annotation fires, every
  domain rule fires. A missing required field is a 400.
- **`LIVE_VALIDATE`** (explicit header value
  `live-validate`). The 5th endpoint — `POST
  /api/<resource>/validate` — sends this. Partial
  validation: the BFF treats `null` fields as "not yet
  filled in" and skips the `REQUIRED` constraints on them.
  Domain rules still fire.

The wire response is the same `400 + FormErrorResponse`
envelope on both paths. The React side doesn't branch on the
intent — it just renders the per-field errors it gets back.

### The validation-code taxonomy

`FieldError.code` is a small, framework-defined enum:

| Code | When |
|------|------|
| `REQUIRED` | `@NotBlank` / `@NotNull` / `@NotEmpty` failed |
| `INVALID_FORMAT` | `@Pattern` / `@Email` / `@Past` / `@Future` / etc. failed |
| `OUT_OF_RANGE` | `@Min` / `@Max` / `@DecimalMin` / `@DecimalMax` failed |
| `TOO_SHORT` | `@Size(min = ...)` failed (a future enhancement can split TOO_SHORT / TOO_LONG) |
| `TOO_LONG` | `@Size(max = ...)` failed |
| `DUPLICATE` | Service-tier domain rule (e.g. unique constraint) failed |
| `NOT_FOUND` | Path id doesn't exist on read / update / delete |
| `CONFLICT` | Stale `@Version` on update (the 409 path; this code is set by a future enhancement) |
| `CUSTOM` | Anything that doesn't fit the above. The BFF owns the message. |

The React side uses `code` to pick a translated message for

## Optimistic locking

**The mechanism is `@Version UUID version` on the entity, set
by `ArchipelagoEntity`. The framework's contract is the
single line `FormVersionApplier.applyVersion(form, entity)` in
the service tier's `update` method.**

The full mechanism:

1. The form DTO carries `version: UUID?` (nullable on create;
   non-null on every edit). The React side treats `id` and
   `version` as read-only — the user never edits them, the
   library never lets them be edited.
2. The BFF's service tier's `update`:
   ```java
   @Transactional
   public ShellForm update(UUID id, ShellForm form) {
       SeaShell entity = seaShellRepository.findById(id)
           .orElseThrow(() -> new EntityNotFoundException("SeaShell", id));
       mapFormOntoEntity(form, entity);
       FormVersionApplier.applyVersion(form, entity);   // <-- this line
       SeaShell saved = seaShellRepository.save(entity);
       return toForm(saved);
   }
   ```
3. `FormVersionApplier.applyVersion` calls
   `core.spring.VersionApplier.applyVersion(form.version,
   entity)`, which copies `form.version` onto
   `entity.version` (the entity's `setVersion(UUID)` is
   the `@Version` setter; `ArchipelagoEntity implements
   Versioned` provides it via the JPA-agnostic contract
   in `core:spring`).
4. `repository.save(entity)` flushes. Hibernate generates
   `UPDATE sea_shell SET ..., version = <new>
   WHERE id = ? AND version = <form.version>`.
5. If the row's current `@Version` no longer matches
   `form.version` (a concurrent writer bumped it), the
   `WHERE` matches 0 rows, Hibernate raises
   `StaleObjectStateException`, Spring's

### Why the copy is necessary

If the service tier skips `applyVersion`, the entity's
`version` field carries whatever `findById` just loaded
(the row's current version, post-concurrent-writes). The
`WHERE version = ?` clause then uses that current value,
matches 1 row, and the stale write goes through silently —
the lock is defeated. The `applyVersion` call is the line
that flips the WHERE-clause source from "DB's current
view" to "form's asserted view" — which is the only way
the lock can fire on a stale submission.

### The `FormVersionApplier` defensive check

`FormVersionApplier` throws `IllegalStateException` if the
entity is not also `Versioned`. This catches the
class-of-entity mistake (e.g. an entity that extends a
non-framework base class). The form-DTO-is-not-versioned
case is silent (no way to detect it without reflection);
the framework's only defense is documentation and code
review. The example's integration test
(`ShellFormControllerIT#update_withStaleVersion_returns409`)
exercises the path: if the copy is missing, the IT fails
with a 200 instead of a 409.

### The 409 envelope

`FormConflictErrorResponse`:

```json
{
  "error": "form_conflict",
  "message": "This row was changed by another user. Please reload and try again.",
  "timestamp": "2026-08-28T13:14:00Z",
  "currentVersion": null
}
```

`currentVersion` is `null` in the current design: by the time
the exception is caught, the transaction is rolled back and
the row's current version isn't available without a second
read inside a `REQUIRES_NEW` transaction. The React side
interprets `null` as "the conflict is unresolvable without a

## Form metadata

The `GET /api/<resource>/meta` endpoint returns a
`FormDefinition<F>`. The shape:

```json
{
  "fields": {
    "species": { "type": "TEXT", "required": true, "maxLength": 80 },
    "color":   { "type": "TEXT", "required": true, "maxLength": 40 },
    "size":    { "type": "ENUM", "required": true, "enumValues": [
                  { "value": "SMALL",  "label": "Small",  "order": 10 },
                  { "value": "MEDIUM", "label": "Medium", "order": 20 },
                  { "value": "LARGE",  "label": "Large",  "order": 30 }
                ]},
    "beach":   { "type": "TYPE_AHEAD", "required": true, "typeAhead": {
                  "endpoint": "/api/beach/type-ahead",
                  "valueField": "id",
                  "labelField": "name",
                  "minQueryLength": 2,
                  "debounceMs": 250
                }},
    "discoveredOn": { "type": "DATE", "required": true }
  }
}
```

`FormFieldType` values:

- `TEXT` → MUI `<TextField>` (one-line)
- `NUMBER` → MUI `<TextField type="number">`
- `DATE` → MUI `<TextField type="date">` (ISO-8601 `YYYY-MM-DD`)
- `BOOLEAN` → MUI `<Switch>` or `<Checkbox>`
- `ENUM` → MUI `<Select>` + `<MenuItem>` per `enumValues` entry
- `TYPE_AHEAD` → MUI `<Autocomplete>` with a debounced server
  fetch against the `typeAhead.endpoint`

The wire format drops null properties (Jackson default), so
each entry carries only the constraints that apply to its
type.

## Custom field types

The framework's six standard `FormFieldType` values cover the
common cases. A consumer that needs a field shape the six
don't cover (a `RICH_TEXT` editor, a `CURRENCY` input, a
`JSON_BLOB`, an `IMAGE_UPLOAD`, etc.) extends the contract
via the `FormFieldDefinition.customType` extension point
without modifying the framework.

**BFF side.** The consumer's `FormDefinition` sets `type` to
the closest standard match (typically `TEXT`) and populates
`customType` with a discriminator + config payload:

```java
new FormFieldDefinition(
    FormFieldType.TEXT,            // closest standard match
    false,                          // required
    "Description",                  // label
    null, null, null, null, null,   // other standard constraints
    new FormFieldDefinition.CustomTypeConfig(
        "RICH_TEXT",                // consumer-defined discriminator
        Map.of("toolbar", List.of("bold", "italic"),
               "maxChars", 5000)
    )
);
```

**Wire shape:**

```json
{
  "type": "TEXT",
  "required": false,
  "label": "Description",
  "customType": {
    "kind": "RICH_TEXT",
    "config": { "toolbar": ["bold", "italic"], "maxChars": 5000 }
  }
}
```

**React side.** The `core/react/form` library's
`<FormField>` dispatcher checks `customType != null` first;
if present, the `kind` string selects a registered custom
renderer. A renderer registry on the consumer side (a
`Map<string, CustomRenderer>` passed to the `<Form>` as a
prop) is the natural fit. An unknown `kind` falls through
to the standard `TEXT` renderer with a console warning, so
a new custom type added server-side but not yet registered
client-side still renders _something_ rather than crashing
the form.

**Why this is in the framework, not the consumer.** The
wire format is part of the framework contract — the
`CustomTypeConfig` record is a `core:spring:form` type, the
JSON shape is documented in the framework README, and every
custom field in every consumer uses the same envelope. The
per-consumer piece is the `kind` discriminator set and the
renderer registry; the framework's job is to carry the
envelope and the dispatcher hook.

## Dependency rules

- `core/spring/form` depends on `core/spring` (for the
  JPA-agnostic `Versioned` marker and `VersionApplier`
  utility). It does **not** depend on `core/spring/jpa` —
  forms can be used against non-JPA entities. The
  `FormExceptionHandler`'s references to JPA exception
  types (`ObjectOptimisticLockingFailureException`,
  `StaleObjectStateException`) are `compileOnly` deps
  (the handler compiles against them but does not pull
  Hibernate onto every consumer's runtime classpath).
- It does **not** depend on `core/spring/pagination`; the
  two libs are siblings.
- `core/spring/form` ships the `FormExceptionHandler` in
  the lib (not in the consumer, as the pagination lib
  does). Reason: the wire-shape family is part of the
  framework contract, every consumer is expected to use
  the same envelopes, and Spring Boot's component scan

## What this module is NOT

- **Not a controller.** `FormExceptionHandler` is the only
  HTTP-layer class; the controller layer (6 endpoints,
  request/response binding) is the consumer's job.
- **Not a JPA-aware entity mapping.** The form DTO is the
  wire shape; the consumer's service tier maps the DTO
  onto its entity. `FormVersionApplier` is the single
  point where the framework injects itself into that
  mapping.
- **Not a React-side library.** `core/react/form` is a
  separate module that consumes the wire shape. The split
  keeps the framework JPA-aware, the React side
  framework-aware, and the wire between them stable.
- **Not a substitute for `core/spring/pagination`.** The
  pagination lib owns the list endpoint and the search
  type-ahead's `searchText`; the form lib owns the
  per-row CRUD + validation + metadata. A single BFF
  can (and typically does) depend on both.

## Versioning

This module follows the framework's standard library-versioning
convention via `archipelago.spring-lib`. Bump the version in
`gradle.properties` per the release guide.

## See also

- `core/spring/pagination/README.md` — the sibling pagination
  contract. The form contract follows the same shape (one
  wire-shape family per resource, JPA-agnostic in the lib,
  HTTP-aware in the example).
- `core/spring/jpa/README.md` — the JPA conventions the
  optimistic-locking story builds on (specifically
  `ArchipelagoEntity implements Versioned` and
  `UuidVersionJavaType`).
- `dev-log/forms-end-to-end-plan.md` — the master plan for
  the form work, including the "Concurrent cleanup:
  `LongVersionedEntity` removal" rationale.

  auto-discovers the handler from any consumer's classpath.
- Consumers depend on `core/spring/form` and own their
  form DTO, service, controller, and entity mapping.


reload" — opens a conflict dialog with a "Reload" button
that re-fetches the prefill. A future session could add a
"force overwrite" path that reads the current version inside
a new transaction; the wire contract leaves room for that
without a breaking change.


   `JpaTransactionManager` translates it to
   `ObjectOptimisticLockingFailureException`, the
   `FormExceptionHandler` maps that to `409 +
   FormConflictErrorResponse` with `currentVersion: null`.


i18n-aware consumers. Non-i18n consumers (and the framework's
default) render `message` verbatim. The `FormExceptionHandler`
maps Jakarta annotations to these codes via a small switch
statement in `translateCode(...)`.


`formState.errors` record; nothing else. There is no Zod
schema, no `react-hook-form` resolver, no manual
`if (form.values.species === '')` checks anywhere.


