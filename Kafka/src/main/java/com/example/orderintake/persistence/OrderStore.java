package com.example.orderintake.persistence;

import com.example.orderintake.OrderSubmission;
import com.example.orderintake.OrderSubmissionConflictException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OrderStore {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public OrderStore(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void createOrVerify(OrderSubmission submission) {
        String payload = toJson(submission);
        UUID orderId = submission.orderId();
        int inserted = jdbcTemplate.update(
                "INSERT INTO orders (order_id, payload) VALUES (?, CAST(? AS jsonb)) ON CONFLICT DO NOTHING",
                orderId, payload);

        if (inserted == 0) {
            Boolean matches = jdbcTemplate.queryForObject(
                    "SELECT payload = CAST(? AS jsonb) FROM orders WHERE order_id = ?",
                    Boolean.class, payload, orderId);
            if (!Boolean.TRUE.equals(matches)) {
                throw new OrderSubmissionConflictException(orderId);
            }
        }
    }

    private String toJson(OrderSubmission submission) {
        try {
            return objectMapper.writeValueAsString(submission);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Order submission cannot be serialized", exception);
        }
    }
}
