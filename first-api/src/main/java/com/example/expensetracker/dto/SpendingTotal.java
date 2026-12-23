package com.example.expensetracker.dto;

import java.math.BigDecimal;

public record SpendingTotal(Long categoryId, BigDecimal amount) {}
