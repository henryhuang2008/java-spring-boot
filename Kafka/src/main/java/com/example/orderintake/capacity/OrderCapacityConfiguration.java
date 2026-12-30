package com.example.orderintake.capacity;

import com.zaxxer.hikari.HikariDataSource;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OrderCapacityConfiguration {
    private final int localConnectionLimit;

    public OrderCapacityConfiguration(
            @Value("${orders.capacity.fleet-connections}") int fleetConnections,
            @Value("${orders.capacity.max-replicas}") int maxReplicas) {
        if (maxReplicas < 1 || fleetConnections < maxReplicas) {
            throw new IllegalArgumentException("Connection budget must provide at least one connection per replica");
        }
        localConnectionLimit = fleetConnections / maxReplicas;
    }

    @Bean
    public RateLimiterRegistry orderWriteRateLimiterRegistry() {
        RateLimiterRegistry registry = RateLimiterRegistry.ofDefaults();
        registry.rateLimiter("order-writes");
        return registry;
    }

    @Bean
    public HikariDataSource dataSource(DataSourceProperties properties) {
        HikariDataSource dataSource = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        dataSource.setMaximumPoolSize(localConnectionLimit);
        dataSource.setConnectionTimeout(Duration.ofSeconds(5).toMillis());
        return dataSource;
    }
}
