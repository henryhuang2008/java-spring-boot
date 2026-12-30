package com.example.orderintake.capacity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.List;

@Repository
public class CapacityStore {
    private final JdbcTemplate jdbcTemplate;

    public CapacityStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int desiredTps() {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT desired_tps FROM order_capacity WHERE id = 1", Integer.class);
        if (value == null) {
            throw new IllegalStateException("Fleet budget is missing");
        }
        return value;
    }

    public void updateDesiredTps(int desiredTps) {
        int updated = jdbcTemplate.update(
                "UPDATE order_capacity SET desired_tps = ?, updated_at = CURRENT_TIMESTAMP WHERE id = 1",
                desiredTps);
        if (updated != 1) {
            throw new IllegalStateException("Fleet budget is missing");
        }
    }

    public void recordApplied(String instanceId, int desiredTps, int localTps, Instant refreshedAt) {
        jdbcTemplate.update("""
                INSERT INTO order_capacity_applied (instance_id, desired_tps, local_tps, refreshed_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (instance_id) DO UPDATE SET
                    desired_tps = EXCLUDED.desired_tps,
                    local_tps = EXCLUDED.local_tps,
                    refreshed_at = EXCLUDED.refreshed_at
                """, instanceId, desiredTps, localTps, java.sql.Timestamp.from(refreshedAt));
    }

    public List<ReplicaBudget> recentReplicas() {
        return jdbcTemplate.query("""
                SELECT instance_id, desired_tps, local_tps, refreshed_at
                FROM order_capacity_applied
                WHERE refreshed_at > CURRENT_TIMESTAMP - INTERVAL '1 day'
                ORDER BY instance_id
                """, (result, row) -> new ReplicaBudget(
                result.getString("instance_id"),
                result.getInt("desired_tps"),
                result.getInt("local_tps"),
                result.getTimestamp("refreshed_at").toInstant()));
    }

    public record ReplicaBudget(String instanceId, int desiredTps, int localTps, Instant refreshedAt) {
    }
}
