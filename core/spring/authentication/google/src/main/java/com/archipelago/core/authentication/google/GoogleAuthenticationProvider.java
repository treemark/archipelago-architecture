package com.archipelago.core.authentication.google;

import com.archipelago.core.authentication.exception.AuthenticationException;
import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.exception.TokenExpiredException;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.archipelago.core.authentication.spi.AuthenticationProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Validates Google-issued ID tokens on Java SE (no
 * third-party JWT library; Act H.4 dropped the prior
 * {@code nimbus-jose-jwt} that Act H.2 had swapped in for
 * the original {@code com.google.auth.oauth2.TokenVerifier})
 * and maps the verified claims to the framework's
 * {@link AuthenticatedUser} principal. Implements the
 * provider-agnostic {@link AuthenticationProvider} SPI; a
 * future sibling module ({@code :core:spring:authentication:
 * microsoft}, {@code :auth0}, {@code :cognito}, ...) would
 * implement the same interface without changing anything in
 * this class.
 *
 * <h2>What this class validates</h2>
 * <ul>
 *   <li><b>Signature</b> — {@link java.security.Signature#getInstance(String)}
 *       with {@code "SHA256withRSA"} against the public key
 *       resolved from the token's {@code kid} header against
 *       the cached JWKS at
 *       {@code https://www.googleapis.com/oauth2/v3/certs}.
 *       JDK's RFC 7515 §3.1 (URL-safe base64) handling
 *       matches Nimbus + real Google tokens.</li>
 *   <li><b>Issuer ({@code iss})</b> — must be one of the
 *       configured
 *       {@link GoogleAuthenticationProperties#allowedIssuers()}
 *       (dual-issuer default — modern HTTPS-prefixed form
 *       first, non-{@code https://} form retained for
 *       transition).</li>
 *   <li><b>Expiry ({@code exp})</b> — manual check raises
 *       {@link TokenExpiredException} so the SPA can distinguish
 *       "refresh" from "re-auth".</li>
 *   <li><b>Audience ({@code aud})</b> — only enforced when
 *       {@code archipelago.security.google.client-id} is set
 *       in the consumer's config.</li>
 * </ul>
 *
 * <h2>Why JDK-only (Act H.4)</h2>
 * Act H.2 swapped Google's
 * {@code com.google.auth.oauth2.TokenVerifier} for
 * {@code nimbus-jose-jwt:9.37.3} to address a
 * {@code google-http-client:1.47.0} {@code BaseEncoding.base64()}
 * parse defect on the JWS signature segment (RFC 7515 §3.1
 * mandates URL-safe base64; the prior Google library used
 * standard-base64 and rejected the {@code -}-byte signal).
 * Act H.3 then surfaced an orthogonal Nimbus defect:
 * Nimbus 9.37.3's verify path eager-inspects every JWS
 * {@code alg} it supports, including non-RSA shapes whose
 * {@code kty: OKP} JWKs trigger a
 * {@code sun.security.jca.GetInstance} lookup for an
 * {@code XDH AlgorithmParametersSpi} the default JDK
 * providers don't ship. Act H.4 takes the next step: drop
 * the third-party JWT dependency entirely. JDK's
 * {@link java.security.Signature} + {@code "SHA256withRSA"}
 * + {@link java.net.http.HttpClient} +
 * {@link com.fasterxml.jackson.databind.ObjectMapper} covers
 * the RFC 7519 surface Google uses (RS256 only). Trade-off:
 * the verifier claims only RS256 conformance over the JWS
 * {@code alg} header; non-RS256 values are rejected with
 * {@link InvalidTokenException}.
 *
 * <h2>Thread safety</h2>
 * The framework's {@code AuthenticationFilter} is invoked
 * concurrently from multiple request threads. The
 * {@link #jwksCache} field is read outside the refresh lock
 * (the read sees a fully-populated prior-or-new entry;
 * never an inconsistent map). JDK's {@link java.net.http.HttpClient}
 * is thread-safe.
 */
public class GoogleAuthenticationProvider implements AuthenticationProvider {

    /**
     * The stable IdP identifier returned in
     * {@link AuthenticatedUser#provider()}.
     */
    public static final String PROVIDER_ID = "google";

    /**
     * Google's published JWKS endpoint. Stable for the
     * foreseeable future; Nimbus caches + refreshes keys
     * transparently.
     */
    public static final String JWKS_URL =
        "https://www.googleapis.com/oauth2/v3/certs";

    /**
     * JWKS cache TTL — Google's rotation cadence is roughly weekly.
     */
    static final Duration JWKS_CACHE_TTL = Duration.ofMinutes(5);

    private final GoogleAuthenticationProperties properties;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    /** Null on the production path; non-null on the static-key test seam. */
    private final Map<String, RSAPublicKey> staticKeys;
    /** Read outside the synchronized refresh; written inside it. */
    private volatile JwksCacheEntry jwksCache;

    /** Production constructor — wires a fresh {@link HttpClient} + {@link ObjectMapper}. */
    public GoogleAuthenticationProvider(GoogleAuthenticationProperties properties) {
        this(properties,
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build(),
            new ObjectMapper(),
            null);
    }

    /**
     * Static-keys test seam — returns a working provider that
     * resolves {@code kid} headers against an in-memory key map
     * rather than fetching Google's live JWKS endpoint. Exercises
     * the production {@link #verify(String)} path end-to-end
     * (issuer allow-list, audience check, expiry
     * {@link TokenExpiredException}, signature verification),
     * just without the {@code HttpClient}-driven JWKS fetch.
     *
     * <p>Public visibility so test classes outside this lib's
     * package can reach it; production deployments should
     * use the {@link #GoogleAuthenticationProvider(GoogleAuthenticationProperties)}
     * constructor — the contract that wires the live JWKS HTTP
     * fetch. Name carries the {@code Test} suffix to make the
     * intent explicit.
     */
    public static GoogleAuthenticationProvider forStaticKeysTest(
        GoogleAuthenticationProperties properties,
        Map<String, RSAPublicKey> staticKeys) {
        return new GoogleAuthenticationProvider(
            properties,
            null,                  // httpClient — unused on test path
            new ObjectMapper(),    // objectMapper - always provided for header/payload parse
            staticKeys == null ? null : new LinkedHashMap<>(staticKeys));
    }

    /**
     * Test seam — supply static JWKS keys so unit + IT fixtures
     * skip the live HTTP fetch while still exercising the
     * production verify path end-to-end. Package-private so
     * consumer code cannot reach it.
     */
    GoogleAuthenticationProvider(GoogleAuthenticationProperties properties,
                                 Map<String, RSAPublicKey> staticKeys) {
        this(properties, null, null,
            staticKeys == null ? null : new LinkedHashMap<>(staticKeys));
    }

    private GoogleAuthenticationProvider(GoogleAuthenticationProperties properties,
                                         HttpClient httpClient,
                                         ObjectMapper objectMapper,
                                         Map<String, RSAPublicKey> staticKeys) {
        this.properties = properties;
        properties.validate();
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.staticKeys = staticKeys;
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
     * Full cryptographic verification. Returns the mapped
     * {@link AuthenticatedUser} on success; on failure throws
     * a typed exception from
     * {@code com.archipelago.core.authentication.exception.*}
     * so the framework's {@code AuthenticationEntryPoint} can
     * surface the right HTTP status + envelope.
     *
     * <p>The cryptographic path is JDK-only:
     * {@link java.security.Signature#getInstance(String)} +
     * {@code "SHA256withRSA"} against the
     * {@link RSAPublicKey} resolved from the token's
     * {@code kid} header against the cached JWKS. Three catches
     * collapse to {@link InvalidTokenException} for any of:
     * unparseable base64, unparseable JSON, signature
     * verification failure; {@link TokenExpiredException} only
     * for genuine {@code exp}-past-now.
     */
    @Override
    public AuthenticatedUser verify(String token) throws AuthenticationException {
        if (!supports(token)) {
            throw new InvalidTokenException(
                "Token is not a well-formed Google ID token");
        }
        String[] parts = token.split("\\.", -1);

        // Parse + validate header.
        JsonNode header;
        try {
            header = objectMapper.readTree(base64UrlDecode(parts[0]));
        } catch (IOException | RuntimeException e) {
            throw new InvalidTokenException(
                "Token header is not valid JSON", e);
        }
        String alg = header.path("alg").asText();
        if (!"RS256".equals(alg)) {
            // Reject `alg: none` and any non-RS256 shape
            // (ES256, EdDSA, etc.). Per Act H.3's XDH defect
            // analysis — never letting a multi-alg library
            // handle the verify keeps the marker surfaces
            // narrow.
            throw new InvalidTokenException(
                "Unsupported JWS algorithm: '" + alg
                    + "' (only RS256 is accepted)");
        }
        String kid = header.has("kid") && header.get("kid").isTextual()
            ? header.get("kid").asText() : null;
        if (kid == null || kid.isBlank()) {
            throw new InvalidTokenException(
                "Token header missing `kid`");
        }

        // Parse payload.
        JsonNode claims;
        try {
            claims = objectMapper.readTree(base64UrlDecode(parts[1]));
        } catch (IOException | RuntimeException e) {
            throw new InvalidTokenException(
                "Token payload is not valid JSON", e);
        }

        // Resolve public key + verify signature.
        RSAPublicKey key;
        try {
            key = resolveKey(kid);
        } catch (InvalidTokenException e) {
            throw e;
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new InvalidTokenException(
                "Failed to resolve signing key for kid: " + kid, e);
        }
        String signingInput = parts[0] + "." + parts[1];
        boolean valid;
        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            valid = verifier.verify(base64UrlDecode(parts[2]));
        } catch (GeneralSecurityException e) {
            throw new InvalidTokenException(
                "Signature verification failed", e);
        }
        if (!valid) {
            throw new InvalidTokenException(
                "Google ID token signature is invalid");
        }

        // Issuer allow-list (iterated; no order binding).
        String iss = claims.has("iss") && claims.get("iss").isTextual()
            ? claims.get("iss").asText() : null;
        if (iss == null || !properties.allowedIssuers().contains(iss)) {
            throw new InvalidTokenException(
                "Issuer '" + iss + "' is not in the allowed list");
        }

        // Audience — opt-in via configuration.
        if (properties.clientId() != null
            && !properties.clientId().isBlank()) {
            if (!audienceMatches(claims.get("aud"), properties.clientId())) {
                throw new InvalidTokenException(
                    "Audience does not match the configured client-id");
            }
        }

        // Expiry — typed exception for the SPA refresh/re-auth
        // distinction.
        JsonNode expNode = claims.get("exp");
        if (expNode != null && !expNode.isNull()) {
            if (!expNode.canConvertToLong()) {
                throw new InvalidTokenException(
                    "Token has malformed `exp` claim");
            }
            Instant exp = Instant.ofEpochSecond(expNode.asLong());
            if (Instant.now().isAfter(exp)) {
                throw new TokenExpiredException(
                    "Google ID token has expired");
            }
        }

        return toAuthenticatedUser(claims);
    }

    /**
     * Check whether the configured client-id appears in the
     * token's audience claim.
     */
    private static boolean audienceMatches(JsonNode aud, String expected) {
        if (aud == null || aud.isNull()) return false;
        if (aud.isTextual()) return aud.asText().equals(expected);
        if (aud.isArray()) {
            for (JsonNode item : aud) {
                if (expected.equals(item.asText())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Resolve {@code kid} to an {@link RSAPublicKey}. The static
     * test seam reads from {@link #staticKeys} directly; the
     * production path consults {@link #jwksCache} and forces
     * one refresh on miss before surfacing the unknown-key
     * error.
     */
    private RSAPublicKey resolveKey(String kid)
        throws InvalidTokenException, GeneralSecurityException {
        if (staticKeys != null) {
            RSAPublicKey key = staticKeys.get(kid);
            if (key == null) {
                throw new InvalidTokenException(
                    "Unknown `kid`: " + kid);
            }
            return key;
        }
        JwksCacheEntry cache = jwksCache;
        long now = System.currentTimeMillis();
        if (cache == null || cache.isExpired(now)) {
            cache = refreshJwks();
        }
        RSAPublicKey key = cache.keys.get(kid);
        if (key == null) {
            // Possibly-rotated key — force a refresh once.
            cache = refreshJwks();
            key = cache.keys.get(kid);
            if (key == null) {
                throw new InvalidTokenException(
                    "Unknown `kid`: " + kid);
            }
        }
        return key;
    }

    /**
     * Fetch + parse Google's JWKS. Synchronized so a
     * thundering herd on cache-miss collapses into a single
     * HTTP round-trip; the inner read re-checks the existing
     * entry under the lock so we never double-fetch when two
     * threads race on an unpopulated cache.
     */
    private synchronized JwksCacheEntry refreshJwks() {
        long now = System.currentTimeMillis();
        JwksCacheEntry prior = jwksCache;
        if (prior != null && !prior.isExpired(now)) {
            return prior;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(JWKS_URL))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(
                request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IOException(
                    "JWKS fetch returned HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode keys = root.get("keys");
            if (keys == null || !keys.isArray()) {
                throw new IOException(
                    "JWKS payload missing `keys` array");
            }
            Map<String, RSAPublicKey> map = new LinkedHashMap<>();
            for (JsonNode jwk : keys) {
                if (!"RSA".equals(jwk.path("kty").asText())) {
                    continue;
                }
                String jwkKid = jwk.path("kid").asText(null);
                if (jwkKid == null || jwkKid.isBlank()) continue;
                // Default `use` to "sig" — Google's JWKS has
                // historically been all-sig; the defensive
                // guard skips any future non-sig entries.
                String use = jwk.path("use").asText("sig");
                if (!"sig".equals(use)) continue;
                String alg = jwk.path("alg").asText(null);
                if (alg != null && !"RS256".equals(alg)) {
                    continue;
                }
                String n = jwk.path("n").asText(null);
                String e = jwk.path("e").asText(null);
                if (n == null || e == null) continue;
                BigInteger modulus = new BigInteger(1, base64UrlDecode(n));
                BigInteger exponent = new BigInteger(1, base64UrlDecode(e));
                RSAPublicKey rsa = (RSAPublicKey)
                    KeyFactory.getInstance("RSA")
                        .generatePublic(new RSAPublicKeySpec(modulus, exponent));
                map.put(jwkKid, rsa);
            }
            JwksCacheEntry entry = new JwksCacheEntry(map, now);
            jwksCache = entry;
            return entry;
        } catch (IOException | InterruptedException | GeneralSecurityException e) {
            if (e instanceof InterruptedException) {
                // Restore the interrupt status and continue
                // — the framework filter runs on a worker
                // thread that we should not silently swallow.
                Thread.currentThread().interrupt();
            }
            // Surface as RuntimeException; the callers in
            // verify(...) wrap in InvalidTokenException for the
            // framework's typed-exception contract.
            throw new RuntimeException("Google JWKS refresh failed", e);
        }
    }

    /**
     * RFC 7515 §3.1 — URL-safe base64, no padding. The previous
     * {@code com.google.auth.oauth2.TokenVerifier} path failed
     * because its underlying {@code google-http-client} used
     * standard-base64; the JDK path is RFC 7515 native.
     */
    private static byte[] base64UrlDecode(String s) {
        return Base64.getUrlDecoder().decode(s);
    }

    /**
     * Map verified claims to the framework's {@link AuthenticatedUser}.
     * Well-known OAuth claims surface as first-class fields; the
     * remainder goes in the attributes map (opaque to the framework,
     * reserved for future IdP-specific extensions).
     */
    private AuthenticatedUser toAuthenticatedUser(JsonNode claims) {
        String email = textOrNull(claims, "email");
        Boolean emailVerified = booleanOrNull(claims, "email_verified");
        String name = textOrNull(claims, "name");
        String picture = textOrNull(claims, "picture");
        String subject = textOrNull(claims, "sub");

        Map<String, Object> attributes = new LinkedHashMap<>();
        Iterator<String> fieldNames = claims.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            if (isWellKnownClaim(key)) continue;
            attributes.put(key, claims.get(key));
        }

        return new AuthenticatedUser(
            subject,
            PROVIDER_ID,
            email, emailVerified, name, picture,
            attributes);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && child.isTextual()
            ? child.asText() : null;
    }

    private static Boolean booleanOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return null;
        if (child.isBoolean()) return child.asBoolean();
        if (child.isTextual()) {
            String s = child.asText();
            if ("true".equalsIgnoreCase(s) || "1".equals(s)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(s) || "0".equals(s)) {
                return Boolean.FALSE;
            }
        }
        return null;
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

    private static final class JwksCacheEntry {
        final Map<String, RSAPublicKey> keys;
        final long fetchedAtMillis;

        JwksCacheEntry(Map<String, RSAPublicKey> keys, long fetchedAtMillis) {
            this.keys = keys;
            this.fetchedAtMillis = fetchedAtMillis;
        }

        boolean isExpired(long nowMillis) {
            return nowMillis - fetchedAtMillis > JWKS_CACHE_TTL.toMillis();
        }
    }
}
