package com.archipelago.seashell.example.security;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Session G Act 1 IT — mirrors {@code PacificAtollSecurityIT}'s
 * 7-case catalogue on the seashell BFF. See
 * {@code dev-log/authentication/atoll-integration-session-g-act1-...md}.
 *
 * <p>Real-JWKS seam: {@code @Primary} test provider pins a test RSA
 * public key via {@code TokenVerifier.Builder#setPublicKey(PublicKey)}
 * (1.39.0), short-circuiting Google's JWKS HTTPS fetch while
 * preserving the production cryptographic path. Yields to the
 * framework's {@code @ConditionalOnMissingBean} guard.
 *
 * <p>Uses Testcontainers Postgres — same established pattern as
 * {@code ExampleApplicationIT} + {@code ShellPaginationControllerIT}.
 * The seashell BFF's JPA entities + Flyway migrations must be wired
 * for Hibernate's {@code ddl-auto: validate} to succeed at boot;
 * auth wiring is orthogonal but a live DataSource is required.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class SeashellSecurityIT {

    @Container
    @SuppressWarnings("resource") // managed by the @Testcontainers extension
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("seashell_island_example")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final String ISSUER = "accounts.google.com";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static PrivateKey testPrivateKey;
    private static PublicKey testPublicKey;

    @Autowired
    private MockMvc mockMvc;

    @BeforeAll
    static void generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        testPrivateKey = pair.getPrivate();
        testPublicKey = pair.getPublic();
    }

    @TestConfiguration
    static class MockAuthorizationServerConfig {
        @Bean
        @Primary
        AuthenticationProvider testGoogleAuthenticationProvider() {
            return new TestGoogleAuthenticationProvider(
                testPublicKey, ISSUER);
        }
    }

    // ---- 8-case catalogue (mirror of PacificAtollSecurityIT) ----

    @Test
    void missingAuthorization_onAuthMe_yieldsUnauthenticated401()
            throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized())
            .andReturn();
        String body = result.getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("\"error\":\"unauthenticated\""),
            "expected framework's unified 401 envelope, got: " + body);
    }

    @Test
    void malformedBearer_onAuthMe_yieldsTokenInvalid() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer not-a-jwt"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.reason").value("token_invalid"));
    }

    @Test
    void expiredJwt_onAuthMe_yieldsTokenExpired() throws Exception {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("sub", "u-1");
        claims.put("email", "u@example.com");
        claims.put("email_verified", Boolean.TRUE);
        claims.put("exp", Instant.now().getEpochSecond() - 60);
        String expired = signJwt(claims);
        mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + expired))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.reason").value("token_expired"));
    }
@Test
    void wrongKeySignature_onAuthMe_yieldsTokenInvalid() throws Exception {
        // Sign with a freshly generated keypair whose public key is
        // NOT shared with the test provider.
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair other = gen.generateKeyPair();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("sub", "u-2");
        claims.put("exp", Instant.now().getEpochSecond() + 600);
        String badJwt = signJwtWith(other.getPrivate(), claims);
        mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + badJwt))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.reason").value("token_invalid"));
    }

    @Test
    void validJwt_onAuthMe_yields200AndUserFields() throws Exception {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("sub", "u-1");
        claims.put("email", "u@example.com");
        claims.put("email_verified", Boolean.TRUE);
        claims.put("name", "Test User");
        claims.put("picture", "https://example.com/p.png");
        claims.put("exp", Instant.now().getEpochSecond() + 600);
        String token = signJwt(claims);
        mockMvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value("u-1"))
            .andExpect(jsonPath("$.provider").value("google"))
            .andExpect(jsonPath("$.email").value("u@example.com"));
    }

    /**
     * (6) Valid JWT on a representative seashell-authenticated route.
     * Substitutes pac-atoll's {@code /api/atoll/remotes} case —
     * seashell has no cold-load manifest, so we hit an example
     * route the seashell SPA actually consumes.
     */
    @Test
    void validJwt_onAuthenticatedSeashellRoute_yields200()
            throws Exception {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("sub", "u-1");
        claims.put("email", "u@example.com");
        claims.put("exp", Instant.now().getEpochSecond() + 600);
        String token = signJwt(claims);
        mockMvc.perform(get("/api/hello")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
    }

    /**
     * (7) PermitAll sanity. Uses springdoc's {@code /v3/api-docs}
     * (on the BFF classpath via archipelago.spring-service-openapi) —
     * not {@code /actuator/health}, which isn't on seashell's BFF
     * classpath; the route doesn't resolve.
     */
    @Test
    void anonymous_onOpenApiDocs_yields200() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk());
    }

    @Test
    void anonymous_onGoogleAuthConfig_yields200AndClientIdField()
            throws Exception {
        // Session I: GET /api/auth/google/config is permitAll so
        // the standalone SPA's <GoogleAuthProvider> entry point
        // can mount before sign-in (the SPA needs the clientId
        // as a mount-time prop). The endpoint was previously at
        // /api/atoll/config (Session E under :core:spring:atoll);
        // Session I moved it to :core:spring:authentication:google
        // for provider-isolation, replacing the pre-I baked-const
        // design from the master plan's (b2) standalone fallback.
        // The OAuth client id is public-by-design (only
        // client_secret is sensitive); the framework never binds
        // a secret to this path.
        MvcResult result =
            mockMvc.perform(get("/api/auth/google/config"))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        assertTrue(body.contains("googleClientId"),
            "Body should carry googleClientId field; got: " + body);
    }

    // ---- helpers ----

    private static String signJwt(Map<String, Object> claims) throws Exception {
        return signJwtWith(testPrivateKey, claims);
    }

    private static String signJwtWith(
            PrivateKey key, Map<String, Object> claims) throws Exception {
        String header = b64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
        String payload = b64(encodePayload(claims));
        String signingInput = header + "." + payload;
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
        String sig = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(signature.sign());
        return signingInput + "." + sig;
    }

    private static String encodePayload(Map<String, Object> claims) {
        // LinkedHashMap preserves insertion order; the verifier
        // decodes by claim name, not position. `exp` is emitted
        // as a JSON number (Long) — Google TokenVerifier parses
        // `JsonWebToken$Payload.expirationTimeSeconds` as Long and
        // throws IllegalArgumentException on string-encoded numbers.
        try {
            return MAPPER.writeValueAsString(new LinkedHashMap<>(claims));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot encode JWT payload", e);
        }
    }

    private static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

// ---- test fixture (near-clone of PacificAtollSecurityIT) ----

    /**
     * Test fixture reusing Google's {@link TokenVerifier} with a
     * pinned public key. Production's
     * {@code GoogleAuthenticationProvider} uses the same verifier
     * with Google's published JWKS; only the JWKS fetch is
     * short-circuited.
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

        @Override public String providerId() { return "google"; }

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
