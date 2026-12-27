package com.example.expensetracker.service;

import java.math.BigDecimal;

public final class BudgetAlertPolicy {
    private BudgetAlertPolicy() {}

    public static boolean qualifies(BigDecimal spent, BigDecimal limit) {
        return limit != null && spent.multiply(BigDecimal.valueOf(100))
                .compareTo(limit.multiply(BigDecimal.valueOf(90))) >= 0;
    }
}
