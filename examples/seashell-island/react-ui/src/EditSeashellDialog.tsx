// SeashellDialog.tsx (formerly EditSeashellDialog.tsx) —
// the modal dialog that edits or creates a single seashell
// row, sitting between the pagination example's MUI X
// DataGrid and the existing `ShellFormController` BFF.
//
// The dialog has two modes (driven by the `mode` prop):
//
//   * `mode: 'edit'` — opens on a row's "Edit" button in
//     `<PaginationTableDemo />`'s "Actions" column. Loads the
//     full `ShellForm` via
//     `SeaShellFormService.getSeashellFormById`, renders the
//     fields via `core/react/form`'s `<FormField>`
//     dispatcher + default registry, and submits via
//     `putSeashellFormById` (round-tripping `version` for
//     optimistic locking). On a 409 conflict, renders an MUI
//     `<Alert severity="warning">` with a "Reload" button.
//   * `mode: 'create'` — opens on the toolbar's
//     "Create seashell" button. Skips the load, seeds RHF
//     with create-mode defaults (empty strings, `null` for
//     `size` / `beach`, today as `YYYY-MM-DD` for
//     `discoveredOn`), and submits via `postSeashellForm`
//     with `id: null` + `version: null`. The conflict `<Alert>`
//     is suppressed (no version to round-trip means no 409);
//     per-field validation errors render identically.
//
// After a successful save in either mode, the dialog closes
// and the parent bumps a `refreshTick` counter so
// `<PaginatedTable>` re-fetches the current page (see
// `PaginationTableDemo.tsx` for the refresh mechanism).
// One shared dialog is preferred over two sibling wrappers —
// the render pipeline (RHF `FormProvider` / `useForm`,
// metadata fetch, `<FormField>` dispatcher, default registry,
// `fetchTypeAheadFor` resolver, error-mapping type guards) is
// identical in both modes; only load vs. not-load, PUT vs.
// POST, and show-vs.-hide the conflict UI differ.
//
// Why an inline RHF `FormProvider`/`useForm` here, instead
// of a `<Form>` wrapper from `core/react/form`?
// `core/react/form`'s README explicitly defers that wrapper
// ("Why no `<Form>` wrapper (yet)") because it's a
// substantial component with its own design surface (state
// ownership, live- vs. submit-validate dispatch, conflict
// dialog). The dialog is the right place to prove the load
// shape and the error-mapping that the future wrapper
// would consolidate; this session builds the minimum
// boilerplate that works.
//
// Error mapping (server-driven, framework-is-source-of-truth):
//
//   * HTTP 400 `FormErrorResponse` → iterate `fieldErrors`
//     and call `setError(name, { message })` from RHF.
//     `<FormField>` reads `formState.errors[name]?.message`
//     and passes it to the renderer as `error`
//     (`core/react/form/src/FormField.tsx` line 99). No
//     client-side constraint logic runs here.
//   * HTTP 409 `FormConflictErrorResponse` → render an MUI
//     `<Alert severity="warning">` with the envelope's
//     `message` and a "Reload" button that re-fetches
//     `GET /api/seashell/form/{id}`. Edit-mode only; suppressed
//     in create mode (no version, no 409 possible). The user
//     merges their unsaved changes manually (see "Optimistic
//     locking UX polish" in `pagination-edit-row-form-dialog.md`'s
//     "Recommended next steps").
//   * Other errors (network, 500) → a single red alert; the
//     form fields stay populated so the user can retry.
//
// The beach field is rendered as an MUI `<Autocomplete>`
// via `TypeAheadField` because the metadata declares it as
// `(reference, endpoint, single)`. The dialog passes a
// `fetchTypeAheadFor` resolver that funnels all type-ahead
// requests to the existing
// `getSeashellFormBeachTypeAhead` endpoint via the
// generated SDK; no consumer-side fetch logic needed.

