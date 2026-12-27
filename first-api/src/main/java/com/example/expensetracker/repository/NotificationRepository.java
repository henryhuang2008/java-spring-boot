package com.example.expensetracker.repository;

import com.example.expensetracker.dto.NotificationResponse;
import com.example.expensetracker.service.BudgetAlertEvent;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationRepository {
    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void insert(BudgetAlertEvent event) {
        jdbc.sql("""
                INSERT INTO notifications(event_id,user_id,category_id,category_name,month_year,
                    spent_amount,limit_amount,occurred_at)
                VALUES (:eventId,:userId,:categoryId,:categoryName,:month,:spent,:limit,:occurred)
                ON CONFLICT DO NOTHING
                """).param("eventId", event.eventId()).param("userId", event.userId())
                .param("categoryId", event.categoryId()).param("categoryName", event.categoryName())
                .param("month", event.month()).param("spent", event.spentAmount())
                .param("limit", event.limitAmount()).param("occurred", Timestamp.from(event.occurredAt()))
                .update();
    }

    public long count(long userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :userId")
                .param("userId", userId).query(Long.class).single();
    }

    public List<NotificationResponse> list(long userId, int page, int size) {
        return jdbc.sql("""
                SELECT id,category_id,category_name,month_year,spent_amount,limit_amount,occurred_at,read_at
                FROM notifications WHERE user_id = :userId ORDER BY id DESC LIMIT :limit OFFSET :offset
                """).param("userId", userId).param("limit", size).param("offset", (long) page * size)
                .query((rs, number) -> new NotificationResponse(rs.getLong("id"), rs.getLong("category_id"),
                        rs.getString("category_name"), rs.getString("month_year"),
                        rs.getBigDecimal("spent_amount"), rs.getBigDecimal("limit_amount"),
                        rs.getTimestamp("occurred_at").toInstant(),
                        rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant()))
                .list();
    }

    public int markRead(long id, long userId) {
        return jdbc.sql("""
                UPDATE notifications SET read_at = COALESCE(read_at, now())
                WHERE id = :id AND user_id = :userId
                """).param("id", id).param("userId", userId).update();
    }
}
