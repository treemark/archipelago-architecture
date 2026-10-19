// RemoteError.tsx — the atoll's chrome error surface. A
// small functional component with a retry button. Shared
// by `IslandMount.tsx` (its `fallback` default) and by
// `IslandRegistryBoundary.tsx` (when the manifest load
// fails). The name is retained from the federation-era
// shape (Session J line 165: this component is reused
// across the K.1 iframe-mount + future cross-island
// nav plumbing). The chrome stays visible because
// `RemoteError` is rendered *inside* `<ShellFrame />`'s
// `<main>` content area, not as a route replacement —
// the user can navigate to a working route via the
// top-bar nav.

interface RemoteErrorProps {
    message: string;
    onRetry?: () => void;
}

export function RemoteError({ message, onRetry }: RemoteErrorProps) {
    return (
        <div className="atoll-remote-error" role="alert">
            <h2>Couldn't load this island</h2>
            <p>{message}</p>
            {onRetry && (
                <button type="button" onClick={onRetry}>
                    Retry
                </button>
            )}
        </div>
    );
}