package com.example.expensetracker.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BudgetAlertEvent(UUID eventId, long userId, long categoryId, String categoryName,
        String month, BigDecimal spentAmount, BigDecimal limitAmount, Instant occurredAt) {}
