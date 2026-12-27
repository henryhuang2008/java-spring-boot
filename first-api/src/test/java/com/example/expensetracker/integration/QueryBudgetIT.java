package com.example.expensetracker.integration;

import com.example.expensetracker.entity.Expense;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class QueryBudgetIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;
    private final EntityManagerFactory entityManagerFactory;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final com.example.expensetracker.service.BudgetAlertService alerts;
    private Long ownerId;
    private Long otherId;

    @Autowired
    QueryBudgetIT(MockMvc mvc, JdbcTemplate jdbc, EntityManagerFactory entityManagerFactory,
                  org.springframework.transaction.PlatformTransactionManager transactionManager,
                  com.example.expensetracker.service.BudgetAlertService alerts) {
        this.mvc = mvc;
        this.jdbc = jdbc;
        this.entityManagerFactory = entityManagerFactory;
        this.transactionManager = transactionManager;
        this.alerts = alerts;
    }

    @BeforeEach
    void resetTestData() throws Exception {
        jdbc.update("DELETE FROM notifications");
        jdbc.update("DELETE FROM budget_alert_events");
        jdbc.update("DELETE FROM budgets");
        jdbc.update("DELETE FROM expenses");
        jdbc.update("DELETE FROM categories");
        jdbc.update("DELETE FROM users");
        ownerId = signIn(mvc, "owner@example.invalid");
        otherId = jdbc.queryForObject("INSERT INTO users(email,password_hash,full_name,created_at) "
                + "VALUES ('other@example.invalid','!','Other',now()) RETURNING id", Long.class);
    }

    @Test
    void filtersAndPagesAreStableAndUserScoped() throws Exception {
        Long food = category(ownerId, "Food");
        Long travel = category(ownerId, "Travel");
        Long otherCategory = category(otherId, "Hidden");
        Long first = expense(ownerId, food, "2025-12-30", "1.00");
        Long second = expense(ownerId, food, "2025-12-30", "2.00");
        Long third = expense(ownerId, travel, "2025-12-31", "3.00");
        expense(otherId, otherCategory, "2025-12-31", "999.00");

        mvc.perform(get("/api/expenses").param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(third))
                .andExpect(jsonPath("$.content[1].id").value(second))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/expenses").param("size", "2").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(first));
        mvc.perform(get("/api/expenses").param("categoryId", food.toString())
                        .param("startDate", "2025-12-30").param("endDate", "2025-12-30"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(second));
        mvc.perform(get("/api/expenses").param("startDate", "2026-01-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());
        mvc.perform(get("/api/expenses").param("categoryId", otherCategory.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidInputsUseProblemDetails() throws Exception {
        mvc.perform(get("/api/expenses").param("size", "101"))
                .andExpect(status().isBadRequest()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
        mvc.perform(get("/api/expenses").param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/expenses").param("categoryId", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/expenses").param("startDate", "not-a-date"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        mvc.perform(get("/api/expenses").param("startDate", "2025-12-31").param("endDate", "2025-12-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/expenses/1").contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1.00}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void budgetPutAndMonthlySummaryRespectMonthAndOwner() throws Exception {
        Long food = category(ownerId, "Food");
        Long idle = category(ownerId, "Idle");
        Long travel = category(ownerId, "Travel");
        Long otherCategory = category(otherId, "Hidden");
        expense(ownerId, food, "2025-11-30", "99.00");
        expense(ownerId, food, "2025-12-01", "10.25");
        expense(ownerId, food, "2025-12-31", "25.50");
        expense(ownerId, food, "2026-01-01", "50.00");
        expense(ownerId, travel, "2025-12-10", "8.00");
        expense(otherId, otherCategory, "2025-12-10", "999.00");
        jdbc.update("INSERT INTO budgets(month_year,limit_amount,category_id,user_id) VALUES ('2025-12',900,?,?)",
                otherCategory, otherId);

        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limitAmount\":50.00}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.limitAmount").value(50));
        Long budgetId = jdbc.queryForObject("SELECT id FROM budgets WHERE category_id = ?", Long.class, food);
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limitAmount\":30.00}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(budgetId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM budgets WHERE category_id = ?", Integer.class, food));
        mvc.perform(put("/api/budgets/2025-12/{id}", idle).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limitAmount\":20.00}")).andExpect(status().isCreated());

        mvc.perform(get("/api/budgets/summary").param("month", "2025-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.month").value("2025-12"))
                .andExpect(jsonPath("$.categories.length()").value(3))
                .andExpect(jsonPath("$.categories[0].categoryId").value(food))
                .andExpect(jsonPath("$.categories[0].spentAmount").value(35.75))
                .andExpect(jsonPath("$.categories[0].limitAmount").value(30))
                .andExpect(jsonPath("$.categories[0].remainingAmount").value(-5.75))
                .andExpect(jsonPath("$.categories[1].spentAmount").value(0))
                .andExpect(jsonPath("$.categories[1].remainingAmount").value(20))
                .andExpect(jsonPath("$.categories[2].spentAmount").value(8))
                .andExpect(jsonPath("$.categories[2].limitAmount").hasJsonPath())
                .andExpect(jsonPath("$.categories[2].limitAmount").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get("/api/budgets/summary").param("month", "2026-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories[0].spentAmount").value(50))
                .andExpect(jsonPath("$.categories[0].remainingAmount").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(delete("/api/categories/{id}", idle)).andExpect(status().isConflict());
    }

    @Test
    void jdbcExpenseBreakdownUsesMonthBoundariesAndAuthenticatedOwner() throws Exception {
        Long food = category(ownerId, "Food");
        Long travel = category(ownerId, "Travel");
        Long hidden = category(otherId, "Hidden");
        expense(ownerId, food, "2025-11-30", "100.00");
        expense(ownerId, food, "2025-12-01", "10.25");
        expense(ownerId, food, "2025-12-31", "25.50");
        expense(ownerId, travel, "2025-12-10", "8.00");
        expense(ownerId, food, "2026-01-01", "50.00");
        expense(otherId, hidden, "2025-12-10", "999.00");

        mvc.perform(get("/api/reports/expense-breakdown").param("month", "2025-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2025-12"))
                .andExpect(jsonPath("$.total").value(43.75))
                .andExpect(jsonPath("$.categories.length()").value(2))
                .andExpect(jsonPath("$.categories[0].categoryId").value(food))
                .andExpect(jsonPath("$.categories[0].categoryName").value("Food"))
                .andExpect(jsonPath("$.categories[0].amount").value(35.75))
                .andExpect(jsonPath("$.categories[1].categoryId").value(travel))
                .andExpect(jsonPath("$.categories[1].amount").value(8));
        mvc.perform(get("/api/reports/expense-breakdown").param("month", "2026-02"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.categories").isEmpty());
        mvc.perform(get("/api/reports/expense-breakdown").param("month", "2025-13"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        mvc.perform(get("/api/reports/expense-breakdown")).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/reports/expense-breakdown").param("month", "2025-12"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidBudgetsAndForeignCategoriesAreRejected() throws Exception {
        Long food = category(ownerId, "Food");
        Long hidden = category(otherId, "Hidden");
        mvc.perform(put("/api/budgets/2025-13/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":10}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/budgets/2025-01/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":0}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/budgets/2025-01/{id}", hidden).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":10}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/budgets/2025-01/999999").contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":10}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/budgets/summary").param("month", "2025-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/budgets/summary")).andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM budgets", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM budget_alert_events", Integer.class));
    }

    @Test
    void thresholdCreatesOneOwnedNotificationAfterCommit() throws Exception {
        Long food = category(ownerId, "Food");
        Long otherCategory = category(otherId, "Food");
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":89.99,\"description\":\"Meal\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + food + "}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":0.01,\"description\":\"Meal\",\"expenseDate\":\"2025-12-31\",\"categoryId\":" + food + "}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":10.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-31\",\"categoryId\":" + food + "}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].categoryName").value("Food"))
                .andExpect(jsonPath("$.content[0].spentAmount").value(90.00))
                .andExpect(jsonPath("$.content[0].limitAmount").value(100.00))
                .andExpect(jsonPath("$.content[0].readAt").value(org.hamcrest.Matchers.nullValue()));
        Long notificationId = jdbc.queryForObject("SELECT id FROM notifications WHERE user_id = ?", Long.class, ownerId);
        mvc.perform(patch("/api/notifications/{id}/read", notificationId)).andExpect(status().isNoContent());
        mvc.perform(patch("/api/notifications/{id}/read", notificationId)).andExpect(status().isNoContent());
        mvc.perform(patch("/api/notifications/999999/read")).andExpect(status().isNotFound());
        mvc.perform(get("/api/notifications").param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/notifications"))
                .andExpect(status().isUnauthorized());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, otherId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE category_id = ?", Integer.class, otherCategory));
        signIn(mvc, "notification-reader@example.invalid");
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(patch("/api/notifications/{id}/read", notificationId)).andExpect(status().isNotFound());
    }

    @Test
    void loweringBudgetCreatesAlertForExistingSpendingAndMonthIsScoped() throws Exception {
        Long food = category(ownerId, "Food");
        expense(ownerId, food, "2025-11-30", "100.00");
        expense(ownerId, food, "2025-12-01", "45.00");
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        mvc.perform(get("/api/notifications")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":50.00}")).andExpect(status().isOk());
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].spentAmount").value(45.00))
                .andExpect(jsonPath("$.content[0].month").value("2025-12"));
    }

    @Test
    void simultaneousExpensesTogetherCrossThresholdOnce() throws Exception {
        Long food = category(ownerId, "Food");
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        var first = post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":45.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-01\",\"categoryId\":" + food + "}");
        var second = post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":45.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-02\",\"categoryId\":" + food + "}");
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var one = executor.submit(() -> { start.await(); return mvc.perform(first).andReturn().getResponse().getStatus(); });
            var two = executor.submit(() -> { start.await(); return mvc.perform(second).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertEquals(201, one.get());
            assertEquals(201, two.get());
        }
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].spentAmount").value(90.00));
    }

    @Test
    void movingExpenseIntoBudgetMonthCreatesAlert() throws Exception {
        Long food = category(ownerId, "Food");
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        String created = mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":90.00,\"description\":\"Meal\",\"expenseDate\":\"2026-01-01\",\"categoryId\":" + food + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long expenseId = ((Number) com.jayway.jsonpath.JsonPath.read(created, "$.id")).longValue();
        mvc.perform(get("/api/notifications")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(put("/api/expenses/{id}", expenseId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":90.00,\"description\":\"Meal\",\"expenseDate\":\"2025-12-31\",\"categoryId\":" + food + "}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].month").value("2025-12"));
    }

    @Test
    void rolledBackExpenseAndAlertProduceNoNotification() throws Exception {
        Long food = category(ownerId, "Food");
        mvc.perform(put("/api/budgets/2025-12/{id}", food).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitAmount\":100.00}")).andExpect(status().isCreated());
        var transaction = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                transaction.executeWithoutResult(status -> {
                    alerts.lockOwner(ownerId);
                    expense(ownerId, food, "2025-12-01", "90.00");
                    alerts.evaluate(ownerId, food, "Food", java.time.YearMonth.of(2025, 12));
                    throw new IllegalStateException("Force rollback after alert evaluation");
                }));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM budget_alert_events WHERE user_id = ?", Integer.class, ownerId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, ownerId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM expenses WHERE user_id = ?", Integer.class, ownerId));
    }


    @Test
    void fetchingCategoriesTogetherEliminatesNPlusOneQueries() {
        for (int i = 1; i <= 3; i++) {
            Long categoryId = category(ownerId, "Category " + i);
            expense(ownerId, categoryId, "2025-12-01", "10.00");
        }

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previouslyEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            try (var entityManager = entityManagerFactory.createEntityManager()) {
                var rows = entityManager.createQuery("select e from Expense e where e.user.id = :owner", Expense.class)
                        .setParameter("owner", ownerId).getResultList();
                assertEquals(3, rows.stream().map(row -> row.getCategory().getName()).toList().size());
            }
            assertEquals(4, statistics.getPrepareStatementCount());

            statistics.clear();
            try (var entityManager = entityManagerFactory.createEntityManager()) {
                var graph = entityManager.createEntityGraph(Expense.class);
                graph.addAttributeNodes("category");
                var rows = entityManager.createQuery("select e from Expense e where e.user.id = :owner", Expense.class)
                        .setParameter("owner", ownerId).setHint("jakarta.persistence.fetchgraph", graph).getResultList();
                assertEquals(3, rows.stream().map(row -> row.getCategory().getName()).toList().size());
            }
            assertEquals(1, statistics.getPrepareStatementCount());
        } finally {
            statistics.setStatisticsEnabled(previouslyEnabled);
        }
    }

    private Long category(Long user, String name) {
        return jdbc.queryForObject("INSERT INTO categories(name,user_id) VALUES (?,?) RETURNING id", Long.class, name, user);
    }

    private Long expense(Long user, Long category, String date, String amount) {
        return jdbc.queryForObject("INSERT INTO expenses(amount,description,expense_date,category_id,user_id) "
                + "VALUES (?::numeric,'Test expense',?::date,?,?) RETURNING id", Long.class, amount, date, category, user);
    }
}
