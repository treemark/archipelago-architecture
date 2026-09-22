// EditSeashellDialog.tsx — the modal dialog that edits a
// single seashell row, sitting between the pagination
// example's MUI X DataGrid and the existing
// `ShellFormController` BFF.
//
// Opens on a row's "Edit" button (driven by
// `<PaginationTableDemo />`'s new "Actions" column). Loads
// the full `ShellForm` via
// `SeaShellFormService.getSeashellFormById`, renders the
// fields via `core/react/form`'s `<FormField>` dispatcher +
// default registry, and submits via
// `putSeashellFormById`. After a successful save the dialog
// closes and the parent bumps a `refreshTick` counter so
// `<PaginatedTable>` re-fetches the current page (see
// `PaginationTableDemo.tsx` for the refresh mechanism).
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
//     `GET /api/seashell/form/{id}`. The user merges their
//     unsaved changes manually (see "Optimistic locking UX
//     polish" in the dev-log's "Recommended next steps").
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
// `examples/pagination/spring-service/build/openapi/openapi.json`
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

interface EditSeashellDialogProps {
    /** Whether the dialog is open. `false` while the row isn't being edited. */
    open: boolean;
    /** The row's `ShellRow.id`. `null` when `open === false`. */
    shellId: string | null;
    /** Called when the user dismisses the dialog (Cancel, X, or backdrop click). */
    onClose: () => void;
    /** Called after a successful PUT. The parent bumps its `refreshTick`. */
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
export function EditSeashellDialog(props: EditSeashellDialogProps): JSX.Element {
    const { open, shellId, onClose, onSaved } = props;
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
    // changes.
    useEffect(() => {
        if (!open || !shellId) {
            // Reset on close. Important: also clear RHF
            // state so a stale form doesn't flash on next
            // open.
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

        const loadPromise = Promise.all([
            seashellFormService.getSeashellFormById({
                path: { id: shellId },
                options: { signal },
            }),
            seashellFormService.getSeashellFormMeta({
                options: { signal },
            }),
        ]);

        loadPromise
            .then(([form, meta]) => {
                if (signal.aborted) return;
                setState({
                    phase: 'ready',
                    form,
                    definition: asFormDefinition(meta),
                    topError: null,
                    conflict: null,
                });
                // Pre-fill RHF with the loaded form values.
                // The order matches `EDITABLE_FIELDS`; the
                // `id` and `version` keys are not user-edited
                // so they don't need to live in RHF state.
                reset({
                    species: form.species,
                    color: form.color,
                    size: form.size,
                    beach: form.beach as unknown,
                    discoveredOn: form.discoveredOn as unknown,
                });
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
        // We intentionally exclude `methods` (stable ref
        // across renders for a given mount) and `reset`
        // (RHF provides a stable identity).
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [open, shellId]);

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
        if (!state.form) return;
        setState((prev) => ({ ...prev, phase: 'submitting' }));
        methods.clearErrors();

        const values = methods.getValues();
        const requestBody: ShellForm = {
            id: state.form.id,
            version: state.form.version,
            species: String(values.species ?? ''),
            color: String(values.color ?? ''),
            size: values.size as 'SMALL' | 'MEDIUM' | 'LARGE',
            beach: values.beach as BeachOption,
            discoveredOn: String(values.discoveredOn ?? ''),
        };

        try {
            const updated = await seashellFormService.putSeashellFormById({
                path: { id: state.form.id! },
                request: requestBody,
            });
            setState((prev) => ({ ...prev, phase: 'ready', form: updated }));
            onSaved();
        } catch (err: unknown) {
            const error = err as {
                error?: { value?: unknown };
                message?: string;
            };
            const value = error?.error?.value;

            if (isFormErrorResponse(value)) {
                setState((prev) => ({ ...prev, phase: 'ready' }));
                for (const fe of value.fieldErrors) {
                    setError(fe.field, { type: 'server', message: fe.message });
                }
                return;
            }
            if (isFormConflictErrorResponse(value)) {
                setState((prev) => ({
                    ...prev,
                    phase: 'ready',
                    conflict: value,
                }));
                return;
            }
            setState((prev) => ({
                ...prev,
                phase: 'ready',
                topError:
                    error?.message ?? 'An unexpected error occurred.',
            }));
        }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [state.phase, methods, onSaved]);


    /**
     * "Reload" handler for the 409 conflict alert. Re-fetches
     * `GET /api/seashell/form/{id}` and replaces the form
     * values. The user's unsaved changes are dropped — see
     * `dev-log/pagination/pagination-edit-row-form-dialog.md`
     * §"Recommended next steps" / "Optimistic locking UX
     * polish" for the merge UX follow-up.
     */
    const reloadAfterConflict = useCallback(() => {
        if (!shellId) return;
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
    }, [shellId, methods, reset]);

    const handleClose = useCallback(() => {
        onClose();
    }, [onClose]);

    const submitting = state.phase === 'submitting';
    const isReady =
        state.phase === 'ready' || state.phase === 'submitting';
    const titleId = 'edit-seashell-dialog-title';


    return (
        <Dialog
            open={open}
            onClose={handleClose}
            fullWidth
            maxWidth="sm"
            aria-labelledby={titleId}
        >
            <DialogTitle id={titleId}>Edit seashell</DialogTitle>
            <DialogContent dividers>
                {state.phase === 'loading' && (
                    <div className="edit-seashell-dialog__loading">
                        <CircularProgress size={24} />
                        <span>Loading…</span>
                    </div>
                )}
                {state.phase === 'error' && (
                    <Alert severity="error" role="alert">
                        {state.topError ?? 'Failed to load shell.'}
                    </Alert>
                )}
                {state.conflict && (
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
                {state.topError && state.phase === 'ready' && !state.conflict && (
                    <Alert severity="error" role="alert">
                        {state.topError}
                    </Alert>
                )}
                {isReady && state.form && state.definition && (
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


