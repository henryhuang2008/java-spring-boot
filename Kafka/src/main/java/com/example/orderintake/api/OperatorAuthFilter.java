package com.example.orderintake.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class OperatorAuthFilter extends OncePerRequestFilter {
    private final Map<String, String> tokens;

    public OperatorAuthFilter(@Value("${orders.operator.tokens:}") String configuredTokens) {
        tokens = configuredTokens.isBlank() ? Map.of() : Arrays.stream(configuredTokens.split(","))
                .map(entry -> {
                    String[] pair = entry.split("=", 2);
                    if (pair.length != 2) {
                        throw new IllegalArgumentException("Operator tokens must use name=token entries");
                    }
                    return pair;
                })
                .collect(Collectors.toUnmodifiableMap(entry -> entry[0].trim(), entry -> entry[1].trim()));
        if (tokens.containsKey("") || tokens.values().stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Operator names and tokens must be nonblank");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/internal/") && !path.equals("/actuator/prometheus")) {
            chain.doFilter(request, response);
            return;
        }
        if (tokens.isEmpty()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        String supplied = request.getHeader("X-Operator-Token");
        if (supplied == null) {
            String authorization = request.getHeader("Authorization");
            if (authorization != null && authorization.startsWith("Bearer ")) {
                supplied = authorization.substring("Bearer ".length());
            }
        }
        if (supplied == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            if (MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8),
                    entry.getValue().getBytes(StandardCharsets.UTF_8))) {
                request.setAttribute("operatorName", entry.getKey());
                chain.doFilter(request, response);
                return;
            }
        }
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
