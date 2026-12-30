package orderintake.repository;

import orderintake.entity.OrderEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OrderStore {
    private final JdbcTemplate jdbcTemplate;

    public OrderStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean insertIfAbsent(OrderEntity order) {
        return jdbcTemplate.update(
                "INSERT INTO orders (order_id, payload) VALUES (?, CAST(? AS jsonb)) ON CONFLICT DO NOTHING",
                order.orderId(), order.payloadJson()) == 1;
    }

    public boolean payloadMatches(OrderEntity order) {
        Boolean matches = jdbcTemplate.queryForObject(
                "SELECT payload = CAST(? AS jsonb) FROM orders WHERE order_id = ?",
                Boolean.class, order.payloadJson(), order.orderId());
        return Boolean.TRUE.equals(matches);
    }
}
