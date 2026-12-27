package com.example.expensetracker.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import com.jayway.jsonpath.JsonPath;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.cache.enabled=true")
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BudgetSummaryCacheIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void cacheSettings(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;
    private final CacheManager cacheManager;
    private final EntityManagerFactory entityManagerFactory;

    @Autowired
    BudgetSummaryCacheIT(MockMvc mvc, JdbcTemplate jdbc, CacheManager cacheManager,
                         EntityManagerFactory entityManagerFactory) {
        this.mvc = mvc;
        this.jdbc = jdbc;
        this.cacheManager = cacheManager;
        this.entityManagerFactory = entityManagerFactory;
    }

    @Test
    @Order(1)
    void cachesSummaryThenChangesRevisionAfterWrites() throws Exception {
        long ownerId = signIn(mvc, "cache-owner@example.invalid");
        long food = jdbc.queryForObject("INSERT INTO categories(name,user_id) VALUES ('Food',?) RETURNING id", Long.class, ownerId);
        mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories[0].spentAmount").value(0));
        String key = "user:" + ownerId + ":month:2025-12:revision:0";
        var cache = cacheManager.getCache("budgetSummary");
        org.junit.jupiter.api.Assertions.assertNotNull(cache.get(key));
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.categories[0].categoryId").value(food));
            org.junit.jupiter.api.Assertions.assertEquals(1, statistics.getPrepareStatementCount());
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
        mvc.perform(post("/api/expenses").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"amount\":12.50,\"description\":\"Lunch\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + food + "}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories[0].spentAmount").value(12.5));
        org.junit.jupiter.api.Assertions.assertNotNull(cache.get("user:" + ownerId + ":month:2025-12:revision:1"));
        mvc.perform(get("/api/budgets/summary").param("month", "2026-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories[0].spentAmount").value(0));
        org.junit.jupiter.api.Assertions.assertNotNull(cache.get("user:" + ownerId + ":month:2026-01:revision:1"));

        long otherId = signIn(mvc, "cache-other@example.invalid");
        mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories").isEmpty());
        org.junit.jupiter.api.Assertions.assertNotNull(cache.get("user:" + otherId + ":month:2025-12:revision:0"));
        org.junit.jupiter.api.Assertions.assertNotNull(cache.get("user:" + ownerId + ":month:2025-12:revision:1"));
    }

    @Test
    @Order(2)
    void revisionTracksAllWritePathsAndStaysScopedToOwner() throws Exception {
        long owner = signIn(mvc, "revision-owner@example.invalid");
        long other = jdbc.queryForObject("INSERT INTO users(email,password_hash,full_name,created_at) "
                + "VALUES ('revision-other@example.invalid','!','Other',now()) RETURNING id", Long.class);
        long otherRevision = revision(other);
        String categoryJson = mvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Food\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long category = ((Number) JsonPath.read(categoryJson, "$.id")).longValue();
        org.junit.jupiter.api.Assertions.assertEquals(1, revision(owner));

        mvc.perform(put("/api/budgets/2025-12/{id}", category).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100}")) .andExpect(status().isCreated());
        mvc.perform(put("/api/budgets/2025-12/{id}", category).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":90}")) .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(3, revision(owner));

        String expenseJson = mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":10,\"description\":\"Meal\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + category + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long expense = ((Number) JsonPath.read(expenseJson, "$.id")).longValue();
        mvc.perform(put("/api/expenses/{id}", expense).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":12,\"description\":\"Meal\",\"expenseDate\":\"2026-01-01\",\"categoryId\":" + category + "}"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/expenses/{id}", expense)).andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertEquals(6, revision(owner));

        mvc.perform(delete("/api/categories/{id}", category)).andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertEquals(6, revision(owner));
        org.junit.jupiter.api.Assertions.assertEquals(otherRevision, revision(other));
    }

    private long revision(long userId) {
        return jdbc.queryForObject("SELECT summary_revision FROM users WHERE id = ?", Long.class, userId);
    }

    @Test
    @Order(3)
    void summaryFallsBackToPostgresWhenRedisStops() throws Exception {
        signIn(mvc, "redis-fallback@example.invalid");
        redis.stop();
        mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories").isEmpty());
    }
}