import { useCallback, useEffect, useState } from 'react';
import { Alert, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, Stack } from '@mui/material';
import { FormProvider, useForm } from 'react-hook-form';
import {
    FormField,
    createDefaultRegistry,
    type FetchTypeAheadFor,
    type FormDefinition,
    type FormErrorResponse,
    type FormConflictErrorResponse,
} from 'archipelago-architecture-core-react-form';
import { client } from './api/client';
import { SeaShellFormService } from './api/generated/default';
import type {
    ShellForm,
    BeachOption,
} from './api/generated/default/types.gen';

// The generated SDK's `FormDefinitionShellForm.fields` is
// `Record<string, never>` — a known generator gap: the
// OpenAPI spec correctly declares
// `additionalProperties: { $ref: FormFieldDefinition }`
// (see the regenerated
// `examples/seashell-island/spring-service/build/openapi/openapi.json`
// `FormDefinitionShellForm`), but the Velocity template
// emits an empty record instead of
// `Record<string, FormFieldDefinition>`. Flagged as a
// Session 34+ candidate in
// `dev-log/openapi-static-gen/openapi-static-gen-session-33-inner-class-closure.md`
// line 60. The wire shape is the real
// `Record<string, FormFieldDefinition>` that
// `core/react/form`'s `FormDefinition<F>` types — we cast
// through `unknown` rather than re-define the wire shape
// here. When the generator gap closes, this cast becomes
// a no-op.
//
// Note: the `ValueSource` discriminator narrowing
// (`{kind: "free"} | {kind: "list", values: ...} |
// {kind: "endpoint", ...}`) has the same root cause and is
// also still emitted as `{ kind: string }`. The runtime
// side is unaffected (the framework reads `kind` as a
// `string` and dispatches off the literal value); only the
// compile-time narrowing is missing.
type MetaResponse = Awaited<ReturnType<SeaShellFormService['getSeashellFormMeta']>>;
function asFormDefinition(meta: MetaResponse): FormDefinition {
    return meta as unknown as FormDefinition;
}

const seashellFormService = new SeaShellFormService(client);

interface SeashellDialogProps {
    /** Whether the dialog is open. `false` while neither mode is active. */
    open: boolean;
    /**
     * What the dialog is doing.
     *   * `'edit'` — fetch `GET /api/seashell/form/{id}` and submit via
     *     `putSeashellFormById`. `shellId` is required.
     *   * `'create'` — skip the load, seed RHF with create defaults,
     *     submit via `postSeashellForm` with `id: null, version: null`.
     *     `shellId` is ignored.
     */
    mode: 'edit' | 'create';
    /**
     * Required when `mode === 'edit'`; ignored otherwise.
     * The row's `ShellRow.id` (a UUID).
     */
    shellId?: string | null;
    /** Called when the user dismisses the dialog (Cancel, X, or backdrop click). */
    onClose: () => void;
    /** Called after a successful PUT/POST. The parent bumps its `refreshTick`. */
    onSaved: () => void;
}

// One registry per dialog mount. `createDefaultRegistry()` is
// cheap (a `Map` of 13 entries); constructing inside the
// component keeps the registry lifecycle tied to the dialog's
// open/close cycle.
const registry = createDefaultRegistry();

// Fields whose UI is rendered in declaration order. We skip
// `id` and `version` because they're server-assigned and
// read-only; the BFF round-trips them through the form DTO
// without the user editing them. The order here matches
// `ShellFormMetadata.java`'s `LinkedHashMap` insertion order
// for a stable visual layout.
const EDITABLE_FIELDS = [
    'species',
    'color',
    'size',
    'beach',
    'discoveredOn',
] as const;

/**
 * Format a `Date` as `YYYY-MM-DD` (the wire shape the
 * framework's `dataType: 'date'` renderer emits — see
 * `core/react/form/src/renderers/TextField.tsx` line 34:
 * "the `type="date"` input emits an ISO-8601 `YYYY-MM-DD`
 * string, which is what `LocalDate.parse` expects on the
 * server"). Used to pre-fill `discoveredOn` in create mode
 * with today's date so the `<input type="date">` renders a
 * valid value (which `@PastOrPresent` accepts).
 */
