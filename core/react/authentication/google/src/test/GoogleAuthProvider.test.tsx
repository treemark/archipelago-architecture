// `GoogleAuthProvider.test.tsx` — structural-mount
// verification for `<GoogleAuthProvider>`. The
// `@react-oauth/google` SDK is required unmocked here:
// `useGoogleOAuth()` reads `GoogleOAuthContext`, and Step 5
// (Path A) calls it inside `useGoogleAuthTokenProvider`
// (the framework's hook). Pre-fix (Step 3) the outer hook
// sat outside `<GoogleOAuthProvider>` JSX → mount threw
// "must be used within GoogleOAuthProvider". Post-fix
// (this file's companion change confirmed:
// `GoogleAuthTokenProvider.tsx` outer/inner split), the
// context is the ancestor at hook time and the assertion
// here stays green.
//
// Mock-driven SPI-compliance tests live in
// `GoogleAuthTokenProvider.test.tsx` — the two suites are
// independent (no shared mock state); this file is the
// structural-layer lock-in per
// `atoll-integration-step3-googleoauth-context-order-fix.md`.

import { describe, it, expect } from 'vitest';
import * as React from 'react';
import { render, screen } from '@testing-library/react';
import { useGoogleOAuth } from '@react-oauth/google';
import { GoogleAuthProvider } from '../GoogleAuthTokenProvider';

interface ContextProbeProps {
    label: string;
}

// Reads `GoogleOAuthContext` via the SDK's public hook. The
// SDK's `useGoogleLogin` reaches the same context via
// `useGoogleOAuth`; if the context isn't an ancestor,
// `useGoogleOAuth` throws with the SDK's "must be used within
// GoogleOAuthProvider" error. Render-side assertion: a child
// of `<GoogleAuthProvider>` can call this hook without
// throwing AND sees the `clientId` prop forwarded in.
function ContextProbe({ label }: ContextProbeProps): React.ReactElement {
    const ctx = useGoogleOAuth();
    return (
        <span data-testid={label}>{ctx?.clientId ?? 'no-context'}</span>
    );
}

describe('GoogleAuthProvider (structural mounting)', () => {
    it('mounts without throwing (smoke)', () => {
        expect(() =>
            render(
                <GoogleAuthProvider clientId="structural-test-client">
                    <span data-testid="child">ok</span>
                </GoogleAuthProvider>,
            ),
        ).not.toThrow();
        expect(screen.getByTestId('child')).toHaveTextContent('ok');
    });

    it('forwards its clientId prop into the SDK-provided context', () => {
        render(
            <GoogleAuthProvider clientId="forwarded-client-id">
                <ContextProbe label="probe" />
            </GoogleAuthProvider>,
        );
        expect(screen.getByTestId('probe')).toHaveTextContent(
            'forwarded-client-id',
        );
    });
});