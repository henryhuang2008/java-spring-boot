package com.example.orderintake;

import com.zaxxer.hikari.HikariDataSource;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OrderCapacityConfiguration {
    private final int localWriteLimit;
    private final int localConnectionLimit;

    public OrderCapacityConfiguration(
            @Value("${orders.capacity.fleet-tps}") int fleetTps,
            @Value("${orders.capacity.fleet-connections}") int fleetConnections,
            @Value("${orders.capacity.max-replicas}") int maxReplicas) {
        if (maxReplicas < 1 || fleetTps < maxReplicas || fleetConnections < maxReplicas) {
            throw new IllegalArgumentException("Fleet budgets must provide at least one write and one connection per replica");
        }
        localWriteLimit = fleetTps / maxReplicas;
        localConnectionLimit = fleetConnections / maxReplicas;
    }

    @Bean
    public RateLimiter orderWriteRateLimiter() {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitForPeriod(localWriteLimit)
                .limitRefreshPeriod(Duration.ofSeconds(1))
                .timeoutDuration(Duration.ZERO)
                .build();
        return RateLimiter.of("order-writes", config);
    }

    @Bean
    public HikariDataSource dataSource(DataSourceProperties properties) {
        HikariDataSource dataSource = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        dataSource.setMaximumPoolSize(localConnectionLimit);
        return dataSource;
    }
}
