package com.flashdeal.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(int maxRequests, Duration window) {
    public RateLimitProperties {
        if (maxRequests < 1 || window == null || window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("Configure a positive rate limit and window.");
        }
    }
}
