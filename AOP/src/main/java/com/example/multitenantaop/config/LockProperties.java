package com.example.multitenantaop.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.lock")
public record LockProperties(Duration waitTime, Duration watchdog) {
    public LockProperties {
        if (waitTime == null || waitTime.isNegative() || watchdog == null || watchdog.isNegative()
                || watchdog.isZero()) {
            throw new IllegalArgumentException("Lock wait and watchdog durations must be valid");
        }
    }
}
