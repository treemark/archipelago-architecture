package com.archipelago.core.authentication.security;

import com.archipelago.core.authentication.exception.InvalidTokenException;
import com.archipelago.core.authentication.exception.TokenExpiredException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Uniform {@code 401} response writer. The framework's contract
 * for "what an unauthenticated request looks like on the wire."
 * Invoked by Spring Security whenever authentication fails or is
 * missing — either by {@link AuthenticationFilter} (after a token
 * validation failure) or by the {@code ExceptionTranslationFilter}
 * (when no {@code Authentication} is present in the
 * {@code SecurityContextHolder} and the request requires one).
 *
 * <p>Implements Spring Security's
 * {@code org.springframework.security.web.AuthenticationEntryPoint}
 * (referenced by FQN to avoid a name collision with this class).
 * The class name intentionally matches Spring Security's interface
 * name — this IS the framework's contract for what the entry
 * point looks like, not "one implementation among others." Consumer
 * override goes through
 * {@code @ConditionalOnMissingBean} on the
 * {@link AuthenticationAutoConfiguration} bean declaration.
 */
public class AuthenticationEntryPoint
    implements org.springframework.security.web.AuthenticationEntryPoint {

    /**
     * Request attribute key used by {@link AuthenticationFilter}
     * to communicate the specific failure reason to this entry
     * point. Value is one of {@link #REASON_TOKEN_EXPIRED},
     * {@link #REASON_TOKEN_INVALID}, or {@link #REASON_MISSING}.
     */
    public static final String REASON_ATTRIBUTE =
        AuthenticationEntryPoint.class.getName() + ".REASON";

    public static final String REASON_TOKEN_EXPIRED = "token_expired";
    public static final String REASON_TOKEN_INVALID = "token_invalid";
    public static final String REASON_MISSING = "missing";

    private final ObjectMapper objectMapper;

    public AuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
        HttpServletRequest request,
        HttpServletResponse response,
        AuthenticationException authException
    ) throws IOException {
        String reason = readReason(request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "unauthenticated");
        body.put("message", messageFor(reason));
        body.put("reason", reason);
        body.put("timestamp", Instant.now().toString());

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    /**
     * Derive the {@code reason} value from either the request
     * attribute set by the framework's filter (preferred) or the
     * Spring Security exception class. Defaults to {@code missing}
     * when nothing is set (which is the
     * {@code ExceptionTranslationFilter} path — unauthenticated
     * anonymous request to a protected resource).
     */
    private static String readReason(HttpServletRequest request) {
        Object attr = request.getAttribute(REASON_ATTRIBUTE);
        if (attr instanceof String s) {
            return s;
        }
        return REASON_MISSING;
    }

    /**
     * Map a reason code to a user-facing message. The messages
     * are deliberately generic — they help the SPA pick the
     * right recovery path (refresh vs. re-auth) without leaking
     * claim-level details that would help an attacker.
     */
    private static String messageFor(String reason) {
        return switch (reason) {
            case REASON_TOKEN_EXPIRED -> "Authentication token has expired";
            case REASON_TOKEN_INVALID -> "Authentication token is invalid";
            default -> "Authentication is required";
        };
    }

    /**
     * Convenience helper for {@link AuthenticationFilter} to set
     * the reason attribute before invoking
     * {@code AuthenticationEntryPoint}.
     */
    public static void recordReason(
        HttpServletRequest request,
        com.archipelago.core.authentication.exception.AuthenticationException exception
    ) {
        if (exception instanceof TokenExpiredException) {
            request.setAttribute(REASON_ATTRIBUTE, REASON_TOKEN_EXPIRED);
        } else if (exception instanceof InvalidTokenException) {
            request.setAttribute(REASON_ATTRIBUTE, REASON_TOKEN_INVALID);
        } else {
            request.setAttribute(REASON_ATTRIBUTE, REASON_TOKEN_INVALID);
        }
    }
}

