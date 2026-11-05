package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.exception.AuthenticationException;
import com.archipelago.core.authentication.exception.ConfigurationException;
import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.exception.TokenExpiredException;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.archipelago.core.authentication.spi.AuthenticationProvider;
import com.google.api.client.json.webtoken.JsonWebSignature;
import com.google.api.client.json.webtoken.JsonWebToken;
import com.google.auth.oauth2.TokenVerifier;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Validates Google-issued ID tokens and maps the verified claims
 * to the framework's {@link AuthenticatedUser} principal. Implements
 * the provider-agnostic {@link AuthenticationProvider} SPI; a
 * future sibling module ({@code :core:spring:authentication:microsoft},
 * {@code :auth0}, {@code :cognito}, ...) would implement the same
 * interface without changing anything in this class.
 *
 * <h2>What this class validates</h2>
 * <ul>
 *   <li><b>Signature</b> — verified by {@link TokenVerifier}
 *       against Google's published JWKS at
 *       {@code https://www.googleapis.com/oauth2/v3/certs}.</li>
 *   <li><b>Issuer ({@code iss})</b> — must be one of the
 *       configured
 *       {@link GoogleAuthenticationProperties#allowedIssuers()}.
 *       The verifier's {@code setIssuer(String)} only accepts a
 *       single value, so this class registers the first issuer as
 *       the verifier's expected value and manually checks the
 *       rest after a successful signature verification.</li>
 *   <li><b>Expiry ({@code exp})</b> — checked by the underlying
 *       {@code TokenVerifier}. Genuine expiry raises
 *       {@link TokenExpiredException} so the SPA can distinguish
 *       "refresh" from "re-auth".</li>
 *   <li><b>Audience ({@code aud})</b> — only enforced when
 *       {@code archipelago.security.google.client-id} is set in
 *       the consumer's config. When unset, {@code aud} is not
 *       checked.</li>
 * </ul>
 *
 * <h2>Thread safety</h2>
 * The underlying {@link TokenVerifier} is documented thread-safe
 * by the Google Auth library team, so a single instance can be
 * shared by the whole filter chain.
 */
public class GoogleAuthenticationProvider implements AuthenticationProvider {

    /**
     * The stable IdP identifier returned in
     * {@link AuthenticatedUser#provider()}.
     */
    public static final String PROVIDER_ID = "google";

    private final GoogleAuthenticationProperties properties;
    private final TokenVerifier verifier;

    /**
     * Construct the provider with explicit dependencies. Validates
     * the configuration eagerly so a misconfigured deployment
     * fails at boot rather than at the first request.
     *
     * @throws ConfigurationException if {@code allowedIssuers} is
     *                                empty after default resolution.
     */
    public GoogleAuthenticationProvider(GoogleAuthenticationProperties properties) {
        this.properties = properties;
        properties.validate();

        // Order-sensitive: `properties.allowedIssuers().get(0)`
        // is the ONLY issuer the verifier enforces server-side
        // — `TokenVerifier.Builder.setIssuer` accepts exactly
        // one string, and any token whose `iss` doesn't match
        // is rejected BEFORE signature verification runs. The
        // defaults in `GoogleAuthenticationProperties` put
        // the modern HTTPS-prefixed issuer first because
        // current Google ID tokens carry
        // `iss: "https://accounts.google.com"`. The remaining
        // entries in the configured list are re-checked
        // manually at line 137-145 below — but only AFTER the
        // verifier accepts the primary, so they cannot recover
        // a primary-mismatched token. Change the defaults'
        // order with care, and pair the change with an update
        // to `PacificAtollSecurityIT.ISSUER` so the IT's
        // self-signed test JWT pins the same issuer the
        // production provider pins; a runaway revert can
        // otherwise slip past the test suite (the IT's
        // `@Primary TestGoogleAuthenticationProvider` bypasses
        // the real `GoogleAuthenticationProvider` end to end).
        String primaryIssuer = properties.allowedIssuers().get(0);
        this.verifier = TokenVerifier.newBuilder()
            .setIssuer(primaryIssuer)
            .build();
    }

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }


    /**
     * Cheap format-only check. The Google ID token format is a
     * three-segment JWT ({@code header.payload.signature}), so we
     * validate the dot-separated structure without touching the
     * cryptographic path.
     */
    @Override
    public boolean supports(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        int first = token.indexOf('.');
        if (first <= 0) {
            return false;
        }
        int second = token.indexOf('.', first + 1);
        if (second <= first + 1) {
            return false;
        }
        return token.indexOf('.', second + 1) < 0
            && second < token.length() - 1;
    }

    /**
     * Full cryptographic verification.
     *
     * @throws TokenExpiredException when the token's {@code exp}
     *                               is in the past.
     * @throws InvalidTokenException when the signature, issuer,
     *                               audience, or required claims
     *                               fail validation.
     */
    @Override
    public AuthenticatedUser verify(String token) throws AuthenticationException {
        if (!supports(token)) {
            throw new InvalidTokenException("Token is not a well-formed Google ID token");
        }
        JsonWebSignature signature;
        try {
            signature = verifier.verify(token);
        } catch (TokenVerifier.VerificationException e) {
            throw mapVerificationException(e);
        }

        JsonWebToken.Payload payload = signature.getPayload();

        // Multi-issuer manual check (the verifier accepts only
        // one primary issuer; any secondary issuer from the
        // configured list is re-checked here).
        String tokenIssuer = payload.getIssuer();
        if (tokenIssuer == null
            || !properties.allowedIssuers().contains(tokenIssuer)) {
            throw new InvalidTokenException(
                "Issuer '" + tokenIssuer + "' is not in the allowed list");
        }

        if (properties.clientId() != null && !properties.clientId().isBlank()) {
            if (!audienceMatches(payload.getAudience(), properties.clientId())) {
                throw new InvalidTokenException(
                    "Audience does not match the configured client-id");
            }
        }

        // Manual expiry check for typed exception.
        Long expSeconds = payload.getExpirationTimeSeconds();
        if (expSeconds != null && Instant.now().getEpochSecond() > expSeconds) {
            throw new TokenExpiredException("Google ID token has expired");
        }

        return toAuthenticatedUser(payload);
    }

    /**
     * Map a {@link TokenVerifier.VerificationException} to the
     * framework's typed exception hierarchy.
     */
    private AuthenticationException mapVerificationException(
        TokenVerifier.VerificationException e
    ) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        if (message.contains("expire")) {
            return new TokenExpiredException("Google ID token has expired", e);
        }
        return new InvalidTokenException("Google ID token verification failed", e);
    }

    /**
     * Check whether the configured client-id appears in the
     * token's audience claim.
     */
    private static boolean audienceMatches(Object audience, String expected) {
        if (audience == null) {
            return false;
        }
        if (audience instanceof String s) {
            return s.equals(expected);
        }
        if (audience instanceof Iterable<?> iter) {
            for (Object item : iter) {
                if (expected.equals(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private AuthenticatedUser toAuthenticatedUser(JsonWebToken.Payload payload) {
        Map<String, Object> attributes = new HashMap<>();
        for (Map.Entry<String, Object> entry : payload.entrySet()) {
            String key = entry.getKey();
            if (!isWellKnownClaim(key)) {
                attributes.put(key, entry.getValue());
            }
        }

        return new AuthenticatedUser(
            payload.getSubject(),
            PROVIDER_ID,
            (String) payload.get("email"),
            asBoolean(payload.get("email_verified")),
            (String) payload.get("name"),
            (String) payload.get("picture"),
            attributes
        );
    }

    private static boolean isWellKnownClaim(String key) {
        switch (key) {
            case "sub":
            case "email":
            case "email_verified":
            case "name":
            case "picture":
            case "iss":
            case "aud":
            case "exp":
            case "iat":
            case "nbf":
            case "jti":
                return true;
            default:
                return false;
        }
    }

    private static Boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s) || "1".equals(s)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(s) || "0".equals(s)) {
                return Boolean.FALSE;
            }
        }
        return null;
    }
}
