package com.example.expensetracker.repository;

import com.example.expensetracker.dto.CategoryExpenseTotal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ExpenseReportJdbcRepository {
    private final JdbcClient jdbcClient;

    public ExpenseReportJdbcRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<CategoryExpenseTotal> categoryTotals(Long userId, LocalDate start, LocalDate end) {
        return jdbcClient.sql("""
                SELECT c.id AS category_id, c.name AS category_name, SUM(e.amount) AS amount
                FROM expenses e
                JOIN categories c ON c.id = e.category_id AND c.user_id = e.user_id
                WHERE e.user_id = :userId
                  AND e.expense_date >= :startDate
                  AND e.expense_date < :endDate
                GROUP BY c.id, c.name
                ORDER BY c.id
                """)
                .param("userId", userId)
                .param("startDate", start)
                .param("endDate", end)
                .query((rs, rowNum) -> new CategoryExpenseTotal(
                        rs.getLong("category_id"), rs.getString("category_name"), rs.getBigDecimal("amount")))
                .list();
    }
}
