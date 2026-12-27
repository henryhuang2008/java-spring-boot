package com.example.expensetracker.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BudgetAlertPolicyTest {
    @Test
    void thresholdUsesExactDecimalComparison() {
        var limit = new BigDecimal("100.00");
        assertFalse(BudgetAlertPolicy.qualifies(new BigDecimal("89.99"), limit));
        assertTrue(BudgetAlertPolicy.qualifies(new BigDecimal("90.00"), limit));
        assertTrue(BudgetAlertPolicy.qualifies(new BigDecimal("95.00"), limit));
        assertFalse(BudgetAlertPolicy.qualifies(new BigDecimal("100.00"), null));
        assertFalse(BudgetAlertPolicy.qualifies(new BigDecimal("0.02"), new BigDecimal("0.03")));
        assertTrue(BudgetAlertPolicy.qualifies(new BigDecimal("0.03"), new BigDecimal("0.03")));
    }
}
