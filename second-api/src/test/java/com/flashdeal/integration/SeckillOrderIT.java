package com.flashdeal.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashdeal.mapper.ProductMapper;
import com.flashdeal.mapper.OrderMapper;
import com.flashdeal.service.OrderService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SeckillOrderIT {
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
    @Autowired ObjectMapper json;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired RedissonClient redisson;
    @Autowired ProductMapper products;
    @Autowired OrderService orderService;
    @MockitoSpyBean OrderMapper orders;

    @Test
    @Order(1)
    void commitsOneOrderAndPrefersDuplicateAfterSaleEnds() throws Exception {
        long buyerId = buyerId();
        resetLimit(buyerId);
        long productId = product(1, -3600, 3600);
        String token = token();

        mvc.perform(order(token, productId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").isNumber())
                .andExpect(jsonPath("$.orderAmount").value(19.99));
        jdbc.update("UPDATE t_product SET end_time = CURRENT_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE id = ?", productId);
        mvc.perform(order(token, productId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("/problems/duplicate-order"));
        assertEquals(0, stock(productId));
        assertEquals(1L, orderCount(productId));
    }

    @Test
    @Order(2)
    void classifiesSaleConflictsAndHonorsWindowBoundaries() throws Exception {
        long buyerId = buyerId();
        String token = token();
        long future = product(1, 3600, 7200);
        long ended = product(1, -7200, -3600);
        long empty = product(0, -3600, 3600);

        resetLimit(buyerId);
        mvc.perform(order(token, future)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("/problems/sale-not-started"));
        mvc.perform(order(token, ended)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("/problems/sale-ended"));
        mvc.perform(order(token, empty)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("/problems/sold-out"));
        resetLimit(buyerId);
        mvc.perform(order(token, Long.MAX_VALUE)).andExpect(status().isNotFound());

        LocalDateTime opening = LocalDateTime.of(2030, 1, 1, 0, 0);
        LocalDateTime closing = opening.plusHours(1);
        long boundaryProduct = product(2, 3600, 7200);
        jdbc.update("UPDATE t_product SET start_time = ?, end_time = ? WHERE id = ?",
                opening, closing, boundaryProduct);
        assertEquals(1, products.deductStock(boundaryProduct, opening));
        assertEquals(0, products.deductStock(boundaryProduct, closing));
        assertEquals(1, stock(boundaryProduct));
    }

    @Test
    @Order(3)
    void countsMalformedAttemptsInOneFixedWindow() throws Exception {
        long buyerId = buyerId();
        resetLimit(buyerId);
        String token = token();
        long firstProduct = product(1, -3600, 3600);
        long secondProduct = product(1, -3600, 3600);
        var malformed = post("/api/orders/seckill").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{}");

        mvc.perform(malformed).andExpect(status().isBadRequest());
        long initialTtl = redisTemplate.getExpire(limitKey(buyerId), TimeUnit.MILLISECONDS);
        mvc.perform(order(token, firstProduct)).andExpect(status().isCreated());
        mvc.perform(order(token, secondProduct)).andExpect(status().isCreated());
        long laterTtl = redisTemplate.getExpire(limitKey(buyerId), TimeUnit.MILLISECONDS);
        assertTrue(laterTtl <= initialTtl);
        mvc.perform(malformed).andExpect(status().isTooManyRequests())
                .andExpect(result -> assertTrue(Integer.parseInt(
                        result.getResponse().getHeader("Retry-After")) >= 1));
        Thread.sleep(5_100);
        mvc.perform(malformed).andExpect(status().isBadRequest());
    }

    @Test
    @Order(4)
    void lockTimeoutReturnsServiceUnavailable() throws Exception {
        long buyerId = buyerId();
        resetLimit(buyerId);
        long productId = product(1, -3600, 3600);
        var lock = redisson.getLock("flashdeal:lock:seckill:" + buyerId + ":" + productId);
        var acquired = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var holder = executor.submit(() -> {
                lock.lock();
                try {
                    acquired.countDown();
                    release.await();
                } finally {
                    lock.unlock();
                }
                return null;
            });
            assertTrue(acquired.await(5, TimeUnit.SECONDS));
            try {
                mvc.perform(order(token(), productId)).andExpect(status().isServiceUnavailable());
                assertEquals(1, stock(productId));
            } finally {
                release.countDown();
            }
            holder.get();
        }
    }

    @Test
    @Order(5)
    void rollsBackStockWhenOrderInsertFails() throws Exception {
        long buyerId = buyerId();
        resetLimit(buyerId);
        long productId = product(1, -3600, 3600);
        doThrow(new IllegalStateException("test insert failure")).when(orders)
                .insert(any(com.flashdeal.entity.Order.class));
        try {
            assertThrows(IllegalStateException.class, () -> orderService.create(buyerId, productId));
            assertEquals(1, stock(productId));
            assertEquals(0L, orderCount(productId));
        } finally {
            reset(orders);
        }
    }

    @Test
    @Order(6)
    void redisOutageRejectsTheOrder() throws Exception {
        String token = token();
        redis.stop();
        mvc.perform(order(token, 1L)).andExpect(status().isServiceUnavailable());
    }

    private long buyerId() {
        return jdbc.queryForObject("SELECT id FROM t_user WHERE username = ?", Long.class, "testbuyer");
    }

    private void resetLimit(long buyerId) {
        redisTemplate.delete(limitKey(buyerId));
    }

    private String limitKey(long buyerId) {
        return "flashdeal:ratelimit:seckill:" + buyerId;
    }

    private long product(int stock, long startOffsetSeconds, long endOffsetSeconds) {
        String name = "Sale " + UUID.randomUUID();
        jdbc.update("INSERT INTO t_product (name, original_price, flash_price, stock, start_time, end_time) "
                        + "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP(6) + INTERVAL ? SECOND, "
                        + "CURRENT_TIMESTAMP(6) + INTERVAL ? SECOND)",
                name, new BigDecimal("29.99"), new BigDecimal("19.99"), stock,
                startOffsetSeconds, endOffsetSeconds);
        return jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class, name);
    }

    private int stock(long productId) {
        return jdbc.queryForObject("SELECT stock FROM t_product WHERE id = ?", Integer.class, productId);
    }

    private long orderCount(long productId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM t_order WHERE product_id = ?", Long.class, productId);
    }

    private String token() throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"testbuyer\",\"password\":\"flashdeal-demo\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder order(String token, long productId) {
        return post("/api/orders/seckill").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{\"productId\":" + productId + "}");
    }
}
