package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(example = "{\"id\":5,\"month\":\"2025-12\",\"categoryId\":1,\"limitAmount\":100.00}")
public record BudgetResponse(Long id, String month, Long categoryId, BigDecimal limitAmount) {}
