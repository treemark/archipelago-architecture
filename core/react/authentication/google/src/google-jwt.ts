// core/react/authentication/google — Google ID-token JWT
// decoder and claim-to-`AuthenticatedUser` mapper.
//
// The SPA decodes the ID token locally to derive UI identity
// **client-side, best-effort**. This is NOT a security
// boundary: the BFF validates the ID token independently via
// `:core:spring:authentication:google`'s
// `GoogleAuthenticationProvider` (calls
// `com.google.auth.oauth2.TokenVerifier`, which checks
// signature + iss + exp + aud against the configured
// `archipelago.security.google.client-id`).
//
// The local decoder exists so the SPA knows the user's
// `email` / `displayName` / `picture` for chrome and so the
// provider can populate `AuthenticatedUser` without a
// round-trip to the BFF on every page load. Forwarding the
// same ID token to `GET /api/auth/me` (Session C) returns
// the BFF-authoritative view; consumers that need the
// verified view call that endpoint instead of trusting the
// locally derived user.

/**
 * Standard Google ID-token claims (`https://accounts.google.com`).
 * Mirrors the JVM `GoogleAuthenticationProvider.toAuthenticatedUser`
 * claim-mapping (`core/spring/authentication/google/.../GoogleAuthenticationProvider.java`).
 */
export interface GoogleIdTokenClaims {
    /** Issuer. Must be one of `accounts.google.com` or `https://accounts.google.com`. */
    iss: string;
    /** Authorized-party client id (when token was minted for a non-default audience). */
    azp?: string;
    /** Audience. The OAuth 2.0 client id(s) the token was minted for. */
    aud: string;
    /** Subject = stable user id at Google. */
    sub: string;
    email?: string;
    email_verified?: boolean;
    /** Full name (the displayName equivalent). */
    name?: string;
    /** Profile picture URL. */
    picture?: string;
    given_name?: string;
    family_name?: string;
    locale?: string;
    /** Issued-at (seconds since epoch). */
    iat: number;
    /** Expiry (seconds since epoch). */
    exp: number;
    jti?: string;
    /** Any additional claims; treated as opaque. */
    [k: string]: unknown;
}

/**
 * Decode a Google ID token JWT (3 segments: header.payload.signature).
 * Pure: no signature verification, no expiry check, no network.
 *
 * Throws if the token is malformed (not 3 segments; payload is not
 * valid base64url-encoded JSON). The BFF does the cryptographic
 * validation; this is a UI-side extract only.
 */
export function decodeGoogleIdToken(jwt: string): GoogleIdTokenClaims {
    if (typeof jwt !== 'string' || jwt.length === 0) {
        throw new Error('Google ID token is empty or not a string');
    }
    const parts = jwt.split('.');
    if (parts.length !== 3) {
        throw new Error(
            `Google ID token is not a 3-segment JWT (got ${parts.length} segments)`,
        );
    }
    const payload = parts[1];
    // base64url → base64: replace URL-safe chars; pad to a multiple of 4.
    const b64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const padded = b64 + '='.repeat((4 - (b64.length % 4)) % 4);
    // jsdom provides atob; Node 18+ provides it as a global too.
    const json = atob(padded);
    const claims = JSON.parse(json) as GoogleIdTokenClaims;
    return claims;
}

const WELL_KNOWN_CLAIMS = new Set([
    'iss',
    'azp',
    'aud',
    'sub',
    'email',
    'email_verified',
    'name',
    'picture',
    'given_name',
    'family_name',
    'locale',
    'iat',
    'exp',
    'jti',
]);

/**
 * Map Google ID-token claims to the framework's
 * `AuthenticatedUser` JSON shape. Mirrors the JVM
 * `GoogleAuthenticationProvider.toAuthenticatedUser`:
 * well-known claims land in named fields, the rest goes
 * into `attributes` for forward-compatibility.
 */
export function toAuthenticatedUser(
    claims: GoogleIdTokenClaims,
    providerId: string = 'google',
): {
    id: string;
    provider: string;
    email?: string;
    emailVerified?: boolean | undefined;
    displayName?: string;
    pictureUrl?: string;
    attributes?: Record<string, unknown>;
} {
    const attributes: Record<string, unknown> = {};
    for (const [key, value] of Object.entries(claims)) {
        if (WELL_KNOWN_CLAIMS.has(key)) continue;
        attributes[key] = value;
    }

    const result: {
        id: string;
        provider: string;
        email?: string;
        emailVerified?: boolean | undefined;
        displayName?: string;
        pictureUrl?: string;
        attributes?: Record<string, unknown>;
    } = {
        id: claims.sub ?? '',
        provider: providerId,
    };
    if (claims.email !== undefined) result.email = claims.email;
    if (claims.email_verified !== undefined) {
        result.emailVerified = claims.email_verified;
    }
    if (claims.name !== undefined) result.displayName = claims.name;
    if (claims.picture !== undefined) result.pictureUrl = claims.picture;
    if (Object.keys(attributes).length > 0) result.attributes = attributes;
    return result;
}
