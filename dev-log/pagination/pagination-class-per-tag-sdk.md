# Session 3b++ — Class-per-tag SDK layout (Angular-style RPC)

## Summary

This session replans the runtime SDK surface produced by
`archipelago.react-typescript-client`. The current generator (Session
3b, `dev-log/pagination/pagination-java-velocity-generator.md`) emits a single
flat `sdk.gen.ts` with one top-level `export const postPage` /
`export const hello` per operation, all sitting in the same module
namespace. As the BFF grows past a handful of operations, that flat
shape stops scaling: name collisions become likely (`getShell` on
`/api/seashell/{shellId}` and `getShell` on whatever the next
controller adds), tree-shaking loses its bite, and the consumer's
mental model of "one BFF controller = one importable client-side
unit" doesn't hold.

The new shape mirrors Angular's service-RPC idiom: **one exported
class per OpenAPI tag, one file per class, every method on the class
strongly typed against the operation's request and response types.**
This is the long-promised follow-up to the Hey-API-style per-tag
grouping bullet at the end of
`dev-log/pagination/pagination-java-velocity-generator.md` (lines 700-728),
re-scoped from a `const` namespace-per-tag to a true class per tag
because a class is a much more faithful mirror of a Spring
`@RestController` (the server-side unit the consumer is already
thinking in).

## Goals (and what this plan is *not*)

**Goals:**

- One generated `.ts` file per OpenAPI `tags[0]` value, exporting
  one class named `<Tag>Service` (e.g. `SeashellService`,
  `HelloService`).
- The class's methods are strongly typed end-to-end: argument
  types and return types are read from the spec, not from any
  intermediate `paths` / `components` / `operations` lookup the
  consumer has to learn.
- The class is instantiated with the `openapi-fetch` `Client` once
  at app boot (`new SeashellService(client)`) and the same instance
  is reused. Mirrors Angular DI.
- The flat `sdk.gen.ts` is gone. The top-level `index.ts` barrel
  re-exports the per-tag classes (not instances -- the consumer
  constructs them with their client).
- Shared domain types (`PaginationRequest`, `FilterCriteria`,
  `SortBy`, etc.) stay in a single `types.gen.ts`. Operation-
  specific types (`PostPageRequest`, `PostPageResponse`,
  `PostPageOptions`) live alongside the class that uses them, in
  the same file.

**Not goals (out of scope for this session):**

- The `atoll` island and any atoll-side consumer.
- The `core/react/pagination` shared library (Session 3).
- The MUI X DataGrid consumer page (Session 4).
- The eventual Angular example (referenced in Q5 of the
  pre-plan dialog). The plan deliberately targets the *generator
  output shape*; the Angular example is a future session that
  consumes that shape. The shape is being chosen *now* with that
  consumer in mind.
- Deleting `archipelago.react-openapi-client` (the legacy Hey
  API wiring). Same follow-up as Session 3b.
- Zod runtime validation, request interceptors, retry logic.
  The class methods are thin pass-throughs to
  `client.METHOD(...)` with the same unwrap behavior the
  current `sdk.gen.ts.vm` has.

## Why a class, and why per-tag

Three reasons that compound:

1. **Naming-collision immunity.** Two controllers in the same BFF
   that both declare a `getById(@PathVariable id: Long)` operation
   collide on the operationId `getById` in a flat module export.
   Grouping by tag scopes each `getById` to its own class
   (`SeashellService.getById` vs. `BeachService.getById`), so the
   consumer writes `seashell.getById(id)` and `beach.getById(id)`
   with no ambiguity. The collision is impossible at the call site
   even if it's still possible in the raw spec.
2. **Tree-shaking and selective imports.** A consumer that only
   needs `HelloService` (e.g. a small widget deep in a route
   bundle) imports `import { HelloService } from '.../services'`
   and the bundler drops `SeashellService` along with every type
   it transitively pulls in. The current flat `export * from
   './sdk.gen'` re-exports the whole module whether the consumer
   uses it or not.
3. **Server-side mirror.** A Spring `@RestController` is a
   class, not a function. A class on the client side named
   `SeashellService` (or, if the team prefers the literal mirror,
   `SeashellController` -- see "Naming" below) is the
   most-direct one-to-one mapping the consumer can read. Method
   names line up: `controller.postPage(req)` on the server is
   `svc.postPage(req)` on the client, signature shape included.

