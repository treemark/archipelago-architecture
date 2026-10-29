// `google-jwt.test.ts` — pure-function tests for the
// ID-token decoder and the `AuthenticatedUser` mapper.
// No React, no GIS context — Node-style execution.

import { describe, it, expect } from 'vitest';
import { decodeGoogleIdToken, toAuthenticatedUser } from '../google-jwt';

/** base64url encode a UTF-8 string (no real signature; the BFF verifies). */
function base64url(input: string): string {
    const b64 = btoa(input);
    return b64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/** Construct a mock 3-segment JWT with the given claims (header.payload.signature). */
function mockJwt(claims: Record<string, unknown>): string {
    const header = base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT', kid: 'test' }));
    const payload = base64url(JSON.stringify(claims));
    const signature = base64url('mock-signature');
    return `${header}.${payload}.${signature}`;
}

describe('decodeGoogleIdToken', () => {
    it('parses a 3-segment JWT and returns the claims', () => {
        const jwt = mockJwt({
            sub: 'u1',
            aud: 'client-id',
            iss: 'https://accounts.google.com',
            iat: 1,
            exp: 9_999_999_999,
            email: 'u1@example.com',
        });
        const claims = decodeGoogleIdToken(jwt);
        expect(claims.sub).toBe('u1');
        expect(claims.email).toBe('u1@example.com');
        expect(claims.aud).toBe('client-id');
    });

    it('throws on a non-3-segment JWT', () => {
        expect(() => decodeGoogleIdToken('a.b')).toThrow(/3-segment/);
        expect(() => decodeGoogleIdToken('a.b.c.d')).toThrow(/3-segment/);
    });

    it('throws on empty input', () => {
        expect(() => decodeGoogleIdToken('')).toThrow(/empty/);
    });

    it('throws on a malformed JSON payload', () => {
        const badJwt = `aaa.${base64url('not-json')}.bbb`;
        expect(() => decodeGoogleIdToken(badJwt)).toThrow();
    });
});

describe('toAuthenticatedUser', () => {
    const baseClaims = {
        sub: 'user-id',
        aud: 'client-id',
        iss: 'https://accounts.google.com',
        exp: 9_999_999_999,
        iat: 1,
        email: 'user@example.com',
        email_verified: true,
        name: 'User Name',
        picture: 'https://example.com/pic.png',
    };

    it('maps well-known claims to AuthenticatedUser named fields', () => {
        const user = toAuthenticatedUser({ ...baseClaims });
        expect(user.id).toBe('user-id');
        expect(user.provider).toBe('google');
        expect(user.email).toBe('user@example.com');
        expect(user.emailVerified).toBe(true);
        expect(user.displayName).toBe('User Name');
        expect(user.pictureUrl).toBe('https://example.com/pic.png');
    });

    it('puts non-well-known claims into `attributes`', () => {
        const claims = {
            ...baseClaims,
            custom_field: 'custom-value',
            locale: 'en',
        };
        const user = toAuthenticatedUser(claims);
        expect(user.attributes).toEqual({ custom_field: 'custom-value' });
    });

    it('omits optional fields when the claim is absent', () => {
        const minimal = {
            sub: 'u',
            iss: 'x',
            aud: 'y',
            iat: 1,
            exp: 2,
        };
        const user = toAuthenticatedUser(minimal);
        expect(user).toEqual({ id: 'u', provider: 'google' });
    });

    it('accepts a custom provider id', () => {
        const user = toAuthenticatedUser(baseClaims, 'google-workspace');
        expect(user.provider).toBe('google-workspace');
    });
});
