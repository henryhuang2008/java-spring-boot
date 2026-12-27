package com.example.expensetracker.dto;

import java.math.BigDecimal;
import java.time.Instant;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(example = "{\"id\":1,\"categoryId\":2,\"categoryName\":\"Food\",\"month\":\"2025-12\",\"spentAmount\":90.00,\"limitAmount\":100.00,\"occurredAt\":\"2025-12-31T12:00:00Z\",\"readAt\":null}")
public record NotificationResponse(long id, long categoryId, String categoryName, String month,
        BigDecimal spentAmount, BigDecimal limitAmount, Instant occurredAt, Instant readAt) {}
