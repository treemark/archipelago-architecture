// `Slot.test.tsx` — children-prop authenticated /
// unauthenticated switch. Three cases:
//   1. unauthenticated render (user === null);
//   2. authenticated render (initialUser provided);
//   3. throw-outside-`<AuthProvider>` diagnostic.

import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { AuthProvider } from '../AuthProvider';
import { Slot } from '../Slot';
import { __resetBearerCacheForTests } from '../AuthContext';
import type { AuthTokenProvider, AuthenticatedUser } from '../types';

/** Stub `AuthTokenProvider`; in-memory. Per-test isolation. */
function makeProvider(initialBearer: string | null = null): AuthTokenProvider {
    let token = initialBearer;
    return {
        signIn: async () => {
            token = 'stub-token';
        },
        signOut: async () => {
            token = null;
        },
        getBearer: () => token,
        // Subscribers no-op for the Slot test scope; Session B's
        // Google sibling writes through this channel.
        subscribe: () => () => {},
    };
}

describe('<Slot>', () => {
    beforeEach(() => {
        __resetBearerCacheForTests();
    });

    it('renders `unauthenticated` children when there is no user', () => {
        render(
            <AuthProvider provider={makeProvider()} initialUser={null}>
                <Slot
                    authenticated={<div>authed</div>}
                    unauthenticated={<div>not-authed</div>}
                />
            </AuthProvider>,
        );
        expect(screen.getByText('not-authed')).toBeInTheDocument();
        expect(screen.queryByText('authed')).not.toBeInTheDocument();
    });

    it('renders `authenticated` children when an `initialUser` is provided', () => {
        const user: AuthenticatedUser = {
            id: 'u1',
            provider: 'google',
            email: 'u1@example.com',
        };
        render(
            <AuthProvider provider={makeProvider('stub-token')} initialUser={user}>
                <Slot
                    authenticated={<div>authed</div>}
                    unauthenticated={<div>not-authed</div>}
                />
            </AuthProvider>,
        );
        expect(screen.getByText('authed')).toBeInTheDocument();
        expect(screen.queryByText('not-authed')).not.toBeInTheDocument();
    });

    it('throws a helpful error when used outside <AuthProvider>', () => {
        // React logs the thrown Error via console.error; silence
        // it for the assertion's duration.
        const originalError = console.error;
        console.error = () => {};
        try {
            expect(() =>
                render(
                    <Slot
                        authenticated={<div>authed</div>}
                        unauthenticated={<div>not-authed</div>}
                    />,
                ),
            ).toThrow(/outside <AuthProvider>/);
        } finally {
            console.error = originalError;
        }
    });
});
