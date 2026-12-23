package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(example = "{\"amount\":12.40,\"description\":\"Lunch\",\"expenseDate\":\"2025-12-22\",\"categoryId\":1}")
public record ExpenseRequest(
        @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 255) String description,
        @NotNull @PastOrPresent LocalDate expenseDate,
        @NotNull @Positive Long categoryId) {}
