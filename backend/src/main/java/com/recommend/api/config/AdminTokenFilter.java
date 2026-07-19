package com.recommend.api.config;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Protects console mutations when admin security is enabled. Local development
 * keeps it disabled; the Docker profile enables it and requires a secret.
 */
@Component
public class AdminTokenFilter extends OncePerRequestFilter {

    @Value("${recommendation.security.admin-enabled:false}")
    private boolean enabled;

    @Value("${recommendation.security.admin-token:}")
    private String adminToken;

    @PostConstruct
    void validateConfiguration() {
        if (enabled && (adminToken == null || adminToken.isBlank())) {
            throw new IllegalStateException("ADMIN_TOKEN must be set when admin security is enabled");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled) {
            return true;
        }
        String path = request.getRequestURI();
        boolean policyMutation = "POST".equals(request.getMethod()) && path.startsWith("/api/engine/policy/");
        boolean behaviorMutation = "POST".equals(request.getMethod()) && path.equals("/api/recommend/behavior");
        boolean profileRead = "GET".equals(request.getMethod()) && path.startsWith("/api/recommend/user/");
        return !(policyMutation || behaviorMutation || profileRead);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String provided = request.getHeader("X-Admin-Token");
        if (provided != null && MessageDigest.isEqual(
                adminToken.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":401,\"error\":\"UNAUTHORIZED\",\"message\":\"Valid X-Admin-Token required\"}");
    }
}