function formatDateForInput(d: Date): string {
    const yyyy = d.getFullYear().toString().padStart(4, '0');
    const mm = (d.getMonth() + 1).toString().padStart(2, '0');
    const dd = d.getDate().toString().padStart(2, '0');
    return `${yyyy}-${mm}-${dd}`;
}

// Create-mode default RHF values. Seeded on `mode === 'create'` open
// instead of an `EDITABLE_FIELDS.map(...)` plod through. The BFF's
// Jakarta `@NotBlank` / `@NotNull` runs against these on submit and
// surfaces per-field errors via `FormErrorResponse`; the client never
// enforces presence. Empty strings + `null`s keep each renderer's
// "no value yet" affordance (the framework's `TextField` /
// `SelectField` / `TypeAheadField` all accept `null` initial values;
// see `core/react/form/src/renderers/TextField.tsx` line 95
// `value == null ? '' : String(value)`).
const CREATE_DEFAULTS: Record<string, unknown> = {
    species: '',
    color: '',
    size: null,
    beach: null,
    discoveredOn: formatDateForInput(new Date()),
};

// RHF form values. We type this as `Record<string, unknown>`
// because the per-field renderer dictates the value shape
// (string for text, BeachOption for the type-ahead, etc.).
// The PUT body is built from a `ShellForm` (the SDK's
// generated wire type), which provides the type-safety on
// the way out.
type FormValues = Record<string, unknown>;

interface DialogState {
    /** 'idle' — initial, before any fetch fires. */
    /** 'loading' — `GET /api/seashell/form/{id}` in flight. */
    /** 'ready' — form loaded, the user can edit. */
    /** 'submitting' — `PUT /api/seashell/form/{id}` in flight. */
    /** 'error' — load or non-validation submit failure. */
    phase: 'idle' | 'loading' | 'ready' | 'submitting' | 'error';
    /** The loaded `ShellForm`, populated only when `phase === 'ready' | 'submitting'`. */
    form: ShellForm | null;
    /** The `FormDefinition` metadata, fetched once on first open. */
    definition: FormDefinition | null;
    /** Top-level error message (network failure, 5xx). Distinct from per-field errors. */
    topError: string | null;
    /** The optimistic-locking 409 envelope, if any. Triggers the reload-prompt `<Alert>`. */
    conflict: FormConflictErrorResponse | null;
}

/**
 * Type-ahead resolver: only the `beach` field uses an
 * endpoint. All other fields get a no-op fetcher that
 * resolves to `[]`; the dispatcher only invokes the resolver
 * for fields with `valueSource.kind === 'endpoint'`, so
 * no-op-ing the rest is safe (it never gets called).
 */
const fetchTypeAheadFor: FetchTypeAheadFor = (name) => async (endpoint, query) => {
    if (name !== 'beach') return [];
    // We call the SDK with the canonical endpoint string
    // — the metadata's `endpoint` field carries
    // `/api/seashell/form/type-ahead` but the SDK already
    // knows that. For now we hardcode the route via the
    // SDK's typed method; a future session can plumb the
    // metadata-driven `endpoint` through when type-ahead
    // resolvers grow per-field SDK wiring.
    void endpoint;
    const response = await seashellFormService.getSeashellFormBeachTypeAhead({
        options: { query, pageSize: 10 },
    });
    // The SDK returns `{ items?: BeachOption[] }`. The
    // renderer's `TypeAheadOption` is `{[key: string]:
    // unknown}`; BeachOption is compatible (it has `id` and
    // `name`, which match `valueField` and `labelField` in
    // the metadata).
    return (response.items ?? []) as Array<{ id?: string; name?: string }>;
};


