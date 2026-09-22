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
| `FormFieldDefinition` | Per-field metadata. Carries the four orthogonal axes (`dataType`, `valueSource`, `cardinality`, `ui`) plus the framework-validated `required` / `label` / `placeholder` / `constraints` fields. See [The four-axes model](#the-four-axes-model) below. |
| `DataTypes` | Constants class for the eight framework-recognised `dataType` values (`string`, `number`, `integer`, `boolean`, `date`, `time`, `datetime`, `reference`). |
| `Cardinality` | Enum (`SINGLE` / `MULTIPLE`). Uniform across all `dataType` values. |
| `ValueSource` | Sealed interface (closed `permits` clause). Three framework-owned shapes: `FreeValue`, `ServerValueList`, `EndpointValue`. Annotated with `@JsonTypeInfo(property = "kind", visible = true)` + `@JsonSubTypes` so Jackson writes a `"kind"` discriminator on the wire; the OpenAPI generator emits a `ValueSource` schema with a real `properties` block and the React SDK gets a discriminated union rather than `Record<string, never>`. The `kind` is a record component on each subtype, with a compact-constructor assertion that the value matches the subtype (`"free"`, `"list"`, `"endpoint"`). |
| `NamedValue` | `record NamedValue<T>(String label, T value)` — the framework-agnostic option pair. `label` is what the UI renders; `value` is what the form submits. For an enum-backed list, the natural mapping is `label = human-readable`, `value = enum.name()`. The `T` is a generic so a reference-backed list can carry a `UUID` (or any opaque primary-key shape) without a String round-trip. |
| `Constraints` | `record Constraints(Integer maxLength, Double min, Double max, Boolean integer, String pattern)` — the framework's type-appropriate validation subset. |
| `TypeAheadResponse<T>` | Wire envelope for the type-ahead endpoint. Generic on the option type; intentionally non-paginated (the type-ahead is open-ended). |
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
by `ArchipelagoEntity`. The framework's contract is two
strongly-typed lines in the service tier's `update`
method: an explicit version-equality check (which fires
the 409 path on mismatch) and a direct
`entity.setVersion(form.getVersion())` copy.** There
is no framework helper that wraps the copy; the form
DTO `implements Versioned` directly, the entity is a
`Versioned` via `ArchipelagoEntity`, and the call site
sees both sides of the contract.

The full mechanism:

1. The form DTO carries `version: UUID?` (nullable on
   create; non-null on every edit). The form DTO
   `implements core.spring.Versioned` (the JPA-agnostic
   contract in `core:spring`). The React side treats
   `id` and `version` as read-only — the user never
   edits them, the library never lets them be edited.
2. The BFF's service tier's `update`:
   ```java
   @Transactional
   public ShellForm update(UUID id, ShellForm form) {
       SeaShell entity = seaShellRepository.findById(id)
           .orElseThrow(() -> new ResponseStatusException(
               HttpStatus.NOT_FOUND, "SeaShell " + id + " not found"));
       if (form.id() != null && !form.id().equals(id)) {
           throw new FormValidationException(List.of(
               new FieldError("id", "INVALID",
                   "Form id " + form.id() + " does not match path id " + id)));
       }
       // Optimistic-locking check (see below).
       if (!form.getVersion().equals(entity.getVersion())) {
           throw new ObjectOptimisticLockingFailureException(SeaShell.class, id);
       }
       mapFormOntoEntity(form, entity);
       // Copy the form's asserted version onto the
       // entity so a future Hibernate release that
       // honours a just-set UUID @Version can take
       // advantage of it without an applier helper.
       entity.setVersion(form.getVersion());
       SeaShell saved = seaShellRepository.saveAndFlush(entity);
       return toForm(saved);
   }
   ```
3. The explicit `!form.getVersion().equals(entity.getVersion())`
   check is what actually fires the optimistic lock
   today. If the row's version no longer matches
   `form.version` (a concurrent writer bumped it), the
   service throws
   `ObjectOptimisticLockingFailureException`. The
   `FormExceptionHandler` maps that to a `409 +
   FormConflictErrorResponse`.
4. The `entity.setVersion(form.getVersion())` copy is
   the documented symmetry. It is a no-op against
   Hibernate 6's UUID `@Version` behaviour today
   (Hibernate's WHERE-clause construction uses the
   load-time snapshot, not a just-set value), but the
   call keeps the service tier symmetric, signals
   intent, and is the line a future Hibernate release
   would need to start honouring.
5. `repository.saveAndFlush(entity)` flushes. Hibernate
   generates
   `UPDATE sea_shell SET ..., version = <new>
   WHERE id = ? AND version = <old>` (where `<old>` is
   the load-time snapshot, hence the need for the
   explicit check in step 3).

### Why the explicit check is necessary

If the service tier skips the
`form.getVersion().equals(entity.getVersion())` check,
a stale submission reaches `saveAndFlush`. Hibernate's
WHERE clause uses the load-time snapshot, the snapshot
is the row's current version (post concurrent writes),
and the stale write goes through — the lock is
defeated. The explicit check is the line that rejects
the stale submission before it can ever reach the
flush.

### Why `entity.setVersion` is also called

Two reasons:

1. **Documented symmetry.** The form carries a
   `version` value; the entity carries a `version`
   value. Copying one onto the other is the obvious
   thing a reader expects to see. Skipping the call
   surprises readers and looks like a bug.
2. **Future-proofing.** A Hibernate release that
   honours a just-set UUID `@Version` would let the
   `WHERE version = ?` clause use the just-set value.
   The explicit equality check still does the work
   today, but the copy is the line a future release
   would activate. The contract is the same either
   way: the service tier copies the form's version
   onto the entity; the lock fires on the equality
   check.

### Why no `FormVersionApplier` / `VersionApplier` helper

Earlier sessions added a `FormVersionApplier.applyVersion(form, entity)` helper that wrapped
`entity.setVersion(form.getVersion())` with a runtime
`instanceof Versioned` check, and a
`core.spring.VersionApplier` it delegated to. Both
helpers are removed. The compiler already knows the
entity is `Versioned` (it `extends ArchipelagoEntity
implements Versioned`); the form DTO is a `Versioned`
by compile-time declaration. The `setVersion` call is
already strongly typed; wrapping it in a helper whose
second parameter is `Object` so a runtime `instanceof`
can fire is a weakly-typed facade over a strong-typed
operation. It violates the framework's strong-typing
value (see
`documentation/architecture/fundamentals.md` §"Framework
values" → "Strong typing over weak typing"). See
`dev-log/forms-end-to-end-plan.md` "Framework
follow-up: remove `VersionApplier` /
`FormVersioned` / `FormVersionApplier`" for the
rationale and the full before/after.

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
`FormDefinition<F>`.

### The four-axes model

A field is described by four orthogonal choices; no choice
implies another.

| Axis | What it answers | Wire values |
|------|-----------------|-------------|
| `dataType` | What JSON type does the value carry? | `string` / `number` / `boolean` / `date` / `reference` (or a consumer-defined string) |
| `valueSource` | Where do the valid values come from? | `{"kind": "free"}` / `{"kind": "fixed", "values": [...]}` / `{"kind": "list", "values": [...]}` / `{"kind": "endpoint", ...}` |
| `cardinality` | How many values? | `single` (default) / `multiple` |
| `ui` | What does the renderer do? | opaque `Map<String, Object>` — the framework never reads it |

The framework ships default renderers in the React library
for the six common `(dataType, valueSource)` tuples; a
consumer that needs a different shape (radio vs. select,
chip-group vs. checkbox-list, multi-select type-ahead,
JSON blob editor, rich text, currency picker, image upload)
registers a renderer in the React library's registry and
writes the same four-axis tuple in its `FormDefinition`. No
framework change required.

### Shape

```json
{
  "fields": {
    "species": { "dataType": "string", "valueSource": {"kind": "free"},
                 "cardinality": "single", "required": true,
                 "label": "Species", "constraints": {"maxLength": 80} },
    "color":   { "dataType": "string", "valueSource": {"kind": "free"},
                 "cardinality": "single", "required": true,
                 "label": "Color", "constraints": {"maxLength": 40} },
    "size":    { "dataType": "string", "valueSource": {"kind": "fixed",
                 "values": [
                   {"value": "SMALL",  "label": "Small",  "order": 10},
                   {"value": "MEDIUM", "label": "Medium", "order": 20},
                   {"value": "LARGE",  "label": "Large",  "order": 30}
                 ]},
                 "cardinality": "single", "required": true,
                 "label": "Size" },
    "beach":   { "dataType": "reference", "valueSource": {"kind": "endpoint",
                 "endpoint": "/api/beach/type-ahead",
                 "valueField": "id", "labelField": "name",
                 "minQueryLength": 2, "debounceMs": 250},
                 "cardinality": "single", "required": true,
                 "label": "Beach" },
    "discoveredOn": { "dataType": "date", "valueSource": {"kind": "free"},
                      "cardinality": "single", "required": true,
                      "label": "Discovered on" }
  }
}
```

The framework's default renderer for each tuple:

- `(string, free, single)` → MUI `<TextField>`
- `(string, free, multiple)` → tag input (consumer-supplied;
  framework ships a starter)
- `(string, fixed, single)` → MUI `<Select>`
- `(string, fixed, multiple)` → MUI `<CheckboxGroup>` (or
  `<ChipGroup>` based on the `ui["control"]` hint)
- `(number, free, single)` → MUI `<TextField type="number">`
- `(boolean, free, single)` → MUI `<Switch>`
- `(date, free, single)` → MUI `<TextField type="date">` (ISO-8601 `YYYY-MM-DD`)
- `(reference, fixed, single)` → MUI `<Select>` populated from the
  baked-in list
- `(reference, list, single)` → MUI `<Select>` populated from the
  server-supplied list
- `(reference, endpoint, single)` → MUI `<Autocomplete>` with a
  debounced server fetch against the `endpoint`
- `(reference, endpoint, multiple)` → MUI `<Autocomplete multiple>`
- `(reference, list, multiple)` → MUI `<Select multiple>`

The wire format drops null properties (Jackson default), so
each entry carries only the fields that apply.

## Custom field types

The framework ships default renderers for the eleven
`(dataType, valueSource, cardinality)` tuples listed above.
A consumer that needs a field shape the defaults do not
cover (a `RICH_TEXT` editor, a `CURRENCY` input, a
`JSON_BLOB`, an `IMAGE_UPLOAD`, a dependent dropdown, a
multi-select tag input, …) extends the contract by
**registering a renderer in the React library's registry** —
no framework change required.

**BFF side.** The consumer's `FormDefinition` writes the
same four-axis tuple the framework's defaults cover,
choosing the `(dataType, valueSource, cardinality)` that
best describes the field's semantics, and adds a `ui`
payload with whatever renderer-discriminator keys the
consumer's renderer reads:

```java
// A consumer that wants a rich-text editor for the
// description field writes a (string, free, single)
// field with a ui hint the consumer's renderer reads.
new FormFieldDefinition(
    DataTypes.STRING, new ValueSource.FreeValue("free"),
    Cardinality.SINGLE,
    false,                          // required
    "Description",                  // label
    null,                           // placeholder
    null,                           // constraints
    Map.of("toolbar", List.of("bold", "italic"),
           "maxChars", 5000)        // ui — opaque to the framework
);
```

**Wire shape:**

```json
{
  "dataType": "string",
  "valueSource": {"kind": "free"},
  "cardinality": "single",
  "required": false,
  "label": "Description",
  "ui": { "toolbar": ["bold", "italic"], "maxChars": 5000 }
}
```

**React side.** The `core/react/form` library's renderer
registry maps `(dataType, valueSource.kind, ui["control"])`
to a React component. The framework ships entries for the
eleven common tuples; the consumer adds entries for the
shapes it cares about. An unknown tuple falls through to
the default `(string, free, single)` text renderer with a
console warning, so a new renderer added server-side but
not yet registered client-side still renders _something_
rather than crashing the form.

**Why `ui` is in the framework, not the consumer.** The
wire shape is part of the framework contract — the
`FormFieldDefinition` record, the `Map<String, Object>`
type, and the convention that `ui` is opaque are all
documented in the framework README. The framework's job
is to carry the envelope; the per-consumer piece is the
`ui` key set and the renderer registry.

## Dependency rules

- `core/spring/form` depends on `core/spring` (for the
  JPA-agnostic `Versioned` marker interface that form
  DTOs `implements` directly). It does **not** depend
  on `core/spring/jpa` — forms can be used against
  non-JPA entities. The `FormExceptionHandler`'s
  references to JPA exception types
  (`ObjectOptimisticLockingFailureException`,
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
  onto its entity. The `entity.setVersion(form.getVersion())`
  copy in the service tier's `update` is the only
  place the framework's optimistic-locking contract
  appears in the entity mapping.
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
- `dev-log/forms/2026-09-22-extend-datatypes-integer-time-datetime.md` —
  the session that added `integer`, `time`, and `datetime`
  to the framework's `DataTypes` set (the constants class,
  the `Cardinality` and `Constraints` Javadoc counts, the
  React `DataType` union, the default registry, the
  `<TextField>` type + parse dispatch, and the unit tests).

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


