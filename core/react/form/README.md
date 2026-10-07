# core/react/form

Shared React library that renders form fields from a
`FormDefinition` metadata object, dispatched through a
renderer registry. The library is **generator-agnostic by
design** (mirroring `core/react/pagination`'s `fetchPage` prop
contract): it does not import from any consumer's generated SDK.

## What this module owns

| File | Role |
|------|------|
| `src/types.ts` | The wire types (`FormDefinition`, `FormFieldDefinition`, `ValueSource` discriminated union, `Cardinality`, `Constraints`, `NamedValue`, `FieldError`, `FormErrorResponse`, `FormConflictErrorResponse`). Mirrors the Java record shapes in `core/spring/form/src/main/java/.../model/` verbatim. |
| `src/rendererRegistry.ts` | The lookup key (`RendererKey`), the registry (`RendererRegistry` = `Map<string, FieldRenderer>`), the `getRenderer` / `registerRenderer` / `rendererKeyFor` / `readControl` helpers. |
| `src/renderers/TextField.tsx` | Default renderer for `(string\|number\|integer\|date\|time\|datetime, free, single)` — an MUI `<TextField>` with `type` driven by `dataType`. |
| `src/renderers/BooleanField.tsx` | Default renderer for `(boolean, free, single)` — an MUI `<Switch>`. |
| `src/renderers/SelectField.tsx` | Default renderer for `(string, list, single)` — an MUI `<TextField select>` with options from the `NamedValue` list. |
| `src/renderers/MultiSelectField.tsx` | Default renderer for `(string, list, multiple)` — an MUI `<TextField select multiple>`. |
| `src/renderers/TypeAheadField.tsx` | Default renderer for `(reference, endpoint, single\|multiple)` — an MUI `<Autocomplete>` that debounces and fetches through the consumer-supplied `fetchTypeAheadFor` prop. |
| `src/FormField.tsx` | The per-field dispatcher. Wires the registry lookup, the RHF `Controller`, the label, the required-asterisk, the placeholder, and the server-side error plumbing. |
| `src/index.ts` | The public surface. Re-exports the types, the registry helpers, the renderer primitives, the dispatcher, and the `createDefaultRegistry` builder. |
| `src/test/registry.test.ts` | Vitest unit tests for the registry: the thirteen-tuple coverage, the `ui["control"]` extension path, the fallthrough safety net, the unmapped-tuple error. |
| `src/test/renderers/TextField.test.tsx` | RTL + jsdom tests for the `<TextField>` renderer: label, required-asterisk, placeholder, error, maxLength, dataType-driven type, number parsing. |

## The renderer registry

A `Map<string, FieldRenderer>` keyed on the four orthogonal axes
that describe a field:

```ts
interface RendererKey {
    dataType: string;          // string / number / integer / boolean / date / time / datetime / reference / consumer-defined
    valueSourceKind: 'free' | 'list' | 'endpoint';
    cardinality: 'single' | 'multiple';
    control?: string;          // read from ui["control"] — optional discriminator
}
```

Lookup order: `(dataType, valueSourceKind, cardinality, control)`
first, then `(dataType, valueSourceKind, cardinality)` for the
default. A miss on both is a programming error and the dispatcher
renders a `role="alert"` diagnostic with the missing tuple.

## The thirteen framework-rendered tuples

`createDefaultRegistry()` ships renderers for:

| # | dataType | valueSourceKind | cardinality | Renderer |
|---|----------|-----------------|-------------|----------|
| 1 | `string` | `free` | `single` | `<TextField>` |
| 2 | `number` | `free` | `single` | `<TextField>` |
| 3 | `integer` | `free` | `single` | `<TextField type="number" step={1}>` |
| 4 | `date` | `free` | `single` | `<TextField type="date">` |
| 5 | `time` | `free` | `single` | `<TextField type="time">` (no timezone) |
| 6 | `datetime` | `free` | `single` | `<TextField type="datetime-local">` (no timezone) |
| 7 | `boolean` | `free` | `single` | `<BooleanField>` (MUI Switch) |
| 8 | `string` | `list` | `single` | `<SelectField>` (MUI TextField select) |
| 9 | `string` | `list` | `multiple` | `<MultiSelectField>` (MUI TextField select multiple) |
| 10 | `number` | `free` | `multiple` | `<TextField>` (delegated; future chip-group variant) |
| 11 | `boolean` | `free` | `multiple` | `<BooleanField>` (delegated; future checkbox-group) |
| 12 | `reference` | `endpoint` | `single` | `<TypeAheadField>` (MUI Autocomplete) |
| 13 | `reference` | `endpoint` | `multiple` | `<TypeAheadField>` (delegated; future chip-X variant) |