/**
 * The dialog component. Mounted by `PaginationTableDemo` and
 * rendered below the grid; receives `open` + `shellId` from
 * the parent's "Edit" button click handler.
 *
 * Lifecycle:
 *   1. `open` flips false → true (with a new `shellId`):
 *      reset state, fetch `ShellForm` + `FormDefinition`.
 *   2. `phase === 'loading'`: render a spinner.
 *   3. `phase === 'ready'`: render the form fields + Save/Cancel.
 *   4. User clicks Save → submit → success → close + `onSaved()`.
 *   5. User clicks Cancel / X / backdrop → close (`onClose()`).
 *
 * The RHF instance is created via `useForm({ defaultValues:
 * form })` so the values reset on each new shell. The
 * `FormProvider` makes the `useFormContext()` chain work for
 * `<FormField>` + its renderer primitives.
 */
export function SeashellDialog(props: SeashellDialogProps): JSX.Element {
    const { open, mode, shellId, onClose, onSaved } = props;
    // Local-mode discriminator. Computed once per render
    // because `mode` is a stable prop on a given open
    // event — the parent flips `kind` to close the dialog
    // (see `PaginationTableDemo.tsx`'s tri-state
    // `dialogState`).
    const isEdit = mode === 'edit';
    const [state, setState] = useState<DialogState>({
        phase: 'idle',
        form: null,
        definition: null,
        topError: null,
        conflict: null,
    });

    const methods = useForm<FormValues>({
        // defaultValues are reset by the load effect; the
        // initial empty object is just to satisfy `useForm`'s
        // contract.
        defaultValues: {},
        // We don't want RHF running its own validation —
        // the framework BFF is the single source of truth
        // for per-field errors. The dialog only renders
        // server errors.
        mode: 'onSubmit',
        shouldFocusError: false,
    });

    const { setError, reset } = methods;

    // Load form + metadata when the dialog opens. Aborts in
    // flight on close (`open === false`) or when `shellId`
    // changes. In create mode, no GET fires — we just seed
    // RHF with `CREATE_DEFAULTS` and fetch the metadata
    // (which the renderer registry needs regardless).
    useEffect(() => {
        if (!open) {
            // Reset on close. Important: also clear RHF
            // state so a stale form doesn't flash on next
            // open. Both modes reset identically.
            setState({
                phase: 'idle',
                form: null,
                definition: null,
                topError: null,
                conflict: null,
            });
            reset({});
            return;
        }
        const controller = new AbortController();
        const signal = controller.signal;
        setState((prev) => ({
            ...prev,
            phase: 'loading',
            topError: null,
            conflict: null,
        }));
        // Reset RHF errors from any previous attempt.
        methods.clearErrors();

        // Mode-specific payload. In create mode we skip the
        // GET; in edit mode we always require a `shellId`.
        const loadPromise = isEdit
            ? Promise.all([
                shellId
                    ? seashellFormService.getSeashellFormById({
                        path: { id: shellId },
                        options: { signal },
                    })
                    : Promise.reject(
                        new Error('Missing shellId in edit mode.'),
                    ),
                seashellFormService.getSeashellFormMeta({
                    options: { signal },
                }),
            ])
            : Promise.all([
                // No GET in create mode; we synthesise a
                // `null`-id `ShellForm` only at submit time.
                Promise.resolve(null),
                seashellFormService.getSeashellFormMeta({
                    options: { signal },
                }),
            ]);

        loadPromise
            .then(([form, meta]) => {
                if (signal.aborted) return;
                setState({
                    // Create-mode opens straight to 'ready'
                    // (no round-trip is required); edit-mode
                    // waits for the GET and 'ready' on success.
                    phase: 'ready',
                    form,
                    definition: asFormDefinition(meta),
                    topError: null,
                    conflict: null,
                });
                if (form) {
                    // Edit-mode path: pre-fill RHF with the
                    // loaded form values. The order matches
                    // `EDITABLE_FIELDS`; `id` and `version`
                    // are not user-edited so they don't need
                    // to live in RHF state.
                    reset({
                        species: form.species,
                        color: form.color,
                        size: form.size,
                        beach: form.beach as unknown,
                        discoveredOn: form.discoveredOn as unknown,
                    });
                } else {
                    // Create-mode path: reset RHF with the
                    // create defaults. RHF `reset` replaces
                    // the entire values object, so missing
                    // keys take the field's initial value
                    // (which is also `undefined`/`''`
                    // depending on the field type — the
                    // explicit `CREATE_DEFAULTS` here is the
                    // single source of truth).
                    reset(CREATE_DEFAULTS);
                }
            })
            .catch((err: unknown) => {
                if (signal.aborted) return;
                setState({
                    phase: 'error',
                    form: null,
                    definition: null,
                    topError:
                        err instanceof Error
                            ? err.message
                            : String(err),
                    conflict: null,
                });
            });

        return () => controller.abort();
        // `isEdit` is intentionally in the dep list so a
        // parent that flips modes without unmounting (e.g.
        // close in edit mode → re-open in create mode) gets
        // the right effect run. We intentionally exclude
        // `methods` (stable ref across renders for a given
        // mount) and `reset` (RHF provides a stable
        // identity).
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [open, shellId, isEdit]);

    /**
     * Submit handler. Called when the user clicks "Save".
     * Reads the current RHF values, builds a `ShellForm`
     * (the SDK's generated wire type — `species`, `color`,
     * `size`, `beach`, `discoveredOn` + `id` + `version`
     * for the optimistic-locking round-trip), and calls
     * `putSeashellFormById`.
     *
     * Response handling:
     *   * 200 → `onSaved()` (parent bumps refreshTick).
     *   * 400 `FormErrorResponse` → iterate `fieldErrors`
     *     and call `setError(name, { message })` so
     *     `<FormField>` renders the message under the
     *     right input. No client-side constraint logic.
     *   * 409 `FormConflictErrorResponse` → store the
     *     envelope in `state.conflict`; the JSX renders a
     *     "Reload" prompt.
     *   * Other (network, 5xx) → store in `state.topError`;
     *     the JSX renders a red alert. The form fields stay
     *     populated so the user can retry.
     *
     * The openapi-fetch client throws `response.error` on
     * non-2xx responses. We catch and discriminate by error
     * shape.
     */
    const onSubmit = useCallback(async () => {
        // Edit-mode gate: we need the loaded form so we
        // can copy `id` + `version` into the request body
        // (the BFF checks the path id against the body id
        // and the version against the row's current
        // version — both are required for PUT). In create
        // mode there's no loaded form by design; the
        // request body synthesises both as `null`.
        if (isEdit && !state.form) return;
        setState((prev) => ({ ...prev, phase: 'submitting' }));
        methods.clearErrors();

        const values = methods.getValues();
        // Build the request body. `id` and `version` are
        // server-assigned on create (`ShellForm.java`
        // Javadoc lines 24-31 documents both as unset on
        // the create path) and round-tripped on update.
        // The generated SDK types them as `id?: string`
        // (`undefined` is the "absent" representation on
        // the wire; `null` would be a type error), so in
        // create mode we omit them and in edit mode we
        // copy the loaded values straight through.
        const baseBody = {
            species: String(values.species ?? ''),
            color: String(values.color ?? ''),
            size: values.size as 'SMALL' | 'MEDIUM' | 'LARGE',
            beach: values.beach as BeachOption,
            discoveredOn: String(values.discoveredOn ?? ''),
        };
        const requestBody: ShellForm = isEdit
            ? { ...baseBody, id: state.form!.id, version: state.form!.version }
            : baseBody;

        try {
            const updated = isEdit
                ? await seashellFormService.putSeashellFormById({
                    // Edit-mode path-param. The non-null
                    // assertion is safe: the `isEdit &&
                    // !state.form` guard above would have
                    // returned early.
                    path: { id: state.form!.id! },
                    request: requestBody,
                })
                : await seashellFormService.postSeashellForm({
                    request: requestBody,
                });
            setState((prev) => ({
                ...prev,
                phase: 'ready',
                form: updated,
                // Success clears any stale conflict (edit
                // mode only, but harmless in create).
                conflict: null,
            }));
            onSaved();
        } catch (err: unknown) {
            // `openapi-fetch` returns `{ error: <parsed body>, response }`
            // on non-2xx (see `openapi-fetch/dist/index.js` lines
            // 244-250: `error = JSON.parse(error)`), and the
            // generated SDK does `throw response.error;`. So the
            // caught `err` IS the parsed envelope itself — not a
            // wrapper around it. The type guards
            // (`isFormErrorResponse`, `isFormConflictErrorResponse`)
            // narrow on the envelope's `error` discriminator, so
            // we pass `err` directly. (A previous version of this
            // block read `err.error.value`, which is the string
            // `"form_validation"` indexed as `undefined` — the
            // per-field mapping silently no-op'd and only the
            // envelope's `message` reached the top alert.)
            if (isFormErrorResponse(err)) {
                setState((prev) => ({ ...prev, phase: 'ready' }));
                for (const fe of err.fieldErrors) {
                    setError(fe.field, { type: 'server', message: fe.message });
                }
                return;
            }
            // 409 conflict — edit-mode only. The create
            // path POSTs without a `version` so the BFF
            // can't fire the conflict envelope (no row to
            // conflict with; the BFF's update path is the
            // only one that compares versions — see
            // `ShellFormService.java` lines 102-108). If a
            // future server-side change adds a 409 for, e.g.,
            // a duplicate-natural-key check, the type-guard
            // is ready to widen by dropping the `isEdit &&`.
            if (isEdit && isFormConflictErrorResponse(err)) {
                setState((prev) => ({
                    ...prev,
                    phase: 'ready',
                    conflict: err,
                }));
                return;
            }
            // Unknown error shape (network failure, 5xx, or a
            // parse error on the response body — `openapi-fetch`
            // hands the body back as a string when the JSON parse
            // fails). The envelope-shaped branches above already
            // returned; we land here for everything else.
            const fallbackMessage =
                err && typeof err === 'object' && 'message' in err
                    && typeof (err as { message?: unknown }).message === 'string'
                    ? (err as { message: string }).message
                    : 'An unexpected error occurred.';
            setState((prev) => ({
                ...prev,
                phase: 'ready',
                topError: fallbackMessage,
            }));
        }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [state.phase, methods, onSaved, isEdit]);


    /**
     * "Reload" handler for the 409 conflict alert. Re-fetches
     * `GET /api/seashell/form/{id}` and replaces the form
     * values. The user's unsaved changes are dropped — see
     * `dev-log/pagination/pagination-edit-row-form-dialog.md`
     * §"Recommended next steps" / "Optimistic locking UX
     * polish" for the merge UX follow-up.
     */
    const reloadAfterConflict = useCallback(() => {
        // Edit-mode only — see the create-mode
        // suppression comment on the conflict `<Alert>`
        // JSX below. Belt-and-braces guard: the Reload
        // button isn't rendered in create mode, so a
        // click shouldn't reach here, but if a future
        // refactor exposes it we want a safe early-return.
        if (!isEdit || !shellId) return;
        setState((prev) => ({
            ...prev,
            phase: 'loading',
            conflict: null,
            topError: null,
        }));
        methods.clearErrors();
        seashellFormService.getSeashellFormById({ path: { id: shellId } })
            .then((form) => {
                setState((prev) => ({
                    ...prev,
                    phase: 'ready',
                    form,
                    conflict: null,
                    topError: null,
                }));
                reset({
                    species: form.species,
                    color: form.color,
                    size: form.size,
                    beach: form.beach as unknown,
                    discoveredOn: form.discoveredOn as unknown,
                });
            })
            .catch((err: unknown) => {
                setState((prev) => ({
                    ...prev,
                    phase: 'error',
                    topError:
                        err instanceof Error ? err.message : String(err),
                }));
            });
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [isEdit, shellId, methods, reset]);

    const handleClose = useCallback(() => {
        onClose();
    }, [onClose]);

    const submitting = state.phase === 'submitting';
    const isReady =
        state.phase === 'ready' || state.phase === 'submitting';
    // Distinct title for the two modes so screen-reader
    // users get a useful announcement when the dialog
    // opens. Visual users see the same difference.
    const titleId = 'seashell-dialog-title';
    const title = isEdit ? 'Edit seashell' : 'Create seashell';


    return (
        <Dialog
            open={open}
            onClose={handleClose}
            fullWidth
            maxWidth="sm"
            aria-labelledby={titleId}
        >
            <DialogTitle id={titleId}>{title}</DialogTitle>
            <DialogContent dividers>
                {state.phase === 'loading' && (
                    <div className="seashell-dialog__loading">
                        <CircularProgress size={24} />
                        <span>Loading…</span>
                    </div>
                )}
                {state.phase === 'error' && (
                    <Alert severity="error" role="alert">
                        {state.topError ?? 'Failed to load shell.'}
                    </Alert>
                )}
                {isEdit && state.conflict && (
                    // 409 conflict UI — edit-mode only.
                    // See `pagination-edit-row-form-dialog.md`
                    // §"Error mapping" for the full
                    // round-trip story; the create path
                    // omits this because no row exists
                    // yet (no `version` to round-trip).
                    <Alert
                        severity="warning"
                        action={
                            <Button
                                color="inherit"
                                size="small"
                                onClick={reloadAfterConflict}
                            >
                                Reload
                            </Button>
                        }
                    >
                        {state.conflict.message}
                    </Alert>
                )}
                {state.topError && state.phase === 'ready' && (!isEdit || !state.conflict) && (
                    <Alert severity="error" role="alert">
                        {state.topError}
                    </Alert>
                )}
                {isReady && state.definition && (isEdit ? state.form : true) && (
                    <FormProvider {...methods}>
                        <Stack spacing={2}>
                            {EDITABLE_FIELDS.map((fieldName) => {
                                const def = state.definition!.fields[fieldName];
                                if (!def) {
                                    // Defensive: the
                                    // metadata doesn't carry
                                    // an entry for this
                                    // field. Skip rather
                                    // than crash.
                                    return null;
                                }
                                return (
                                    <FormField
                                        key={fieldName}
                                        name={fieldName}
                                        definition={def}
                                        registry={registry}
                                        fetchTypeAheadFor={fetchTypeAheadFor}
                                    />
                                );
                            })}
                        </Stack>
                    </FormProvider>
                )}
            </DialogContent>
            <DialogActions>
                <Button onClick={handleClose} disabled={submitting}>
                    Cancel
                </Button>
                <Button
                    onClick={onSubmit}
                    variant="contained"
                    disabled={!isReady || submitting}
                >
                    {submitting ? 'Saving…' : 'Save'}
                </Button>
            </DialogActions>
        </Dialog>
    );
}

/**
 * Type-guard for `FormErrorResponse` (HTTP 400 envelope).
 * The framework's `error: 'form_validation'` discriminator
 * is the wire-stable contract; we narrow on it.
 */
function isFormErrorResponse(value: unknown): value is FormErrorResponse {
    if (typeof value !== 'object' || value === null) return false;
    const v = value as { error?: unknown; fieldErrors?: unknown };
    return v.error === 'form_validation' && Array.isArray(v.fieldErrors);
}

/**
 * Type-guard for `FormConflictErrorResponse` (HTTP 409
 * envelope). Same discriminator pattern.
 */
function isFormConflictErrorResponse(
    value: unknown
): value is FormConflictErrorResponse {
    if (typeof value !== 'object' || value === null) return false;
    const v = value as { error?: unknown };
    return v.error === 'form_conflict';
}


