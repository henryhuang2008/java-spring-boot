package com.example.expensetracker.repository;

import java.math.BigDecimal;
import java.time.YearMonth;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BudgetAlertQueryRepository {
    private final JdbcClient jdbc;

    public BudgetAlertQueryRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void lockOwner(long userId) {
        jdbc.sql("SELECT id FROM users WHERE id = :userId FOR UPDATE")
                .param("userId", userId).query(Long.class).single();
    }

    public BigDecimal spending(long userId, long categoryId, YearMonth month) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(amount),0) FROM expenses
                WHERE user_id = :userId AND category_id = :categoryId
                  AND expense_date >= :startDate AND expense_date < :endDate
                """).param("userId", userId).param("categoryId", categoryId)
                .param("startDate", month.atDay(1)).param("endDate", month.plusMonths(1).atDay(1))
                .query(BigDecimal.class).single();
    }
}