## Target output shape (concrete)

Given a BFF spec with two operations:

- `POST /api/seashell/page` (tag: `seashell`, body:
  `PaginationRequest`, 200: `PaginationResponseShellRow`)
- `GET  /api/seashell/{shellId}` (tag: `seashell`, path:
  `shellId: string`, 200: `ShellRow`)
- `GET  /api/hello` (tag: `hello`, no params, 200: `HelloResponse`)

the generator emits the following tree under
`examples/seashell-island/react-ui/src/api/generated/default/`:

```
default/
  default.d.ts                # internal: paths / components / operations
  types.gen.ts                # shared domain types
  index.ts                    # barrel: re-exports the classes from ./services
  services/
    seashell.gen.ts           # SeashellService + op-specific types
    hello.gen.ts              # HelloService + op-specific types
    index.ts                  # barrel over the per-tag files
```

### `default.d.ts` (internal, not re-exported)

Unchanged in shape from the current generator's output. Still
the `paths` / `components` / `operations` triple in the
openapi-typescript v7 shape, because the SDK methods internally
type-arg their `client.METHOD<...>` calls against
`operations[opId]['responses'][200]`. The class methods are
strongly typed on top of this; the consumer never imports
`default.d.ts` directly. The file is still emitted (because the
client is still `createClient<paths>(...)` and that has to type-
check) but it drops out of the top-level barrel.

### `types.gen.ts` (shared domain types)

The "things multiple services use" types. The rule of thumb:
*if a type is referenced by more than one service file, it lives
here.* Concretely for the pagination BFF:

```ts
/**
 * This file was auto-generated by archipelago.react-typescript-client
 * (build-plugin) from an OpenAPI 3.x spec. Do not edit by hand.
 *
 * Shared domain types -- types referenced by more than one
 * per-tag service file. Operation-specific request/response
 * types live alongside the class that uses them, in
 * `services/<tag>.gen.ts`.
 */
export type FilterCriteria = { ... };
export type SortBy = { ... };
export type PaginationRequest = { ... };
export type PaginationResponseShellRow = { ... };
export type ShellRow = { ... };
export type HelloResponse = { ... };
```

