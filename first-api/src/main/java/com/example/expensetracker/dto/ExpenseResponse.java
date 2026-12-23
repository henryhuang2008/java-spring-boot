package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(example = "{\"id\":42,\"amount\":12.40,\"description\":\"Lunch\",\"expenseDate\":\"2025-12-22\",\"categoryId\":1}")
public record ExpenseResponse(Long id, BigDecimal amount, String description, LocalDate expenseDate, Long categoryId) {}