Note: prior to the `FixedValueList`-removal session, the
framework also shipped entries for `(string, fixed, single)`
and `(string, fixed, multiple)`. Those two `ValueSource`
subtypes were folded into `ServerValueList` because the wire
shape was identical (`{kind, values: NamedValue[]}`) and the
React side already handled them identically. See the Java
`ValueSource` Javadoc for the rationale.

`number × list / endpoint`, `boolean × list / endpoint`, and
`date × list / endpoint` are not meaningful combinations; the
framework does not ship renderers for them. A consumer that
needs one registers a custom renderer (see below).

## The `ui["control"]` consumer extension path

Consumers extend the registry in two ways:

1. **Add a `control` variant of an existing tuple** — for example,
   a `radio` renderer for `(string, list, single)`:
   ```ts
   import { createDefaultRegistry, registerRenderer } from
       'archipelago-architecture-core-react-form';
   const registry = createDefaultRegistry();
   registerRenderer(registry, {
       dataType: 'string',
       valueSourceKind: 'list',
       cardinality: 'single',
       control: 'radio',
   }, MyRadioGroup);
   ```
   A field with `ui: { control: 'radio' }` then renders
   `MyRadioGroup` instead of the framework's default
   `SelectField`. A field with `ui: { control: 'unknown' }`
   falls through to the framework's default (the safety net).

2. **Add a new `dataType`** — for example, a `rich-text` renderer:
   ```ts
   registerRenderer(registry, {
       dataType: 'rich-text',
       valueSourceKind: 'free',
       cardinality: 'single',
   }, MyRichTextEditor);
   ```
   A field with `dataType: 'rich-text'` then renders the
   consumer's component. Consumers cannot add a fifth
   `valueSourceKind`; see "Why the closed `ValueSource` union"
   below.

`ui` keys other than `control` (e.g. `format: 'binomial-nomenclature'`
on the species field in `examples/pagination/.../ShellFormMetadata`)
are ignored by the library. They are documentation for the
consumer's custom renderer — a renderer that knows the key can
read it from `definition.ui["format"]`; without one, the
framework's default text renderer applies.

## The type-ahead fetcher contract

The `TypeAheadField` renderer is the only one that reaches outside
the library for data. The contract is the `fetchTypeAheadFor` prop
on `<FormField>`:

```ts
type FetchTypeAhead = (
    endpoint: string,
    query: string
) => Promise<TypeAheadOption[]>;

type FetchTypeAheadFor = (name: string) => FetchTypeAhead;
```

