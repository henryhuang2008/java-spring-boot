package com.example.expensetracker.repository;

import com.example.expensetracker.service.BudgetAlertEvent;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BudgetAlertEventRepository {
    private final JdbcClient jdbc;

    public BudgetAlertEventRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public boolean insert(BudgetAlertEvent event) {
        return jdbc.sql("""
                INSERT INTO budget_alert_events(event_id,user_id,category_id,category_name,month_year,
                    spent_amount,limit_amount,occurred_at)
                VALUES (:eventId,:userId,:categoryId,:categoryName,:month,:spent,:limit,:occurred)
                ON CONFLICT (user_id,category_id,month_year) DO NOTHING
                """)
                .param("eventId", event.eventId()).param("userId", event.userId())
                .param("categoryId", event.categoryId()).param("categoryName", event.categoryName())
                .param("month", event.month()).param("spent", event.spentAmount())
                .param("limit", event.limitAmount()).param("occurred", Timestamp.from(event.occurredAt()))
                .update() == 1;
    }

    public Optional<BudgetAlertEvent> find(UUID eventId) {
        return jdbc.sql("""
                SELECT event_id,user_id,category_id,category_name,month_year,spent_amount,limit_amount,occurred_at
                FROM budget_alert_events WHERE event_id = :eventId
                """).param("eventId", eventId)
                .query((rs, row) -> new BudgetAlertEvent((UUID) rs.getObject("event_id"),
                        rs.getLong("user_id"), rs.getLong("category_id"), rs.getString("category_name"),
                        rs.getString("month_year"), rs.getBigDecimal("spent_amount"),
                        rs.getBigDecimal("limit_amount"), rs.getTimestamp("occurred_at").toInstant()))
                .optional();
    }

    public List<UUID> due() {
        return jdbc.sql("""
                SELECT event_id FROM budget_alert_events
                WHERE published_at IS NULL AND next_attempt_at <= now()
                ORDER BY next_attempt_at, occurred_at
                LIMIT 20 FOR UPDATE SKIP LOCKED
                """).query((rs, row) -> (UUID) rs.getObject("event_id")).list();
    }

    public void markPublished(UUID eventId) {
        jdbc.sql("UPDATE budget_alert_events SET published_at = now() WHERE event_id = :id")
                .param("id", eventId).update();
    }

    public void markFailed(UUID eventId) {
        jdbc.sql("""
                UPDATE budget_alert_events
                SET attempts = attempts + 1,
                    next_attempt_at = now() + make_interval(secs => LEAST(60, 1 << LEAST(attempts, 6)))
                WHERE event_id = :id
                """).param("id", eventId).update();
    }
}
