package com.example.expensetracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(example = "{\"month\":\"2025-12\",\"categories\":[{\"categoryId\":1,\"categoryName\":\"Food\",\"spentAmount\":12.40,\"limitAmount\":100.00,\"remainingAmount\":87.60}]}")
public record BudgetSummaryResponse(String month, List<CategoryBudgetSummary> categories) {}
