package com.example.expensetracker.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.notifications")
public record NotificationProperties(String transport, Duration pollDelay, int retryAttempts, Duration retryDelay) {
    public NotificationProperties {
        if (!"local".equals(transport) && !"rabbit".equals(transport)) {
            throw new IllegalArgumentException("Notification transport must be local or rabbit.");
        }
        if (pollDelay == null || pollDelay.isNegative() || pollDelay.isZero()
                || retryAttempts < 1 || retryAttempts > 10
                || retryDelay == null || retryDelay.isNegative() || retryDelay.isZero()) {
            throw new IllegalArgumentException("Notification polling and retry settings must be positive.");
        }
    }
}
