package com.example.expensetracker.dto;

import java.math.BigDecimal;

public record CategoryExpenseTotal(Long categoryId, String categoryName, BigDecimal amount) {}
