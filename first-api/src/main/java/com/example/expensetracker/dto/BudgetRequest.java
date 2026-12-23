package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

@Schema(example = "{\"limitAmount\":100.00}")
public record BudgetRequest(@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal limitAmount) {}
