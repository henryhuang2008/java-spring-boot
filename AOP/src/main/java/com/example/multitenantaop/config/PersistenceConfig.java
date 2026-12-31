package com.example.multitenantaop.config;

import java.util.Map;
import javax.sql.DataSource;
import com.example.multitenantaop.tenancy.TenantRoutingDataSource;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@Configuration
@EnableTransactionManagement(order = 100)
public class PersistenceConfig {
    @Bean
    HikariDataSource tenantADataSource(TenantProperties properties) {
        return pool(properties.databases().get("tenant-a"), properties.maximumPoolSize(), "tenant-a");
    }

    @Bean
    HikariDataSource tenantBDataSource(TenantProperties properties) {
        return pool(properties.databases().get("tenant-b"), properties.maximumPoolSize(), "tenant-b");
    }

    @Bean
    @Primary
    DataSource dataSource(@Qualifier("tenantADataSource") HikariDataSource tenantA,
                          @Qualifier("tenantBDataSource") HikariDataSource tenantB) {
        TenantRoutingDataSource routing = new TenantRoutingDataSource();
        routing.setTargetDataSources(Map.of("tenant-a", tenantA, "tenant-b", tenantB));
        routing.setDefaultTargetDataSource(tenantA);
        routing.setLenientFallback(false);
        routing.afterPropertiesSet();
        return routing;
    }

    @Bean
    FlywayMigrationStrategy tenantMigrations(@Qualifier("tenantBDataSource") DataSource tenantB) {
        return primaryFlyway -> {
            primaryFlyway.migrate();
            Flyway.configure().dataSource(tenantB).load().migrate();
        };
    }

    private HikariDataSource pool(TenantProperties.Database database, int maximumPoolSize, String name) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(database.jdbcUrl());
        config.setUsername(database.username());
        config.setPassword(database.password());
        config.setMaximumPoolSize(maximumPoolSize);
        config.setPoolName(name);
        return new HikariDataSource(config);
    }
}
