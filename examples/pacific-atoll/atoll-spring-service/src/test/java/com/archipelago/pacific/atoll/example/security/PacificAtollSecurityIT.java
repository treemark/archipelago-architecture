package com.archipelago.pacific.atoll.example.security;

import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.exception.TokenExpiredException;
import com.archipelago.core.authentication.spi.AuthenticatedUser;
import com.archipelago.core.authentication.spi.AuthenticationProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.json.webtoken.JsonWebSignature;
import com.google.api.client.json.webtoken.JsonWebToken;
import com.google.auth.oauth2.TokenVerifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Session D IT — wires the full pac-atoll BFF behind the
 * framework's auth chain. Catalogue (per
 * {@code auth-atoll-integration-plan.md} §"D", rebalanced
 * after the step2-401 fix — see
 * {@code authentication-atoll-integration-step2-401-fix.md}):
 * (1) missing Authorization → 401 envelope (on
 * {@code /api/auth/me}, the still-default-deny protected
 * route); (2) malformed bearer → token_invalid; (3) expired
 * JWT → token_expired; (4) wrong-key signature →
 * token_invalid; (5) valid JWT on {@code /api/auth/me} →
 * 200 + cross-tier JSON contract fields; (6) valid JWT on
 * {@code /api/atoll/remotes} → 200; (7) anonymous
 * {@code GET /api/atoll/remotes} → 200 + single-row manifest
 * (the SPA cold-load contract that motivates this IT);
 * (8) anonymous {@code GET /api/auth/google/config} → 200
 * + {@code googleClientId} field (SPA's
 * {@code <GoogleAuthProvider>} boot-time pre-auth read —
 * Session I supersedes Session E's
 * {@code GET /api/atoll/config}; see
 * {@code atoll-integration-session-I-google-auth-config-refactor.md}).
 *
 * <p>Real-JWKS seam: the test {@link AuthenticationProvider}
 * pins a test RSA public key via
 * {@link TokenVerifier.Builder#setPublicKey(PublicKey)} (1.39.0
 * public) — short-circuits the Google JWKS HTTPS round-trip but
 * runs the production cryptographic path (RSA + issuer + expiry).
 * Registered as {@code @Primary}, yields to the framework's
 * {@code @ConditionalOnMissingBean(AuthenticationProvider.class)}
 * guard on the auto-configured {@code GoogleAuthenticationProvider}.
 *
 * <p>No Testcontainers — atoll BFF is non-data-owning (see
 * atoll-spring-service README §"Build wiring").
 */
@SpringBootTest
@AutoConfigureMockMvc
class PacificAtollSecurityIT {

