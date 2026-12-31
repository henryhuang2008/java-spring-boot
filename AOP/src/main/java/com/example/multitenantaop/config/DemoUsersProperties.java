package com.example.multitenantaop.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.users")
public record DemoUsersProperties(List<Account> accounts) {
    public DemoUsersProperties {
        accounts = List.copyOf(accounts);
        if (accounts.isEmpty()) {
            throw new IllegalArgumentException("At least one demo user is required");
        }
    }

    public record Account(String username, String passwordHash, List<String> tenants) {
        public Account {
            if (username == null || username.isBlank() || passwordHash == null
                    || !passwordHash.startsWith("{bcrypt}") || tenants == null || tenants.isEmpty()) {
                throw new IllegalArgumentException("Demo users need a username, bcrypt hash, and tenant membership");
            }
            tenants = List.copyOf(tenants);
        }
    }
}