These are the same shapes that live in `components.schemas` in
`default.d.ts`. We're lifting them out as named top-level types
so a service file can write `PaginationRequest` instead of
`components["schemas"]["PaginationRequest"]` at the method
signature. (The `components` interface in `default.d.ts` keeps the
same entries -- it's still the source of truth for the runtime
client's path types.)

### `services/seashell.gen.ts` (per-tag class file)

```ts
/**
 * This file was auto-generated by archipelago.react-typescript-client
 * (build-plugin) from an OpenAPI 3.x spec. Do not edit by hand.
 *
 * Mirrors the BFF controller for the `seashell` tag. All
 * operations tagged `seashell` in the source spec become methods
 * on `SeashellService`. Construct once at app boot with the
 * shared `openapi-fetch` client; reuse the instance.
 */
import type { Client } from 'openapi-fetch';
import type { PaginationRequest, PaginationResponseShellRow, ShellRow } from '../types.gen';
import type { operations } from '../default';

/** Init shape for `SeashellService.postPage`. */
export interface PostPageInit {
    request: PaginationRequest;
    options?: { signal?: AbortSignal };
}

/** Init shape for `SeashellService.getShell`. */
export interface GetShellInit {
    path: { shellId: string };
    options?: { signal?: AbortSignal };
}

export type PostPageResponse = NonNullable<
    operations["postPage"]["responses"][200]
>;
export type GetShellResponse = NonNullable<
    operations["getShell"]["responses"][200]
>;

/**
 * Mirrors the BFF's `ShellPaginationController` (and any other
 * controller whose operations carry tag `seashell`).
 */
export class SeashellService {
    constructor(private readonly client: Client) {}

    /** Page of sea shells joined to their parent beach, sorted and paged server-side. */
    async postPage(init: PostPageInit): Promise<PaginationResponseShellRow> {
        const response = await this.client.POST(
            '/api/seashell/page',
            {
                body: init.request,
                headers: { 'Content-Type': 'application/json' },
                signal: init.options?.signal,
            }
        );
        if (!response.data) throw response.error;
        return response.data as PostPageResponse;
    }

    /** Fetch a single sea shell by id. */
    async getShell(init: GetShellInit): Promise<ShellRow> {
        const response = await this.client.GET(
            '/api/seashell/{shellId}',
            {
                params: { path: init.path },
                signal: init.options?.signal,
            }
        );
        if (!response.data) throw response.error;
        return response.data as GetShellResponse;
    }
}
```

Two design points worth flagging in this file:

- **Init types are *named*, not inline.** `PostPageInit` /
  `GetShellInit` make method signatures one-line readable; the
  consumer sees `svc.postPage({ request })` not
  `svc.postPage({ request, options: { signal } })` with the body
  type nested three layers deep. This is the readability win the
  Q2 dialog in the pre-plan asked for.
- **Return type is the shared domain type, not the
  `operations[...]` lookup.** `Promise<PaginationResponseShellRow>`
  instead of `Promise<NonNullable<operations["postPage"]["responses"][200]>>`.
  The `*Response` alias is still exported (for cases where the
  consumer wants to thread the spec shape through generic code),
  but the method signature uses the named domain type so reading
  the method header tells you the entire shape.

### `services/hello.gen.ts` (per-tag class file)

```ts
/**
 * This file was auto-generated by archipelago.react-typescript-client
 * (build-plugin) from an OpenAPI 3.x spec. Do not edit by hand.
 *
 * Mirrors the BFF controller for the `hello` tag.
 */
import type { Client } from 'openapi-fetch';
import type { HelloResponse } from '../types.gen';
import type { operations } from '../default';

/** Init shape for `HelloService.hello`. */
export interface HelloInit {
    options?: { signal?: AbortSignal };
}

export type HelloResponse2 = NonNullable<
    operations["hello"]["responses"][200]
>;

export class HelloService {
    constructor(private readonly client: Client) {}

    /** Returns a greeting identifying the service. */
    async hello(init?: HelloInit): Promise<HelloResponse> {
        const response = await this.client.GET(
            '/api/hello',
            { signal: init?.options?.signal }
        );
        if (!response.data) throw response.error;
        return response.data as HelloResponse2;
    }
}
```

Note the `HelloResponse2` alias. This is the same collision
flagged in `old-api/types.gen.ts` line 70 -- when the response
schema and the operationId share a base name (`Hello` -> both
`HelloResponse` schema and `hello` operation), Hey API's
naming algorithm suffixes the response alias with `2` to
disambiguate. Our generator needs the same disambiguation rule
(see "Naming policy" below) -- this example pins the
behavior in the plan rather than leaving it implicit.

### `services/index.ts` (per-tag barrel)

```ts
/**
 * This file was auto-generated by archipelago.react-typescript-client
 * (build-plugin). Re-export barrel over the per-tag service
 * files. Do not edit by hand.
 */
export * from './seashell.gen';
export * from './hello.gen';
```

### `index.ts` (top-level barrel)

```ts
/**
 * This file was auto-generated by archipelago.react-typescript-client
 * (build-plugin). Re-export barrel. Do not edit by hand.
 *
 * Re-exports the per-tag service classes. The `default.d.ts` and
 * `types.gen.ts` are not re-exported here -- `default.d.ts` is an
 * internal artifact consumed by the class methods' type
 * arguments, and `types.gen.ts` is a type-only module
 * (consumers should `import type` from it directly when they
 * need a domain type).
 */
export * from './services';
```

## Consumer-side usage

```ts
// At app boot, once:
import createClient from 'openapi-fetch';
import { SeashellService, HelloService } from './api/generated/default';
import type { paths } from './api/generated/default/default'; // for createClient<paths>

const client = createClient<paths>({ baseUrl: '/v3/api-docs' });
const seashell = new SeashellService(client);
const hello = new HelloService(client);

// In a component / hook:
const page = await seashell.postPage({ request: { start: 0, pageSize: 25 } });
const one = await seashell.getShell({ path: { shellId: '...' } });
const greeting = await hello.hello();
```

For a consumer that only needs one service:

```ts
import { HelloService } from './api/generated/default/services';
```

That single import pulls only `hello.gen.ts` and the `types.gen`
types it transitively references (`HelloResponse`). The bundler
drops `seashell.gen.ts` and its larger type graph entirely.

## Generator changes (concrete)

Five files change in `build-plugin/`, plus the model gains a
`tags` field.

### 1. `OpenApiModel.groovy` -- add tags to the operation model

Currently the `Operation` class (inside `OpenApiModel.groovy`)
exposes `operationId`, `queryParams`, `headerParams`,
`pathParams`, `cookieParams`, `requestBody`, `responses`. It
does **not** expose `tags`. Add:

```groovy
class Operation {
    String operationId
    List<String> tags = []                  // NEW
    // ... existing fields ...
}
```

Plus a `firstTag` derived accessor:

```groovy
String getFirstTag() {
    tags ? tags[0] : 'default'
}
```

`firstTag` is the grouping key. Empty/missing tags fall back to
the string `default` (see "Fallback policy" below).

### 2. `SwaggerOpenApiParser.groovy` -- populate the tags

Where the parser currently builds the `Operation` from the
swagger model, add:

```groovy
op.tags = swaggerOp.getTags() ?: []
```

The swagger-parser v3 `Operation` model exposes `getTags()`
returning `List<String>`. Empty list when the operation has no
`tags:` field in the source spec.

### 3. New template: `typescript/services.gen.ts.vm`

This is the per-tag file template. It's *one template* (not N
templates) that the generator iterates over the unique tag set
in the spec, writing one file per tag. The template is
parameterised on `${tag}` and `${className}`.

