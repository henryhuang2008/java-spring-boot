package com.flashdeal.config;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class FixtureConfig {
    @Bean
    @Profile("local")
    ApplicationRunner localFixtures(JdbcTemplate jdbc, PasswordEncoder passwords) {
        return fixtures(jdbc, passwords, "demo", "demo@example.invalid",
                "Demo Flash Sale");
    }

    @Bean
    @Profile("test")
    ApplicationRunner testFixtures(JdbcTemplate jdbc, PasswordEncoder passwords) {
        return fixtures(jdbc, passwords, "testbuyer", "testbuyer@example.invalid",
                "Test Flash Sale");
    }

    private ApplicationRunner fixtures(JdbcTemplate jdbc, PasswordEncoder passwords,
                                       String username, String email, String productName) {
        return args -> {
            Integer buyers = jdbc.queryForObject("SELECT COUNT(*) FROM t_user WHERE username = ?",
                    Integer.class, username);
            if (buyers == 0) {
                jdbc.update("INSERT INTO t_user (username, email, password_hash) VALUES (?, ?, ?)",
                        username, email, passwords.encode("flashdeal-demo"));
            }
            Integer products = jdbc.queryForObject("SELECT COUNT(*) FROM t_product WHERE name = ?",
                    Integer.class, productName);
            if (products == 0) {
                Instant now = Instant.now();
                jdbc.update("INSERT INTO t_product (name, description, original_price, flash_price, stock, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        productName, "Profile fixture", new BigDecimal("29.99"),
                        new BigDecimal("19.99"), 20,
                        Timestamp.from(now.minus(1, ChronoUnit.HOURS)),
                        Timestamp.from(now.plus(1, ChronoUnit.DAYS)));
            }
        };
    }
}
