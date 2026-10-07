// RemoteError.tsx — the federation-load error surface. A
// small functional component with a retry button. Used
// by `RemoteMount.tsx` (when `loadRemote` fails) and by
// `ErrorBoundary.tsx` (when a child component throws
// after mount). The chrome stays visible because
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