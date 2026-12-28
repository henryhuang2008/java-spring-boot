package com.example.expensetracker.config;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.exchange-rates")
public record ExchangeRateProperties(URI baseUrl, Duration timeout) {
    public ExchangeRateProperties {
        if (baseUrl == null || !"https".equalsIgnoreCase(baseUrl.getScheme())) {
            throw new IllegalArgumentException("Exchange rate base URL must use HTTPS.");
        }
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Exchange rate timeout must be positive.");
        }
    }
}