The library is generator-agnostic. The consumer wires its own
data path (a hand-rolled `fetch`, a generated
`<Tag>Service.getXxxTypeAhead({query})`, or any other mechanism)
into the prop. This mirrors `core/react/pagination`'s `fetchPage`
prop (see that README's "The `fetchPage` contract" section).

The renderer reads `minQueryLength` and `debounceMs` from the
field's `EndpointValue` metadata; the BFF owns these knobs, the
library applies them, and the consumer's fetcher just answers
the resulting `(endpoint, query)` calls.

## Why a closed `ValueSource` union

Consumers can add a `dataType` (a string they pick) and a
`ui["control"]` (an opaque map key), but cannot add a fourth
`valueSourceKind`. The three shapes (free / list / endpoint)
are the framework's commitment to the wire-shape family;
adding a fourth (a hypothetical `ServerValueStream` for an
unbounded live source) is a framework change with its own
design review. See the Java `ValueSource` Javadoc for the
rationale, and
`dev-log/forms/2026-08-28-form-fieldtype-to-valuesource.md`
for the design history.


## Usage

```tsx
import {
    createDefaultRegistry,
    FormField,
    type FormDefinition,
} from 'archipelago-architecture-core-react-form';
import { FormProvider, useForm } from 'react-hook-form';
import { seashellService } from './api/SeashellService';

const registry = createDefaultRegistry();

const fetchTypeAheadFor = (name: string) =>
    async (endpoint: string, query: string) => {
        if (name === 'beach') {
            const res = await seashellService.getSeachellFormBeachTypeAhead(
                { query, options: {} }
            );
            return res.items as Array<{ id: string; name: string }>;
        }
        return [];
    };

function ShellForm({ definition }: { definition: FormDefinition }) {
    const methods = useForm();
    return (
        <FormProvider {...methods}>
            {Object.entries(definition.fields).map(([name, def]) => (
                <FormField
                    key={name}
                    name={name}
                    definition={def}
                    registry={registry}
                    fetchTypeAheadFor={fetchTypeAheadFor}
                />
            ))}
        </FormProvider>
    );
}
```

## Why no `<Form>` wrapper (yet)

The plan's Session 5 lists a `<Form>` RHF wrapper as part of
this library. It's deliberately deferred: the wrapper is a
substantial component (state ownership, live-validate vs.
submit-validate dispatch, server-error mapping, conflict
dialog) that needs its own design discussion. The registry +
dispatcher is the load-bearing piece that every later wrapper
sits on top of. The wrapper is the right follow-up session.

## Why no `useTypeAhead` hook

The `TypeAheadField` component owns the debounce + fetch
internally. A separate hook is only useful if a consumer wants
to drive the fetch from outside the field, which no current
consumer does.

## Build and test

```bash
# Vitest suite (registry + renderers). Alias of pnpmTest.
./gradlew :core:react:form:test

# TypeScript build (emits dist/ for downstream consumers).
# `archipelago.react-lib` registers `buildReactLib` (not the
# `java`-world `build`); `assemble` chains `buildReactLib`.
./gradlew :core:react:form:buildReactLib
./gradlew :core:react:form:assemble
```

## Peer / runtime version policy

- **React:** `^18.2.0` (matches the framework-wide pin).
- **MUI Material:** `^7.0.0` (the v7 line; the v5 → v6/7 lift
  forced one source fix in `MultiSelectField.tsx` —
  `SelectProps={{ multiple: true }}` →
  `slotProps={{ select: { multiple: true } }}` — but the
  remaining renderer components are v5/v7-API-compatible).
- **@emotion/react + @emotion/styled:** `^11.11.x` (MUI's
  required peer deps).
- **react-hook-form:** `^7.52.0` (the dispatcher uses
  `Controller` + `useFormContext`).

Bumping these requires a `package.json` edit + a
`pnpm-lock.yaml` refresh; there is no Gradle or plugin
constraint.

## See also

- `core/spring/form/README.md` — the wire-shape family the
  React side renders. The Java record shapes in
  `core/spring/form/src/main/java/.../model/` are the
  authoritative source; `src/types.ts` mirrors them verbatim.
- `core/react/pagination/README.md` — the sibling library. The
  `fetchPage` prop contract is the pattern the
  `fetchTypeAheadFor` prop follows.
- `dev-log/forms/forms-end-to-end-plan.md` — the master plan
  for the form work; this library is Session 5 of that plan.
- `dev-log/forms/2026-08-28-form-fieldtype-to-valuesource.md` —
  the design history for the four-axis `dataType` /
  `valueSource` / `cardinality` / `ui` model.
- `dev-log/forms/2026-08-29-react-renderer-registry.md` — the
  session progress file for this library's first landing.
- `dev-log/forms/2026-09-22-extend-datatypes-integer-time-datetime.md` —
  the session that added `integer`, `time`, and `datetime` to
  the framework's `DataType` set (this library's
  `DataType` union, the `createDefaultRegistry` default
  renderers, and the `<TextField>` type + parse dispatch).

