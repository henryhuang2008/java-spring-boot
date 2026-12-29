package com.flashdeal.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashdeal.config.JwtProperties;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class SeckillConcurrencyIT {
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
    @Autowired JwtEncoder tokens;
    @Autowired JwtProperties jwt;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;

    @Test
    void twoHundredBuyersCannotOversellTwentyUnits() throws Exception {
        long productId = productWithStock(20);
        List<String> buyerTokens = createBuyers(200);

        List<Outcome> outcomes = runRequests(productId, buyerTokens, 200);

        assertEquals(20, statusCounts(outcomes).getOrDefault(201, 0L));
        assertEquals(180, statusCounts(outcomes).getOrDefault(409, 0L));
        assertInventory(productId, 20);
    }

    @Test
    void recordsOneThousandRequestBaselineForFiftyUnits() throws Exception {
        long productId = productWithStock(50);
        List<String> buyerTokens = createBuyers(1_000);
        long started = System.nanoTime();

        List<Outcome> outcomes = runHttpRequests(productId, buyerTokens, 100);

        long elapsedNanos = System.nanoTime() - started;
        assertEquals(1_000, outcomes.size());
        assertEquals(50, statusCounts(outcomes).getOrDefault(201, 0L));
        assertInventory(productId, 50);
        List<Long> latencies = outcomes.stream().map(Outcome::durationNanos).sorted().toList();
        Map<String, Object> baseline = new HashMap<>();
        baseline.put("environment", "HTTP localhost Spring Boot random port, MySQL 8.4 Testcontainer, Redis 7 Testcontainer, Java "
                + System.getProperty("java.version"));
        baseline.put("buyers", buyerTokens.size());
        baseline.put("initialStock", 50);
        baseline.put("requests", outcomes.size());
        baseline.put("responseCounts", statusCounts(outcomes));
        baseline.put("throughputPerSecond", outcomes.size() * 1_000_000_000.0 / elapsedNanos);
        baseline.put("p95Millis", percentileMillis(latencies, 0.95));
        baseline.put("p99Millis", percentileMillis(latencies, 0.99));
        baseline.put("finalStock", stock(productId));
        baseline.put("finalOrders", orderCount(productId));
        Path report = Path.of("target", "seckill-load-baseline.json");
        Files.createDirectories(report.getParent());
        json.writerWithDefaultPrettyPrinter().writeValue(report.toFile(), baseline);
    }

    private List<Outcome> runRequests(long productId, List<String> buyerTokens, int batchSize) throws Exception {
        List<Outcome> outcomes = new ArrayList<>(buyerTokens.size());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int first = 0; first < buyerTokens.size(); first += batchSize) {
                List<String> batch = buyerTokens.subList(first, Math.min(first + batchSize, buyerTokens.size()));
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Outcome>> requests = batch.stream().map(token -> executor.submit(() -> {
                    start.await();
                    long began = System.nanoTime();
                    int status = mvc.perform(post("/api/orders/seckill")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType("application/json")
                                    .content("{\"productId\":" + productId + "}"))
                            .andReturn().getResponse().getStatus();
                    return new Outcome(status, System.nanoTime() - began);
                })).toList();
                start.countDown();
                for (Future<Outcome> request : requests) {
                    outcomes.add(request.get());
                }
            }
        }
        return outcomes;
    }

    private List<Outcome> runHttpRequests(long productId, List<String> buyerTokens, int batchSize) throws Exception {
        List<Outcome> outcomes = new ArrayList<>(buyerTokens.size());
        URI endpoint = URI.create("http://127.0.0.1:" + port + "/api/orders/seckill");
        String body = "{\"productId\":" + productId + "}";
        try (var client = HttpClient.newHttpClient(); var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int first = 0; first < buyerTokens.size(); first += batchSize) {
                List<String> batch = buyerTokens.subList(first, Math.min(first + batchSize, buyerTokens.size()));
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Outcome>> requests = batch.stream().map(token -> executor.submit(() -> {
                    HttpRequest request = HttpRequest.newBuilder(endpoint)
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                    start.await();
                    long began = System.nanoTime();
                    int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                    return new Outcome(status, System.nanoTime() - began);
                })).toList();
                start.countDown();
                for (Future<Outcome> request : requests) {
                    outcomes.add(request.get());
                }
            }
        }
        return outcomes;
    }

    private List<String> createBuyers(int count) {
        String prefix = "load-" + UUID.randomUUID().toString().substring(0, 8) + "-";
        jdbc.batchUpdate("INSERT INTO t_user (username, email, password_hash) VALUES (?, ?, ?)",
                IntStream.range(0, count).mapToObj(index -> new Object[]{
                        prefix + index, prefix + index + "@example.invalid", "unused-for-jwt-test"}).toList());
        List<Long> buyerIds = jdbc.queryForList(
                "SELECT id FROM t_user WHERE username LIKE ? ORDER BY id", Long.class, prefix + "%");
        assertEquals(count, buyerIds.size());
        Instant issuedAt = Instant.now();
        return buyerIds.stream().map(id -> {
            JwtClaimsSet claims = JwtClaimsSet.builder().issuer(jwt.issuer())
                    .audience(List.of(jwt.audience())).subject(id.toString())
                    .issuedAt(issuedAt).expiresAt(issuedAt.plus(jwt.lifetime())).build();
            return tokens.encode(JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        }).toList();
    }

    private long productWithStock(int initialStock) {
        String name = "Load Sale " + UUID.randomUUID();
        jdbc.update("INSERT INTO t_product (name, original_price, flash_price, stock, start_time, end_time) "
                        + "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP(6) - INTERVAL 1 HOUR, "
                        + "CURRENT_TIMESTAMP(6) + INTERVAL 1 HOUR)",
                name, new BigDecimal("29.99"), new BigDecimal("19.99"), initialStock);
        return jdbc.queryForObject("SELECT id FROM t_product WHERE name = ?", Long.class, name);
    }

    private Map<Integer, Long> statusCounts(List<Outcome> outcomes) {
        Map<Integer, Long> counts = new HashMap<>();
        for (Outcome outcome : outcomes) {
            counts.merge(outcome.status(), 1L, Long::sum);
        }
        return counts;
    }

    private void assertInventory(long productId, int initialStock) {
        assertEquals(0, stock(productId));
        assertEquals(initialStock, orderCount(productId));
        assertTrue(stock(productId) >= 0);
    }

    private int stock(long productId) {
        return jdbc.queryForObject("SELECT stock FROM t_product WHERE id = ?", Integer.class, productId);
    }

    private long orderCount(long productId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM t_order WHERE product_id = ?", Long.class, productId);
    }

    private double percentileMillis(List<Long> latencies, double percentile) {
        int position = Math.max(0, (int) Math.ceil(latencies.size() * percentile) - 1);
        return latencies.get(position) / 1_000_000.0;
    }

    private record Outcome(int status, long durationNanos) {
    }
}
