package com.flashdeal.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class OrderHistoryIT {
    @Container
    @ServiceConnection
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("flashdeal");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", redis::getHost);
        properties.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired ObjectMapper json;

    @Test
    void productPagesAndOrderHistoryUseTheAuthenticatedBuyer() throws Exception {
        long firstBuyer = jdbc.queryForObject("SELECT id FROM t_user WHERE username = ?", Long.class, "testbuyer");
        jdbc.update("INSERT INTO t_user (username, email, password_hash) VALUES (?, ?, ?)",
                "otherbuyer", "otherbuyer@example.invalid", passwords.encode("other-pass"));
        long secondBuyer = jdbc.queryForObject("SELECT id FROM t_user WHERE username = ?", Long.class, "otherbuyer");

        long firstProduct = jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class, "Test Flash Sale");
        jdbc.update("INSERT INTO t_product (name, original_price, flash_price, stock, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?)",
                "Second Test Sale", new BigDecimal("40.00"), new BigDecimal("25.00"), 10,
                Timestamp.valueOf(LocalDateTime.now().minusHours(1)),
                Timestamp.valueOf(LocalDateTime.now().plusHours(1)));
        long secondProduct = jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class, "Second Test Sale");

        jdbc.update("INSERT INTO t_order (order_no, user_id, product_id, order_amount, created_at) VALUES (?, ?, ?, ?, ?)",
                "buyer-first", firstBuyer, firstProduct, new BigDecimal("19.99"),
                Timestamp.valueOf("2025-01-01 00:00:00"));
        jdbc.update("INSERT INTO t_order (order_no, user_id, product_id, order_amount, created_at) VALUES (?, ?, ?, ?, ?)",
                "buyer-second", firstBuyer, secondProduct, new BigDecimal("22.00"),
                Timestamp.valueOf("2025-01-02 00:00:00"));
        jdbc.update("INSERT INTO t_order (order_no, user_id, product_id, order_amount, created_at) VALUES (?, ?, ?, ?, ?)",
                "other-buyer", secondBuyer, firstProduct, new BigDecimal("19.99"),
                Timestamp.valueOf("2025-01-03 00:00:00"));

        mvc.perform(get("/api/products").param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.records[0].name").value("Second Test Sale"))
                .andExpect(jsonPath("$.records[0].stock").doesNotExist());

        String firstToken = login("testbuyer", "flashdeal-demo");
        mvc.perform(get("/api/orders/me").header("Authorization", "Bearer " + firstToken)
                        .param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.records[0].orderNo").value("buyer-second"))
                .andExpect(jsonPath("$.records[0].productName").value("Second Test Sale"))
                .andExpect(jsonPath("$.records[0].orderAmount").value(22.0));
        mvc.perform(get("/api/orders/me").header("Authorization", "Bearer " + firstToken)
                        .param("page", "2").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records[0].orderNo").value("buyer-first"));

        String secondToken = login("otherbuyer", "other-pass");
        mvc.perform(get("/api/orders/me").header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.records[0].orderNo").value("other-buyer"));
        mvc.perform(get("/api/orders/me")).andExpect(status().isUnauthorized());
    }

    private String login(String username, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new Credentials(username, password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode token = json.readTree(response);
        return token.get("accessToken").asText();
    }

    private record Credentials(String username, String password) {
    }
}
