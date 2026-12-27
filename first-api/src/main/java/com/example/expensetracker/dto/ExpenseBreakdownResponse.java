package com.example.expensetracker.dto;

import java.math.BigDecimal;
import java.util.List;

public record ExpenseBreakdownResponse(String month, BigDecimal total, List<CategoryExpenseTotal> categories) {}
