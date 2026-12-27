package com.example.expensetracker.service;

import com.example.expensetracker.dto.*;
import com.example.expensetracker.entity.Budget;
import com.example.expensetracker.repository.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
public class BudgetSummaryCalculator {
    private final BudgetRepository budgets;
    private final ExpenseRepository expenses;
    private final CategoryRepository categories;

    public BudgetSummaryCalculator(BudgetRepository budgets, ExpenseRepository expenses, CategoryRepository categories) {
        this.budgets = budgets;
        this.expenses = expenses;
        this.categories = categories;
    }

    @Cacheable(cacheNames = "budgetSummary", key = "'user:' + #userId + ':month:' + #month + ':revision:' + #revision")
    public BudgetSummaryResponse calculate(Long userId, YearMonth month, long revision) {
        Map<Long, BigDecimal> spending = expenses.sumByCategory(userId, month.atDay(1),
                month.plusMonths(1).atDay(1)).stream()
                .collect(Collectors.toMap(SpendingTotal::categoryId, SpendingTotal::amount));
        Map<Long, BigDecimal> limits = budgets.findAllByUserIdAndMonthYear(userId, month.toString()).stream()
                .collect(Collectors.toMap(budget -> budget.getCategory().getId(), Budget::getLimitAmount));
        var summaries = categories.findAllByUserIdOrderById(userId).stream().map(category -> {
            BigDecimal spent = spending.getOrDefault(category.getId(), BigDecimal.ZERO.setScale(2));
            BigDecimal limit = limits.get(category.getId());
            BigDecimal remaining = limit == null ? null : limit.subtract(spent);
            return new CategoryBudgetSummary(category.getId(), category.getName(), spent, limit, remaining);
        }).toList();
        return new BudgetSummaryResponse(month.toString(), summaries);
    }
}
