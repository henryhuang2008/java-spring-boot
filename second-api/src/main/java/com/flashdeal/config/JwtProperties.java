package com.flashdeal.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, String issuer, String audience, Duration lifetime) {
    public JwtProperties {
        if (secret == null || secret.isBlank() || issuer == null || issuer.isBlank()
                || audience == null || audience.isBlank() || lifetime == null
                || lifetime.isNegative() || lifetime.isZero()) {
            throw new IllegalArgumentException("Configure the JWT secret, issuer, audience, and lifetime.");
        }
    }

    @Override
    public String toString() {
        return "JwtProperties[secret=<redacted>, issuer=" + issuer
                + ", audience=" + audience + ", lifetime=" + lifetime + "]";
    }
}
