package com.example.multitenantaop.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.redis")
public record RedisEndpointProperties(String host, int port, Duration commandTimeout, int retryAttempts) {
    public RedisEndpointProperties {
        if (host == null || host.isBlank() || port < 1 || port > 65535 || commandTimeout == null
                || commandTimeout.isZero() || commandTimeout.isNegative() || retryAttempts < 0) {
            throw new IllegalArgumentException("Redis connection settings are invalid");
        }
    }
}
