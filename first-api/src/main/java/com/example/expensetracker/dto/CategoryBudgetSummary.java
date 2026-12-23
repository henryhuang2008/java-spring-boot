package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(example = "{\"categoryId\":1,\"categoryName\":\"Food\",\"spentAmount\":12.40,\"limitAmount\":100.00,\"remainingAmount\":87.60}")
public record CategoryBudgetSummary(
        Long categoryId, String categoryName, BigDecimal spentAmount, BigDecimal limitAmount, BigDecimal remainingAmount) {}
