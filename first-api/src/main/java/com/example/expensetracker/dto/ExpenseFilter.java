package com.example.expensetracker.dto;

import java.time.LocalDate;

public record ExpenseFilter(Long categoryId, LocalDate startDate, LocalDate endDate, int page, int size) {}
