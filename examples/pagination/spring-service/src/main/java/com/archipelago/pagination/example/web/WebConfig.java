package com.archipelago.pagination.example.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Minimal CORS configuration for the example BFF.
 *
 * <p>The static OpenAPI spec generator
 * ({@code archipelago.spring-service-openapi}) does not need
 * CORS — it runs in a forked child JVM that talks to the BFF
 * via direct HTTP. But the React UI dev server (Vite, default
 * port 5173) is a different origin from the BFF
 * (default port 8080), and the generated SDK's Fetch calls
 * to {@code /api/**} will be blocked by the browser without
 * CORS headers on the response.
 *
 * <p>The Vite dev server is also configured with a
 * {@code server.proxy['/api']} → {@code http://localhost:8080}
 * mapping (see {@code vite.config.ts}) which sidesteps CORS
 * entirely for the dev workflow. This CORS configuration is
 * the fallback for production-ish scenarios (a deployed
 * UI on a different origin from the BFF) and for any
 * developer who disables the Vite proxy.
 *
 * <p>Only {@code /api/**} is exposed (the BFF's REST surface).
 * Actuator endpoints, the Springdoc UI, and the OpenAPI spec
 * itself are intentionally NOT in the CORS allow-list —
 * those are server-to-server or developer-internal URLs.
 *
 * <p>Allow-list is open (any origin) because this is an
 * example BFF; production deployments would scope this to
 * the actual UI origin.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
            .allowedOriginPatterns("*")
            .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            .allowedHeaders("*")
            .allowCredentials(false)
            .maxAge(3600);
    }
}