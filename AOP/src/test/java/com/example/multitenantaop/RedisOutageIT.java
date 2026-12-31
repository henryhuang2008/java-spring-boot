package com.example.multitenantaop;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RedisOutageIT {
    @Container
    static final PostgreSQLContainer tenantA = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("aop_tenant_a");

    @Container
    static final PostgreSQLContainer tenantB = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("aop_tenant_b");

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.tenants.databases.tenant-a.jdbc-url", tenantA::getJdbcUrl);
        registry.add("app.tenants.databases.tenant-a.username", tenantA::getUsername);
        registry.add("app.tenants.databases.tenant-a.password", tenantA::getPassword);
        registry.add("app.tenants.databases.tenant-b.jdbc-url", tenantB::getJdbcUrl);
        registry.add("app.tenants.databases.tenant-b.username", tenantB::getUsername);
        registry.add("app.tenants.databases.tenant-b.password", tenantB::getPassword);
        registry.add("DB_PASSWORD", tenantA::getPassword);
        registry.add("DEMO_A_PASSWORD_HASH", () -> "{bcrypt}" + new BCryptPasswordEncoder().encode("alice-test"));
        registry.add("DEMO_B_PASSWORD_HASH", () -> "{bcrypt}" + new BCryptPasswordEncoder().encode("bob-test"));
        registry.add("app.redis.host", redis::getHost);
        registry.add("app.redis.port", () -> redis.getMappedPort(6379));
        registry.add("app.lock.wait-time", () -> "150ms");
        registry.add("app.redis.command-timeout", () -> "1s");
        registry.add("app.redis.retry-attempts", () -> 0);
    }

    @Autowired MockMvc mvc;

    @Test
    void redisOutageFailsClosedWithoutChangingData() throws Exception {
        String authorization = "Basic " + Base64.getEncoder().encodeToString(
                "alice:alice-test".getBytes(StandardCharsets.UTF_8));
        mvc.perform(post("/api/orders").header("Authorization", authorization)
                .header("X-Tenant-Id", "tenant-a").contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":1,\"quantity\":2}"))
                .andExpect(status().isCreated());

        redis.execInContainer("redis-cli", "CLIENT", "PAUSE", "6000", "ALL");
        var response = mvc.perform(post("/api/orders/1/reserve")
                .header("Authorization", authorization).header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isServiceUnavailable()).andReturn().getResponse();
        assertFalse(response.getContentAsString().contains("redis://"));
        assertFalse(response.getContentAsString().contains("jdbc:"));
        assertFalse(response.getContentAsString().contains("alice-test"));
        assertFalse(response.getContentAsString().contains("lock:v1:"));
        assertFalse(response.getContentAsString().contains("productId"));

        try (var connection = DriverManager.getConnection(tenantA.getJdbcUrl(), tenantA.getUsername(), tenantA.getPassword());
             var statement = connection.createStatement()) {
            try (var rows = statement.executeQuery("SELECT status FROM orders WHERE id = 1")) {
                rows.next();
                assertEquals("DRAFT", rows.getString(1));
            }
            try (var rows = statement.executeQuery("SELECT available FROM inventory WHERE product_id = 1")) {
                rows.next();
                assertEquals(10, rows.getInt(1));
            }
            try (var rows = statement.executeQuery("SELECT COUNT(*) FROM audit_event")) {
                rows.next();
                assertEquals(0, rows.getInt(1));
            }
        }
    }
}
