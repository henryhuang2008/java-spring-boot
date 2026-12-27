package com.example.expensetracker.integration;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.notifications.transport=rabbit", "app.notifications.poll-delay=200"})
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RabbitBudgetAlertIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");
    private static final String rabbitPassword = UUID.randomUUID().toString();
    @Container
    static final GenericContainer<?> rabbit = new GenericContainer<>("rabbitmq:4-management-alpine")
            .withEnv("RABBITMQ_DEFAULT_USER", "test")
            .withEnv("RABBITMQ_DEFAULT_PASS", rabbitPassword)
            .withExposedPorts(5672);

    @DynamicPropertySource
    static void rabbitSettings(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", rabbit::getHost);
        registry.add("spring.rabbitmq.port", () -> rabbit.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "test");
        registry.add("spring.rabbitmq.password", () -> rabbitPassword);
    }

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbitTemplate;

    @Autowired
    RabbitBudgetAlertIT(MockMvc mvc, JdbcTemplate jdbc, RabbitTemplate rabbitTemplate) {
        this.mvc = mvc;
        this.jdbc = jdbc;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Test
    @Order(1)
    void outboxPublishesAndDuplicateBrokerDeliveryCreatesOneNotification() throws Exception {
        long userId = signIn(mvc, "rabbit-owner@example.invalid");
        long category = jdbc.queryForObject("INSERT INTO categories(name,user_id) VALUES ('Food',?) RETURNING id", Long.class, userId);
        mvc.perform(put("/api/budgets/2025-12/{id}", category).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":90.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + category + "}"))
                .andExpect(status().isCreated());
        awaitNotification(userId);
        UUID eventId = jdbc.queryForObject("SELECT event_id FROM budget_alert_events WHERE user_id = ?", UUID.class, userId);
        rabbitTemplate.convertAndSend("budget.alert.events", "budget.alert.q", eventId.toString());
        Thread.sleep(500);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, userId));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM budget_alert_events WHERE user_id = ? AND published_at IS NOT NULL", Integer.class, userId));
        jdbc.update("UPDATE budget_alert_events SET published_at = NULL WHERE event_id = ?", eventId);
        awaitPublished(eventId);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, userId));
        rabbitTemplate.convertAndSend("budget.alert.events", "budget.alert.q", "invalid-event-id");
        var dead = rabbitTemplate.receive("budget.alert.dead", 5000);
        org.junit.jupiter.api.Assertions.assertNotNull(dead);
    }

    @Test
    @Order(2)
    void brokerOutageLeavesCommittedAlertPendingUntilRecovery() throws Exception {
        long userId = signIn(mvc, "rabbit-recovery@example.invalid");
        long category = jdbc.queryForObject("INSERT INTO categories(name,user_id) VALUES ('Food',?) RETURNING id", Long.class, userId);
        mvc.perform(put("/api/budgets/2025-12/{id}", category).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        rabbit.execInContainer("rabbitmqctl", "stop_app");
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":90.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + category + "}"))
                .andExpect(status().isCreated());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, userId));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM budget_alert_events WHERE user_id = ? AND published_at IS NULL", Integer.class, userId));
        rabbit.execInContainer("rabbitmqctl", "start_app");
        awaitNotification(userId);
    }

    private void awaitPublished(UUID eventId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            int count = jdbc.queryForObject("SELECT count(*) FROM budget_alert_events WHERE event_id = ? AND published_at IS NOT NULL", Integer.class, eventId);
            if (count == 1) { return; }
            Thread.sleep(100);
        }
        throw new AssertionError("Outbox event was not republished within 15 seconds.");
    }

    private void awaitNotification(long userId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            int count = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, userId);
            if (count == 1) { return; }
            Thread.sleep(100);
        }
        throw new AssertionError("Budget alert was not delivered within 15 seconds.");
    }
}
