package com.flashdeal.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.redisson.api.RedissonClient;
import com.flashdeal.mapper.ProductMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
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
    @Autowired StringRedisTemplate cache;
    @Autowired RedissonClient redisson;
    @MockitoSpyBean ProductMapper products;

    @Test
    @Order(2)
    void productDetailUsesBloomFilterAndCache() throws Exception {
        long productId = jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class,
                "Test Flash Sale");
        var filter = redisson.<Long>getBloomFilter("flashdeal:bloom:product:ids");

        long rejectedId = Long.MAX_VALUE;
        assertFalse(filter.contains(rejectedId));
        clearInvocations(products);
        mvc.perform(get("/api/products/{id}", rejectedId)).andExpect(status().isNotFound());
        verify(products, never()).selectById(rejectedId);

        long missingId = Long.MAX_VALUE - 1;
        filter.add(missingId);
        String missingKey = "flashdeal:cache:product:" + missingId;
        cache.delete(missingKey);
        clearInvocations(products);
        mvc.perform(get("/api/products/{id}", missingId)).andExpect(status().isNotFound());
        mvc.perform(get("/api/products/{id}", missingId)).andExpect(status().isNotFound());
        verify(products, times(1)).selectById(missingId);
        assertEquals("NULL", cache.opsForValue().get(missingKey));
        long missingTtl = cache.getExpire(missingKey, TimeUnit.SECONDS);
        assertTrue(missingTtl > 0 && missingTtl <= 120);

        String productKey = "flashdeal:cache:product:" + productId;
        cache.delete(productKey);
        clearInvocations(products);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = IntStream.range(0, 8).mapToObj(index -> executor.submit(() ->
                    mvc.perform(get("/api/products/{id}", productId))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.stock").doesNotExist())))
                    .toList();
            for (var request : requests) {
                request.get();
            }
        }
        verify(products, times(1)).selectById(productId);
        long productTtl = cache.getExpire(productKey, TimeUnit.SECONDS);
        assertTrue(productTtl > 0 && productTtl <= 44 * 60);
        assertTrue(productTtl >= 29 * 60);
    }

    @Test
    @Order(3)
    void productDetailReturnsServiceUnavailableDuringRedisOutage() throws Exception {
        long productId = jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class,
                "Test Flash Sale");
        redis.stop();

        mvc.perform(get("/api/products/{id}", productId)).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/products")).andExpect(status().isOk());
    }

    @Test
    @Order(1)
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