The structure of the template matches the
`services/seashell.gen.ts` example above, with these Velocity
directives:

- `foreach` over `$util.uniqueTags($doc)` (new helper on
  `TemplateUtil`, returns the set of distinct `firstTag` values
  across all operations, in spec-declaration order).
- Inside the per-tag loop, a nested `foreach` over the
  operations that share this tag, emitting one `interface
  ${op}Init`, one `export type ${op}Response = ...`, and one
  `async ${op.operationId}(init: ${op}Init)` method body.
- The class declaration itself is hoisted to the top of the
  file, with methods appended in declaration order.

### 4. New helper on `TemplateUtil`: `uniqueTags(doc)`

Returns a `List<String>` of distinct tag values across all
operations, in the order each tag first appears in the spec
paths. Used by the per-tag file template and by the barrel
generator.

### 5. Generator wiring: `OpenApiTypescriptGenerator.groovy`

Currently iterates over templates and writes one file per
template. Add a new `services.gen.ts.vm` entry whose
"per-template fan-out" is N (one output file per unique tag).
The file naming convention is `<tag>.gen.ts`, written into a
`services/` subdirectory under the spec's output dir.

Also: the existing single `sdk.gen.ts` template emission is
**removed**. The flat `sdk.gen.ts` is gone.

### 6. Golden test update

`OpenApiTypescriptGeneratorGoldenTest.groovy` currently
golden-compares the two output files
(`pagination-bff.openapi.d.ts.golden` and
`pagination-bff.sdk.gen.ts.golden`) against the generator's
output. Replace the `sdk.gen.ts.golden` with:

- `pagination-bff.services.seashell.gen.ts.golden`
- `pagination-bff.services.hello.gen.ts.golden`
- `pagination-bff.services.index.ts.golden`
- `pagination-bff.types.gen.ts.golden`
- `pagination-bff.index.ts.golden`

(`default.d.ts.golden` stays as-is -- its shape is unchanged.)

Plus new test methods asserting:
- Every per-tag file has exactly one class named `<Tag>Service`.
- The class's methods match the spec's `tags[0] === tag`
  filter set, in spec order.
- The class constructor takes exactly one parameter (the
  `Client`).
- `index.ts` re-exports `./services` only.
- `services/index.ts` re-exports each per-tag file only.
- The `default.d.ts` is *not* re-exported from any barrel.

### 7. Regenerated artifacts under `examples/seashell-island/react-ui/`

After the generator lands, regenerate and commit:

- `src/api/generated/default/default.d.ts` (shape unchanged)
- `src/api/generated/default/types.gen.ts` (new)
- `src/api/generated/default/index.ts` (rewritten)
- `src/api/generated/default/services/seashell.gen.ts` (new)
- `src/api/generated/default/services/hello.gen.ts` (new)
- `src/api/generated/default/services/index.ts` (new)
- Delete `src/api/generated/default/sdk.gen.ts` (gone)

