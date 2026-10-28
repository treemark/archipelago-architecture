// ErrorSurface.tsx — the atoll-shape chrome error
// surface. A small functional component with a
// retry button. Used by `IslandMount.tsx` (its
// `fallback` default) and by
// `IslandRegistryBoundary.tsx` (when the manifest
// load fails).
//
// Renamed from `RemoteError.tsx` (a federation-era
// name retained post-K.1) per the data-driven
// shell extraction plan (Pass B). The `ErrorSurface`
// name reflects the role: a generic chrome error
// surface, not "remote" anything.
//
// Lifted to `core/react/atoll/src/` from
// `examples/pacific-atoll/atoll-react-ui/src/shell/
//  RemoteError.tsx`.

interface ErrorSurfaceProps {
    message: string;
    onRetry?: () => void;
}

export function ErrorSurface({ message, onRetry }: ErrorSurfaceProps) {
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