package com.example.expensetracker.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, String issuer, String audience, Duration lifetime) {
    public JwtProperties {
        if (secret == null || secret.isBlank() || issuer == null || issuer.isBlank()
                || audience == null || audience.isBlank() || lifetime == null
                || lifetime.compareTo(Duration.ofSeconds(1)) < 0 || lifetime.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("Configure JWT signing material, issuer, audience and a lifetime between 1 second and 1 hour.");
        }
    }

    @Override
    public String toString() {
        return "JwtProperties[secret=<redacted>, issuer=" + issuer + ", audience=" + audience + ", lifetime=" + lifetime + "]";
    }
}
