// ErrorBoundary.tsx — a tiny inline React error boundary
// class component. Used by `RemoteMount.tsx` to catch
// federation-load errors and render the `RemoteError`
// surface. The host-shell MVP plan (`atoll-host-shell-
// mvp-plan.md` line 293) calls out "no need for
// `react-error-boundary` yet; one dependency at a time";
// the same minimal approach is used here.
//
// `componentDidCatch` is required by the React error-
// boundary API; the `state.hasError` flag is the
// canonical signal to render the fallback.

import { Component, type ErrorInfo, type ReactNode } from 'react';
import { RemoteError } from './RemoteError';

interface ErrorBoundaryProps {
    /** Fallback component to render when an error is caught. */
    fallback: typeof RemoteError;
    /** Children to render in the happy path. */
    children: ReactNode;
}

interface ErrorBoundaryState {
    hasError: boolean;
    message: string;
}

export class ErrorBoundary extends Component<
    ErrorBoundaryProps,
    ErrorBoundaryState
> {
    state: ErrorBoundaryState = { hasError: false, message: '' };

    static getDerivedStateFromError(error: Error): ErrorBoundaryState {
        return { hasError: true, message: error.message };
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
        this.setState({ hasError: false, message: '' });
    };

    render(): ReactNode {
        if (this.state.hasError) {
            const Fallback = this.props.fallback;
            return (
                <Fallback
                    message={this.state.message}
                    onRetry={this.handleRetry}
                />
            );
        }
        return this.props.children;
    }
}