// DeleteSeashellDialog.tsx — confirmation dialog for the
// per-row "Delete" button in
// `<PaginationTableDemo />`'s Actions column. Sits between
// the pagination example's MUI X DataGrid and the existing
// `ShellFormController#deleteSeashellFormById` BFF endpoint.
//
// Why this exists as its own component (vs. an extra mode
// on `<SeashellDialog />`):
//
//   * The delete UX has a different surface than edit/create:
//     no RHF, no metadata fetch, no type-ahead, no field
//     errors, no optimistic-locking round-trip, no version
//     conflict UI. Lifting it into `<SeashellDialog />`
//     would add three more `mode` branches (`'delete'`,
//     `'delete-confirm'`, `'delete-error'`) for code paths
//     that share zero render logic with the edit/create
//     pipeline. A standalone dialog is the smaller delta.
//
//   * The delete confirm body is plain text, not a form:
//     the user has no inputs to edit, so the RHF
//     `FormProvider` / `useForm` plumbing in
//     `<SeashellDialog />` is unnecessary overhead.
//
//   * Per `examples/README.md` §Conventions, examples MUST
//     NOT add new framework conventions. Keeping the
//     confirm dialog consumer-local matches the
//     edit/create dialogs (also consumer-local).
//
// Why MUI `<Dialog>` instead of `window.confirm()`:
//
//   * Theme consistency with the rest of the example
//     (the Actions column, the edit/create dialogs, the
//     pagination controls).
//   * Accessibility: MUI's `<Dialog>` carries
//     `role="dialog"`, `aria-modal="true"`, focus trap,
//     and Escape-to-close. `window.confirm()` is not
//     themable and not consistently focus-trapping across
//     browsers.
//   * Error affordance: a transient `window.confirm()` can
//     surface a delete error only via a second
//     `window.alert()`; the MUI `<Alert>` slot below
//     renders an in-dialog message that keeps the user's
//     context (they know which row they were deleting).
//
// Error mapping (server-driven, framework-is-source-of-truth):
//
//   * HTTP 204 → success; `onDeleted()` then `onClose()`.
//   * HTTP 404 → "This seashell was already deleted by
//     someone else." The Delete button is disabled; Cancel
//     closes the dialog and the parent's `refreshTick`
//     evicts the row from the grid.
//   * Network / 5xx → red `<Alert>` with the error message;
//     dialog stays open so the user can retry.
//
// Why no `optimistic-delete`: the parent (`PaginationTableDemo`)
// already owns the `refreshTick` mechanism that re-fetches
// the current page after a successful save
// (`pagination-edit-row-form-dialog.md`, "refreshTick
// mechanism"). Bumping it after the server confirms the
// delete is the safest pattern: the row only disappears
// from the grid when the server has actually persisted the
// removal. A future session can add optimistic-delete with
// rollback if the latency budget demands it.

import { useEffect, useState } from 'react';
import {
    Alert,
    Button,
    Dialog,
    DialogActions,
    DialogContent,
    DialogContentText,
    DialogTitle,
} from '@mui/material';
import { client } from './api/client';
import { SeaShellFormService } from './api/generated/default';

const seashellFormService = new SeaShellFormService(client);

interface DeleteSeashellDialogProps {
    /** Whether the dialog is open. */
    open: boolean;
    /**
     * The row's `ShellRow.id` (a UUID). Required while
     * `open` is `true`; the parent guarantees this via the
     * `confirmDelete` discriminant union in
     * `<PaginationTableDemo />`.
     */
    shellId: string | undefined;
    /**
     * Human-readable label rendered in the confirm body,
     * e.g. `"Species-042"`. Falls back to `shellId` when
     * absent (e.g. the row hasn't loaded yet).
     */
    shellLabel?: string;
    /** Called when the user dismisses the dialog (Cancel, X, or backdrop click). */
    onClose: () => void;
    /**
     * Called after a successful DELETE. The parent bumps its
     * `refreshTick` so `<PaginatedTable>` re-fetches the
     * current page and the deleted row disappears.
     */
    onDeleted: () => void;
}

/**
 * Lightweight type-guard for the 404 case. The framework's
 * default Spring exception mapping emits a 404 with a
 * `{timestamp, status, error, message, path}` body (no
 * custom discriminator). We narrow on `status: 404`; that
 * field is emitted by `ResponseStatusException` regardless
 * of the framework's form-specific envelopes.
 */
function isNotFound(value: unknown): boolean {
    if (typeof value !== 'object' || value === null) return false;
    const v = value as { status?: unknown; error?: unknown };
    return v.status === 404 || (typeof v.error === 'string' && /not\s*found/i.test(v.error));
}

export function DeleteSeashellDialog(props: DeleteSeashellDialogProps) {
    const { open, shellId, shellLabel, onClose, onDeleted } = props;
    const [submitting, setSubmitting] = useState(false);
    const [errorMessage, setErrorMessage] = useState<string | null>(null);
    const [notFound, setNotFound] = useState(false);

    // Reset transient state every time the dialog re-opens
    // for a different row. Without this, a stale error
    // message from a previous open would render against the
    // new row. We key on `shellId` so a re-open on the same
    // row (e.g. parent toggles `open: false → true` without
    // changing the id) also clears the error.
    useEffect(() => {
        if (open) {
            setErrorMessage(null);
            setNotFound(false);
        }
    }, [open, shellId]);

    const handleDelete = async () => {
        if (!shellId) return;
        setSubmitting(true);
        setErrorMessage(null);
        setNotFound(false);
        try {
            await seashellFormService.deleteSeashellFormById({ path: { id: shellId } });
            onDeleted();
            onClose();
        } catch (e) {
            if (isNotFound(e)) {
                setNotFound(true);
            } else {
                setErrorMessage(
                    e instanceof Error ? e.message : 'Delete failed. Please try again.'
                );
            }
        } finally {
            setSubmitting(false);
        }
    };

    const label = shellLabel || shellId || 'this seashell';

    return (
        <Dialog
            open={open}
            onClose={submitting ? undefined : onClose}
            aria-labelledby="delete-seashell-dialog-title"
            aria-describedby="delete-seashell-dialog-description"
        >
            <DialogTitle id="delete-seashell-dialog-title">
                Delete seashell?
            </DialogTitle>
            <DialogContent>
                <DialogContentText id="delete-seashell-dialog-description">
                    Delete <strong>{label}</strong>? This permanently removes the row
                    from the database. This action cannot be undone.
                </DialogContentText>
                {notFound && (
                    <Alert severity="warning" role="alert" sx={{ mt: 2 }}>
                        This seashell was already deleted by someone else.
                        Close this dialog to refresh the list.
                    </Alert>
                )}
                {errorMessage && (
                    <Alert severity="error" role="alert" sx={{ mt: 2 }}>
                        {errorMessage}
                    </Alert>
                )}
            </DialogContent>
            <DialogActions>
                <Button onClick={onClose} disabled={submitting}>
                    Cancel
                </Button>
                <Button
                    onClick={handleDelete}
                    color="error"
                    variant="contained"
                    disabled={submitting || notFound || !shellId}
                    aria-label={`Delete ${label}`}
                >
                    {submitting ? 'Deleting…' : 'Delete'}
                </Button>
            </DialogActions>
        </Dialog>
    );
}