    // Mirror's Google's modern ID-token `iss`. Earlier pinned
    // the non-HTTPS form (`accounts.google.com`) which
    // happened to align with `GoogleAuthenticationProperties
    // .DEFAULT_ALLOWED_ISSUERS.get(0)` BEFORE the issuer-order
    // fix landed; the IT's `@Primary TestGoogleAuthenticationProvider`
    // bypassed the real provider so the order regression went
    // undetected in CI. Now matches the production verifier
    // primary so the IT's self-signed JWTs survive
    // `TokenVerifier.Builder.setIssuer` exactly the way real
    // Google tokens do. Pair with `GoogleAuthenticationProperties
    // .DEFAULT_ALLOWED_ISSUERS` order changes per the comment
    // at `GoogleAuthenticationProvider`'s constructor.
    private static final String ISSUER = "https://accounts.google.com";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static PrivateKey testPrivateKey;
    private static PublicKey testPublicKey;
    private static KeyPair foreignKeyPair;

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @BeforeAll
    static void generateKeys() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        testPrivateKey = kp.getPrivate();
        testPublicKey = kp.getPublic();
        foreignKeyPair = kpg.generateKeyPair();
    }

    @Test
    void missingAuthorizationHeaderOnProtectedRouteReturns401() throws Exception {
        // Repointed at /api/auth/me after /api/atoll/remotes moved
        // to permitAll() (see authentication-atoll-integration-step2-401-fix.md).
        // /api/auth/me remains default-deny protected — that is
        // the invariant this method covers.
        mockMvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void malformedBearerReturns401WithTokenInvalidReason() throws Exception {
        // "bad-token": no dots → pickProvider rejects →
        // InvalidTokenException → entry point reason=token_invalid.
        mockMvc.perform(get("/api/atoll/remotes")
                .header("Authorization", "Bearer bad-token"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("unauthenticated"))
            .andExpect(jsonPath("$.reason").value("token_invalid"));
    }
@Test
    void expiredTokenReturns401WithTokenExpiredReason() throws Exception {
        long pastExp = Instant.now().getEpochSecond() - 60;
        String jwt = signJwt(testPrivateKey, mkClaims("expired-user", pastExp));
        mockMvc.perform(get("/api/atoll/remotes")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.reason").value("token_expired"));
    }

    @Test
    void tokenSignedWithForeignKeyReturns401WithTokenInvalidReason() throws Exception {
        // Right shape + iss + exp, but signed by the foreign
        // key the test provider does NOT pin → RSA check fails
        // → InvalidTokenException.
        long exp = Instant.now().getEpochSecond() + 3600;
        String jwt = signJwt(foreignKeyPair.getPrivate(),
            mkClaims("forged-user", exp));
        mockMvc.perform(get("/api/atoll/remotes")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.reason").value("token_invalid"));
    }

    @Test
    void validBearerOnMeEndpointReturnsPrincipalWithReactContractFields() throws Exception {
        long exp = Instant.now().getEpochSecond() + 3600;
        String jwt = signJwt(testPrivateKey, claimsWith(
            "sub-it-test-1", "it-test@example.com",
            Boolean.TRUE, "IT Test User", exp));

        MvcResult result = mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("application/json"))
            .andReturn();

        var body = objectMapper.readTree(result.getResponse().getContentAsString());
        // Cross-tier JSON contract — same shape as the React
        // `AuthenticatedUser` interface in
        // core/react/authentication/src/types.ts.
        assertEquals("sub-it-test-1", body.get("id").asText());
        assertEquals("google", body.get("provider").asText());
        assertTrue(body.has("email"), "MeResponse.email must be present");
        assertEquals("it-test@example.com", body.get("email").asText());
        assertTrue(body.has("emailVerified"),
            "MeResponse.emailVerified must be present");
        assertEquals(true, body.get("emailVerified").asBoolean());
        assertEquals("IT Test User", body.get("displayName").asText());
    }

    @Test
    void validBearerAllowsAccessToAtollRemotes() throws Exception {
        // Sanity: an authenticated request reaches the atoll
        // remote-discovery endpoint.
        long exp = Instant.now().getEpochSecond() + 3600;
        String jwt = signJwt(testPrivateKey, claimsWith(
            "sub-it-test-1", "it-test@example.com",
            Boolean.TRUE, "IT Test User", exp));

        mockMvc.perform(get("/api/atoll/remotes")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isOk());
    }

@Test
    void anonymousAtollRemotesReturnsManifest() throws Exception {
        // Locks the SPA cold-load contract that motivates the
        // /api/atoll/remotes → permitAll() rebalance (see
        // authentication-atoll-integration-step2-401-fix.md).
        // Without this, <AtollMenu> / <AtollIslandsRouter> /
        // <BearerForwarder>'s useIslands() call would 401
        // pre-sign-in and the chrome could not paint.
        MvcResult result = mockMvc.perform(get("/api/atoll/remotes"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("application/json"))
            .andReturn();
        var body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertTrue(body.isArray(), "manifest must be a JSON array");
        assertEquals(1, body.size(), "Expected exactly one island in the test manifest");
        var island = body.get(0);
        assertEquals("seashellIsland", island.get("id").asText());
        assertEquals("http://localhost:5173/", island.get("baseUrl").asText());
        assertEquals("Seashell island", island.get("label").asText());
        assertEquals("/seashell", island.get("pathPrefix").asText());
    }

    @Test
    void anonymousGoogleConfigReturnsGoogleClientId() throws Exception {
        // Session I: GET /api/auth/google/config is permitAll so
        // the SPA's <GoogleAuthProvider> entry point can mount
        // before sign-in (the SPA needs the clientId as a
        // mount-time prop). Endpoint was previously at
        // /api/atoll/config (Session E under :core:spring:atoll);
        // Session I moved it to :core:spring:authentication:google
        // for provider-isolation. The OAuth client id is
        // public-by-design (only client_secret is sensitive);
        // the framework never binds a secret to this path.
        MvcResult result =
            mockMvc.perform(get("/api/auth/google/config"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn();
        var body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertTrue(body.has("googleClientId"),
            "Response should carry googleClientId field; got: " + body);
    }


// --- sign + claim helpers --------------------------------------------

    private static String signJwt(PrivateKey signingKey,
            Map<String, Object> claims) throws Exception {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "RS256");
        header.put("typ", "JWT");
        header.put("kid", "it-test-key-1");
        String headerEnc = b64(MAPPER.writeValueAsBytes(header));
        String payloadEnc = b64(MAPPER.writeValueAsBytes(claims));
        String signingInput = headerEnc + "." + payloadEnc;
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(signingKey);
        sig.update(signingInput.getBytes(StandardCharsets.US_ASCII));
        return signingInput + "." + b64(sig.sign());
    }

    private static Map<String, Object> claimsWith(String sub, String email,
            Boolean emailVerified, String name, long exp) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("iss", ISSUER);
        c.put("sub", sub);
        c.put("aud", "test-client-id");
        c.put("iat", Instant.now().getEpochSecond());
        c.put("exp", exp);
        c.put("email", email);
        c.put("email_verified", emailVerified);
        c.put("name", name);
        return c;
    }

    private static Map<String, Object> mkClaims(String sub, long exp) {
        return claimsWith(sub, "x@example.com", true, "X", exp);
    }

    private static String b64(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

// --- test AuthenticationProvider --------------------------------------


    @TestConfiguration
    static class MockAuthorizationConfig {
        @Bean
        @Primary
        AuthenticationProvider testGoogleAuthenticationProvider() {
            return new TestGoogleAuthenticationProvider(testPublicKey, ISSUER);
        }
    }

    /**
     * Test fixture that reuses Google's {@link TokenVerifier}
     * with a pinned public key. Production's
     * {@code GoogleAuthenticationProvider} uses the same
     * verifier with Google's published JWKS; the cryptographic
     * path is identical — only the JWKS fetch is
     * short-circuited. Same three-segment JWT shape check as
     * {@code GoogleAuthenticationProvider.supports}, same
     * typed-exception mapping in {@code verify}.
     */
    static final class TestGoogleAuthenticationProvider
            implements AuthenticationProvider {

        private final TokenVerifier verifier;

        TestGoogleAuthenticationProvider(PublicKey publicKey, String issuer) {
            try {
                this.verifier = TokenVerifier.newBuilder()
                    .setIssuer(issuer)
                    .setPublicKey(publicKey)
                    .build();
            } catch (Exception e) {
                throw new IllegalStateException(
                    "Cannot construct test TokenVerifier", e);
            }
        }

        @Override
        public String providerId() { return "google"; }

        @Override
        public boolean supports(String token) {
            if (token == null || token.isBlank()) return false;
            int first = token.indexOf('.');
            if (first <= 0) return false;
            int second = token.indexOf('.', first + 1);
            if (second <= first + 1) return false;
            return token.indexOf('.', second + 1) < 0
                && second < token.length() - 1;
        }

        @Override
        public AuthenticatedUser verify(String token) {
            if (!supports(token)) {
                throw new InvalidTokenException(
                    "Token is not a well-formed Google ID token");
            }
            JsonWebSignature signature;
            try {
                signature = verifier.verify(token);
            } catch (TokenVerifier.VerificationException e) {
                String msg = e.getMessage() == null
                    ? "" : e.getMessage().toLowerCase();
                if (msg.contains("expire")) {
                    throw new TokenExpiredException(
                        "Google ID token has expired", e);
                }
                throw new InvalidTokenException(
                    "Google ID token verification failed", e);
            }
            JsonWebToken.Payload payload = signature.getPayload();
            return new AuthenticatedUser(
                payload.getSubject(),
                "google",
                (String) payload.get("email"),
                asBoolean(payload.get("email_verified")),
                (String) payload.get("name"),
                (String) payload.get("picture"),
                Map.of()
            );
        }

        private static Boolean asBoolean(Object value) {
            if (value instanceof Boolean b) return b;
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
}

