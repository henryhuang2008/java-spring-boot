package com.flashdeal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.cache")
public record CacheProperties(int productTtlMinutes, int productJitterMinutes) {
    public CacheProperties {
        if (productTtlMinutes < 1 || productJitterMinutes < 1) {
            throw new IllegalArgumentException("Configure positive product cache TTL values.");
        }
    }
}
