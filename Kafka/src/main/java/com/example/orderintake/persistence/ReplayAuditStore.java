package com.example.orderintake.persistence;

import com.example.orderintake.messaging.OrderTopics;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReplayAuditStore {
    private final JdbcTemplate jdbcTemplate;

    public ReplayAuditStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long requested(String operator, int partition, long offset, UUID orderId) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO order_replay_audit
                    (operator_name, dlt_topic, dlt_partition, dlt_offset, order_id)
                VALUES (?, ?, ?, ?, ?)
                RETURNING replay_id
                """, Long.class, operator, OrderTopics.DLT, partition, offset, orderId);
        if (id == null) {
            throw new IllegalStateException("Replay audit insert returned no ID");
        }
        return id;
    }

    public void published(long replayId) {
        jdbcTemplate.update("""
                UPDATE order_replay_audit SET published_at = CURRENT_TIMESTAMP WHERE replay_id = ?
                """, replayId);
    }
}
