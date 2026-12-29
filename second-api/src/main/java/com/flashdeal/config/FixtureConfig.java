package com.flashdeal.config;

import com.flashdeal.sql.SqlResourceLoader;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class FixtureConfig {
    private final SqlResourceLoader sql;

    public FixtureConfig(SqlResourceLoader sql) {
        this.sql = sql;
    }

    @Bean
    @Profile("local")
    @Order(0)
    ApplicationRunner localFixtures(JdbcTemplate jdbc, PasswordEncoder passwords) {
        return fixtures(jdbc, passwords, "demo", "demo@example.invalid",
                "Demo Flash Sale");
    }

    @Bean
    @Profile("test")
    @Order(0)
    ApplicationRunner testFixtures(JdbcTemplate jdbc, PasswordEncoder passwords) {
        return fixtures(jdbc, passwords, "testbuyer", "testbuyer@example.invalid",
                "Test Flash Sale");
    }

    private ApplicationRunner fixtures(JdbcTemplate jdbc, PasswordEncoder passwords,
                                       String username, String email, String productName) {
        return args -> {
            Integer buyers = jdbc.queryForObject(sql.load("fixtures/count-user.sql"), Integer.class, username);
            if (buyers == 0) {
                jdbc.update(sql.load("fixtures/insert-user.sql"),
                        username, email, passwords.encode("flashdeal-demo"));
            }
            Integer products = jdbc.queryForObject(sql.load("fixtures/count-product.sql"), Integer.class, productName);
            if (products == 0) {
                Instant now = Instant.now();
                jdbc.update(sql.load("fixtures/insert-product.sql"),
                        productName, "Profile fixture", new BigDecimal("29.99"),
                        new BigDecimal("19.99"), 20,
                        Timestamp.from(now.minus(1, ChronoUnit.HOURS)),
                        Timestamp.from(now.plus(1, ChronoUnit.DAYS)));
            }
        };
    }

}
