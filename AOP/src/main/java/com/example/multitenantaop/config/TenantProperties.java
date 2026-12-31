package com.example.multitenantaop.config;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.tenants")
public record TenantProperties(Map<String, Database> databases, int maximumPoolSize) {
    public TenantProperties {
        databases = Map.copyOf(databases);
        if (!databases.containsKey("tenant-a") || !databases.containsKey("tenant-b")) {
            throw new IllegalArgumentException("Both tenant-a and tenant-b must be configured");
        }
        if (maximumPoolSize < 1) {
            throw new IllegalArgumentException("maximum-pool-size must be positive");
        }
    }

    public record Database(String jdbcUrl, String username, String password) {
        public Database {
            if (jdbcUrl == null || jdbcUrl.isBlank() || username == null || username.isBlank()
                    || password == null || password.isBlank()) {
                throw new IllegalArgumentException("Tenant database URL, username, and password are required");
            }
        }
    }
}