Plus update the example's consumer(s) -- currently just
`HelloPanel.tsx` per the previous session's notes -- to
construct the class with the client and call methods on the
instance.

## Open design decisions (locked in for this plan)

These are the points from the pre-plan dialog that this plan
adopts as decisions. Captured here so the next agent
implementing this plan doesn't re-litigate them.

- **Class shape (Q1): instance class with injected client.**
  `new SeashellService(client)`, then `svc.postPage(...)`.
  Not static methods, not a const namespace.
- **Method signature shape (Q2): flattened, named init types.**
  `async postPage(init: PostPageInit): Promise<...>`. The
  `*Data` / `*Responses` / `*Response` Hey API aliases are
  collapsed into a single `*Init` per method. The `*Response`
  type alias is still exported (for generic code that wants
  the spec shape) but the method signature uses the named
  domain type for readability.
- **Type placement (Q3): shared types in `types.gen.ts`,
  operation-specific types in the per-tag service file.**
  Rule of thumb: if more than one service uses the type, it
  lives in `types.gen.ts`; otherwise it lives with the
  class. The class's import of `PaginationRequest` etc. is
  a `import type` from `'../types.gen'`.
- **`default.d.ts` role (Q4): internal artifact, not re-
  exported.** The top-level `index.ts` and
  `services/index.ts` barrels do not re-export `default`. The
  per-tag class files import `operations` from it for their
  internal `*Response` type aliases. The consumer who wants
  `paths` for `createClient<paths>(...)` imports it directly:
  `import type { paths } from '.../default'`.
- **Class naming (Q5): `<Tag>Service` suffix.** `SeashellService`,
  `HelloService`. Tag is the OpenAPI `tags[0]` value
  (lowercase, kebab-case if multi-word, derived from the
  Spring controller class name by springdoc). Class name is
  the tag PascalCased with `Service` appended. (E.g. tag
  `seashell` -> class `SeashellService`; tag
  `user-profile` -> class `UserProfileService`.)

## Naming policy (algorithm)

Pinned in this plan so the template's `util` helpers have a
single source of truth:

- **Tag value:** verbatim from `operation.tags[0]`. Springdoc
  derives this from the controller class name (stripping
  `Controller` suffix, lowercasing the first letter), so
  `ShellPaginationController` -> tag `shellPagination`.
- **Per-tag filename:** `${tag}.gen.ts`, written into
  `services/`. Kebab-case tag (`user-profile`) is preserved
  verbatim; the file is `user-profile.gen.ts`.
- **Class name:** tag with first letter uppercased and
  kebab-case segments PascalCased, with `Service` appended.
  - `seashell` -> `SeashellService`
  - `user-profile` -> `UserProfileService`
  - `hello` -> `HelloService`
- **Init type:** `${operationId[0].toUpperCase()}${operationId.substring(1)}Init`.
  - `postPage` -> `PostPageInit`
  - `getShell` -> `GetShellInit`
  - `hello` -> `HelloInit`
- **Response type alias:** when the natural name
  `${operationId[0].toUpperCase()}${operationId.substring(1)}Response`
  collides with an existing type (e.g. `Hello` op vs.
  `HelloResponse` schema), suffix with `2`, `3`, etc. Same
  algorithm Hey API uses (see `old-api/types.gen.ts`
  line 70: `HelloResponse2 = HelloResponses[keyof HelloResponses]`).
- **Method name:** verbatim `operationId`. `postPage`,
  `getShell`, `hello`. Lowercase first letter because
  JavaScript convention.

## Fallback policy for untagged operations

- If an operation has no `tags` array, or `tags` is empty,
  the operation's `firstTag` is the string `default`.
- The generator emits a `services/default.gen.ts` file
  exporting `class DefaultService` with the untagged
  operations as its methods.
- This is a deliberate fail-loud: a Spring `@RestController`
  without `@Tag(...)` should be rare, and falling into
  `Default` makes the omission visible at code-review time.
  The plan does *not* silently merge untagged operations
  into existing per-tag files.

## What stays the same (and why)

