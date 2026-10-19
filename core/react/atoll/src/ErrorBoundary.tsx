// ErrorBoundary.tsx — a tiny inline React error boundary
// class component. Used by `IslandMount.tsx` to catch
// iframe-load errors and render an injected fallback
// component.
//
// `componentDidCatch` is required by the React error-
// boundary API; the `state.hasError` flag is the
// canonical signal to render the fallback.
//
// Lifted from
// `examples/pacific-atoll/atoll-react-ui/src/shell/
//  ErrorBoundary.tsx` per the data-driven shell
// extraction plan (Pass B). The fall-through contract
// `ComponentType<{ error: Error; retry: () => void }>`
// matches the lib's `<IslandMount>` fallback prop
// shape.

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
        // Log to the console for now; a future
        // session wires this to a real error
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