// ErrorBoundary.tsx — a tiny inline React error boundary
// class component. Used by `IslandMount.tsx` to catch
// iframe-load errors and render an injected fallback
// component. The host-shell MVP plan (`atoll-host-shell-
// mvp-plan.md` line 293) calls out "no need for
// `react-error-boundary` yet; one dependency at a time";
// the same minimal approach is used here.
//
// `componentDidCatch` is required by the React error-
// boundary API; the `state.hasError` flag is the
// canonical signal to render the fallback.
//
// Session K.1 (2026-10-19) re-aligns the boundary's
// fallback contract with Session J line 51 (the lib's
// `IslandMountProps.fallback`):
// `ComponentType<{ error: Error; retry: () => void }>`.
// The pre-K.1 contract passed `{ message, onRetry }`
// (coupled to `<RemoteError>`); the post-K.1 contract
// passes the caught `Error` directly + a retry callback
// so any fallback component can compose its own
// presentation. The legacy `<RemoteError>` shape is
// preserved by `IslandMount.tsx`'s default-fallback
// adapter (`DEFAULT_FALLBACK`).

import { Component, type ErrorInfo, type ReactNode, type ComponentType } from 'react';

interface ErrorBoundaryProps {
    /** Fallback component to render when an error is caught. */
    fallback: ComponentType<{ error: Error; retry: () => void }>;
    /** Children to render in the happy path. */
    children: ReactNode;
}

interface ErrorBoundaryState {
    hasError: boolean;
    error: Error;
}

const INITIAL_STATE: ErrorBoundaryState = {
    hasError: false,
    error: new Error('ErrorBoundary: uninitialized'),
};

export class ErrorBoundary extends Component<
    ErrorBoundaryProps,
    ErrorBoundaryState
> {
    state: ErrorBoundaryState = INITIAL_STATE;

    static getDerivedStateFromError(error: Error): ErrorBoundaryState {
        return { hasError: true, error };
    }

    componentDidCatch(error: Error, info: ErrorInfo): void {
        // Log to the console for now; a future session
        // (Session D / test-coverage pass or a logging
        // library addition) wires this to a real error
        // reporting surface.
        // eslint-disable-next-line no-console
        console.error('ErrorBoundary caught', error, info);
    }

    private handleRetry = (): void => {
        this.setState(INITIAL_STATE);
    };

    render(): ReactNode {
        if (this.state.hasError) {
            const Fallback = this.props.fallback;
            return (
                <Fallback
                    error={this.state.error}
                    retry={this.handleRetry}
                />
            );
        }
        return this.props.children;
    }
}