- **`openapi-typescript`-shaped `default.d.ts`.** The class
  methods still type-arg `client.METHOD<...>` against
  `operations[opId]['responses'][200]`. The runtime safety
  the openapi-typescript v7 triple gives us is what makes
  the per-tag files *correct*; we just stop asking the
  consumer to read that triple directly.
- **`openapi-fetch` and `openapi-react-query` as runtime
  deps.** No new npm packages. The class methods are pure
  TypeScript; they compile to the same JS the current
  `sdk.gen.ts.vm` produces.
- **Spring's `@Tag("...")` on `@RestController` is the
  source of truth for the tag string.** springdoc
  populates `operation.tags[0]` from this. No new
  annotation, no new Gradle config.
- **DSL block in `build.gradle` is unchanged.**
  `tsClient { specs { } outputDir mode bffBaseUrl }`
  stays exactly as it is in Session 3b. This is purely an
  output-shape change.

## Verification (acceptance criteria for this plan)

- `./gradlew :build-plugin:test` is green with the new
  golden files and the new test methods listed in
  Generator changes #6.
- `./gradlew :examples:seashell-island:react-ui:generateTsClient`
  succeeds; the per-tag files appear under
  `src/api/generated/default/services/` and the old
  `sdk.gen.ts` is gone.
- `cd examples/seashell-island/react-ui && ./node_modules/.bin/tsc
  --noEmit` is clean. The `HelloPanel.tsx` consumer
  typechecks against the new `HelloService` class.
- A quick manual `import { SeashellService } from
  '.../services/seashell.gen'; const svc = new
  SeashellService(client); svc.postPage({ request: {...} })`
  typechecks and tree-shakes correctly (verified by
  grepping the production bundle for `getShell` -- it
  should be absent when only `HelloService` is imported).

## Out-of-scope-but-worth-noting

- The eventual Angular example will construct
  `SeashellService` inside an Angular service and inject
  the `Client` (likely a provider returning the same
  `createClient<paths>(...)` instance the React app uses).
  No code in *this* plan changes to make that work -- the
  shape is what makes it work. The next Angular session
  consumes what this plan produces.
- Server-side pagination filtering (`filterCriteria`) is
  still unwired on the Spring side (see the pagination
  README's "Out of scope" note). The generated TS
  surfaces the type correctly; the runtime call site
  passes it through. When the Spring side starts honoring
  it, the TS side needs no change.
- A future session may want to generate a `*Service` for
  each tag, *and* a single `AllServices` factory
  (`new AllServices(client)` returns `{ seashell, hello }`).
  This plan does not add that -- the consumer constructs
  per-service as needed. Easy to add later if it becomes
  repetitive.

## Recommended next steps

- (closed) **Implement this plan in `build-plugin`.** The
  five-file change (OpenApiModel, SwaggerOpenApiParser, the
  new services.gen.ts.vm, OpenApiTypescriptGenerator, and
  the golden test) is done in this session. The model
  change was the biggest single piece. Order followed:
  model -> parser -> template -> generator wiring ->
  golden test -> regenerate example artifacts.
- (closed) **Update `examples/seashell-island:react-ui/src/HelloPanel.tsx`**
  to construct `HelloService(client)` once at module
  scope and call `helloService.hello(...)` on it. The
  change is mechanical and the existing `tsc --noEmit`
  check is the regression net. `main.tsx` is unchanged
  because the instance is module-scoped in
  `HelloPanel.tsx`; if a future page needs the same
  instance, the call site would move to a per-app DI
  shim.
- (carried over) **Dev-log follow-up:** if the Angular
  example session ends up wanting a different class
  naming convention or a different init-type shape, the
  relevant bullets above ("Naming policy", "Locked-in
  decisions Q1/Q2") are the ones to revisit. The rest of
  the layout is independent.

## Implementation progress

See `dev-log/pagination/pagination-class-per-tag-sdk-impl.md` for
the full change log, file-by-file. The implementation
landed in the same `archipelago-architecture` checkout;
no separate branch was used.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/pagination/pagination-class-per-tag-sdk.md` | 2026-08-22 19:08 | New plan: class-per-tag SDK layout with `*Service` classes, per-tag file split, shared `types.gen.ts`, internal `default.d.ts`. |
